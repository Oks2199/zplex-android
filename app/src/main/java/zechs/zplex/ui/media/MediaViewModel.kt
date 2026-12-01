package zechs.zplex.ui.media

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import androidx.palette.graphics.Palette
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Response
import zechs.zplex.R
import zechs.zplex.data.local.offline.OfflineMovieDao
import zechs.zplex.data.local.offline.OfflineShowDao
import zechs.zplex.data.model.MediaType
import zechs.zplex.data.model.MovieAvailability
import zechs.zplex.data.model.MovieAvailabilityMapper
import zechs.zplex.data.model.WatchAvailability
import zechs.zplex.data.model.WatchAvailabilityMapper
import zechs.zplex.data.model.entities.Movie
import zechs.zplex.data.model.entities.Show
import zechs.zplex.data.model.entities.WatchedMovie
import zechs.zplex.data.model.tmdb.media.MovieResponse
import zechs.zplex.data.model.tmdb.media.TvResponse
import zechs.zplex.data.model.tmdb.search.SearchResponse
import zechs.zplex.data.repository.TmdbRepository
import zechs.zplex.data.repository.WatchedRepository
import zechs.zplex.service.DownloadWorker
import zechs.zplex.service.OfflineDatabaseWorker
import zechs.zplex.ui.BaseAndroidViewModel
import zechs.zplex.ui.media.adapter.MediaDataModel
import zechs.zplex.utils.SessionManager
import zechs.zplex.utils.ext.deleteIfExistsSafely
import zechs.zplex.utils.state.Event
import zechs.zplex.utils.state.Resource
import zechs.zplex.utils.state.ResourceExt.Companion.postError
import zechs.zplex.utils.util.Converter
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class MediaViewModel @Inject constructor(
    app: Application,
    private val tmdbRepository: TmdbRepository,
    private val sessionManager: SessionManager,
    private val watchedRepository: WatchedRepository,
    private val offlineShowDao: OfflineShowDao,
    private val offlineMovieDao: OfflineMovieDao,
    private val workManager: WorkManager
) : BaseAndroidViewModel(app) {

    private val _dominantColor = MutableLiveData<Int>()
    val dominantColor: LiveData<Int>
        get() = _dominantColor

    fun saveShow(show: Show) = viewModelScope.launch {
        tmdbRepository.upsertShow(show)
    }

    fun deleteShow(tmdbId: Int) = viewModelScope.launch {
        tmdbRepository.deleteShow(tmdbId)
    }

    fun observeShow(id: Int) = tmdbRepository.observeShow(id)

    fun saveMovie(movie: Movie) = viewModelScope.launch {
        tmdbRepository.upsertMovie(movie)
    }

    fun deleteMovie(tmdbId: Int) = viewModelScope.launch {
        tmdbRepository.deleteMovie(tmdbId)
    }

    fun observeMovie(id: Int) = tmdbRepository.observeMovie(id)

    fun setDominantColor(color: Int) {
        if (_dominantColor.value == color) return
        _dominantColor.value = color
    }

    private val _mediaResponse = MutableLiveData<Resource<List<MediaDataModel>>>()
    val mediaResponse: LiveData<Resource<List<MediaDataModel>>>
        get() = _mediaResponse

    // Handling events or saving data
    var hasLoaded = false

    var tmdbId = 0
        private set

    var showName: String? = null
        private set

    var showPoster: String? = null
        private set

    var mediaType: MediaType = MediaType.tv

    fun getMedia(
        tmdbId: Int,
        mediaType: MediaType
    ) = viewModelScope.launch(Dispatchers.IO) {
        _mediaResponse.postValue(Resource.Loading())
        try {
            if (hasInternetConnection()) {
                when (mediaType) {
                    MediaType.tv -> fetchShow(tmdbId)
                    MediaType.movie -> fetchMovie(tmdbId)
                    else -> {}
                }
            } else {
                when (mediaType) {
                    MediaType.tv -> fetchShowLocal(tmdbId)
                    MediaType.movie -> fetchMovieLocal(tmdbId)
                    else -> {
                        _mediaResponse.postValue(
                            Resource.Error(context.getString(R.string.no_internet_connection))
                        )
                    }
                }

            }
        } catch (e: Exception) {
            e.printStackTrace()
            _mediaResponse.postValue(postError(context, e))
        }
    }

    private suspend fun fetchMovie(
        tmdbId: Int
    ) = withContext(Dispatchers.IO) {
        val page = 1
        val movieDeferred = async { tmdbRepository.getMovie(tmdbId) }
        val releaseDatesDeferred = async { tmdbRepository.getMovieReleaseDates(tmdbId) }
        val watchProvidersDeferred = async { tmdbRepository.getMovieWatchProviders(tmdbId) }

        val movie = movieDeferred.await()
        val releaseDates = releaseDatesDeferred.await()
        val watchProviders = watchProvidersDeferred.await()
        val availability = MovieAvailabilityMapper.map(
            releaseDates = releaseDates.body().takeIf { releaseDates.isSuccessful },
            watchProviders = watchProviders.body().takeIf { watchProviders.isSuccessful }
        )

        if (movie.isSuccessful && movie.body() != null) {
            movie.body()!!.production_companies?.let {
                if (it.isNotEmpty()) {
                    val moreFromCompany = tmdbRepository.getMoviesFromCompany(
                        it[0].id, page
                    )
                    val handleMovieResponse = handleMovieResponse(
                        movie, moreFromCompany, availability
                    )
                    _mediaResponse.postValue(handleMovieResponse)
                    return@withContext
                }
            }
        }

        _mediaResponse.postValue(
            handleMovieResponse(movie, company = null, availability = availability)
        )
    }

    private suspend fun fetchShowLocal(
        tmdbId: Int
    ) = withContext(Dispatchers.IO) {
        offlineShowDao.getShowById(tmdbId)?.let { show ->
            val handleTvResponse = handleTvResponse(
                Response.success(
                    show.toTvResponse()
                ), company = null
            )
            _mediaResponse.postValue(handleTvResponse)
        }
    }

    private suspend fun fetchMovieLocal(
        tmdbId: Int
    ) = withContext(Dispatchers.IO) {
        offlineMovieDao.getMovieById(tmdbId)?.let { movie ->
            val handleMovieResponse = handleMovieResponse(
                Response.success(
                    movie.toMovieResponse()
                ), company = null
            )
            _mediaResponse.postValue(handleMovieResponse)
        }
    }

    private suspend fun fetchShow(
        tmdbId: Int
    ) = withContext(Dispatchers.IO) {
        val page = 1
        val tvDeferred = async { tmdbRepository.getShow(tmdbId) }
        val watchProvidersDeferred = async { tmdbRepository.getShowWatchProviders(tmdbId) }
        val tv = tvDeferred.await()
        val watchProviders = watchProvidersDeferred.await()
        val availability = WatchAvailabilityMapper.map(
            watchProviders.body().takeIf { watchProviders.isSuccessful }
        )

        if (tv.isSuccessful && tv.body() != null) {
            tv.body()!!.production_companies?.let { companies ->
                if (companies.isNotEmpty()) {
                    val moreFromCompany = async {
                        tmdbRepository.getShowsFromCompany(
                            companyId = companies[0].id,
                            page = page
                        )
                    }
                    val handleTvResponse = handleTvResponse(
                        tv, moreFromCompany.await(), availability
                    )
                    _mediaResponse.postValue(handleTvResponse)
                    return@withContext
                }
            }
        }

        _mediaResponse.postValue(
            handleTvResponse(tv, company = null, availability = availability)
        )
    }


    private suspend fun handleTvResponse(
        response: Response<TvResponse>,
        company: Response<SearchResponse>?,
        availability: WatchAvailability? = null
    ): Resource<List<MediaDataModel>> {

        if (response.isSuccessful && response.body() != null) {
            val result = response.body()!!
            val mediaDataModel = mutableListOf<MediaDataModel>()

            this@MediaViewModel.showPoster = result.poster_path
            this@MediaViewModel.tmdbId = result.id
            this@MediaViewModel.mediaType = MediaType.tv
            this@MediaViewModel.showName = result.name

            val year: Int? = result.first_air_date?.let { firstAired ->
                if (firstAired.isNotBlank()) {
                    firstAired.take(4).toInt()
                } else null
            }

            var runtime = "${
                if (result.episode_run_time?.isNotEmpty() == true) {
                    result.episode_run_time[0]
                } else 0
            } min"

            runtime += if (year != null) {
                "  \u2022  $year"
            } else ""

            mediaDataModel.add(
                MediaDataModel.Header(
                    backdropPath = result.backdrop_path,
                    posterPath = result.poster_path,
                    rating = result.vote_average?.let {
                        String.format(Locale.ENGLISH, "%.2f", (it / 2.0)).toDouble()
                    } ?: 0.toDouble(),
                    isImdbRating = result.isImdbRating,
                    genre = result.genres
                        ?.take(3)
                        ?.joinToString(
                            truncated = "",
                            separator = ", ",
                        ) { it.name }!!,
                    runtime = runtime
                )
            )

            val plot = if (result.overview == null || result.overview == "") {
                context.getString(R.string.no_description)
            } else result.overview

            mediaDataModel.add(
                MediaDataModel.Title(
                    title = result.name!!,
                    plot = plot
                )
            )

            val seasonList = result.seasons?.toList() ?: listOf()
            var latestSeasonItem: MediaDataModel.LatestSeason? = null
            result.last_episode_to_air?.let { ep ->
                val season = seasonList.firstOrNull {
                    it.season_number == ep.season_number
                }

                season?.let {
                    val seasonName = context.getString(R.string.season_number, it.season_number)

                    var premiered = context.getString(
                        R.string.season_of_show,
                        seasonName,
                        result.name
                    )
                    var yearSeason = ""

                    val formattedDate = it.air_date?.let { date ->
                        yearSeason += "${date.take(4)} | "
                        Converter.parseDate(
                            date,
                            dstPattern = "d MMMM yyyy",
                            locale = Locale.FRENCH
                        )
                    }

                    yearSeason += context.resources.getQuantityString(
                        R.plurals.episode_count,
                        it.episode_count,
                        it.episode_count
                    )

                    formattedDate?.let {
                        premiered += " ${context.getString(R.string.premiered_on, formattedDate)}"
                    }
                    val seasonPlot = if (it.overview.isNullOrEmpty()) {
                        premiered
                    } else it.overview

                    latestSeasonItem = MediaDataModel.LatestSeason(
                            showTmdbId = result.id,
                            showName = result.name,
                            showPoster = result.poster_path,
                            seasonName = seasonName,
                            seasonPosterPath = season.poster_path,
                            seasonNumber = season.season_number,
                            seasonPlot = seasonPlot,
                            seasonYearAndEpisodeCount = yearSeason,
                            seasons = seasonList
                    )
                }
            }

            val saved = tmdbRepository.fetchShowById(result.id)
            val imdbId = result.external_ids?.getOrDefault("imdb_id", null)

            mediaDataModel.add(
                MediaDataModel.ShowButton(
                    show = Show(
                        id = result.id,
                        media_type = "tv",
                        name = result.name,
                        poster_path = result.poster_path,
                        vote_average = result.vote_average,
                        fileId = saved?.fileId,
                        modifiedTime = saved?.modifiedTime
                    ),
                    imdbId = imdbId,
                    seasons = seasonList
                )
            )

            availability?.takeIf { it.hasInformation }?.let {
                mediaDataModel.add(
                    MediaDataModel.Availability(
                        heading = context.getString(R.string.where_to_watch_show_in_france),
                        availability = it
                    )
                )
            }

            latestSeasonItem?.let(mediaDataModel::add)

            result.credits?.cast?.let {
                if (it.isNotEmpty()) {
                    mediaDataModel.add(
                        MediaDataModel.Casts(
                            heading = context.getString(R.string.casts),
                            casts = it
                        )
                    )
                }
            }

            result.recommendations?.results?.let {
                if (it.isNotEmpty() && it.size >= 3) {
                    mediaDataModel.add(
                        MediaDataModel.Recommendations(
                            heading = context.getString(R.string.recommendations),
                            recommendations = it
                        )
                    )
                }
            }

            if (company != null && company.isSuccessful && company.body() != null) {
                val mediaList = company.body()!!.results
                if (mediaList.isNotEmpty() && mediaList.size >= 3) {
                    val studio = result.production_companies!![0].name!!

                    mediaDataModel.add(
                        MediaDataModel.MoreFromCompany(
                            heading = context.getString(R.string.more_from_company, studio),
                            more = mediaList
                        )
                    )

                }
            }

            result.videos?.results?.let {
                if (it.isNotEmpty()) {
                    mediaDataModel.add(
                        MediaDataModel.Videos(
                            heading = context.getString(R.string.related_videos),
                            videos = it
                        )
                    )
                }
            }

            return Resource.Success(mediaDataModel.toList())
        }
        return Resource.Error(response.message())
    }

    private suspend fun handleMovieResponse(
        response: Response<MovieResponse>,
        company: Response<SearchResponse>?,
        availability: MovieAvailability? = null
    ): Resource<List<MediaDataModel>> {
        if (response.isSuccessful && response.body() != null) {
            val result = response.body()!!
            val mediaDataModel = mutableListOf<MediaDataModel>()

            this@MediaViewModel.showPoster = result.poster_path
            this@MediaViewModel.tmdbId = result.id
            this@MediaViewModel.mediaType = MediaType.movie
            this@MediaViewModel.showName = result.title

            val year: Int? = result.release_date?.let { releaseDate ->
                if (releaseDate.isNotBlank()) {
                    releaseDate.take(4).toInt()
                } else null
            }

            var runtime = ""
            result.runtime?.let {
                runtime += "$it min"
            }
            runtime += if (year != null) {
                "  \u2022  $year"
            } else ""

            mediaDataModel.add(
                MediaDataModel.Header(
                    backdropPath = result.backdrop_path,
                    posterPath = result.poster_path,
                    rating = result.vote_average?.let {
                        String.format(Locale.ENGLISH, "%.2f", (it / 2.0)).toDouble()
                    } ?: 0.toDouble(),
                    isImdbRating = result.isImdbRating,
                    genre = result.genres?.take(3)?.joinToString(
                        truncated = "",
                        separator = ", ",
                    ) { it.name }!!,
                    runtime = runtime
                )
            )

            val plot = if (result.overview == null || result.overview == "") {
                context.getString(R.string.no_description)
            } else result.overview

            mediaDataModel.add(
                MediaDataModel.Title(
                    title = result.title!!,
                    plot = plot
                )
            )

            result.belongs_to_collection?.let {
                mediaDataModel.add(
                    MediaDataModel.PartOfCollection(
                        bannerPoster = it.backdrop_path,
                        collectionName = it.name!!,
                        collectionId = it.id
                    )
                )
            }

            val offline = offlineMovieDao.getMovieById(result.id)
            val saved = tmdbRepository.fetchMovieById(result.id)
            val watched = watchedRepository.getWatchedMovie(result.id)

            mediaDataModel.add(
                MediaDataModel.MovieButton(
                    movie = Movie(
                        id = result.id,
                        media_type = "movie",
                        title = result.title,
                        poster_path = result.poster_path,
                        vote_average = result.vote_average,
                        fileId = offline?.filePath ?: saved?.fileId,
                        modifiedTime = saved?.modifiedTime
                    ),
                    watchedMovie = watched,
                    availability = availability,
                    imdbId = result.imdb_id,
                    year = year,
                    studio = result.production_companies?.firstOrNull()?.name
                )
            )

            availability?.takeIf { it.hasInformation }?.let {
                mediaDataModel.add(
                    MediaDataModel.Availability(
                        heading = context.getString(R.string.where_to_watch_movie_in_france),
                        availability = it.watchAvailability,
                        recentTheatricalDate = it.recentTheatricalDate
                    )
                )
            }

            result.credits?.cast?.let {
                if (it.isNotEmpty()) {
                    mediaDataModel.add(
                        MediaDataModel.Casts(
                            heading = context.getString(R.string.casts),
                            casts = it
                        )
                    )
                }
            }

            result.recommendations?.results?.let {
                if (it.isNotEmpty() && it.size >= 3) {
                    mediaDataModel.add(
                        MediaDataModel.Recommendations(
                            heading = context.getString(R.string.recommendations),
                            recommendations = it
                        )
                    )
                }
            }

            if (company != null && company.isSuccessful && company.body() != null) {
                val mediaList = company.body()!!.results
                if (mediaList.isNotEmpty() && mediaList.size >= 3) {
                    val studio = result.production_companies!![0].name!!

                    mediaDataModel.add(
                        MediaDataModel.MoreFromCompany(
                            heading = context.getString(R.string.more_from_company, studio),
                            more = mediaList
                        )
                    )
                }
            }

            result.videos?.results?.let {
                if (it.isNotEmpty()) {
                    mediaDataModel.add(
                        MediaDataModel.Videos(
                            heading = context.getString(R.string.related_videos),
                            videos = it
                        )
                    )
                }
            }

            hasLoaded = true
            return Resource.Success(mediaDataModel.toList())
        }
        return Resource.Error(response.message())
    }


    fun calcDominantColor(drawable: Drawable, onFinish: (Int) -> Unit) {
        val bmp = (drawable as BitmapDrawable).bitmap.copy(
            Bitmap.Config.ARGB_8888, true
        )
        Palette.from(bmp).generate { p ->
            try {
                onFinish(p!!.vibrantSwatch?.rgb ?: p.dominantSwatch?.rgb ?: 6770852)
            } catch (npe: NullPointerException) {
                onFinish(6770852)
            }
        }
    }

    var hasLoggedIn = false
        private set

    fun updateStatus() = viewModelScope.launch {
        hasLoggedIn = getLoginStatus()
    }

    private suspend fun getLoginStatus(): Boolean {
        sessionManager.fetchClient() ?: return false
        sessionManager.fetchRefreshToken() ?: return false
        return true
    }

    private val _movieFile = MutableLiveData<Event<Resource<zechs.zplex.ui.player.Movie>>>()
    val movieFile: LiveData<Event<Resource<zechs.zplex.ui.player.Movie>>>
        get() = _movieFile

    fun playMovie(movie: Movie, year: Int?, studio: String?) = viewModelScope.launch {
        val item = moviePlaybackItem(movie, year, studio)
        val response = if (item == null) Resource.Error(context.getString(R.string.movie_not_found))
            else Resource.Success(item)
        _movieFile.postValue(Event(response))
    }

    fun moviePlaybackItem(movie: Movie, year: Int?, studio: String?): zechs.zplex.ui.player.Movie? {
        val fileId = movie.fileId ?: return null
        val title = if (year == null) movie.title else "${movie.title} ($year)"
        return zechs.zplex.ui.player.Movie(tmdbId, title, showPoster, fileId, isOfflineMovie(movie), studio = studio)
    }

    fun isOfflineMovie(movie: Movie): Boolean =
        movie.fileId?.startsWith(context.filesDir.path) == true

    fun movieWatchedState(tmdbId: Int): LiveData<WatchedMovie?> {
        return watchedRepository.observeWatchedMovie(tmdbId)
    }

    fun removeOfflineMovie(tmdbId: Int, filePath: String) = viewModelScope.launch {
        java.io.File(filePath).deleteIfExistsSafely()
        offlineMovieDao.deleteMovieById(tmdbId)
    }

    fun downloadMovie(title: String, fileId: String) {
        val data = Data.Builder()
            .putString(DownloadWorker.MEDIA_TYPE, MediaType.movie.name)
            .putInt(DownloadWorker.TMDB_ID, tmdbId)
            .putString(DownloadWorker.FILE_ID, fileId)
            .putString(DownloadWorker.FILE_TITLE, title)
            .build()

        val downloadRequest = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(data)
            .addTag(fileId)
            .build()

        val offlineRequest = OneTimeWorkRequestBuilder<OfflineDatabaseWorker>().build()

        workManager.beginWith(downloadRequest)
            .then(offlineRequest)
            .enqueue()
    }

    fun observeMovieById(id: Int) = offlineMovieDao.getMovieByIdAsFlow(id)

}
