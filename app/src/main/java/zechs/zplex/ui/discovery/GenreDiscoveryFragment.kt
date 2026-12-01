package zechs.zplex.ui.discovery

import android.os.Bundle
import android.view.View
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dagger.hilt.android.AndroidEntryPoint
import zechs.zplex.R
import zechs.zplex.databinding.FragmentGenreDiscoveryBinding
import zechs.zplex.ui.discovery.GenreDiscoveryViewModel.Filter
import zechs.zplex.ui.shared_adapters.media.MediaAdapter
import zechs.zplex.ui.shared_adapters.media.mediaGridLayoutManager
import zechs.zplex.utils.ext.TelevisionFocusNavigation
import zechs.zplex.utils.ext.TvListFocus
import zechs.zplex.utils.ext.enableTelevisionAppBarFocus
import zechs.zplex.utils.ext.isInFirstTelevisionRow
import zechs.zplex.utils.ext.isTelevision
import zechs.zplex.utils.ext.navigateSafe
import zechs.zplex.utils.ext.rememberTelevisionFocus
import zechs.zplex.utils.ext.restoreTelevisionFocus

@AndroidEntryPoint
class GenreDiscoveryFragment : Fragment(R.layout.fragment_genre_discovery), TelevisionFocusNavigation {
    private val viewModel by viewModels<GenreDiscoveryViewModel>()
    private var binding: FragmentGenreDiscoveryBinding? = null
    private var televisionFocus: TvListFocus? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val current = FragmentGenreDiscoveryBinding.bind(view).also { binding = it }
        current.toolbar.setTitle(viewModel.genre.label)
        current.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        if (view.context.isTelevision) current.root.enableTelevisionAppBarFocus()

        val mediaAdapter = MediaAdapter(rating = true) { media ->
            televisionFocus = current.rvList.rememberTelevisionFocus()
            findNavController().navigateSafe(
                GenreDiscoveryFragmentDirections.actionGenreDiscoveryFragmentToFragmentMedia(media)
            )
        }
        val grid = current.rvList.context.mediaGridLayoutManager()
        current.rvList.layoutManager = grid
        current.rvList.adapter = mediaAdapter
        current.rvList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && grid.findLastVisibleItemPosition() >= mediaAdapter.itemCount - grid.spanCount) {
                    viewModel.loadNextPage()
                }
            }
        })

        current.filters.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            viewModel.select(when (checkedId) {
                R.id.films -> Filter.FILMS
                R.id.series -> Filter.SERIES
                else -> Filter.ALL
            })
        }
        current.retry.setOnClickListener { viewModel.loadNextPage(retry = true) }
        viewModel.state.observe(viewLifecycleOwner) { state ->
            val selectedId = when (state.filter) {
                Filter.ALL -> R.id.allMedia
                Filter.FILMS -> R.id.films
                Filter.SERIES -> R.id.series
            }
            if (current.filters.checkedButtonId != selectedId) current.filters.check(selectedId)
            current.loading.isVisible = state.loading
            current.retry.isVisible = state.error
            current.message.isVisible = state.error || !state.loading && state.titles.isEmpty()
            current.message.setText(if (state.error) R.string.discovery_load_error else R.string.nothing_found)
            mediaAdapter.submitList(state.titles) {
                val focus = televisionFocus ?: return@submitList
                if (state.titles.isEmpty() || binding !== current) return@submitList
                televisionFocus = null
                current.rvList.restoreTelevisionFocus(focus)
            }
        }
        if (view.context.isTelevision && televisionFocus == null) {
            current.filters.doOnNextLayout { focusTelevisionContent() }
        }
    }

    override fun moveTelevisionFocusUp(focused: View): Boolean {
        val current = binding ?: return false
        val grid = current.rvList.layoutManager as GridLayoutManager
        return current.rvList.isInFirstTelevisionRow(focused, grid.spanCount) &&
            focusTelevisionContent()
    }

    override fun focusTelevisionContent(): Boolean {
        val filters = binding?.filters ?: return false
        return filters.findViewById<View>(filters.checkedButtonId)?.requestFocus() == true
    }

    override fun onDestroyView() {
        binding?.rvList?.adapter = null
        binding = null
        super.onDestroyView()
    }
}
