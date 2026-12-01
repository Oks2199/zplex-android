package zechs.zplex.ui.search

import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import zechs.zplex.R
import zechs.zplex.data.model.tmdb.entities.Media
import zechs.zplex.databinding.FragmentSearchBinding
import zechs.zplex.ui.shared_adapters.media.MediaAdapter
import zechs.zplex.ui.shared_adapters.media.mediaGridLayoutManager
import zechs.zplex.utils.Constants.SEARCH_DELAY_AMOUNT
import zechs.zplex.utils.ext.TvListFocus
import zechs.zplex.utils.ext.TelevisionFocusNavigation
import zechs.zplex.utils.ext.focusTelevisionBackButton
import zechs.zplex.utils.ext.isInFirstTelevisionRow
import zechs.zplex.utils.ext.isTelevision
import zechs.zplex.utils.ext.navigateSafe
import zechs.zplex.utils.ext.rememberTelevisionFocus
import zechs.zplex.utils.ext.restoreTelevisionFocus
import zechs.zplex.utils.ext.setupClearButtonWithAction
import zechs.zplex.utils.state.Resource
import zechs.zplex.utils.util.Keyboard


class SearchFragment : Fragment(), TelevisionFocusNavigation {

    companion object {
        const val TAG = "SearchFragment"
    }

    private var _binding: FragmentSearchBinding? = null
    private val binding get() = _binding!!

    private val searchViewModel by activityViewModels<SearchViewModel>()

    private val searchAdapter by lazy {
        MediaAdapter(
            rating = true,
            mediaOnClick = { navigateToMedia(it) }
        )
    }
    private var queryText = ""
    private var televisionFocus: TvListFocus? = null
    private var isLoading = true
    var isLastPage = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSearchBinding.inflate(inflater, container, false)
        return binding.root
    }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentSearchBinding.bind(view)

        setupRecyclerView()

        binding.topAppBar.setNavigationOnClickListener {
            Keyboard.hide(binding.searchBar)
            findNavController().navigateUp()
        }

        val clearSearch = binding.tvClearSearch
        if (clearSearch == null) {
            binding.searchBar.setupClearButtonWithAction()
        } else {
            clearSearch.isVisible = queryText.isNotEmpty()
            clearSearch.setOnClickListener {
                binding.searchBar.requestFocus()
                binding.searchBar.text.clear()
            }
        }
        var job: Job? = null

        binding.searchBar.apply {
            if (context.isTelevision) {
                setOnClickListener { Keyboard.show(this) }
                setOnKeyListener { _, key, event ->
                    if (event.action != KeyEvent.ACTION_DOWN || selectionStart != selectionEnd) {
                        return@setOnKeyListener false
                    }
                    when (key) {
                        KeyEvent.KEYCODE_DPAD_RIGHT -> selectionEnd == length() &&
                            clearSearch?.takeIf { it.isVisible }?.requestFocus() == true
                        KeyEvent.KEYCODE_DPAD_LEFT -> selectionStart == 0 &&
                            binding.topAppBar.focusTelevisionBackButton()
                        else -> false
                    }
                }
                setOnEditorActionListener { _, _, _ ->
                    Keyboard.hide(this)
                    binding.rvSearch.requestFocus()
                    true
                }
                if (televisionFocus == null) requestFocus()
            } else {
                Keyboard.show(this)
            }
            setText(queryText)
            addTextChangedListener { editable ->
                if (clearSearch != null) {
                    clearSearch.isVisible = !editable.isNullOrEmpty()
                    if (editable.isNullOrEmpty()) {
                        queryText = ""
                        binding.rvSearch.isInvisible = true
                    }
                }
                job?.cancel()
                job = MainScope().launch {
                    delay(SEARCH_DELAY_AMOUNT)
                    editable?.let {
                        val query = it.toString()
                        if (query.isNotEmpty() && query != queryText) {
                            searchViewModel.getSearch(query)
                        }
                        queryText = query
                    }
                }
            }
        }

        searchViewModel.searchResponse.observe(viewLifecycleOwner) { response ->
            when (response) {
                is Resource.Success -> {
                    binding.apply {
                        pbSearch.isInvisible = true
                        rvSearch.isInvisible = queryText.isEmpty()
                    }
                    response.data?.let { search ->
                        isLastPage = searchViewModel.page - 1 == search.total_pages

                        if (search.results.isEmpty()) {
                            Toast.makeText(
                                context, getString(R.string.nothing_found), Toast.LENGTH_SHORT
                            ).show()
                        }

                        val searchList = search.results.filter {
                            it.media_type != null && it.poster_path != null
                        }

                        viewLifecycleOwner.lifecycleScope.launch {
                            searchAdapter.submitList(searchList.toList()) {
                                val list = _binding?.rvSearch ?: return@submitList
                                televisionFocus?.let(list::restoreTelevisionFocus)
                                televisionFocus = null
                            }
                        }
                        isLoading = false
                    }
                }

                is Resource.Error -> {
                    isLoading = false
                    response.message?.let { message ->
                        Toast.makeText(
                            context,
                            getString(R.string.error_occurred, message),
                            Toast.LENGTH_SHORT
                        ).show()
                        Log.e(TAG, "An error occurred: $message")
                    }
                    binding.pbSearch.isInvisible = true
                }

                is Resource.Loading -> {
                    isLoading = true
                    binding.pbSearch.isVisible = true
                }
            }
        }

    }

    private val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            super.onScrolled(recyclerView, dx, dy)
            if (dy > 0) {
                val layoutManager = binding.rvSearch.layoutManager as GridLayoutManager
                val visibleItemCount = layoutManager.findLastCompletelyVisibleItemPosition() + 1
                val itemCount = layoutManager.itemCount

                if (visibleItemCount == itemCount && !isLoading && !isLastPage) {
                    Log.d(
                        "onScrolled",
                        "visibleItemCount=$visibleItemCount, itemCount=$itemCount, " +
                                "isLoading=$isLoading isLastPage=$isLastPage"
                    )
                    searchViewModel.getSearch(queryText)
                }
            }
        }
    }

    private fun setupRecyclerView() {
        val smallestWidthDp = resources.configuration.smallestScreenWidthDp

        Log.d("ScreenInfo", "Smallest screen width dp: $smallestWidthDp")

        binding.rvSearch.apply {
            adapter = searchAdapter
            layoutManager = context.mediaGridLayoutManager()
            addOnScrollListener(this@SearchFragment.scrollListener)
        }
    }

    override fun moveTelevisionFocusUp(focused: View): Boolean {
        val current = _binding ?: return false
        val columns = (current.rvSearch.layoutManager as? GridLayoutManager)?.spanCount ?: return false
        return current.rvSearch.isInFirstTelevisionRow(focused, columns) && current.searchBar.requestFocus()
    }

    private fun navigateToMedia(media: Media) {
        televisionFocus = binding.rvSearch.rememberTelevisionFocus()
        Keyboard.hide(binding.searchBar)
        val action = SearchFragmentDirections.actionSearchFragmentToFragmentMedia(media)
        findNavController().navigateSafe(action)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvSearch.adapter = null
        _binding = null
    }
}
