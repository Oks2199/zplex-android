package zechs.zplex.ui.home

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import zechs.zplex.utils.ext.showWithTelevisionFocus
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import zechs.zplex.R
import zechs.zplex.data.model.DiscoveryGenre
import zechs.zplex.data.model.entities.WatchedShow
import zechs.zplex.data.model.tmdb.entities.Media
import zechs.zplex.databinding.FragmentListBinding
import zechs.zplex.ui.home.adapter.HomeClickListener
import zechs.zplex.ui.home.adapter.HomeDataAdapter
import zechs.zplex.ui.home.adapter.HomeDataModel
import zechs.zplex.ui.home.adapter.HomeDataModelDiffCallback
import zechs.zplex.ui.home.adapter.watched.WatchedDataModel
import zechs.zplex.ui.main.MainActivity
import zechs.zplex.ui.player.MPVActivity
import zechs.zplex.utils.ext.navigateSafe
import zechs.zplex.utils.ext.TvListFocus
import zechs.zplex.utils.ext.TelevisionFocusNavigation
import zechs.zplex.utils.ext.isTelevision
import zechs.zplex.utils.ext.isInFirstTelevisionRow
import zechs.zplex.utils.ext.rememberTelevisionFocus
import zechs.zplex.utils.ext.restoreTelevisionFocus
import zechs.zplex.utils.state.Resource


class HomeFragment : Fragment(), TelevisionFocusNavigation {

    companion object {
        const val TAG = "HomeFragment"
    }

    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel by activityViewModels<HomeViewModel>()
    private var televisionFocus: Pair<HomeDataModel, TvListFocus>? = null
    private var platformPickerJob: Job? = null
    private var resumeEpisodeJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentListBinding.inflate(
            inflater, container, /* attachToParent */false
        )
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentListBinding.bind(view)

        if (view.context.isTelevision) {
            binding.appBarLayout.isVisible = false
        } else {
            setupMobileToolbar()
        }

