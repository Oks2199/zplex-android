package zechs.zplex.ui.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.AudioManager.AUDIOFOCUS_GAIN
import android.media.AudioManager.AUDIOFOCUS_LOSS
import android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
import android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
import android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED
import android.media.AudioManager.OnAudioFocusChangeListener
import android.media.AudioManager.STREAM_MUSIC
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import android.util.Rational
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
import android.view.accessibility.AccessibilityManager
import android.view.animation.AccelerateInterpolator
import android.widget.SeekBar
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.doOnNextLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media.session.MediaButtonReceiver
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.transition.AutoTransition
import androidx.transition.Fade
import androidx.transition.TransitionManager
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.sidesheet.SideSheetDialog
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.transition.MaterialFadeThrough
import com.google.gson.Gson
import com.samsung.android.sdk.penremote.ButtonEvent
import com.samsung.android.sdk.penremote.SpenEventListener
import com.samsung.android.sdk.penremote.SpenUnit
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import zechs.mpv.MPVLib
import zechs.mpv.MPVLib.mpvEventId.MPV_EVENT_END_FILE
import zechs.mpv.MPVLib.mpvEventId.MPV_EVENT_FILE_LOADED
import zechs.mpv.MPVLib.mpvEventId.MPV_EVENT_PLAYBACK_RESTART
import zechs.mpv.MPVView
import zechs.mpv.utils.Utils
import zechs.zplex.R
import zechs.zplex.data.model.PosterSize
import zechs.zplex.data.repository.DriveRepository
import zechs.zplex.databinding.ActivityMpvBinding
import zechs.zplex.databinding.PlayerControlViewBinding
import zechs.zplex.databinding.SideSheetEpisodesBinding
import zechs.zplex.ui.casting.CastingController
import zechs.zplex.ui.casting.RemotePlaybackState
import zechs.zplex.ui.player.sidesheet.episodes.adapter.SideSheetEpisodesAdapter
import zechs.zplex.utils.Constants.DRIVE_API
import zechs.zplex.utils.Constants.TMDB_IMAGE_PREFIX
import zechs.zplex.utils.SpenRemoteHelper
import zechs.zplex.utils.ext.isTelevision
import zechs.zplex.utils.ext.enableTelevisionAppBarFocus
import zechs.zplex.utils.ext.showTelevisionFocus
import zechs.zplex.utils.ext.showWithTelevisionFocus
import zechs.zplex.utils.state.Resource
import zechs.zplex.utils.util.Orientation
import zechs.zplex.utils.util.getNextOrientation
import zechs.zplex.utils.util.setOrientation
import java.io.File
import javax.inject.Inject
import javax.inject.Named
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.roundToInt

@AndroidEntryPoint
class MPVActivity : AppCompatActivity(), MPVLib.EventObserver {

    companion object {
        const val TAG = "MPVActivity"

        fun playEpisodes(
            context: Context,
            playlist: List<PlaybackItem>,
            startIndex: Int,
            openCastPicker: Boolean = false,
        ) {
            if (startIndex !in playlist.indices) return
            val selectedFile = playlist[startIndex].fileId
            val distinctPlaylist = playlist.distinctBy { it.fileId }
            val intent = Intent(context, MPVActivity::class.java).apply {
                putExtra("playlist", Gson().toJson(distinctPlaylist))
                putExtra("startIndex", distinctPlaylist.indexOfFirst { it.fileId == selectedFile })
                putExtra("openCastPicker", openCastPicker)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }

        // Notification channel constants
        private const val PLAYER_CHANNEL_ID = "movynex_video_player"
        private const val MEDIA_SESSION_ID = "movynex_session"
        private const val PLAYER_NOTIFICATION_ID = 100002

        // fraction to which audio volume is ducked on loss of audio focus
        private const val AUDIO_FOCUS_DUCKING = 0.5f
        private const val SKIP_DURATION = 10 // in seconds
        private const val CONTROLS_TIMEOUT_MS = 5_000
    }

    // Media session & notification
    private lateinit var mediaSession: MediaSessionCompat
    private var notificationManager: NotificationManager? = null
    private var currentNotification: Notification? = null
    private var isSessionActive = false

    private lateinit var audioManager: AudioManager
    private var audioFocusRestore: () -> Unit = {}

    /**
     * DO NOT USE THIS
     */
    private var activityIsStopped = false

    // View-binding
    private lateinit var binding: ActivityMpvBinding
    private lateinit var player: MPVView
    private lateinit var controller: PlayerControlViewBinding

    private val viewModel by viewModels<PlayerViewModel>()
    @Inject
    lateinit var castDrive: DriveRepository
    @Inject
    @Named("OkHttpClientWithAuthenticator")
    lateinit var castHttpClient: OkHttpClient

    private var casting: CastingController? = null
    private var preparedPlayback: PlayerViewModel.Playback? = null
    private var openingCastFromDetails = false
    private var castPausedLocalPlayback = false
    private var resumeLocalOnCastFailure = false
    private var lastSavedCastPosition = 0L
    private var showingCastControls = false

    // States
    private var activityIsForeground = true
    private var playerResumed = false
    private var userIsOperatingSeekbar = false
    private var controlsLocked = false
    private var controlsRevealKey = KeyEvent.KEYCODE_UNKNOWN
    private var playbackState = PlaybackState.BUFFERING
    private var loadedPlaybackItem: PlaybackItem? = null
    private var playbackPositionSeconds = 0L
    private var playbackDurationSeconds = 0L
    private val hideControls = Runnable {
        if (canAutoHideControls()) setControlsVisible(false)
    }

    // Configs
    private var onLoadCommands = mutableListOf<Array<String>>()
    private val speeds = arrayOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0)
    private var orientation = Orientation.LANDSCAPE
    private lateinit var sideSheetDialog: SideSheetDialog
    private val episodesSheet by lazy {
        SideSheetEpisodesBinding.inflate(layoutInflater)
    }
    private val sideSheetEpisodeAdapter by lazy {
        SideSheetEpisodesAdapter(
            episodeOnClick = { episode ->
                viewModel.play(episode.fileId!!)
                sideSheetDialog.hide()
            }
        )
    }

