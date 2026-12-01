package zechs.zplex.ui.episodes

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.Toast
import androidx.core.view.isGone
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.FragmentNavigatorExtras
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import zechs.zplex.utils.ext.isTelevision
import androidx.recyclerview.widget.RecyclerView
import androidx.transition.TransitionManager
import coil.load
import coil.size.Precision
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import zechs.zplex.utils.ext.showWithTelevisionFocus
import com.google.android.material.transition.MaterialFadeThrough
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import zechs.zplex.R
import zechs.zplex.data.model.PosterSize
import zechs.zplex.data.model.tmdb.entities.Episode
import zechs.zplex.databinding.FragmentEpisodesBinding
import zechs.zplex.databinding.ItemEpisodeHeaderBinding
import zechs.zplex.ui.cast.CastsFragmentDirections
import zechs.zplex.ui.episodes.adapter.EpisodesAdapter
import zechs.zplex.ui.image.BigImageViewModel
import zechs.zplex.ui.player.MPVActivity
import zechs.zplex.ui.shared_viewmodels.EpisodeViewModel
import zechs.zplex.ui.shared_viewmodels.SeasonViewModel
import zechs.zplex.utils.Constants.TMDB_IMAGE_PREFIX
import zechs.zplex.utils.ext.navigateSafe
import zechs.zplex.utils.ext.TvListFocus
import zechs.zplex.utils.ext.rememberTelevisionFocus
import zechs.zplex.utils.ext.restoreTelevisionFocus
import zechs.zplex.utils.state.Resource

@AndroidEntryPoint
class EpisodesFragment : Fragment() {

    private var _binding: FragmentEpisodesBinding? = null
    private val binding get() = _binding!!

    private val seasonViewModel by activityViewModels<SeasonViewModel>()
    private val bigImageViewModel by activityViewModels<BigImageViewModel>()
    private val episodeViewModel by activityViewModels<EpisodeViewModel>()

    private val sharedViewModel: EpisodesSharedViewModel by activityViewModels()
    private val episodesViewModel by lazy {
        ViewModelProvider(this)[EpisodesViewModel::class.java]
    }

    private fun createEpisodeAdapter(seasonHeader: View?) =
        EpisodesAdapter(
            seasonHeader = seasonHeader,
            episodeOnClick = { episode ->
                if (episode.fileId != null) {
                    val playlist = episodesViewModel.playlist
                    val startIndex = playlist.indexOfFirst { it.fileId == episode.fileId }
                    MPVActivity.playEpisodes(requireContext(), playlist, startIndex)
                } else {
                    showEpisodeDetails(episode)
                }
            },
            episodeOnCast = { episode ->
                val playlist = episodesViewModel.playlist
                val index = playlist.indexOfFirst { it.fileId == episode.fileId }
                MPVActivity.playEpisodes(requireContext(), playlist, index, openCastPicker = true)
            },
            episodeOnLongPress = { episode ->
                if (episode.fileId != null) {
                    if (episode.fileId.startsWith(requireContext().filesDir.absolutePath)) {
                        showDeleteEpisodeDialog(episode)
                    } else {
                        showEpisodeOptionsDialog(episode)
                    }
                }
            }
        )

    private var televisionFocus: TvListFocus? = null

    private fun showEpisodeDetails(episode: Episode) {
        televisionFocus = binding.rvList.rememberTelevisionFocus()
        episodeViewModel.setShowEpisode(
            episodesViewModel.tmdbId,
            episode.season_number,
            episode.episode_number,
            episodesViewModel.playlist.firstOrNull { it.fileId == episode.fileId },
        )
        findNavController().navigateSafe(R.id.action_episodesListFragment_to_watchFragment)
    }

    private fun MaterialAlertDialogBuilder.withEpisodeDetails(episode: Episode) = apply {
        if (!requireContext().isTelevision) {
            setNeutralButton(R.string.view_details) { _, _ -> showEpisodeDetails(episode) }
        }
    }