        setupRecyclerView()
        setupTrendingObserver()
    }

    private fun setupMobileToolbar() {
        binding.toolbar.apply {
            navigationIcon = null
            isTitleCentered = false
            title = null
            binding.homeLogo.isVisible = true
            inflateMenu(R.menu.main_menu)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_search -> {
                        findNavController().navigateSafe(R.id.action_global_searchFragment)
                        true
                    }

                    R.id.action_settings -> {
                        findNavController().navigateSafe(R.id.action_homeFragment_to_settingsFragment)
                        true
                    }

                    else -> false
                }
            }
        }
    }

    private fun setupTrendingObserver() {
        homeViewModel.homeMedia.observe(viewLifecycleOwner) { response ->
            when (response) {
                is Resource.Success -> {
                    Log.d(TAG, "Success")
                    isLoading(false)
                    homeMediaSuccess(response.data!!)
                }

                is Resource.Error -> {
                    isLoading(false)
                    Log.d(TAG, "Error: ${response.message}")
                    homeMediaError(response.message!!)
                }

                is Resource.Loading -> {
                    isLoading(true)
                    Log.d(TAG, "isLoading")
                }
            }
        }
    }

    private fun homeMediaError(message: String) {
        Snackbar.make(
            binding.root,
            message,
            Snackbar.LENGTH_SHORT
        ).show()
    }

    private val homeDataAdapter: HomeDataAdapter by lazy {
        HomeDataAdapter(homeClickListener)
    }

    private val homeClickListener = object : HomeClickListener {
        override fun onClickMedia(media: Media) {
            navigateToMedia(media)
        }

        override fun onClickWatched(watched: WatchedDataModel) {
            when (watched) {
                is WatchedDataModel.Movie -> navigateToMedia(watched.movie.toMedia())
                is WatchedDataModel.Show -> resumeEpisode(watched.show)
            }
        }

        override fun onLongClickWatched(watched: WatchedDataModel) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.remove_from_watched))
                .setPositiveButton(getString(R.string.yes)) { _, _ ->
                    homeViewModel.removeWatchedMedia(watched)
                }
                .setNegativeButton(getString(R.string.no)) { _, _ -> }
                .showWithTelevisionFocus()
        }

        override fun onOpenGenre(genre: DiscoveryGenre) {
            rememberHomeFocus()
            findNavController().navigateSafe(HomeFragmentDirections.actionHomeFragmentToGenreDiscoveryFragment(genre.name))
        }

        override fun onJumpToGenre(genre: DiscoveryGenre) {
            val position = homeDataAdapter.currentList.indexOfFirst {
                it is HomeDataModel.Media && it.section.genre == genre
            }
            if (position >= 0) {
                binding.rvList.restoreTelevisionFocus(TvListFocus(position, 0, View.NO_ID))
            }
        }

        override fun onOpenAllGenres() {
            val genres = DiscoveryGenre.entries
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.discovery_all_genres)
                .setItems(genres.map { getString(it.label) }.toTypedArray()) { _, index ->
                    onOpenGenre(genres[index])
                }
                .setNegativeButton(R.string.cancel, null)
                .showWithTelevisionFocus()
        }

        override fun onChoosePlatforms() {
            showPlatformPicker()
        }
    }

    private fun showPlatformPicker() {
        if (platformPickerJob?.isActive == true) return
        platformPickerJob = viewLifecycleOwner.lifecycleScope.launch {
            val options = homeViewModel.loadPlatformOptions()
            if (options.isNullOrEmpty()) {
                Snackbar.make(binding.root, R.string.platforms_unavailable, Snackbar.LENGTH_SHORT).show()
                return@launch
            }
            val selected = homeViewModel.selectedPlatforms.mapTo(mutableSetOf()) { it.providerId }
            val labels = options.map { it.providerName }.toTypedArray()
            val checked = BooleanArray(options.size) { options[it].providerId in selected }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.choose_my_platforms)
                .setMultiChoiceItems(labels, checked) { _, index, active ->
                    checked[index] = active
                }
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.done) { _, _ ->
                    homeViewModel.savePlatforms(options.filterIndexed { index, _ -> checked[index] })
                }
                .showWithTelevisionFocus()
        }
    }

    private fun homeMediaSuccess(listResponse: List<HomeDataModel>) {
        val bannerAdded = listResponse.firstOrNull() is HomeDataModel.Banner &&
            homeDataAdapter.currentList.firstOrNull() !is HomeDataModel.Banner
        homeDataAdapter.submitList(listResponse) {
            val list = _binding?.rvList ?: return@submitList
            val focus = televisionFocus
            televisionFocus = null
            if (focus != null) {
                val (originalRow, savedFocus) = focus
                val diff = HomeDataModelDiffCallback()
                val position = listResponse.indexOfFirst { diff.areItemsTheSame(originalRow, it) }
                if (position >= 0) list.restoreTelevisionFocus(savedFocus.copy(position = position))
            } else if (bannerAdded && list.context.isTelevision && !list.hasFocus()) {
                val layout = list.layoutManager as LinearLayoutManager
                if (layout.findFirstVisibleItemPosition() <= 1) {
                    layout.scrollToPositionWithOffset(0, 0)
                }
            }
        }
    }

    private fun setupRecyclerView() {
        binding.rvList.apply {
            adapter = homeDataAdapter
            layoutManager = LinearLayoutManager(
                activity, LinearLayoutManager.VERTICAL, false
            )
        }
    }

    override fun moveTelevisionFocusUp(focused: View): Boolean {
        val current = _binding ?: return false
        val rows = homeDataAdapter.currentList
        val rowIndex = current.rvList.findContainingViewHolder(focused)?.adapterPosition
        val mediaRow = rowIndex?.let { rows.getOrNull(it) } as? HomeDataModel.Media
        val section = mediaRow?.section
        if (section?.hasHeadingAction == true) {
            val headingIndex = rows.indexOfFirst { it is HomeDataModel.Header && it.section == section }
            if (headingIndex >= 0) {
                current.rvList.restoreTelevisionFocus(TvListFocus(headingIndex, null, R.id.headingAction))
                return true
            }
        }
        val firstRow = rows.indexOfFirst {
            it is HomeDataModel.Banner || it is HomeDataModel.Media ||
                it is HomeDataModel.Watched || it is HomeDataModel.Actions
        }
        return current.rvList.isInFirstTelevisionRow(focused, firstRow + 1) &&
            (activity as? MainActivity)?.focusTelevisionNavigation() == true
    }

    override fun moveTelevisionFocusDown(): Boolean {
        val list = _binding?.rvList ?: return false
        val focus = list.rememberTelevisionFocus() ?: return false
        val rows = homeDataAdapter.currentList
        val nextPosition = (focus.position + 1 until rows.size).firstOrNull { position ->
            when (val row = rows[position]) {
                is HomeDataModel.Header -> row.section.hasHeadingAction
                is HomeDataModel.DiscoveryTitle, is HomeDataModel.Attribution -> false
                else -> true
            }
        } ?: return false
        val column = focus.innerPosition ?: 0
        val target = when (val row = rows[nextPosition]) {
            is HomeDataModel.Media -> TvListFocus(nextPosition, column.coerceAtMost(row.media.lastIndex), View.NO_ID)
            is HomeDataModel.Watched -> TvListFocus(nextPosition, column.coerceAtMost(row.watched.lastIndex), View.NO_ID)
            is HomeDataModel.Header -> TvListFocus(nextPosition, null, R.id.headingAction)
            else -> TvListFocus(nextPosition, null, View.NO_ID)
        }
        list.restoreTelevisionFocus(target)
        return true
    }

    override fun focusTelevisionContent(): Boolean {
        val list = _binding?.rvList ?: return false
        val bannerButton = list.findViewHolderForAdapterPosition(0)
            ?.itemView?.findViewById<View>(R.id.btnDetails)
        return bannerButton?.requestFocus() == true || list.requestFocus()
    }

    private fun resumeEpisode(show: WatchedShow) {
        if (resumeEpisodeJob?.isActive == true) return
        resumeEpisodeJob = viewLifecycleOwner.lifecycleScope.launch {
            val result = homeViewModel.loadEpisodeForResumption(show)
            if (findNavController().currentDestination?.id != R.id.homeFragment) return@launch
            if (result == null) {
                Toast.makeText(requireContext(), R.string.resume_episode_unavailable, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val (playlist, index) = result
            MPVActivity.playEpisodes(requireContext(), playlist, index)
        }
    }

    private fun navigateToMedia(media: Media) {
        rememberHomeFocus()
        HomeFragmentDirections
            .actionHomeFragmentToFragmentMedia(media)
            .also {
                findNavController().navigateSafe(it)
            }
    }

    private fun rememberHomeFocus() {
        val focus = binding.rvList.rememberTelevisionFocus() ?: return
        televisionFocus = homeDataAdapter.currentList.getOrNull(focus.position)?.let { it to focus }
    }

    private fun isLoading(hide: Boolean) {
        binding.loading.isVisible = hide
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

}
