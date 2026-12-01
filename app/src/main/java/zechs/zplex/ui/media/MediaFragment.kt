package zechs.zplex.ui.media

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnticipateInterpolator
import android.widget.ImageView
import android.widget.RatingBar
import androidx.annotation.Keep
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import androidx.core.view.doOnAttach
import androidx.core.view.doOnNextLayout
import zechs.zplex.utils.ext.isTelevision
import androidx.core.view.isInvisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.FragmentNavigatorExtras
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.transition.TransitionManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import zechs.zplex.utils.ext.showWithTelevisionFocus
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.transition.MaterialFadeThrough
import com.google.gson.Gson
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import zechs.zplex.R
import zechs.zplex.data.model.MediaMembership
import zechs.zplex.data.model.MediaMembershipResolver
import zechs.zplex.data.model.MediaType
import zechs.zplex.data.model.MoviePrimaryAction
import zechs.zplex.data.model.MoviePrimaryActionResolver
import zechs.zplex.data.model.MovieAvailability
import zechs.zplex.data.model.entities.Movie
import zechs.zplex.data.model.entities.Show
import zechs.zplex.data.model.offline.OfflineMovie
import zechs.zplex.data.model.tmdb.entities.Cast
import zechs.zplex.data.model.tmdb.entities.Media
import zechs.zplex.data.model.tmdb.entities.Season
import zechs.zplex.data.model.tmdb.entities.Video
import zechs.zplex.databinding.FragmentListBinding
import zechs.zplex.ui.casting.addCastAction
import zechs.zplex.ui.image.BigImageViewModel
import zechs.zplex.ui.list.ListViewModel
import zechs.zplex.ui.list.adapter.ListDataModel
import zechs.zplex.ui.media.adapter.MediaClickListener
import zechs.zplex.ui.media.adapter.MediaDataAdapter
import zechs.zplex.ui.media.adapter.MediaDataModel
import zechs.zplex.ui.player.MPVActivity
import zechs.zplex.ui.shared_viewmodels.SeasonViewModel
import zechs.zplex.utils.ext.navigateSafe
import zechs.zplex.utils.state.Resource
import zechs.zplex.utils.util.ColorManager.Companion.getContrastColor
import zechs.zplex.utils.util.ColorManager.Companion.isDark
import zechs.zplex.utils.util.ColorManager.Companion.lightUpColor
import java.util.UUID


@AndroidEntryPoint
class MediaFragment : Fragment() {

    companion object {
        const val TAG = "MediaFragment"
    }

    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!
    private var hasPlacedInitialTelevisionFocus = false

    // View models
    private val seasonViewModel by activityViewModels<SeasonViewModel>()
    private val bigImageViewModel by activityViewModels<BigImageViewModel>()
    private val listDataViewModel by activityViewModels<ListViewModel>()
    private val mediaViewModel by lazy {
        ViewModelProvider(this)[MediaViewModel::class.java]
    }

    // Nav-args
    private val args by navArgs<MediaFragmentArgs>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentListBinding.bind(view)

        val media = args.media
        mediaViewModel.mediaType = when {
            media.name != null -> MediaType.tv
            media.title != null -> MediaType.movie
            else -> media.media_type!!
        }

        setupRecyclerView()
        setupMediaViewModel(media.id, mediaViewModel.mediaType)

