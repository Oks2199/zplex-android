package zechs.zplex.ui.episodes

import android.app.Application
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import retrofit2.Response
import zechs.zplex.R
import zechs.zplex.data.local.offline.OfflineEpisodeDao
import zechs.zplex.data.local.offline.OfflineSeasonDao
import zechs.zplex.data.local.offline.OfflineShowDao
import zechs.zplex.data.model.MediaType
import zechs.zplex.data.model.WatchAvailability
import zechs.zplex.data.model.WatchAvailabilityMapper
import zechs.zplex.data.model.entities.WatchedShow
import zechs.zplex.data.model.offline.OfflineEpisode
import zechs.zplex.data.model.tmdb.entities.Episode
import zechs.zplex.data.model.tmdb.season.SeasonResponse
import zechs.zplex.data.repository.DriveRepository
import zechs.zplex.data.repository.TmdbRepository
import zechs.zplex.data.repository.WatchedRepository
import zechs.zplex.service.DownloadWorker
import zechs.zplex.service.OfflineDatabaseWorker
import zechs.zplex.ui.BaseAndroidViewModel
import zechs.zplex.ui.episodes.EpisodesFragment.Companion.TAG
import zechs.zplex.ui.player.PlaybackItem
import zechs.zplex.ui.player.Show
import zechs.zplex.utils.ext.deleteIfExistsSafely
import zechs.zplex.utils.ext.ifNullOrEmpty
import zechs.zplex.utils.state.Resource
import zechs.zplex.utils.util.Converter
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

typealias seasonResponseTmdb = zechs.zplex.data.model.tmdb.season.SeasonResponse

