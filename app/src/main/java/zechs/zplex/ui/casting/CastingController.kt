package zechs.zplex.ui.casting

import android.view.MenuItem
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.framework.CastContext
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import zechs.zplex.R
import zechs.zplex.data.repository.DriveRepository
import zechs.zplex.databinding.BottomCastSheetBinding
import zechs.zplex.ui.player.PlayerViewModel
import zechs.zplex.ui.player.Show

internal class CastingController(
    private val host: AppCompatActivity,
    private val drive: DriveRepository,
    private val mediaClient: OkHttpClient,
    private val onState: (RemotePlaybackState) -> Unit,
    private val onEnded: (RemotePlaybackState?) -> Unit,
) {
    private data class Target(val name: String, val connect: suspend () -> RemotePlayback)
    private var dialog: BottomSheetDialog? = null
    private var discovery: Job? = null
    private var connection: Job? = null
    private var remote: RemotePlayback? = null
    var lastState: RemotePlaybackState? = null
        private set
    private val commands = Mutex()
    private val router by lazy { MediaRouter.getInstance(host) }
    val deviceName: String? get() = remote?.name
    val isCasting: Boolean get() = remote != null
    val isConnecting: Boolean get() = connection?.isActive == true && remote == null

    fun show(
        playback: PlayerViewModel.Playback,
        fromDetails: Boolean,
        suspendLocal: () -> Long,
        playLocally: () -> Unit,
        cancelInitial: () -> Unit,
    ) {
        val item = playback.item ?: return
        if (dialog?.isShowing == true) return
        if (connection?.isCompleted == false && remote == null) return
        val sheet = BottomCastSheetBinding.inflate(host.layoutInflater)
        val picker = BottomSheetDialog(host)
        dialog = picker
        picker.setContentView(sheet.root)
        var accepted = false
        var google: CastContext? = null
        var renderers = emptyList<DlnaRenderer>()
        var scanning = true
        var callback: MediaRouter.Callback? = null

        fun render() {
            if (dialog !== picker || !picker.isShowing || accepted) return
            val active = remote
            sheet.castDeviceScroll.isVisible = active == null
            sheet.stopCasting.isVisible = active != null
            sheet.castLocal.isVisible = fromDetails && active == null
            if (active != null) {
                sheet.castStatus.isVisible = true
                sheet.castStatus.text = host.getString(R.string.cast_playing_on, active.name)
                return
            }
            val castContext = google
            val selector = castContext?.mergedSelector
            val googleRoutes = if (selector == null) emptyList() else router.routes.filter {
                it.isEnabled && !it.isDefault && it.matchesSelector(selector) &&
                    CastDevice.getFromBundle(it.extras) != null
            }
            val sharedNames = googleRoutes.map { it.name }.toSet().intersect(renderers.map { it.name }.toSet())
            val targets = buildList {
                if (castContext != null) googleRoutes.forEach { route ->
                    add(Target(deviceLabel(route.name, sharedNames, "Google Cast")) { connectGoogleCast(castContext, route) })
                }
                renderers.forEach { renderer ->
                    add(Target(deviceLabel(renderer.name, sharedNames, "DLNA")) { renderer })
                }
            }.sortedBy { it.name.lowercase() }
            sheet.castDevices.removeAllViews()
            sheet.castStatus.isVisible = scanning || targets.isEmpty()
            sheet.castStatus.setText(if (scanning) R.string.cast_searching else R.string.cast_no_devices)
            targets.forEach { target ->
                val button = MaterialButton(host, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
                button.text = target.name
                button.gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                button.minHeight = (48 * host.resources.displayMetrics.density).toInt()
                button.setIconResource(R.drawable.ic_movynex_cast_24)
                button.setOnClickListener {
                    if (connection?.isActive == true) return@setOnClickListener
                    accepted = true
                    callback?.let(router::removeCallback)
                    callback = null
                    discovery?.cancel()
                    sheet.castDevices.removeAllViews()
                    sheet.castStatus.isVisible = true
                    sheet.castStatus.text = host.getString(R.string.cast_connecting, target.name)
                    sheet.castLocal.isVisible = false
                    val position = suspendLocal()
                    connection = host.lifecycleScope.launch {
                        var device: RemotePlayback? = null
                        var relay: CastMediaRelay? = null
                        try {
                            withTimeout(30_000) {
                                device = target.connect()
                                val connectedDevice = checkNotNull(device)
                                val media = CastMediaRelay.prepare(item, playback.token, connectedDevice.address, drive, mediaClient)
                                relay = media
                                media.startServing()
                                connectedDevice.start(
                                    media,
                                    (item as? Show)?.episodeTitle ?: item.title,
                                    position,
                                )
                                // Confirm the receiver has left its idle state before transferring the UI.
                                while (connectedDevice.state().finished) delay(250)
                            }
                            remote = device
                            picker.dismiss()
                            while (isActive) {
                                val state = commands.withLock { checkNotNull(device).state() }
                                if (state.finished) {
                                    if (state.durationMs > 0 && state.positionMs > 0) lastState = state
                                    break
                                }
                                lastState = state
                                onState(state)
                                delay(1_000)
                            }
                        } catch (error: Exception) {
                            if (error is CancellationException && error !is TimeoutCancellationException) throw error
                            if (!host.isDestroyed && !host.isFinishing) {
                                toast(
                                    when {
                                        error is CastSeekException -> host.getString(R.string.cast_seek_failed)
                                        remote != null -> host.getString(R.string.cast_disconnected, target.name)
                                        else -> host.getString(R.string.cast_failed, target.name)
                                    }
                                )
                            }
                        } finally {
                            val state = lastState
                            val media = relay
                            withContext(NonCancellable) {
                                if (media != null) withContext(Dispatchers.IO) { media.close() }
                                runCatching { withTimeout(3_500) { device?.stop() } }
                                lastState = null
                                remote = null
                                if (!host.isDestroyed && !host.isFinishing) {
                                    if (picker.isShowing) picker.dismiss()
                                    onEnded(state)
                                    if (fromDetails && state == null) cancelInitial()
                                }
                            }
                        }
                    }
                }
                sheet.castDevices.addView(
                    button, android.widget.LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
        }

        sheet.closeCastSheet.setOnClickListener {
            if (isConnecting) connection?.cancel()
            picker.dismiss()
        }
        sheet.stopCasting.setOnClickListener {
            connection?.cancel()
            picker.dismiss()
        }
        sheet.castLocal.setOnClickListener {
            accepted = true
            playLocally()
            picker.dismiss()
        }
        picker.setOnDismissListener {
            discovery?.cancel()
            callback?.let(router::removeCallback)
            callback = null
            if (dialog === picker) dialog = null
            if (isConnecting) connection?.cancel()
            if (fromDetails && !accepted && !host.isFinishing) cancelInitial()
        }
        picker.show()
        render()
        if (remote != null) return

        discovery = host.lifecycleScope.launch {
            launch googleDiscovery@{
                google = try {
                    loadGoogleCast(host)
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    null
                } ?: return@googleDiscovery
                val selector = google?.mergedSelector ?: return@googleDiscovery
                val observer = object : MediaRouter.Callback() {
                    override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = render()
                    override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = render()
                    override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = render()
                }
                callback = observer
                router.addCallback(selector, observer, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
                render()
            }
            try {
                renderers = DlnaCasting(host.applicationContext).discover()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
            } finally {
                scanning = false
                render()
            }
        }
    }

    fun togglePause() = command { if (lastState?.playing == true) pause() else play() }
    fun play() = command { play() }
    fun pause() = command { pause() }
    fun seek(positionMs: Long) = command { seek(positionMs.coerceAtLeast(0)) }

    private fun command(action: suspend RemotePlayback.() -> Unit) {
        val device = remote ?: return
        host.lifecycleScope.launch {
            try {
                commands.withLock {
                    if (device === remote) withTimeout(5_000) { device.action() }
                }
            } catch (error: Exception) {
                if (error is CancellationException && error !is TimeoutCancellationException) throw error
                toast(host.getString(R.string.cast_failed, device.name))
            }
        }
    }

    fun close() {
        discovery?.cancel()
        connection?.cancel()
        dialog?.dismiss()
    }

    private fun toast(message: String) = Toast.makeText(host, message, Toast.LENGTH_LONG).show()

    private fun deviceLabel(name: String, sharedNames: Set<String>, protocol: String): String =
        if (name in sharedNames) host.getString(R.string.cast_device_protocol, name, protocol) else name
}

internal fun Toolbar.addCastAction(onCast: () -> Unit): MenuItem =
    menu.add(0, R.id.action_cast_video, 0, R.string.cast_video).apply {
        setIcon(R.drawable.ic_movynex_cast_24)
        setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        isVisible = false
        setOnMenuItemClickListener {
            onCast()
            true
        }
    }