        binding.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }
        if (!requireContext().isTelevision) {
            binding.toolbar.addCastAction {
                val entry = mediaDataAdapter.currentList.filterIsInstance<MediaDataModel.MovieButton>().firstOrNull()
                    ?: return@addCastAction
                if (mediaViewModel.hasLoggedIn || mediaViewModel.isOfflineMovie(entry.movie)) {
                    mediaViewModel.moviePlaybackItem(entry.movie, entry.year, entry.studio)?.let { movie ->
                        MPVActivity.playEpisodes(requireContext(), listOf(movie), 0, openCastPicker = true)
                    }
                } else {
                    showSnackBar(getString(R.string.login_to_google_drive))
                }
            }
        }
        mpvObserver()
    }

    private fun setupMediaViewModel(tmdbId: Int, mediaType: MediaType) {
        if (!mediaViewModel.hasLoaded) {
            mediaViewModel.getMedia(tmdbId, mediaType)
        }
        mediaViewModel.mediaResponse.observe(viewLifecycleOwner) { response ->
            handleMediaResponse(response)
        }
        if (mediaType == MediaType.movie) {
            observeOfflineMovie(tmdbId)
        }
    }

    private fun handleMediaResponse(
        response: Resource<List<MediaDataModel>>
    ) {
        when (response) {
            is Resource.Success -> response.data?.let {
                requireView().doOnAttach {
                    TransitionManager.beginDelayedTransition(
                        binding.root,
                        MaterialFadeThrough()
                    )

                    mediaDataAdapter.submitList(response.data) {
                        val current = _binding ?: return@submitList
                        updateMovieCastButton()
                        val list = current.rvList
                        if (list.context.isTelevision && !hasPlacedInitialTelevisionFocus) {
                            list.doOnNextLayout {
                                if (hasPlacedInitialTelevisionFocus) return@doOnNextLayout
                                hasPlacedInitialTelevisionFocus = true
                                val focused = list.findFocus()
                                if (focused != null && focused.id != R.id.ivBackdrop) return@doOnNextLayout
                                val primary = list.findViewById<View>(R.id.btn_watch_now)
                                if (primary?.requestFocus() != true && focused == null) {
                                    current.toolbar.requestFocus()
                                }
                            }
                        }
                    }
                    startPostponedEnterTransition()
                }

                isLoading(false)
                mediaViewModel.hasLoaded = true
            }

            is Resource.Error -> {
                requireView().doOnAttach { startPostponedEnterTransition() }
                showSnackBar(
                    message = response.message,
                    action = SnackBarAction(R.string.retry) {
                        mediaViewModel.getMedia(
                            mediaViewModel.tmdbId,
                            mediaViewModel.mediaType
                        )
                    }

                )
                isLoading(false)
                mediaViewModel.hasLoaded = true
            }

            is Resource.Loading -> {
                if (!mediaViewModel.hasLoaded) {
                    mediaViewModel.setDominantColor("#EADDFF".toColorInt())
                    isLoading(true)
                    postponeEnterTransition()
                }
            }
        }
    }

    private fun observeOfflineMovie(tmdbId: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                mediaViewModel.observeMovieById(tmdbId).collect { offlineMovie ->
                    if (offlineMovie != null) {
                        Log.d(TAG, "Received update for tmdbId=$tmdbId, filePath=${offlineMovie.filePath}")
                        handleOfflineMovieUpdate(tmdbId, offlineMovie)
                    } else {
                        Log.d(TAG, "No movie found in DB for tmdbId=$tmdbId")
                    }
                }
            }
        }
    }

    private fun handleOfflineMovieUpdate(tmdbId: Int, offlineMovie: OfflineMovie) {
        val index = mediaDataAdapter.currentList.indexOfFirst {
            it is MediaDataModel.MovieButton && it.movie.id == tmdbId
        }

        if (index != -1) {
            val oldItem = mediaDataAdapter.currentList[index] as MediaDataModel.MovieButton
            Log.d(TAG, "Updating MovieButton at index=$index (old filePath=${oldItem.movie.fileId})")

            val updatedItem = oldItem.copy(
                movie = oldItem.movie.copy(
                    fileId = offlineMovie.filePath
                )
            )

            val newList = mediaDataAdapter.currentList.toMutableList()
            newList[index] = updatedItem

            mediaDataAdapter.submitList(newList) { updateMovieCastButton() }
            Log.d(TAG, "Submitted updated list with new filePath=${offlineMovie.filePath}")
        } else {
            Log.d(TAG, "No MovieButton found for tmdbId=$tmdbId in currentList")
        }
    }

    private fun updateMovieCastButton() {
        _binding?.toolbar?.menu?.findItem(R.id.action_cast_video)?.isVisible =
            mediaDataAdapter.currentList.filterIsInstance<MediaDataModel.MovieButton>()
                .any { !it.movie.fileId.isNullOrBlank() }
    }


    private fun isLoading(hide: Boolean) {
        binding.apply {
            loading.isInvisible = !hide
            rvList.isInvisible = hide
        }
    }

    private val mediaDataAdapter by lazy {
        MediaDataAdapter(mediaClickListener = object : MediaClickListener {

            override fun onClickViewAll(
                listDataModel: ListDataModel
            ) {
                when (listDataModel) {
                    is ListDataModel.Casts -> setCastsList(listDataModel.casts)
                    is ListDataModel.Media -> setMediaList(
                        listDataModel.heading,
                        listDataModel.media
                    )

                    is ListDataModel.Videos -> setVideoList(listDataModel.videos)
                    else -> {}
                }
            }

            override fun onClickMedia(media: Media) {
                val action = MediaFragmentDirections
                    .actionFragmentMediaSelf(media)
                findNavController().navigate(action)
            }

            override fun onClickVideo(video: Video) {
                openWebLink(video.watchUrl)
            }

            override fun onClickCast(cast: Cast) {
                cast.id?.let { castId ->
                    val action = MediaFragmentDirections
                        .actionFragmentMediaToCastsFragment(castId)
                    findNavController().navigateSafe(action)
                }
            }

            override fun setImageResource(image: Drawable) {
                Log.d(TAG, "${UUID.randomUUID()} setImageResource(), invoked")
                mediaViewModel.calcDominantColor(image) { color ->
                    Log.d(TAG, "${UUID.randomUUID()} setImageResource(), color=$color")
                    mediaViewModel.setDominantColor(color)
                }
            }

            override fun setRatingBarView(ratingBar: RatingBar) {
                Log.d(TAG, "${UUID.randomUUID()} setRatingBarView(), invoked")
                mediaViewModel.dominantColor.observe(viewLifecycleOwner) { c ->
                    Log.d(TAG, "${UUID.randomUUID()} setRatingBarView(), color=$c")
                    val color = if (isDark(c)) lightUpColor(c) else c
                    val sourceColor = ContextCompat.getColor(
                        requireContext(),
                        R.color.colorAccent
                    )
                    with(
                        ValueAnimator.ofObject(
                            ArgbEvaluator(),
                            sourceColor, color
                        )
                    ) {
                        interpolator = AnticipateInterpolator()
                        duration = 500L // milliseconds
                        addUpdateListener { animator ->
                            val tintColor = ColorStateList.valueOf(animator.animatedValue as Int)
                            ratingBar.progressTintList = tintColor
                            ratingBar.progressBackgroundTintList = tintColor
                            ratingBar.secondaryProgressTintList = tintColor
                        }
                        start()
                    }

                }
            }

            override fun setButtonView(button: MaterialButton) {
                if (button.context.isTelevision) return
                Log.d(TAG, "${UUID.randomUUID()} setButtonView(), invoked")
                mediaViewModel.dominantColor.observe(viewLifecycleOwner) { c ->
                    Log.d(TAG, "${UUID.randomUUID()} setButtonView(), color=$c")
                    val color = if (isDark(c)) lightUpColor(c) else c
                    val contrastColor = getContrastColor(color)
                    val sourceColor = ContextCompat.getColor(
                        requireContext(),
                        R.color.colorAccent
                    )
                    with(
                        ValueAnimator.ofObject(
                            ArgbEvaluator(),
                            sourceColor, color
                        )
                    ) {
                        interpolator = AnticipateInterpolator()
                        duration = 500L // milliseconds
                        addUpdateListener { animator ->
                            val tintColor = ColorStateList.valueOf(animator.animatedValue as Int)
                            button.backgroundTintList = tintColor
                        }
                        start()
                    }
                    button.iconTint = ColorStateList.valueOf(contrastColor)
                    button.setTextColor(contrastColor)
                }
            }

            override fun lastSeasonClick(
                lastSeason: MediaDataModel.LatestSeason
            ) {
                navigateToSeason(
                    tmdbId = lastSeason.showTmdbId,
                    seasonName = lastSeason.seasonName,
                    seasonNumber = lastSeason.seasonNumber,
                    showName = lastSeason.showName,
                    seasonPosterPath = lastSeason.seasonPosterPath,
                    showPoster = lastSeason.showPoster,
                    seasons = lastSeason.seasons
                )
            }

            override fun collectionClick(collectionId: Int) {
                navigateToCollection(collectionId)
            }

            override fun setMovieWatchNowButton(
                view: MaterialButton,
                movie: Movie,
                availability: MovieAvailability?
            ) {
                val action = MoviePrimaryActionResolver.resolve(
                    hasFile = movie.fileId != null,
                    availability = availability
                )
                if (action is MoviePrimaryAction.Playable) {
                    view.isEnabled = true
                    mediaViewModel.movieWatchedState(args.media.id)
                        .observe(viewLifecycleOwner) { watchedMovie ->
                            val continueWatching =
                                watchedMovie != null && !watchedMovie.hasFinished()
                            if (continueWatching) {
                                view.text = getString(R.string.continue_watching)
                                view.icon = ContextCompat.getDrawable(
                                    requireContext(),
                                    R.drawable.ic_resume_24
                                )
                            } else {
                                view.text = getString(R.string.watch_now)
                                view.icon = ContextCompat.getDrawable(
                                    requireContext(),
                                    R.drawable.ic_play_circle_24
                                )
                            }
                        }
                    return
                }

                view.isEnabled = false
                when (action) {
                    MoviePrimaryAction.InTheatres -> {
                        view.text = getString(R.string.in_theatres)
                        view.icon = ContextCompat.getDrawable(
                            requireContext(),
                            R.drawable.ic_theaters_24
                        )
                    }

                    is MoviePrimaryAction.OnProvider -> {
                        view.text = getString(
                            R.string.available_on_provider,
                            action.providerName
                        )
                        view.icon = ContextCompat.getDrawable(
                            requireContext(),
                            R.drawable.ic_tv_play
                        )
                    }

                    MoviePrimaryAction.OnStreaming -> {
                        view.text = getString(R.string.available_on_streaming)
                        view.icon = ContextCompat.getDrawable(
                            requireContext(),
                            R.drawable.ic_tv_play
                        )
                    }

                    MoviePrimaryAction.Rent -> {
                        view.text = getString(R.string.available_to_rent)
                        view.icon = null
                    }

                    MoviePrimaryAction.Buy -> {
                        view.text = getString(R.string.available_to_buy)
                        view.icon = null
                    }

                    MoviePrimaryAction.Unavailable -> {
                        view.text = getString(R.string.currently_unavailable)
                        view.icon = null
                    }

                    MoviePrimaryAction.Playable -> Unit
                }
            }

            override fun movieWatchNow(movie: Movie, year: Int?, studio :String?) {
                if (mediaViewModel.hasLoggedIn || mediaViewModel.isOfflineMovie(movie)) {
                    mediaViewModel.playMovie(movie, year, studio)
                } else {
                    val snackBar = Snackbar.make(
                        binding.root,
                        getString(R.string.login_to_google_drive),
                        Snackbar.LENGTH_SHORT
                    )
                    snackBar.setAction(getString(R.string.go_to_settings)) {
                        findNavController().navigateSafe(R.id.action_fragmentMedia_to_settingsFragment)
                    }
                    snackBar.show()
                }
            }

            override fun movieLongClickWatchNow(
                movie: Movie,
                year: Int?
            ) {
                if (mediaViewModel.hasLoggedIn && movie.fileId != null) {
                    promptMovieDownload(movie, year)
                }
            }

            override fun movieShare(tmdbId: Int, title: String, imdbId: String?) {
                shareIntent(tmdbId, imdbId, title, MediaType.movie)
            }

            override fun showWatchNow(seasons: List<Season>) {
                setSeasonsList(seasons)
            }

            override fun showShare(tmdbId: Int, title: String, imdbId: String?) {
                shareIntent(tmdbId, imdbId, title, MediaType.tv)
            }

            override fun showWatchlist(
                view: MaterialButton,
                show: Show
            ) {
                setupShowDatabaseObserver(show, view)
            }

            override fun movieWatchlist(
                view: MaterialButton,
                movie: Movie
            ) {
                setupMovieDatabaseObserver(movie, view)
            }

            override fun openImageInBig(
                imagePath: String?,
                imageView: ImageView
            ) {
                imagePath?.let { openImageFullSize(imagePath, imageView) }
            }
        })
    }

    private fun setupRecyclerView() {
        binding.rvList.apply {
            adapter = mediaDataAdapter
            layoutManager = LinearLayoutManager(
                activity, RecyclerView.VERTICAL, false
            )
            setItemViewCacheSize(15)
        }
    }

    private fun openWebLink(webUrl: String) {
        val launchWebIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))
        startActivity(launchWebIntent)
    }

    private fun openImageFullSize(posterPath: String, imageView: ImageView) {
        imageView.transitionName = posterPath
        this.exitTransition = null
        bigImageViewModel.setImagePath(posterPath)

        val action = MediaFragmentDirections.actionFragmentMediaToBigImageFragment()
        val extras = FragmentNavigatorExtras(
            imageView to imageView.transitionName
        )
        findNavController().navigate(action, extras)
        Log.d("navigateToMedia", imageView.transitionName)
    }

    private fun shareIntent(
        tmdbId: Int,
        imdbId: String?,
        title: String,
        mediaType: MediaType
    ) {
        val sendIntent = Intent()
        sendIntent.action = Intent.ACTION_SEND
        val shareUrl = if (imdbId != null) {
            "https://www.imdb.com/title/${imdbId}"
        } else "https://www.themoviedb.org/${mediaType.name}/${tmdbId}"
        sendIntent.putExtra(Intent.EXTRA_TEXT, shareUrl)
        sendIntent.type = "text/plain"
        val shareIntent = Intent.createChooser(sendIntent, title)
        startActivity(shareIntent)
    }

    private fun navigateToSeason(
        tmdbId: Int,
        seasonName: String,
        seasonNumber: Int,
        showName: String?,
        seasonPosterPath: String?,
        showPoster: String?,
        seasons: List<Season>
    ) {
        seasonViewModel.setShowSeason(
            tmdbId = tmdbId,
            seasonName = seasonName,
            seasonNumber = seasonNumber,
            showName = showName ?: getString(R.string.unknown),
            seasonPosterPath = seasonPosterPath,
            showPoster = showPoster,
            seasons = seasons
        )
        findNavController().navigateSafe(R.id.action_fragmentMedia_to_episodeListFragment)
    }

    private fun setSeasonsList(seasons: List<Season>) {
        if (mediaViewModel.showName != null) {
            listDataViewModel.setSeasonsList(
                mediaViewModel.tmdbId,
                mediaViewModel.showName!!,
                mediaViewModel.showPoster,
                seasons = seasons
            )
            findNavController().navigate(R.id.action_fragmentMedia_to_fragmentList)
        } else {
            showSnackBar()
        }
    }

    @Keep
    private data class SnackBarAction(
        @StringRes val resId: Int,
        val listener: View.OnClickListener
    )

    private fun showSnackBar(
        message: String? = null,
        duration: Int = Snackbar.LENGTH_SHORT,
        action: SnackBarAction? = null
    ) {
        Snackbar.make(
            binding.root,
            message ?: resources.getString(R.string.something_went_wrong),
            Snackbar.LENGTH_SHORT
        ).also {
            action?.let { a ->
                it.setAction(a.resId, a.listener)
            }
            it.duration = duration
        }.show()
    }

    private fun setCastsList(casts: List<Cast>) {
        listDataViewModel.setCasts(casts = casts)
        findNavController().navigateSafe(R.id.action_fragmentMedia_to_fragmentList)
    }

    private fun setMediaList(heading: String, media: List<Media>) {
        listDataViewModel.setMedia(heading, media)
        findNavController().navigateSafe(R.id.action_fragmentMedia_to_fragmentList)
    }

    private fun setVideoList(videos: List<Video>) {
        listDataViewModel.setVideo(videos)
        findNavController().navigateSafe(R.id.action_fragmentMedia_to_fragmentList)
    }

    private fun navigateToCollection(collectionId: Int) {
        val action = MediaFragmentDirections
            .actionFragmentMediaToFragmentCollection(
                collectionId
            )
        findNavController().navigateSafe(action)
    }


    private fun setupShowDatabaseObserver(show: Show, view: MaterialButton) {
        var updateSaved = false
        Log.d(TAG, "${UUID.randomUUID()} observeShow(), invoked")

        mediaViewModel.observeShow(show.id).observe(viewLifecycleOwner) { savedShow ->
            val membership = MediaMembershipResolver.resolve(
                isSaved = savedShow != null,
                fileId = savedShow?.fileId
            )
            val isInLibrary = membership == MediaMembership.LIBRARY
            val isInWatchlist = membership == MediaMembership.WATCHLIST
            Log.d(
                TAG,
                "${UUID.randomUUID()} observeShow(), " +
                    "isInLibrary=$isInLibrary, isInWatchlist=$isInWatchlist"
            )

            view.isEnabled = !isInLibrary
            view.text = getString(
                when {
                    isInLibrary -> R.string.in_library
                    isInWatchlist -> R.string.in_watchlist
                    else -> R.string.add_to_watchlist
                }
            )
            view.icon = ContextCompat.getDrawable(
                view.context,
                if (isInLibrary || isInWatchlist) {
                    R.drawable.ic_saved_24
                } else R.drawable.ic_add_24
            )

            view.setOnClickListener {
                if (isInWatchlist) {
                    mediaViewModel.deleteShow(show.id)
                    val snackBar = Snackbar.make(
                        binding.rvList, getString(R.string.removed_from_watchlist, show.name),
                        Snackbar.LENGTH_SHORT
                    )
                    snackBar.setAction(
                        R.string.undo
                    ) {
                        mediaViewModel.saveShow(show.copy(fileId = null, modifiedTime = null))
                    }
                    snackBar.show()
                } else if (!isInLibrary) {
                    mediaViewModel.saveShow(show.copy(fileId = null, modifiedTime = null))
                    val snackBar = Snackbar.make(
                        binding.rvList, getString(R.string.added_to_watchlist, show.name),
                        Snackbar.LENGTH_SHORT
                    )
                    snackBar.setAction(
                        R.string.undo
                    ) {
                        mediaViewModel.deleteShow(show.id)
                    }
                    snackBar.show()
                }
            }

            if (savedShow != null && !updateSaved) {
                mediaViewModel.saveShow(
                    show.copy(
                        fileId = savedShow.fileId,
                        modifiedTime = savedShow.modifiedTime
                    )
                )
                updateSaved = true
            }

        }
    }

    private fun setupMovieDatabaseObserver(movie: Movie, view: MaterialButton) {
        var updateSaved = false
        Log.d(TAG, "${UUID.randomUUID()} observeMovie(), invoked")

        mediaViewModel.observeMovie(movie.id).observe(viewLifecycleOwner) { savedMovie ->
            val membership = MediaMembershipResolver.resolve(
                isSaved = savedMovie != null,
                fileId = savedMovie?.fileId,
                isOffline = mediaViewModel.isOfflineMovie(movie)
            )
            val isInLibrary = membership == MediaMembership.LIBRARY
            val isInWatchlist = membership == MediaMembership.WATCHLIST
            Log.d(
                TAG,
                "${UUID.randomUUID()} observeMovie(), " +
                    "isInLibrary=$isInLibrary, isInWatchlist=$isInWatchlist"
            )

            view.isEnabled = !isInLibrary
            view.text = getString(
                when {
                    isInLibrary -> R.string.in_library
                    isInWatchlist -> R.string.in_watchlist
                    else -> R.string.add_to_watchlist
                }
            )
            view.icon = ContextCompat.getDrawable(
                view.context,
                if (isInLibrary || isInWatchlist) {
                    R.drawable.ic_saved_24
                } else R.drawable.ic_add_24
            )

            view.setOnClickListener {
                if (isInWatchlist) {
                    mediaViewModel.deleteMovie(movie.id)
                    val snackBar = Snackbar.make(
                        binding.rvList, getString(R.string.removed_from_watchlist, movie.title),
                        Snackbar.LENGTH_SHORT
                    )
                    snackBar.setAction(
                        R.string.undo
                    ) {
                        mediaViewModel.saveMovie(movie.copy(fileId = null, modifiedTime = null))
                    }
                    snackBar.show()
                } else if (!isInLibrary) {
                    mediaViewModel.saveMovie(movie.copy(fileId = null, modifiedTime = null))
                    val snackBar = Snackbar.make(
                        binding.rvList, getString(R.string.added_to_watchlist, movie.title),
                        Snackbar.LENGTH_SHORT
                    )
                    snackBar.setAction(
                        R.string.undo
                    ) {
                        mediaViewModel.deleteMovie(movie.id)
                    }
                    snackBar.show()
                }
            }
            if (savedMovie != null && !updateSaved) {
                mediaViewModel.saveMovie(
                    movie.copy(
                        fileId = savedMovie.fileId,
                        modifiedTime = savedMovie.modifiedTime
                    )
                )
                updateSaved = true
            }
        }
    }

    private fun mpvObserver() {
        mediaViewModel.movieFile.observe(viewLifecycleOwner) { event ->
            event.getContentIfNotHandled()?.let { res ->
                when (res) {
                    is Resource.Success -> {
                        launchMpv(res.data!!)
                    }

                    is Resource.Error -> {
                        showSnackBar(res.message!!)
                    }

                    else -> {}
                }
            }
        }
    }

    private fun launchMpv(movie: zechs.zplex.ui.player.Movie) {
        Intent(
            requireContext(), MPVActivity::class.java
        ).apply {
            putExtra("playlist", Gson().toJson(listOf(movie)))
            putExtra("startIndex", 0)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }.also { startActivity(it) }
    }

    private fun promptMovieDownload(movie: Movie, year: Int?) {
        val title = "${movie.title}${if (year != null) " (${year})" else ""}"
        if (movie.fileId!!.startsWith(requireContext().filesDir.absolutePath)) {
            showDeleteMovieDialog(title, movie.id, movie.fileId!!)
        } else {
            showDownloadMovieDialog(title, movie.fileId)
        }
    }

    private fun showDownloadMovieDialog(title: String, fileId: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.confirm_download, title))
            .setPositiveButton(R.string.yes) { dialog, _ ->
                mediaViewModel.downloadMovie(title, fileId)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.no) { dialog, _ ->
                dialog.dismiss()
            }
            .showWithTelevisionFocus()
    }

    private fun showDeleteMovieDialog(title: String, tmdbId: Int, filePath: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.confirm_delete_movie, title))
            .setPositiveButton(R.string.yes) { dialog, _ ->
                mediaViewModel.removeOfflineMovie(tmdbId, filePath)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.no) { dialog, _ ->
                dialog.dismiss()
            }
            .showWithTelevisionFocus()
    }

    override fun onStart() {
        super.onStart()
        mediaViewModel.updateStatus()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvList.adapter = null
        _binding = null
    }

}