@HiltViewModel
class EpisodesViewModel @Inject constructor(
    app: Application,
    private val tmdbRepository: TmdbRepository,
    private val watchedRepository: WatchedRepository,
    private val driveRepository: DriveRepository,
    private val offlineShowDao: OfflineShowDao,
    private val offlineSeasonDao: OfflineSeasonDao,
    private val offlineEpisodeDao: OfflineEpisodeDao,
    private val workManager: WorkManager,
    private val savedStateHandle: SavedStateHandle
) : BaseAndroidViewModel(app) {

    var hasLoaded: Boolean = false

    var tmdbId = 0
        private set

    var showName: String? = null
        private set

    var showPoster: String? = null
        private set

    init {
        this@EpisodesViewModel.showName = savedStateHandle["showName"]
        this@EpisodesViewModel.showPoster = savedStateHandle["showPoster"]
        this@EpisodesViewModel.tmdbId = savedStateHandle.get<Int>("tmdbId") ?: 0
    }

    private val _playlist = mutableListOf<PlaybackItem>()

    val playlist: List<PlaybackItem>
        get() = _playlist.toList()

    private val _seasonAvailability = MutableLiveData<WatchAvailability?>()
    val seasonAvailability: LiveData<WatchAvailability?>
        get() = _seasonAvailability

    data class SeasonLibrarySummary(
        val totalEpisodes: Int,
        val driveEpisodes: Int,
        val downloadedEpisodes: Int
    )

    private val _seasonLibrarySummary = MutableLiveData<SeasonLibrarySummary?>()
    val seasonLibrarySummary: LiveData<SeasonLibrarySummary?>
        get() = _seasonLibrarySummary

    fun setShowData(
        tmdbId: Int,
        showName: String,
        showPoster: String?,
    ) {
        this@EpisodesViewModel.showName = showName
        this@EpisodesViewModel.showPoster = showPoster
        this@EpisodesViewModel.tmdbId = tmdbId
        savedStateHandle["showName"] = showName
        savedStateHandle["showPoster"] = showPoster
        savedStateHandle["tmdbId"] = tmdbId
    }

    private val initialSeason: Pair<Int, Int>? =
        savedStateHandle.get<Int>("tmdbId")?.let { tmdbId ->
            savedStateHandle.get<Int>("seasonNumber")
                ?.let { seasonNumber -> tmdbId to seasonNumber }
        }

    private val _selectedSeason = MutableStateFlow(initialSeason)

    fun selectSeason(seasonNumber: Int) {
        _seasonAvailability.value = null
        _seasonLibrarySummary.value = null
        _selectedSeason.value = tmdbId to seasonNumber
        savedStateHandle["seasonNumber"] = seasonNumber
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val episodesWithWatched: StateFlow<Resource<List<Episode>>> =
        _selectedSeason
            .filterNotNull()
            .flatMapLatest { (tmdbId, seasonNumber) ->
                combine(
                    getSeasonFlow(tmdbId, seasonNumber),
                    watchedRepository.getWatchedSeasonAsFlow(tmdbId, seasonNumber),
                    offlineEpisodeDao.getAllEpisodesAsFlow(tmdbId, seasonNumber)
                ) { episodes, watched, offline ->
                    combineSeasonWithWatched(episodes, watched, offline)
                }
            }
            .stateIn(viewModelScope, SharingStarted.Lazily, Resource.Loading())


    fun getSeasonFlow(tmdbId: Int, seasonNumber: Int): Flow<Resource<List<Episode>>> = flow {
        emit(Resource.Loading())
        try {
            if (hasInternetConnection()) {
                val (tmdbSeason, providers) = coroutineScope {
                    val seasonDeferred = async { tmdbRepository.getSeason(tmdbId, seasonNumber) }
                    val providersDeferred = async {
                        tmdbRepository.getSeasonWatchProviders(tmdbId, seasonNumber)
                    }
                    seasonDeferred.await() to providersDeferred.await()
                }
                _seasonAvailability.postValue(
                    WatchAvailabilityMapper.map(
                        providers.body().takeIf { providers.isSuccessful }
                    ).takeIf { it.hasInformation }
                )
                emit(handleSeasonResponse(tmdbId, tmdbSeason))
            } else {
                _seasonAvailability.postValue(null)
                val offlineSeason = offlineSeasonDao.getSeasonById(tmdbId, seasonNumber)
                if (offlineSeason != null) {
                    val gson = GsonBuilder()
                        .serializeNulls()
                        .create()
                    val type = object : TypeToken<SeasonResponse?>() {}.type
                    val season: SeasonResponse = gson.fromJson(offlineSeason.json, type)
                    val responseSeason = Response.success(season)
                    emit(handleSeasonResponse(tmdbId, responseSeason))
                } else {
                    emit(Resource.Error(context.getString(R.string.no_internet_connection)))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            emit(Resource.Error(e.message ?: context.getString(R.string.unknown_error)))
        }
    }

    private fun combineSeasonWithWatched(
        episodes: Resource<List<Episode>>,
        watched: List<WatchedShow>,
        offline: List<OfflineEpisode>
    ): Resource<List<Episode>> {
        _playlist.clear()
        if (episodes is Resource.Success) {
            val episodesDataModel = episodes.data!!.toMutableList()
            val watchedMap = watched.distinctBy { it.episodeNumber }.associateBy { it.episodeNumber }
            val offlineMap = offline.filter { File(it.filePath).isFile }.associateBy { it.episodeNumber }

            episodesDataModel.forEachIndexed { index, episode ->
                val progress = watchedMap[episode.episode_number]?.let { watchedShow ->
                    if (watchedShow.hasFinished()) 100 else watchedShow.watchProgress()
                } ?: 0
                val localFile = offlineMap[episode.episode_number]?.filePath
                val availableEpisode = episode.copy(
                    progress = progress,
                    fileId = localFile ?: episode.fileId,
                    offline = localFile != null
                )
                episodesDataModel[index] = availableEpisode
                availableEpisode.fileId?.let { fileId ->
                    _playlist.add(
                        Show(
                            tmdbId = tmdbId,
                            title = showName.orEmpty(),
                            posterPath = showPoster,
                            fileId = fileId,
                            offline = availableEpisode.offline,
                            episode = availableEpisode,
                            seasonNumber = episode.season_number,
                            episodeNumber = episode.episode_number,
                            episodeTitle = episode.name
                        )
                    )
                }
            }

            _seasonLibrarySummary.postValue(
                SeasonLibrarySummary(
                    totalEpisodes = episodesDataModel.size,
                    driveEpisodes = episodesDataModel.count { it.fileId != null && !it.offline },
                    downloadedEpisodes = episodesDataModel.count { it.offline }
                )
            )

            Log.d(TAG, "Combined episodes with watched successfully")
            return Resource.Success(episodesDataModel.toList())
        }

        Log.d(TAG, "Episodes resource is not Success")
        _seasonLibrarySummary.postValue(null)
        return episodes
    }

    data class SeasonHeader(
        val seasonNumber: String,
        val number: Int,
        val seasonName: String?,
        val seasonPosterPath: String?,
        val seasonOverview: String
    )

    private val _seasonHeader = MutableLiveData<SeasonHeader>()
    val seasonHeader: LiveData<SeasonHeader>
        get() = _seasonHeader

    private suspend fun handleSeasonResponse(
        tmdbId: Int,
        response: Response<seasonResponseTmdb>
    ): Resource<List<Episode>> {
        val season = response.body() ?: return Resource.Error(response.message())
        _seasonHeader.postValue(createSeasonHeader(season))
        val episodes = season.episodes.orEmpty()
        if (episodes.isEmpty()) return Resource.Success(emptyList())

        val driveFiles = tmdbRepository.fetchShowById(tmdbId)?.fileId?.let { folderId ->
            driveRepository.getSeasonEpisodeFiles(folderId, season.season_number ?: 0)
        }.orEmpty()
        return Resource.Success(episodes.map { episode ->
            val file = driveFiles[episode.episode_number]?.lastOrNull()
            episode.copy(fileId = file?.id, fileSize = file?.humanSize)
        })
    }

    private fun createSeasonHeader(result: seasonResponseTmdb): SeasonHeader {
        val seasonNumber = result.season_number ?: 0
        val seasonName = context.getString(R.string.season_number, seasonNumber)
        val overviewBuilder = StringBuilder(
            context.getString(R.string.season_of_show, seasonName, showName.orEmpty())
        )

        result.episodes?.size?.let { numberOfEpisodes ->
            overviewBuilder.append(" • ")
            overviewBuilder.append(
                context.resources.getQuantityString(
                    R.plurals.episode_count,
                    numberOfEpisodes,
                    numberOfEpisodes
                )
            )
        }

        result.air_date?.let { date ->
            val localDate = LocalDate.parse(date, DateTimeFormatter.ISO_DATE)
            val parsedDate = Converter.parseDate(
                date,
                dstPattern = "d MMMM yyyy",
                locale = Locale.FRENCH
            )
            if (localDate.isAfter(LocalDate.now())) {
                overviewBuilder.append(" • ")
                overviewBuilder.append(context.getString(R.string.scheduled_to_premiere_on, parsedDate))
            } else {
                overviewBuilder.append(" • ")
                overviewBuilder.append(context.getString(R.string.premiered_on, parsedDate))
            }
        } ?: run {
            overviewBuilder.append(" • ")
            overviewBuilder.append(context.getString(R.string.scheduled_to_premiere_soon))
        }

        Log.d(TAG, "Overview: $overviewBuilder")
        return SeasonHeader(
            seasonNumber = seasonName,
            number = result.season_number ?: 0,
            seasonName = result.name,
            seasonPosterPath = result.poster_path,
            seasonOverview = result.overview.ifNullOrEmpty { overviewBuilder.toString() }
        )
    }

    fun getEpisodePattern(episode: Episode): String =
        String.format(Locale.ROOT, "S%02dE%02d", episode.season_number, episode.episode_number)

    fun startDownload(episode: Episode, title: String) {
        episode.fileId ?: kotlin.run {
            Log.d(TAG, "EpisodesViewModel.startDownload requires fileId")
        }
        val data = Data.Builder()
            .putString(DownloadWorker.MEDIA_TYPE, MediaType.tv.name)
            .putInt(DownloadWorker.TMDB_ID, tmdbId)
            .putInt(DownloadWorker.EPISODE_NUMBER, episode.episode_number)
            .putInt(DownloadWorker.SEASON_NUMBER, episode.season_number)
            .putString(DownloadWorker.FILE_ID, episode.fileId!!)
            .putString(DownloadWorker.FILE_TITLE, title)
            .build()


        val downloadRequest = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(data)
            .addTag(episode.fileId)
            .build()

        val offlineRequest = OneTimeWorkRequestBuilder<OfflineDatabaseWorker>().build()

        workManager.beginWith(downloadRequest)
            .then(offlineRequest)
            .enqueue()
    }

    fun removeOffline(episode: Episode) = viewModelScope.launch(Dispatchers.IO) {
        offlineEpisodeDao.deleteEpisode(tmdbId, episode.season_number, episode.episode_number)
        java.io.File(episode.fileId!!).deleteIfExistsSafely()
        val offlineEpisodes = offlineEpisodeDao.getAllEpisodes(tmdbId, episode.season_number)
        if (offlineEpisodes.isEmpty()) {
            offlineSeasonDao.deleteSeason(tmdbId, episode.season_number)
            val offlineSeasons = offlineSeasonDao.getAllSeasons(tmdbId)
            if (offlineSeasons.isEmpty()) {
                offlineShowDao.deleteShowById(tmdbId)
            }
        }
    }
}
