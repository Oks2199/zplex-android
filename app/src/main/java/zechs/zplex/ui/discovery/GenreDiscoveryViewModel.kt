package zechs.zplex.ui.discovery

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zechs.zplex.data.model.DiscoveryGenre
import zechs.zplex.data.model.MediaType
import zechs.zplex.data.model.tmdb.entities.Media
import zechs.zplex.data.repository.TmdbRepository
import javax.inject.Inject

@HiltViewModel
class GenreDiscoveryViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val repository: TmdbRepository
) : ViewModel() {
    enum class Filter(val types: List<MediaType>) {
        ALL(listOf(MediaType.movie, MediaType.tv)),
        FILMS(listOf(MediaType.movie)),
        SERIES(listOf(MediaType.tv))
    }

    data class State(
        val filter: Filter,
        val titles: List<Media> = emptyList(),
        val loading: Boolean = false,
        val error: Boolean = false
    )

    val genre = DiscoveryGenre.valueOf(checkNotNull(savedState.get<String>("genre")))
    private val initialFilter = savedState.get<String>("discoveryFilter")?.let(Filter::valueOf)
        ?: Filter.ALL
    private val _state = MutableLiveData(State(initialFilter))
    val state: LiveData<State> = _state
    private var remainingTypes = initialFilter.types
    private var nextPage = 1
    private var request: Job? = null

    init {
        loadNextPage()
    }

    fun select(filter: Filter) {
        if (_state.value?.filter == filter) return
        request?.cancel()
        savedState["discoveryFilter"] = filter.name
        remainingTypes = filter.types
        nextPage = 1
        _state.value = State(filter)
        loadNextPage()
    }

    fun loadNextPage(retry: Boolean = false) {
        val current = checkNotNull(_state.value)
        if (current.loading || current.error && !retry || remainingTypes.isEmpty()) return
        val types = remainingTypes
        val page = nextPage
        _state.value = current.copy(loading = true, error = false)
        request = viewModelScope.launch {
            try {
                val responses = withContext(Dispatchers.IO) {
                    types.map { type ->
                        async { type to repository.getDiscoveryGenre(genre, type, page) }
                    }.awaitAll()
                }
                val titles = responses.flatMap { (type, response) ->
                    response.results.map { it.copy(media_type = type) }
                }.sortedByDescending { it.popularity ?: 0.0 }
                remainingTypes = responses.filter { (_, response) -> page < response.total_pages }.map { it.first }
                nextPage++
                _state.value = current.copy(
                    titles = (current.titles + titles).distinctBy { it.media_type to it.id },
                    error = false
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.value = current.copy(error = true)
            }
        }
    }
}