    private val spenListener = SpenEventListener { spenEvent ->
        val buttonEvent = ButtonEvent(spenEvent)
        when (buttonEvent.action) {
            ButtonEvent.ACTION_UP -> {
                togglePlaybackPause()
                updateNotification()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        Utils.copyAssets(this)

        binding = ActivityMpvBinding.inflate(layoutInflater)
        setContentView(binding.root)

        hideSystemUI()

        player = binding.player
        controller = binding.controller
        if (!isTelevision) {
            openingCastFromDetails = intent.getBooleanExtra("openCastPicker", false)
            casting = CastingController(
                this, castDrive, castHttpClient, ::updateCastPlayback, ::onCastEnded
            )
        }
        if (isTelevision) {
            binding.root.enableTelevisionAppBarFocus()
            binding.root.showTelevisionFocus(excluded = player)
            controller.btnRotate.isVisible = false
            controller.btnLock.isVisible = false
            controller.btnPlayPause.requestFocus()
        }
        sideSheetDialog = SideSheetDialog(this)

        controller
            .playerToolbar
            .setNavigationOnClickListener { finish() }

        controller
            .playerToolbar
            .setOnMenuItemClickListener { menuItem ->
                when (menuItem.itemId) {
                    R.id.action_cast_video -> {
                        showCastPicker()
                        return@setOnMenuItemClickListener true
                    }
                    R.id.action_playlist -> {
                        showPlaylistDialog()
                        return@setOnMenuItemClickListener true
                    }
                }
                return@setOnMenuItemClickListener false
            }

        sideSheetDialog.setContentView(episodesSheet.root)
        if (isTelevision) {
            episodesSheet.tvPlaylistToolbar?.setNavigationOnClickListener { sideSheetDialog.hide() }
            episodesSheet.root.enableTelevisionAppBarFocus()
            episodesSheet.root.showTelevisionFocus()
        }
        episodesSheet.rvList.apply {
            adapter = sideSheetEpisodeAdapter
            layoutManager = LinearLayoutManager(
                applicationContext, LinearLayoutManager.VERTICAL, false
            )
        }
        player.initialize(filesDir.path, cacheDir.path)
        player.addObserver(this)

        audioManager = getSystemService(
            Context.AUDIO_SERVICE
        ) as AudioManager

        @Suppress("DEPRECATION")
        audioManager.requestAudioFocus(
            audioFocusChangeListener,
            STREAM_MUSIC,
            AUDIOFOCUS_GAIN
        ).also {
            if (it != AUDIOFOCUS_REQUEST_GRANTED) {
                Log.w(TAG, "Audio focus not granted")
                onLoadCommands.add(arrayOf("set", "pause", "yes"))
            }
        }

        // setVolumeControlStream
        volumeControlStream = STREAM_MUSIC


        controller.apply {
            // progress bar
            progressBar.setOnSeekBarChangeListener(seekBarChangeListener)

            // init onClick listeners
            btnPlayPause.setOnClickListener {
                togglePlaybackPause()
                updateNotification()
            }
            btnPip.isVisible = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
            btnPip.setOnClickListener { goIntoPiP() }
            exoFfwd.setOnClickListener {
                skipForward()
                updateNotification()
            }
            exoRew.setOnClickListener {
                rewindBackward()
                updateNotification()
            }
            btnAudio.setOnClickListener { pickAudio() }
            btnSubtitle.setOnClickListener { pickSub() }
            btnChapter.setOnClickListener { pickChapter() }
            btnSpeed.setOnClickListener { pickSpeed() }
            btnResize.setOnClickListener { player.cycleScale() }
            btnNext.setOnClickListener {
                if (casting?.isCasting == true || casting?.isConnecting == true) return@setOnClickListener
                saveProgress(viewModel.head)
                player.stop()
                viewModel.next()
            }
            btnPrevious.setOnClickListener {
                if (casting?.isCasting == true || casting?.isConnecting == true) return@setOnClickListener
                saveProgress(viewModel.head)
                player.stop()
                viewModel.previous()
            }

            btnRotate.setOnClickListener {
                orientation = getNextOrientation(orientation)
                Log.d(TAG, "orientation=${orientation}")
                setOrientation(this@MPVActivity, orientation)
            }

            btnLock.setOnClickListener {
                controlsLocked = true
                handleLockingControls()
            }

            btnUnlock.setOnClickListener {
                controlsLocked = false
                handleLockingControls()
            }

        }

        // hide/show controller
        player.setOnClickListener {
            setControlsVisible(!controller.root.isVisible)
        }

        updateOrientation(resources.configuration)

        playlistObserver()
        playMedia()
        initMediaSession()

        if (isSamsungWithSPen()) {
            SpenRemoteHelper.initialize(
                context = this,
                onConnected = {
                    SpenRemoteHelper.registerListener(SpenUnit.TYPE_BUTTON, spenListener)
                },
                onDisconnected = { errorCode ->
                    SpenRemoteHelper.unregisterListener(SpenUnit.TYPE_BUTTON)
                    Log.e("SpenRemote", "Disconnected with code: $errorCode")
                }
            )
        }
        addOnPictureInPictureModeChangedListener { info ->
            onPiPModeChangedImpl(info.isInPictureInPictureMode)
        }
    }

    private fun setControlsVisible(visible: Boolean) {
        val controls = controller.root
        TransitionManager.beginDelayedTransition(binding.root, Fade().addTarget(controls))
        controls.isVisible = visible
        if (visible) {
            handleLockingControls()
            if (isTelevision) {
                if (!controller.btnPlayPause.requestFocus()) controller.progressBar.requestFocus()
            }
        } else if (isTelevision) {
            player.requestFocus()
        }
        refreshControlsTimeout()
    }

    private fun canAutoHideControls(): Boolean =
        playerResumed && hasWindowFocus() && !isInPictureInPictureMode &&
            (loadedPlaybackItem != null || casting?.isCasting == true) && playbackState == PlaybackState.PLAYING &&
            !userIsOperatingSeekbar && controller.root.isVisible

    private fun refreshControlsTimeout() {
        if (!::controller.isInitialized) return
        val controls = controller.root
        controls.removeCallbacks(hideControls)
        if (!canAutoHideControls()) return

        val timeout = getSystemService(AccessibilityManager::class.java)?.getRecommendedTimeoutMillis(
            CONTROLS_TIMEOUT_MS,
            AccessibilityManager.FLAG_CONTENT_ICONS or AccessibilityManager.FLAG_CONTENT_TEXT or
                AccessibilityManager.FLAG_CONTENT_CONTROLS
        ) ?: CONTROLS_TIMEOUT_MS
        controls.postDelayed(hideControls, timeout.toLong())
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        refreshControlsTimeout()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) controlsRevealKey = KeyEvent.KEYCODE_UNKNOWN
        refreshControlsTimeout()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isTelevision) {
            if (controlsRevealKey != KeyEvent.KEYCODE_UNKNOWN && event.keyCode == controlsRevealKey) {
                if (event.action == KeyEvent.ACTION_UP) controlsRevealKey = KeyEvent.KEYCODE_UNKNOWN
                return true
            }
            when (event.keyCode) {
                KeyEvent.KEYCODE_MENU -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        setControlsVisible(!controller.root.isVisible)
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (event.action == KeyEvent.ACTION_DOWN && !controller.root.isVisible) {
                        // Consume the entire press so revealing the controls cannot activate a button.
                        controlsRevealKey = event.keyCode
                        setControlsVisible(true)
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private val seekBarChangeListener = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
            if (!fromUser || controlsLocked)
                return
            if (casting?.isCasting != true) player.timePos = progress
            updatePlaybackPos(progress)
        }

        override fun onStartTrackingTouch(seekBar: SeekBar) {
            userIsOperatingSeekbar = true
            refreshControlsTimeout()
        }

        override fun onStopTrackingTouch(seekBar: SeekBar) {
            if (casting?.isCasting == true) casting?.seek(seekBar.progress * 1_000L)
            userIsOperatingSeekbar = false
            refreshControlsTimeout()
        }
    }
    private val audioFocusChangeListener = OnAudioFocusChangeListener { type ->
        if (castPausedLocalPlayback) return@OnAudioFocusChangeListener
        Log.v(TAG, "Audio focus changed: $type")
        when (type) {
            AUDIOFOCUS_LOSS,
            AUDIOFOCUS_LOSS_TRANSIENT -> {
                // loss can occur in addition to ducking, so remember the old callback
                val oldRestore = audioFocusRestore
                val wasPlayerPaused = player.paused ?: false
                player.paused = true
                audioFocusRestore = {
                    oldRestore()
                    if (!wasPlayerPaused) player.paused = false
                }
            }

            AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                MPVLib.command(arrayOf("multiply", "volume", AUDIO_FOCUS_DUCKING.toString()))
                audioFocusRestore = {
                    val inv = 1f / AUDIO_FOCUS_DUCKING
                    MPVLib.command(arrayOf("multiply", "volume", inv.toString()))
                }
            }

            AUDIOFOCUS_GAIN -> {
                audioFocusRestore()
                audioFocusRestore = {}
            }
        }
    }


    private fun playMedia() {
        val playlist = intent.getStringExtra("playlist")
        val startIndex = intent.getIntExtra("startIndex", 0)
        if (playlist == null) {
            Log.d(TAG, "Playlist is required. exiting...")
            finish()
            return
        }
        viewModel.setPlaylist(playlist, startIndex)
        sideSheetEpisodeAdapter.submitList(viewModel.getPlaylist())
    }

    private fun playlistObserver() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.current.collect {
                    handlePlaylistStates(it)
                }
            }
        }
    }

    private fun handlePlaylistStates(resource: Resource<PlayerViewModel.Playback?>) {
        when (resource) {
            is Resource.Loading -> {
                // ignore
            }

            is Resource.Error -> {
                showErrorDialog(resource.message ?: getString(R.string.unknown_error))
                MPVLib.command(arrayOf("stop"))
            }

            is Resource.Success -> {
                val playback = resource.data ?: return
                val playbackItem = playback.item
                preparedPlayback = playback
                binding.controller.playerToolbar.menu.findItem(R.id.action_cast_video)?.isVisible =
                    casting != null && playbackItem != null
                if (playbackItem != null) {
                    val playlistButton = binding.controller.playerToolbar.menu
                        .findItem(R.id.action_playlist)
                    controller.playerToolbar.title = playbackItem.title
                    if (playbackItem is Show) {
                        val subtextBuilder = StringBuilder()
                        subtextBuilder.append(
                            "S%02dE%02d".format(
                                playbackItem.seasonNumber,
                                playbackItem.episodeNumber
                            )
                        )
                        if (playbackItem.episodeTitle != null) {
                            subtextBuilder.append(" - ${playbackItem.episodeTitle}")
                        }
                        controller.playerToolbar.subtitle = subtextBuilder.toString()
                        playlistButton.apply {
                            isVisible = true
                            playlistButton.setOnMenuItemClickListener {
                                showPlaylistDialog()
                                return@setOnMenuItemClickListener true
                            }
                        }
                    } else {
                        playlistButton.isVisible = false
                    }
                    if (openingCastFromDetails) {
                        binding.buffering.isInvisible = true
                        showCastPicker()
                    } else {
                        playOnPhone(playback)
                    }
                }
                TransitionManager.endTransitions(controller.mainControls)
                TransitionManager.beginDelayedTransition(
                    controller.mainControls,
                    MaterialFadeThrough().apply {
                        interpolator = AccelerateInterpolator()
                        duration = 150L
                    }
                )
                val isNext = playbackItem?.next != null
                val isPrev = playbackItem?.prev != null
                controller.btnNext.isInvisible = !isNext
                controller.btnPrevious.isInvisible = !isPrev
            }
        }
    }

    private fun playOnPhone(playback: PlayerViewModel.Playback, paused: Boolean = false) {
        val item = playback.item ?: return
        val uri = if (item.offline) Uri.fromFile(File(item.fileId)).toString() else getStreamUrl(item.fileId)
        MPVLib.setOptionString("http-header-fields", if (item.offline) "" else "Authorization: Bearer ${playback.token}")
        MPVLib.setOptionString("start", Utils.prettyTime((playback.startPosition / 1_000).toInt()))
        if (paused) player.paused = true
        if (player.vo == true) MPVLib.command(arrayOf("loadfile", uri))
        player.play(uri)
    }

    private fun showCastPicker() {
        val playback = preparedPlayback ?: return
        val fromDetails = openingCastFromDetails
        setControlsVisible(true)
        casting?.show(
            playback,
            fromDetails,
            suspendLocal = {
                lastSavedCastPosition = 0
                resumeLocalOnCastFailure = !fromDetails && player.paused != true
                castPausedLocalPlayback = true
                if (fromDetails) playback.startPosition else {
                    player.paused = true
                    MPVLib.getPropertyDouble("time-pos")?.times(1_000)?.roundToLong() ?: playback.startPosition
                }
            },
            playLocally = {
                openingCastFromDetails = false
                playOnPhone(playback)
            },
            cancelInitial = { finish() },
        )
    }

    private fun updateCastPlayback(state: RemotePlaybackState) {
        if (!showingCastControls) {
            showingCastControls = true
            setCastControlsVisible(true)
            controller.playerToolbar.subtitle = getString(
                R.string.cast_playing_on, casting?.deviceName.orEmpty()
            )
            updateBufferedPos(0)
            setControlsVisible(true)
        }
        updatePlaybackPos((state.positionMs / 1_000).toInt())
        if (state.durationMs > 0) updatePlaybackDuration((state.durationMs / 1_000).toInt())
        val status = if (state.playing) PlaybackState.PLAYING else PlaybackState.PAUSED
        if (playbackState != status) updatePlaybackStatus(status)
        if (abs(state.positionMs - lastSavedCastPosition) >= 10_000) {
            saveCastProgress(state)
            lastSavedCastPosition = state.positionMs
        }
    }

    private fun onCastEnded(state: RemotePlaybackState?) {
        castPausedLocalPlayback = false
        val playback = preparedPlayback ?: return
        if (state == null) {
            if (resumeLocalOnCastFailure) player.paused = false
            return
        }
        saveCastProgress(state)
        showingCastControls = false
        setCastControlsVisible(false)
        controller.playerToolbar.subtitle = (playback.item as? Show)?.let {
            getString(R.string.season_episode, it.seasonNumber, it.episodeNumber)
        }
        if (openingCastFromDetails) {
            openingCastFromDetails = false
            playOnPhone(playback.copy(startPosition = state.positionMs), paused = true)
        } else {
            player.paused = true
            player.timePos = (state.positionMs / 1_000).toInt()
            updatePlaybackStatus(PlaybackState.PAUSED)
        }
    }

    private fun setCastControlsVisible(active: Boolean) {
        controller.apply {
            btnAudio.isVisible = !active
            btnSubtitle.isVisible = !active
            btnChapter.isVisible = !active
            btnSpeed.isVisible = !active
            btnResize.isVisible = !active
            btnPip.isVisible = !active && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
            btnNext.isInvisible = active || preparedPlayback?.item?.next == null
            btnPrevious.isInvisible = active || preparedPlayback?.item?.prev == null
            playerToolbar.menu.findItem(R.id.action_playlist)?.isVisible = !active && preparedPlayback?.item is Show
            playerToolbar.menu.findItem(R.id.action_cast_video)?.setIcon(
                if (active) R.drawable.ic_movynex_cast_connected_24 else R.drawable.ic_movynex_cast_24
            )
        }
    }

    private fun saveCastProgress(state: RemotePlaybackState) {
        if (state.durationMs > 0 && state.positionMs > state.durationMs / 100) {
            viewModel.saveProgress(preparedPlayback?.item, state.positionMs, state.durationMs)
        }
    }

    private fun togglePlaybackPause() {
        if (casting?.isCasting == true) casting?.togglePause()
        else if (!castPausedLocalPlayback) player.cyclePause()
    }

    private fun showPlaylistDialog() {
        val current = viewModel.head ?: return
        val currentIndex = viewModel.findIndexFromFileId(current.fileId).coerceAtLeast(0)
        sideSheetDialog.show()
        val list = episodesSheet.rvList
        if (isTelevision) {
            list.scrollToPosition(currentIndex)
            list.doOnNextLayout {
                list.findViewHolderForAdapterPosition(currentIndex)?.itemView?.requestFocus()
            }
        } else {
            list.smoothScrollToPosition(currentIndex)
        }
    }

    private fun showErrorDialog(message: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.something_went_wrong))
            .setMessage(message)
            .setPositiveButton(getString(R.string.ok)) { dialog, _ ->
                dialog.dismiss()
                finish()
            }.showWithTelevisionFocus()
    }

    private fun getStreamUrl(fileId: String): String {
        val uri = "${DRIVE_API}/files/${fileId}?supportsAllDrives=True&alt=media".toUri()
        Log.d(TAG, "STREAM_URL=$uri")
        return uri.toString()
    }

    private fun hideSystemUI() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun updatePlaybackPos(position: Int) {
        controller.postion.text = Utils.prettyTime(position)
        if (!userIsOperatingSeekbar) {
            controller.progressBar.progress = position
        }
    }

    private fun updatePlaybackDuration(duration: Int) {
        controller.duration.text = Utils.prettyTime(duration)
        if (!userIsOperatingSeekbar) {
            controller.progressBar.max = duration
        }
    }

    private enum class PlaybackState {
        PLAYING,
        PAUSED,
        BUFFERING
    }

    private fun updatePlaybackStatus(state: PlaybackState) {
        Log.d(TAG, "updatePlaybackStatus($state)")
        if (playbackState != state) {
            playbackState = state
            refreshControlsTimeout()
        }
        TransitionManager.endTransitions(controller.mainControls)
        TransitionManager.beginDelayedTransition(
            controller.mainControls,
            AutoTransition().apply { duration = 250L }
        )

        if (state == PlaybackState.BUFFERING) {
            binding.buffering.isInvisible = false
            if (isTelevision && controller.btnPlayPause.hasFocus()) {
                controller.progressBar.requestFocus()
            }
            controller.btnPlayPause.isInvisible = true
        } else {
            binding.buffering.isInvisible = true
            controller.btnPlayPause.isInvisible = false
            controller.btnPlayPause.icon = ContextCompat.getDrawable(
                /* context */ applicationContext,
                /* drawableId */ if (state == PlaybackState.PAUSED) R.drawable.ic_play_24
                else R.drawable.ic_pause_24
            )
            controller.btnPlayPause.contentDescription = getString(
                if (state == PlaybackState.PAUSED) R.string.btn_play else R.string.btn_pause
            )
        }
        if (state == PlaybackState.BUFFERING) {
            window.clearFlags(FLAG_KEEP_SCREEN_ON)
        } else {
            window.addFlags(FLAG_KEEP_SCREEN_ON)
        }
        when (state) {
            PlaybackState.PLAYING -> updatePlaybackState(PlaybackStateCompat.STATE_PLAYING)
            PlaybackState.PAUSED -> updatePlaybackState(PlaybackStateCompat.STATE_PAUSED)
            PlaybackState.BUFFERING -> updatePlaybackState(PlaybackStateCompat.STATE_BUFFERING)
        }
        updateNotification()
    }

    private fun skipForward() {
        casting?.lastState?.let {
            val limit = if (it.durationMs > 0) it.durationMs else Long.MAX_VALUE
            casting?.seek((it.positionMs + SKIP_DURATION * 1_000L).coerceAtMost(limit))
            return
        }
        val currentPos = player.timePos ?: return
        val newPos = currentPos + SKIP_DURATION
        player.timePos = newPos
    }

    private fun rewindBackward() {
        casting?.lastState?.let {
            casting?.seek(it.positionMs - SKIP_DURATION * 1_000L)
            return
        }
        val currentPos = player.timePos ?: return
        val newPos = currentPos - SKIP_DURATION
        player.timePos = newPos
    }


    data class TrackData(
        val trackId: Int,
        val trackType: String
    )

    private fun trackSwitchNotification(f: () -> TrackData) {
        val (trackId, trackType) = f()
        val trackPrefix = when (trackType) {
            "audio" -> getString(R.string.audio)
            "sub" -> getString(R.string.subtitles)
            "video" -> getString(R.string.video)
            else -> "???"
        }

        if (trackId == -1) {
            configSnackbar("$trackPrefix ${getString(R.string.track_off)}")
            return
        }

        val trackName = player.tracks[trackType]
            ?.firstOrNull { it.mpvId == trackId }
            ?.name
            ?: "???"

        configSnackbar("$trackPrefix $trackName")
    }

    private fun pickAudio() {
        selectTrack(
            title = getString(R.string.select_audio),
            type = "audio",
            get = { player.aid },
            set = { player.aid = it }
        )
    }

    private fun pickSub() {
        selectTrack(
            title = getString(R.string.select_subtitle),
            type = "sub",
            get = { player.sid },
            set = { player.sid = it }
        )
    }

    private fun pickChapter() {
        val chapters = player.loadChapters()

        if (chapters.isEmpty()) {
            MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.chapters))
                .setItems(arrayOf(getString(R.string.none))) { dialog, _ ->
                    dialog.dismiss()
                }.showWithTelevisionFocus()
            return
        }

        val chapterArray = chapters.map {
            val timeCode = Utils.prettyTime(it.time.roundToInt())
            if (!it.title.isNullOrEmpty()) {
                getString(R.string.ui_chapter, it.title, timeCode)
            } else {
                getString(R.string.ui_chapter_fallback, it.index + 1, timeCode)
            }
        }.toTypedArray()

        val selectedIndex = MPVLib.getPropertyInt("chapter") ?: 0

        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.chapters))
            .setSingleChoiceItems(chapterArray, selectedIndex) { dialog, item ->
                MPVLib.setPropertyInt("chapter", chapters[item].index)
                dialog.dismiss()
            }.showWithTelevisionFocus()

    }

    private fun selectTrack(
        title: String,
        type: String,
        get: () -> Int,
        set: (Int) -> Unit
    ) {
        val tracks = player.tracks.getValue(type)
        val selectedMpvId = get()
        val selectedIndex = tracks.indexOfFirst { it.mpvId == selectedMpvId }

        MaterialAlertDialogBuilder(this).apply {
            setTitle(title)
            setSingleChoiceItems(
                tracks.map { it.name }.toTypedArray(),
                selectedIndex
            ) { dialog, item ->
                val trackId = tracks[item].mpvId
                set(trackId)
                dialog.dismiss()
                trackSwitchNotification { TrackData(trackId, type) }
            }
        }.showWithTelevisionFocus()
    }

    private fun configSnackbar(msg: String, duration: Int = 750) {
        Snackbar.make(
            controller.root, msg, duration
        ).apply {
            anchorView = controller.linearLayout2
        }.also { it.show() }
    }

    private fun pickSpeed() {
        val currentSpeed = MPVLib.getPropertyDouble("speed")
        val selectedIndex = speeds.toList().indexOf(currentSpeed)

        Log.d(TAG, "currentSpeed=$currentSpeed")

        MaterialAlertDialogBuilder(this).apply {
            setTitle(getString(R.string.select_speed))
            setSingleChoiceItems(
                speeds.map { it.toString() }.toTypedArray(),
                selectedIndex
            ) { dialog, item ->
                setSpeed(speeds[item])
                dialog.dismiss()
                configSnackbar(getString(R.string.playback_speed_set, speeds[item].toString()))
            }
        }.showWithTelevisionFocus()
    }

    private fun setSpeed(speed: Double) {
        MPVLib.setPropertyDouble("speed", speed)
    }


    private fun updateOrientation(newConfig: Configuration) {
        when (newConfig.orientation) {
            Configuration.ORIENTATION_PORTRAIT -> {
                controller.btnRotate.apply {
                    orientation = Orientation.PORTRAIT
                    tooltipText = getString(R.string.landscape)
                    icon = ContextCompat.getDrawable(
                        /* context */ this@MPVActivity,
                        /* drawableId */ R.drawable.ic_landscape_24
                    )
                }
            }

            else -> {
                controller.btnRotate.apply {
                    orientation = Orientation.LANDSCAPE
                    tooltipText = getString(R.string.portrait)
                    icon = ContextCompat.getDrawable(
                        /* context */ this@MPVActivity,
                        /* drawableId */ R.drawable.ic_portrait_24
                    )
                }
            }
        }
    }


    private fun handleLockingControls() {
        TransitionManager.beginDelayedTransition(
            controller.root,
            AutoTransition().apply { duration = 150L }
        )
        if (controlsLocked) {
            lockControls()
        } else {
            unlockControls()
        }
    }

    private fun lockControls() {
        controller.apply {
            controlsScrollView.visibility = View.GONE
            mainControls.visibility = View.GONE
            btnUnlock.visibility = View.VISIBLE
            playerToolbar.visibility = View.GONE
        }
    }

    private fun unlockControls() {
        controller.apply {
            btnUnlock.visibility = View.GONE
            playerToolbar.visibility = View.VISIBLE
            controlsScrollView.visibility = View.VISIBLE
            mainControls.visibility = View.VISIBLE
        }
    }

    private fun saveProgress(current: PlaybackItem?) {
        val watchedDuration = player.timePos ?: return
        val totalDuration = player.duration ?: return
        Log.d(TAG, "MPV(current=$watchedDuration, total=$totalDuration)")
        // convert these two values from seconds to milliseconds
        val watchedDurationInMills = (watchedDuration * 1000).toLong()
        val totalDurationInMills = (totalDuration * 1000).toLong()
        Log.d(TAG, "MPV(current=$watchedDurationInMills, total=$totalDurationInMills)")
        Log.d(TAG, "MPV(saveProgress=${Utils.prettyTime(watchedDuration)})")

        val watchProgress = (watchedDuration.toDouble() / totalDuration.toDouble()).toFloat() * 100
        val minWatchingThresholdPercent = 1
        if (watchProgress > minWatchingThresholdPercent) {
            viewModel.saveProgress(current, watchedDurationInMills, totalDurationInMills)
        }
    }

    private fun isSamsungWithSPen(): Boolean {
        val hasSPenFeature = this.packageManager.hasSystemFeature("com.sec.feature.spen_usp")
        return Build.MANUFACTURER.equals("samsung", ignoreCase = true) && hasSPenFeature
    }

    private fun initMediaSession() {
        val mediaButtonReceiver = ComponentName(
            applicationContext,
            NotificationButtonReceiver::class.java
        )

        mediaSession = MediaSessionCompat(this, MEDIA_SESSION_ID, mediaButtonReceiver, null)
            .apply {
                setCallback(object : MediaSessionCompat.Callback() {
                    override fun onPlay() {
                        if (casting?.isCasting == true) casting?.play()
                        else if (!castPausedLocalPlayback) player.paused = false
                    }

                    override fun onPause() {
                        if (casting?.isCasting == true) casting?.pause() else player.paused = true
                    }

                    override fun onSeekTo(pos: Long) {
                        if (casting?.isCasting == true) casting?.seek(pos)
                        else if (!castPausedLocalPlayback) player.timePos = (pos / 1000).toInt()
                    }

                    override fun onFastForward() = skipForward()

                    override fun onRewind() = rewindBackward()

                    override fun onSkipToNext() {
                        if (castPausedLocalPlayback) return
                        saveProgress(viewModel.head)
                        player.stop()
                        viewModel.next()
                    }

                    override fun onSkipToPrevious() {
                        if (castPausedLocalPlayback) return
                        saveProgress(viewModel.head)
                        player.stop()
                        viewModel.previous()
                    }
                })
            }

        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            PLAYER_CHANNEL_ID,
            getString(R.string.playback_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.playback_controls)
        }
        notificationManager?.createNotificationChannel(channel)

        if (!isSessionActive) {
            mediaSession.isActive = true
            isSessionActive = true
        }
    }

    private fun releaseMediaSession() {
        if (isSessionActive) {
            mediaSession.isActive = false
            isSessionActive = false
        }
        try {
            mediaSession.release()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release Media Session", e)
        }
        notificationManager?.cancel(PLAYER_NOTIFICATION_ID)
    }

    private fun updatePlaybackState(
        state: Int,
        customActions: List<PlaybackStateCompat.CustomAction>? = null
    ) {
        if (!::mediaSession.isInitialized) return

        val remote = casting?.lastState
        val positionMs = remote?.positionMs ?: player.timePos?.toLong()?.times(1_000) ?: 0L
        val playbackSpeed = when {
            remote != null -> if (remote.playing) 1f else 0f
            player.paused == true -> 0f
            else -> MPVLib.getPropertyDouble("speed")?.toFloat() ?: 1f
        }

        var actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SEEK_TO
        if (remote == null) {
            actions = actions or PlaybackStateCompat.ACTION_SKIP_TO_NEXT or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
        }
        if (isTelevision) {
            actions = actions or PlaybackStateCompat.ACTION_FAST_FORWARD or PlaybackStateCompat.ACTION_REWIND
        }
        val stateBuilder = PlaybackStateCompat.Builder()
            .setActions(actions)
            .setState(state, positionMs, playbackSpeed)

        customActions?.forEach { stateBuilder.addCustomAction(it) }

        mediaSession.setPlaybackState(stateBuilder.build())
    }

    private fun updateMetadata(metadata: MediaMetadataData) {
        if (!::mediaSession.isInitialized) return

        val metadataBuilder = MediaMetadataCompat.Builder()
        metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_TITLE, metadata.title)
        metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_ALBUM, metadata.title)

        val subtitle = when (metadata) {
            is ShowMetadata -> {
                val epString = "S${metadata.seasonNumber} • E${metadata.episodeNumber}"
                val epName = metadata.episodeName?.let { " - $it" } ?: ""
                epString + epName
            }

            is MovieMetadata -> metadata.studio ?: ""
        }

        metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
        metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_ARTIST, subtitle)

        val durationMs = metadata.durationSecs?.times(1000L) ?: ((player.duration ?: 0) * 1000L)
        metadataBuilder.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs)

        metadata.posterPath?.let { path ->
            val posterUrl = "$TMDB_IMAGE_PREFIX/${PosterSize.w342}${path}"
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val bitmap = fetchBitmapWithCoil(this@MPVActivity, posterUrl)
                    bitmap?.let {
                        metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ART, it)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to load poster: ${e.message}")
                } finally {
                    mediaSession.setMetadata(metadataBuilder.build())
                }
            }
        } ?: mediaSession.setMetadata(metadataBuilder.build())
    }

    suspend fun fetchBitmapWithCoil(context: Context, url: String): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .allowHardware(false)
            .size(Size.ORIGINAL)
            .build()

        return withContext(Dispatchers.IO) {
            val result = Coil.imageLoader(context).execute(request)
            if (result is SuccessResult) {
                val drawable = result.drawable
                (drawable as? BitmapDrawable)?.bitmap
            } else {
                null
            }
        }
    }

    private fun buildNotification(): Notification {
        val controller = mediaSession.controller
        val mediaMetadata = controller.metadata

        val title = mediaMetadata?.getString(MediaMetadataCompat.METADATA_KEY_TITLE)
            ?: controller.queueTitle?.toString() ?: getString(R.string.preparing_playback)
        val subtitle =
            mediaMetadata?.getString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""

        val playAction = if (player.paused == true) {
            NotificationCompat.Action.Builder(
                R.drawable.ic_play_24,
                getString(R.string.btn_play),
                MediaButtonReceiver.buildMediaButtonPendingIntent(
                    this,
                    PlaybackStateCompat.ACTION_PLAY
                )
            ).build()
        } else {
            NotificationCompat.Action.Builder(
                R.drawable.ic_pause_24,
                getString(R.string.btn_pause),
                MediaButtonReceiver.buildMediaButtonPendingIntent(
                    this,
                    PlaybackStateCompat.ACTION_PAUSE
                )
            ).build()
        }

        val prevAction = NotificationCompat.Action.Builder(
            R.drawable.ic_previous_24,
            getString(R.string.previous),
            MediaButtonReceiver.buildMediaButtonPendingIntent(
                this,
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            )
        ).build()
        val nextAction = NotificationCompat.Action.Builder(
            R.drawable.ic_next_24,
            getString(R.string.next),
            MediaButtonReceiver.buildMediaButtonPendingIntent(
                this,
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT
            )
        ).build()

        val style = androidx.media.app.NotificationCompat.MediaStyle()
            .setMediaSession(mediaSession.sessionToken)
            .setShowActionsInCompactView(0, 1, 2)

        val builder = NotificationCompat.Builder(this, PLAYER_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setSmallIcon(R.drawable.ic_tv_play)
            .setStyle(style)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(prevAction)
            .addAction(playAction)
            .addAction(nextAction)
            .setOnlyAlertOnce(true)

        return builder.build()
    }

    private fun updateNotification() {
        currentNotification = buildNotification()
        notificationManager?.notify(PLAYER_NOTIFICATION_ID, currentNotification)
    }

    private fun onPiPModeChangedImpl(state: Boolean) {
        Log.v(TAG, "onPiPModeChanged($state)")
        if (state) {
            binding.controller.root.isInvisible = true
            refreshControlsTimeout()
            return
        }

        binding.controller.root.isInvisible = false
        if (player.paused != null) {
            updatePlaybackStatus(if (player.paused!!) PlaybackState.PAUSED else PlaybackState.PLAYING)
        }
        refreshControlsTimeout()
        // For whatever stupid reason Android provides no good detection for when PiP is exited
        // so we have to do this shit <https://stackoverflow.com/questions/43174507/#answer-56127742>
        // If we don't exit the activity here it will stick around and not be retrievable from the
        // recents screen, or react to onNewIntent().
        if (activityIsStopped) {
            // Note: On Android 12 or older there's another bug with this: the result will not
            // be delivered to the calling activity and is instead instantly returned the next
            // time, which makes it looks like the file picker is broken.
            saveProgress(viewModel.head)
            player.stop()
            Log.d(TAG, "Killing MPV Player as exited from PiP Mode")
            releaseMediaSession()
            finish()
        }
    }

    private fun goIntoPiP() {
        updatePiPParams(true)
        enterPictureInPictureMode()
    }

    /**
     * Update Picture-in-picture parameters. Will only run if in PiP mode unless
     * `force` is set.
     */
    private fun updatePiPParams(force: Boolean = false) {
        if (!isInPictureInPictureMode && !force)
            return

        val playPauseAction = if (player.paused != null && player.paused!!) {
            makeRemoteAction(R.drawable.ic_play_24, R.string.btn_play, "PLAY_PAUSE")
        } else {
            makeRemoteAction(R.drawable.ic_pause_24, R.string.btn_pause, "PLAY_PAUSE")
        }
        val actions = mutableListOf<RemoteAction>()
        actions.add(playPauseAction)

        val params = with(PictureInPictureParams.Builder()) {
            val aspect = player.getVideoAspect() ?: 0.0
            setAspectRatio(Rational(aspect.times(10000).toInt(), 10000))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setAutoEnterEnabled(true)
                setSeamlessResizeEnabled(true)
            }
            setActions(actions)
        }
        try {
            setPictureInPictureParams(params.build())
        } catch (e: IllegalArgumentException) {
            // Android has some limits of what the aspect ratio can be
            params.setAspectRatio(Rational(1, 1))
            setPictureInPictureParams(params.build())
        }
    }

    private fun makeRemoteAction(
        @DrawableRes icon: Int,
        @StringRes title: Int,
        intentAction: String
    ): RemoteAction {
        val intent = NotificationButtonReceiver.createIntent(this, intentAction)
        return RemoteAction(Icon.createWithResource(this, icon), getString(title), "", intent)
    }

    ////////////////    MPV EVENTS    ////////////////

    override fun eventProperty(property: String, value: Boolean) {
        if (activityIsForeground && property == "pause") {
            runOnUiThread {
                if (!castPausedLocalPlayback) {
                    updatePlaybackStatus(if (value) PlaybackState.PAUSED else PlaybackState.PLAYING)
                }
            }
        }
    }

    override fun eventProperty(property: String, value: Long) {
        if (!activityIsForeground) return
        runOnUiThread {
            if (castPausedLocalPlayback) return@runOnUiThread
            when (property) {
                "time-pos" -> {
                    playbackPositionSeconds = value
                    updatePlaybackPos(value.toInt())
                }
                "duration" -> {
                    playbackDurationSeconds = value
                    updatePlaybackDuration(value.toInt())
                    mediaSession.controller.metadata?.let { currentMetadata ->
                        val updatedMetadata = MediaMetadataCompat.Builder(currentMetadata)
                            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, value * 1000L)
                            .build()
                        mediaSession.setMetadata(updatedMetadata)
                    }
                }

                "demuxer-cache-time" -> updateBufferedPos(value.toInt())
            }
        }
    }

    private fun updateBufferedPos(buffered: Int) {
        controller.progressBar.secondaryProgress = buffered
    }

    override fun eventProperty(property: String) {
        if (!activityIsForeground) return
        runOnUiThread { eventPropertyUi(property) }
    }

    override fun eventProperty(property: String, value: String) {
        if (!activityIsForeground) return
        runOnUiThread { eventPropertyUi(property) }
    }

    override fun eventProperty(property: String, value: Double) {
        runOnUiThread { eventPropertyUi(property) }
    }

    private fun eventPropertyUi(property: String) {
        if (activityIsForeground && property == "track-list") {
            player.loadTracks()
        }

        if (activityIsForeground && property == "core-idle") {
            runOnUiThread { updatePlaybackStatus(if (player.paused!!) PlaybackState.PAUSED else PlaybackState.PLAYING) }
        }
    }

    override fun event(eventId: Int) {
        if (activityIsForeground) {
            runOnUiThread {
                if (castPausedLocalPlayback) return@runOnUiThread
                if (eventId == MPV_EVENT_PLAYBACK_RESTART) {
                    updatePlaybackStatus(if (player.paused!!) PlaybackState.PAUSED else PlaybackState.PLAYING)
                } else {
                    if (player.isBuffering != null) {
                        if (player.isBuffering!! && !player.paused!!) {
                            updatePlaybackStatus(PlaybackState.BUFFERING)
                        } else {
                            val pausedIcon = ContextCompat.getDrawable(
                                /* context */ applicationContext,
                                /* drawableId */ R.drawable.ic_pause_24
                            )
                            if (player.paused!! && controller.btnPlayPause.icon != pausedIcon) {
                                updatePlaybackStatus(PlaybackState.PAUSED)
                            } else if (!player.paused!! && controller.btnPlayPause.icon == pausedIcon) {
                                updatePlaybackStatus(PlaybackState.PLAYING)
                            }
                        }
                    }
                }
                if (eventId == MPV_EVENT_FILE_LOADED) {
                    Log.d(TAG, "File has starting playing...")

                    loadedPlaybackItem = viewModel.head
                    refreshControlsTimeout()
                    playbackPositionSeconds = player.timePos?.toLong() ?: 0L
                    playbackDurationSeconds = player.duration?.toLong() ?: 0L
                    loadedPlaybackItem?.let { head ->
                        val metadata: MediaMetadataData? = when (head) {
                            is Movie -> {
                                MovieMetadata(
                                    title = head.title,
                                    posterPath = head.posterPath,
                                    durationSecs = player.duration ?: 0,
                                    studio = head.studio
                                )
                            }

                            is Show -> {
                                ShowMetadata(
                                    title = head.title,
                                    posterPath = head.posterPath,
                                    durationSecs = player.duration ?: 0,
                                    seasonNumber = head.seasonNumber,
                                    episodeNumber = head.episodeNumber,
                                    episodeName = head.episodeTitle
                                )
                            }

                            else -> null
                        }

                        metadata?.let {
                            updateMetadata(it)
                            updatePlaybackState(
                                if (player.paused == true)
                                    PlaybackStateCompat.STATE_PAUSED
                                else
                                    PlaybackStateCompat.STATE_PLAYING
                            )
                            updateNotification()
                        }
                    }

                }
                if (eventId == MPV_EVENT_END_FILE) {
                    val ended = loadedPlaybackItem
                    loadedPlaybackItem = null
                    refreshControlsTimeout()
                    val duration = playbackDurationSeconds
                    val position = playbackPositionSeconds
                    if (ended != null && duration > 0 && position > 0 && duration - position <= 2) {
                        val durationMs = duration * 1000L
                        viewModel.saveProgress(ended, durationMs, durationMs)
                        if (viewModel.head === ended && ended.next != null) viewModel.next()
                    }
                }
            }
        }
    }

    ////////////////    END OF MPV EVENTS    ////////////////


    override fun onPause() {
        playerResumed = false
        refreshControlsTimeout()
        if (isInMultiWindowMode || isInPictureInPictureMode) {
            Log.v(TAG, "Going into multi-window mode")
            super.onPause()
            return
        }
        if (castPausedLocalPlayback) {
            casting?.lastState?.let(::saveCastProgress)
        } else {
            player.paused = true
            updateNotification()
            saveProgress(viewModel.head)
        }

        activityIsForeground = false

        if (isFinishing) {
            Log.v(TAG, "isFinishing: mpv stop")
            MPVLib.command(arrayOf("stop"))
        }
        super.onPause()
    }

    override fun onResume() {
        activityIsForeground = true
        super.onResume()
        playerResumed = true
        refreshControlsTimeout()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateOrientation(newConfig)
    }

    override fun onStart() {
        super.onStart()
        activityIsStopped = false
    }

    override fun onStop() {
        super.onStop()
        activityIsStopped = true
    }

    override fun onDestroy() {
        Log.v(TAG, "Exiting.")
        casting?.close()

        if (isSamsungWithSPen()) {
            SpenRemoteHelper.disconnect(this)
        }
        @Suppress("DEPRECATION")
        audioManager.abandonAudioFocus(audioFocusChangeListener)

        player.removeObserver(this)
        player.destroy()
        releaseMediaSession()

        super.onDestroy()
    }

}