    private fun showEpisodeOptionsDialog(episode: Episode) {
        val message = getString(
            R.string.episode_details,
            episode.name ?: getString(R.string.unknown),
            episode.season_number,
            episode.episode_number,
            episode.fileSize ?: getString(R.string.unknown)
        )

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.download_episode))
            .setMessage(message)
            .setPositiveButton(getString(R.string.yes)) { dialog, _ ->
                val title = StringBuilder()
                episodesViewModel.showName?.let {
                    title.append(it)
                    title.append(" - ")
                }
                title.append(episodesViewModel.getEpisodePattern(episode))
                title.append(" - ")
                title.append(episode.name)
                showToast(getString(R.string.starting_download))
                episodesViewModel.startDownload(episode, title.toString())
                dialog.dismiss()
            }
            .setNegativeButton(getString(R.string.no)) { dialog, _ ->
                dialog.dismiss()
            }
            .withEpisodeDetails(episode)
            .showWithTelevisionFocus()
    }


    private fun showDeleteEpisodeDialog(episode: Episode) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(
                getString(
                    R.string.confirm_delete_episode,
                    episode.name ?: getString(R.string.episode_number, episode.episode_number)
                )
            )
            .setPositiveButton(R.string.yes) { dialog, _ ->
                episodesViewModel.removeOffline(episode)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.no) { dialog, _ ->
                dialog.dismiss()
            }
            .withEpisodeDetails(episode)
            .showWithTelevisionFocus()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEpisodesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentEpisodesBinding.bind(view)

        val (seasonHeader, episodeAdapter) = setupRecyclerView()

        binding.toolbar.apply {
            inflateMenu(R.menu.episodes_menu)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_all_seasons -> {
                        showSeasonsBottomSheet()
                        true
                    }

                    else -> false
                }
            }

            setNavigationOnClickListener {
                findNavController().navigateUp()
            }
        }

        setupEpisodesViewModel(seasonHeader, episodeAdapter)
    }

    private fun showSeasonsBottomSheet() {
        findNavController().navigate(R.id.seasonsBottomSheetFragment)
    }

    private fun openImageFullSize(posterPath: String?, imageView: ImageView) {
        imageView.transitionName = posterPath
        this.exitTransition = null
        bigImageViewModel.setImagePath(posterPath)

        val action = CastsFragmentDirections.actionCastsFragmentToBigImageFragment()
        val extras = FragmentNavigatorExtras(
            imageView to imageView.transitionName
        )
        findNavController().navigate(action, extras)
        Log.d("navigateToMedia", imageView.transitionName)
    }

    private fun setupEpisodesViewModel(
        seasonHeader: ItemEpisodeHeaderBinding,
        episodeAdapter: EpisodesAdapter
    ) {
        seasonViewModel.showId.observe(viewLifecycleOwner) { showSeason ->
            if (!episodesViewModel.hasLoaded) {
                episodesViewModel.setShowData(
                    tmdbId = showSeason.tmdbId,
                    showName = showSeason.showName,
                    showPoster = showSeason.showPoster
                )
                sharedViewModel.loadSeasons(
                    showId = showSeason.tmdbId,
                    showName = showSeason.showName,
                    seasons = showSeason.seasons
                )
                sharedViewModel.selectSeason(showSeason.seasonNumber)
            }
        }
        sharedViewModel.selectedSeasonNumber.observe(viewLifecycleOwner) { seasonNumber ->
            Log.d(
                TAG,
                "getSeasonWithWatched(tmdbId=${episodesViewModel.tmdbId}, seasonNumber=$seasonNumber)"
            )
            episodesViewModel.selectSeason(seasonNumber)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                episodesViewModel.episodesWithWatched.collect { response ->
                    Log.d(TAG, "episodesWithWatched=$response")
                    when (response) {
                        is Resource.Success -> response.data?.let {
                            if (!binding.root.context.isTelevision) {
                                TransitionManager.beginDelayedTransition(binding.root as ViewGroup, MaterialFadeThrough())
                            }
                            episodeAdapter.submitEpisodes(it) {
                                val list = _binding?.rvList ?: return@submitEpisodes
                                televisionFocus?.let(list::restoreTelevisionFocus)
                                televisionFocus = null
                            }
                            isLoading(false)
                            episodesViewModel.hasLoaded = true
                        }

                        is Resource.Error -> {
                            Log.d(TAG, "Error: ${response.message}")
                            showToast(response.message)
                            binding.rvList.isInvisible = true
                        }

                        is Resource.Loading -> {
                            isLoading(true)
                            episodeAdapter.submitEpisodes(emptyList())
                            if (binding.root.context.isTelevision) binding.rvList.scrollToPosition(0)
                        }
                    }
                }
            }
        }

        episodesViewModel.seasonHeader.observe(viewLifecycleOwner) { header ->
            val itemBinding = seasonHeader
            if (!header.seasonPosterPath.isNullOrBlank()) {
                val posterUrl = "${TMDB_IMAGE_PREFIX}/${PosterSize.w780}${header.seasonPosterPath}"
                itemBinding.ivPoster.load(posterUrl) {
                    precision(Precision.EXACT)
                    placeholder(R.drawable.no_poster)
                }
            }

            val overviewText = header.seasonOverview
            itemBinding.apply {
                tvSeasonNumber.text = header.seasonNumber

                if (header.seasonName.isNullOrEmpty() || header.seasonName == header.seasonNumber) {
                    tvSeasonName.isGone = true
                } else {
                    tvSeasonName.isGone = false
                    tvSeasonName.text = header.seasonName
                }
                tvPlot.text = overviewText
                tvPlot.viewTreeObserver.addOnGlobalLayoutListener(object :
                    ViewTreeObserver.OnGlobalLayoutListener {
                    override fun onGlobalLayout() {
                        tvPlot.viewTreeObserver.removeOnGlobalLayoutListener(this)
                        val noOfLinesVisible = tvPlot.height / tvPlot.lineHeight
                        tvPlot.maxLines = noOfLinesVisible
                        tvPlot.ellipsize = TextUtils.TruncateAt.END
                    }
                })
            }
        }

        episodesViewModel.seasonLibrarySummary.observe(viewLifecycleOwner) { summary ->
            seasonHeader.tvSeasonLibrarySummary.apply {
                isVisible = summary != null
                text = summary?.let {
                    val parts = mutableListOf<String>()
                    if (it.driveEpisodes > 0) {
                        parts += resources.getQuantityString(
                            R.plurals.episodes_on_drive_count,
                            it.totalEpisodes,
                            it.driveEpisodes,
                            it.totalEpisodes
                        )
                    }
                    if (it.downloadedEpisodes > 0) {
                        parts += resources.getQuantityString(
                            R.plurals.downloaded_episode_count,
                            it.downloadedEpisodes,
                            it.downloadedEpisodes
                        )
                    }
                    parts.takeIf { values -> values.isNotEmpty() }
                        ?.joinToString(" · ")
                        ?: getString(R.string.no_episode_in_movynex)
                }
            }
        }

        episodesViewModel.seasonAvailability.observe(viewLifecycleOwner) { availability ->
            val itemBinding = seasonHeader
            itemBinding.seasonAvailabilityContainer.isVisible = availability != null
            if (availability == null) return@observe

            bindProviderLine(
                itemBinding.tvSeasonStreaming,
                R.string.streaming_providers,
                availability.streamingProviders.map { it.providerName }
            )
            bindProviderLine(
                itemBinding.tvSeasonRent,
                R.string.rent_providers,
                availability.rentProviders.map { it.providerName }
            )
            bindProviderLine(
                itemBinding.tvSeasonBuy,
                R.string.buy_providers,
                availability.buyProviders.map { it.providerName }
            )

            itemBinding.tvSeasonAttribution.apply {
                text = if (availability.tmdbLink != null) {
                    getString(R.string.watch_availability_attribution_with_link)
                } else {
                    getString(R.string.watch_availability_attribution)
                }
                isClickable = availability.tmdbLink != null
                setOnClickListener(
                    availability.tmdbLink?.let { link ->
                        View.OnClickListener {
                            try {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                            } catch (_: ActivityNotFoundException) {
                                // No browser is available on the device.
                            }
                        }
                    }
                )
            }
        }
    }

    private fun bindProviderLine(view: android.widget.TextView, label: Int, names: List<String>) {
        view.isVisible = names.isNotEmpty()
        if (names.isNotEmpty()) {
            view.text = getString(label, names.joinToString(", "))
        }
    }

    private fun isLoading(hide: Boolean) {
        binding.apply {
            loading.isInvisible = !hide
            rvList.isInvisible = hide
            seasonHeader?.root?.isInvisible = hide
        }
    }

    private fun setupRecyclerView(): Pair<ItemEpisodeHeaderBinding, EpisodesAdapter> {
        val television = requireContext().isTelevision
        val spanCount = if (television) 2 else resources.getInteger(R.integer.episodes_span_count)
        val list = binding.rvList
        val grid = GridLayoutManager(list.context, spanCount)
        list.layoutManager = grid

        val seasonHeader = binding.seasonHeader
            ?: ItemEpisodeHeaderBinding.inflate(layoutInflater, list, false)
        val episodeAdapter = createEpisodeAdapter(seasonHeader.root.takeIf { television })
        if (television) {
            grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int) =
                    if (episodeAdapter.getItemViewType(position) == R.layout.item_episode_header) spanCount else 1
            }
        }
        list.adapter = episodeAdapter
        return seasonHeader to episodeAdapter
    }

    private fun showToast(message: String?) {
        Toast.makeText(
            context,
            message ?: resources.getString(R.string.something_went_wrong),
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvList.adapter = null
        _binding = null
    }

    companion object {
        const val TAG = "EpisodesFragment"
    }

}
