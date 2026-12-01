package zechs.zplex.data.repository

import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import zechs.zplex.data.local.MovieDao
import zechs.zplex.data.local.ShowDao
import zechs.zplex.data.local.api_cache.ApiCacheDao
import zechs.zplex.data.model.ApiCache
import zechs.zplex.data.model.DiscoveryGenre
import zechs.zplex.data.model.MediaType
import zechs.zplex.data.model.Order
import zechs.zplex.data.model.SortBy
import zechs.zplex.data.model.entities.Movie
import zechs.zplex.data.model.entities.Show
import zechs.zplex.data.model.tmdb.keyword.TmdbKeyword
import zechs.zplex.data.model.tmdb.availability.MovieReleaseDatesResponse
import zechs.zplex.data.model.tmdb.availability.MovieWatchProvidersResponse
import zechs.zplex.data.model.tmdb.availability.WatchProvider
import zechs.zplex.data.model.tmdb.availability.WatchProviderList
import zechs.zplex.data.model.tmdb.keyword.KeywordResponse
import zechs.zplex.data.model.tmdb.media.MovieResponse
import zechs.zplex.data.model.tmdb.media.TvResponse
import zechs.zplex.data.model.tmdb.search.SearchResponse
import zechs.zplex.data.model.tmdb.season.SeasonResponse
import zechs.zplex.data.remote.OmdbApi
import zechs.zplex.data.remote.TmdbApi
import zechs.zplex.utils.Constants.CACHE_TTL_IN_DAYS
import zechs.zplex.utils.ext.nullIfNAOrElse
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TmdbRepository @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val omdbApi: OmdbApi,
    private val movieDao: MovieDao,
    private val showDao: ShowDao,
    private val apiCacheDao: ApiCacheDao,
    private val gson: Gson
) {

    companion object {
        private const val TAG = "TmdbRepository"
        private const val THIRTY_DAYS_MILLIS = CACHE_TTL_IN_DAYS * 24 * 60 * 60 * 1000L
        private const val ONE_DAY_MILLIS = 24 * 60 * 60 * 1000L
        private const val HOME_FEED_CACHE_MILLIS = 60 * 60 * 1000L
        private const val CACHE_ENABLED = true
    }

    init {
        Log.d(TAG, "Caching is ${if (CACHE_ENABLED) "enabled" else "disabled"}")
    }

    suspend fun upsertMovie(
        movie: Movie
    ) = movieDao.upsertMovie(movie)

    suspend fun fetchMovieById(
        id: Int
    ) = movieDao.getMovieById(id)

    fun observeMovie(
        id: Int
    ) = movieDao.observeMovieById(id)

    suspend fun deleteMovie(
        tmdbId: Int
    ) = movieDao.deleteMovieById(tmdbId)

    fun getLibraryMoviesAsLiveData() = movieDao.getLibraryMoviesAsLiveData()
    fun getWatchlistMoviesAsLiveData() = movieDao.getWatchlistMoviesAsLiveData()
    fun getLibraryMovies() = movieDao.getLibraryMovies()

    suspend fun upsertShow(
        show: Show
    ) = showDao.upsertShow(show)

    suspend fun fetchShowById(
        id: Int
    ) = showDao.getShowById(id)

    fun observeShow(
        id: Int
    ) = showDao.observeShowById(id)

    suspend fun deleteShow(
        tmdbId: Int
    ) = showDao.deleteShowById(tmdbId)

    fun getLibraryShowsAsLiveData() = showDao.getLibraryShowsAsLiveData()
    fun getWatchlistShowsAsLiveData() = showDao.getWatchlistShowsAsLiveData()
    fun getLibraryShows() = showDao.getLibraryShows()


    suspend fun getShow(
        tvId: Int,
        appendToQuery: String? = "credits,recommendations,videos,external_ids"
    ): Response<TvResponse> {
        val cacheKey = "show_${tvId}${if (appendToQuery != null) "_${appendToQuery}" else ""}"
        if (CACHE_ENABLED) {
            val existingCache = apiCacheDao.getCacheById(cacheKey)
            if (existingCache != null && existingCache.expiration >= System.currentTimeMillis()) {
                try {
                    val parsed = parseCache<TvResponse>(existingCache.classType, existingCache.body)
                    Log.d(TAG, "Retrieved cache successfully with key: $cacheKey")
                    return Response.success(parsed)
                } catch (e: Exception) {
                    Log.d(TAG, "Cache deserialization failed: ${e.message}")
                }
            }
        }
        try {
            val tmdbResponse = tmdbApi.getShow(tvId, append_to_response = appendToQuery)
            var show = tmdbResponse.body()

            if (tmdbResponse.isSuccessful && show != null) {
                val expiration = System.currentTimeMillis() + THIRTY_DAYS_MILLIS
                val imdbId = show.external_ids?.get("imdb_id")
                if (!imdbId.isNullOrBlank()) {
                    val omdbResponse = omdbApi.fetchTvById(imdbId)
                    if (omdbResponse.isSuccessful) {
                        val imdbRating = omdbResponse.body()
                            ?.imdbRating
                            ?.nullIfNAOrElse { it.toDoubleOrNull() }

                        if (imdbRating != null) {
                            show = show.copy(
                                vote_average = imdbRating,
                                isImdbRating = true
                            )
                        }
                    }
                }

                apiCacheDao.addCache(
                    ApiCache(
                        id = cacheKey,
                        body = gson.toJson(show),
                        classType = TvResponse::class.java.name,
                        expiration = expiration
                    )
                )
                Log.d(TAG, "Saved cache with key: $cacheKey")

                return Response.success(show)
            }
            return tmdbResponse

        } catch (e: Exception) {
            return Response.error(500, "Exception: ${e.message}".toResponseBody(null))
        }
    }


    suspend fun getMovie(
        movieId: Int,
        appendToQuery: String? = "credits,recommendations,videos"
    ): Response<MovieResponse> {
        val cacheKey = "movie_${movieId}${if (appendToQuery != null) "_${appendToQuery}" else ""}"
        if (CACHE_ENABLED) {
            val existingCache = apiCacheDao.getCacheById(cacheKey)
            if (existingCache != null && existingCache.expiration >= System.currentTimeMillis()) {
                try {
                    val parsed = parseCache<MovieResponse>(
                        existingCache.classType,
                        existingCache.body
                    )
                    Log.d(TAG, "Retrieved cache successfully with key: $cacheKey")
                    return Response.success(parsed)
                } catch (e: Exception) {
                    Log.d(TAG, "Cache deserialization failed: ${e.message}")
                }
            }
        }
        try {
            val tmdbResponse = tmdbApi.getMovie(movieId, append_to_response = appendToQuery)
            var movie = tmdbResponse.body()

            if (tmdbResponse.isSuccessful && movie != null) {
                val expiration = System.currentTimeMillis() + THIRTY_DAYS_MILLIS

                val imdbId = movie.imdb_id
                if (!imdbId.isNullOrBlank()) {
                    val omdbResponse = omdbApi.fetchMovieById(imdbId)
                    if (omdbResponse.isSuccessful) {
                        val imdbRating = omdbResponse.body()
                            ?.imdbRating
                            ?.nullIfNAOrElse { it.toDoubleOrNull() }

                        if (imdbRating != null) {
                            movie = movie.copy(
                                vote_average = imdbRating,
                                isImdbRating = true
                            )
                        }
                    }
                }

                apiCacheDao.addCache(
                    ApiCache(
                        id = cacheKey,
                        body = gson.toJson(movie),
                        classType = MovieResponse::class.java.name,
                        expiration = expiration
                    )
                )
                Log.d(TAG, "Saved cache with key: $cacheKey")
                return Response.success(movie)
            }
            return tmdbResponse
        } catch (e: Exception) {
            return Response.error(500, "Exception: ${e.message}".toResponseBody(null))
        }
    }

    suspend fun getMovieReleaseDates(movieId: Int): Response<MovieReleaseDatesResponse> {
        val cacheKey = "movie_${movieId}_release_dates_FR"
        if (CACHE_ENABLED) {
            val existingCache = apiCacheDao.getCacheById(cacheKey)
            if (existingCache != null && existingCache.expiration >= System.currentTimeMillis()) {
                try {
                    return Response.success(
                        parseCache(existingCache.classType, existingCache.body)
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "Release-date cache deserialization failed: ${e.message}")
                    apiCacheDao.deleteCacheById(cacheKey)
                }
            }
        }

        return try {
            val response = tmdbApi.getMovieReleaseDates(movieId)
            response.body()?.takeIf { response.isSuccessful }?.let { body ->
                apiCacheDao.addCache(
                    ApiCache(
                        id = cacheKey,
                        body = gson.toJson(body),
                        classType = MovieReleaseDatesResponse::class.java.name,
                        expiration = System.currentTimeMillis() + THIRTY_DAYS_MILLIS
                    )
                )
            }
            response
        } catch (e: Exception) {
            Response.error(500, "Exception: ${e.message}".toResponseBody(null))
        }
    }

    suspend fun getMovieWatchProviders(movieId: Int): Response<MovieWatchProvidersResponse> {
        val cacheKey = "movie_${movieId}_watch_providers_FR"
        if (CACHE_ENABLED) {
            val existingCache = apiCacheDao.getCacheById(cacheKey)
            if (existingCache != null && existingCache.expiration >= System.currentTimeMillis()) {
                try {
                    return Response.success(
                        parseCache(existingCache.classType, existingCache.body)
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "Watch-provider cache deserialization failed: ${e.message}")
                    apiCacheDao.deleteCacheById(cacheKey)
                }
            }
        }

        return try {
            val response = tmdbApi.getMovieWatchProviders(movieId)
            response.body()?.takeIf { response.isSuccessful }?.let { body ->
                apiCacheDao.addCache(
                    ApiCache(
                        id = cacheKey,
                        body = gson.toJson(body),
                        classType = MovieWatchProvidersResponse::class.java.name,
                        expiration = System.currentTimeMillis() + ONE_DAY_MILLIS
                    )
                )
            }
            response
        } catch (e: Exception) {
            Response.error(500, "Exception: ${e.message}".toResponseBody(null))
        }
    }

    suspend fun getShowWatchProviders(showId: Int): Response<MovieWatchProvidersResponse> {
        val cacheKey = "tv_${showId}_watch_providers_FR"
        return getWatchProviders(cacheKey) {
            tmdbApi.getShowWatchProviders(showId)
        }
    }

    suspend fun getSeasonWatchProviders(
        showId: Int,
        seasonNumber: Int
    ): Response<MovieWatchProvidersResponse> {
        val cacheKey = "tv_${showId}_season_${seasonNumber}_watch_providers_FR"
        return getWatchProviders(cacheKey) {
            tmdbApi.getSeasonWatchProviders(showId, seasonNumber)
        }
    }

    private suspend fun getWatchProviders(
        cacheKey: String,
        fetch: suspend () -> Response<MovieWatchProvidersResponse>
    ): Response<MovieWatchProvidersResponse> {
        if (CACHE_ENABLED) {
            val existingCache = apiCacheDao.getCacheById(cacheKey)
            if (existingCache != null && existingCache.expiration >= System.currentTimeMillis()) {
                try {
                    return Response.success(
                        parseCache(existingCache.classType, existingCache.body)
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "Watch-provider cache deserialization failed: ${e.message}")
                    apiCacheDao.deleteCacheById(cacheKey)
                }
            }
        }

        return try {
            val response = fetch()
            response.body()?.takeIf { response.isSuccessful }?.let { body ->
                apiCacheDao.addCache(
                    ApiCache(
                        id = cacheKey,
                        body = gson.toJson(body),
                        classType = MovieWatchProvidersResponse::class.java.name,
                        expiration = System.currentTimeMillis() + ONE_DAY_MILLIS
                    )
                )
            }
            response
        } catch (e: Exception) {
            Response.error(500, "Exception: ${e.message}".toResponseBody(null))
        }
    }

    suspend fun getSeason(
        tvId: Int,
        seasonNumber: Int
    ): Response<SeasonResponse> {
        val cacheKey = "${tvId}_season_${seasonNumber}"
        if (CACHE_ENABLED) {
            val existingCache = apiCacheDao.getCacheById(cacheKey)
            if (existingCache != null) {
                if (existingCache.expiration < System.currentTimeMillis()) {
                    apiCacheDao.deleteCacheById(cacheKey)
                    Log.d(TAG, "Deleting cache with key: $cacheKey")
                } else {
                    try {
                        val parsed =
                            parseCache<SeasonResponse>(existingCache.classType, existingCache.body)
                        Log.d(TAG, "Retrieved cache successfully with key: $cacheKey")
                        return Response.success(parsed)
                    } catch (e: Exception) {
                        Log.d(
                            TAG,
                            "Cache deserialization failed (cache will be deleted): " + e.message.toString()
                        )
                        apiCacheDao.deleteCacheById(cacheKey)
                    }
                }
            }
        }
        val season = tmdbApi.getSeason(tvId, seasonNumber)
        if (season.isSuccessful && season.body() != null) {
            val expiration = System.currentTimeMillis() + THIRTY_DAYS_MILLIS
            Log.d(TAG, "Creating cache with key: $cacheKey")
            apiCacheDao.addCache(
                ApiCache(
                    id = cacheKey,
                    body = gson.toJson(season.body()),
                    classType = SeasonResponse::class.java.name,
                    expiration = expiration
                )
            )
        }
        return season
    }

    suspend fun getEpisode(
        tvId: Int,
        seasonNumber: Int,
        episodeNumber: Int
    ) = tmdbApi.getEpisode(tvId, seasonNumber, episodeNumber)

    suspend fun getSearch(
        query: String,
        page: Int
    ) = tmdbApi.getSearch(query = query, page = page)

    suspend fun getCollection(
        collectionId: Int
    ) = tmdbApi.getCollection(collection_id = collectionId)

    suspend fun getTrending(
        timeWindow: String
    ) = cachedHomeFeed("home_trending_$timeWindow") { tmdbApi.getTrending(timeWindow) }

    suspend fun getUpcoming(page: Int) = tmdbApi.getUpcoming(page = page)

    suspend fun getBrowse(
        mediaType: MediaType,
        sortBy: SortBy,
        order: Order,
        page: Int,
        withKeyword: List<TmdbKeyword>?,
        withGenres: Int?,
    ): Response<SearchResponse> {
        val keywords = try {
            withKeyword
                ?.map { keyword -> keyword.id }
                ?.joinToString(separator = ",")
        } catch (e: Exception) {
            Log.d(TAG, e.message ?: "Unable to parse keywords")
            null
        }
        return tmdbApi.getBrowse(
            media_type = mediaType,
            sort_by = "${sortBy.name}.${order.name}",
            page = page,
            with_keywords = keywords,
            with_genres = withGenres,
        )
    }

    suspend fun getInTheatres(
        dateStart: String,
        dateEnd: String
    ) = tmdbApi.getInTheatres(
        release_date_start = dateStart,
        release_date_end = dateEnd
    )

    suspend fun getNowPlaying() = cachedHomeFeed("home_theatres_FR") { tmdbApi.getNowPlaying() }

    suspend fun getStreamingMovies(providerIds: Set<Int> = emptySet()): Response<SearchResponse> {
        val providers = providerIds.toProviderQuery()
        return cachedHomeFeed("home_streaming_FR_movie_${providers.orEmpty()}") {
            tmdbApi.getStreamingMovies(providers = providers)
        }
    }

    suspend fun getStreamingShows(providerIds: Set<Int> = emptySet()): Response<SearchResponse> {
        val providers = providerIds.toProviderQuery()
        return cachedHomeFeed("home_streaming_FR_tv_${providers.orEmpty()}") {
            tmdbApi.getStreamingShows(providers = providers)
        }
    }

    private fun Set<Int>.toProviderQuery(): String? =
        takeIf { it.isNotEmpty() }?.sorted()?.joinToString("|")

    private suspend fun cachedHomeFeed(key: String, fetch: suspend () -> Response<SearchResponse>) =
        Response.success(cachedDiscovery(key, SearchResponse::class.java, HOME_FEED_CACHE_MILLIS, fetch))

    suspend fun getFrenchStreamingProviders(): List<WatchProvider> = coroutineScope {
        val lists = listOf(MediaType.movie, MediaType.tv).map { type ->
            async {
                cachedDiscovery("watch_provider_list_FR_$type", WatchProviderList::class.java) {
                    tmdbApi.getWatchProviderList(type)
                }.results
            }
        }
        lists.flatMap { it.await() }
            .sortedWith(compareBy<WatchProvider> { it.displayPriority }.thenBy { it.providerName })
            .distinctBy { it.providerId }
    }

    suspend fun getDiscoveryGenre(
        genre: DiscoveryGenre,
        type: MediaType,
        page: Int = 1
    ): SearchResponse = cachedDiscovery(
        "discovery_genre_${genre.name}_${type}_$page",
        SearchResponse::class.java
    ) {
        val genreId = if (type == MediaType.movie) genre.movieId else genre.tvId
        val keywords = if (genreId == null) {
            genre.tvKeywords.mapNotNull { name ->
                cachedDiscovery("discovery_keyword_$name", KeywordResponse::class.java) {
                    tmdbApi.searchKeyword(query = name)
                }.results.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
            }.takeIf { it.isNotEmpty() }?.joinToString("|")
        } else null
        if (genreId == null && keywords == null) {
            Response.success(SearchResponse(page, mutableListOf(), 0, 0))
        } else {
            tmdbApi.getBrowse(
                media_type = type,
                sort_by = "popularity.desc",
                page = page,
                with_keywords = keywords,
                with_genres = genreId
            )
        }
    }

    private suspend fun <T : Any> cachedDiscovery(
        key: String,
        type: Class<T>,
        cacheDurationMillis: Long = ONE_DAY_MILLIS,
        fetch: suspend () -> Response<T>
    ): T {
        val cached = apiCacheDao.getCacheById(key)
        if (cached != null && cached.expiration >= System.currentTimeMillis()) {
            runCatching { gson.fromJson(cached.body, type) }.getOrNull()?.let { return it }
        }
        val response = fetch()
        if (!response.isSuccessful) throw HttpException(response)
        val body = checkNotNull(response.body())
        apiCacheDao.addCache(ApiCache(
            id = key,
            body = gson.toJson(body),
            classType = type.name,
            expiration = System.currentTimeMillis() + cacheDurationMillis
        ))
        return body
    }

    suspend fun getShowsFromCompany(
        companyId: Int,
        page: Int
    ): Response<SearchResponse> {
        val cacheKey = "show_company_${companyId}_${page}"
        if (CACHE_ENABLED) {
            val existingCache = apiCacheDao.getCacheById(cacheKey)
            if (existingCache != null) {
                if (existingCache.expiration < System.currentTimeMillis()) {
                    apiCacheDao.deleteCacheById(cacheKey)
                    Log.d(TAG, "Deleting cache with key: $cacheKey")
                } else {
                    try {
                        val parsed = parseCache<SearchResponse>(
                            existingCache.classType, existingCache.body
                        )
                        Log.d(TAG, "Retrieved cache successfully with key: $cacheKey")
                        return Response.success(parsed)
                    } catch (e: Exception) {
                        Log.d(
                            TAG,
                            "Cache deserialization failed (cache will be deleted): " + e.message.toString()
                        )
                        apiCacheDao.deleteCacheById(cacheKey)
                    }
                }
            }
        }
        val company = tmdbApi.getFromCompany(
            media_type = MediaType.tv,
            with_companies = companyId,
            page = page
        )
        if (company.isSuccessful && company.body() != null) {
            val expiration = System.currentTimeMillis() + THIRTY_DAYS_MILLIS
            Log.d(TAG, "Creating cache with key: $cacheKey")
            apiCacheDao.addCache(
                ApiCache(
                    id = cacheKey,
                    body = gson.toJson(company.body()),
                    classType = SearchResponse::class.java.name,
                    expiration = expiration
                )
            )
        }
        return company
    }

    suspend fun getMoviesFromCompany(
        companyId: Int,
        page: Int
    ): Response<SearchResponse> {
        val cacheKey = "movie_company_${companyId}_${page}"
        if (CACHE_ENABLED) {
            val existingCache = apiCacheDao.getCacheById(cacheKey)
            if (existingCache != null) {
                if (existingCache.expiration < System.currentTimeMillis()) {
                    apiCacheDao.deleteCacheById(cacheKey)
                    Log.d(TAG, "Deleting cache with key: $cacheKey")
                } else {
                    try {
                        val parsed = parseCache<SearchResponse>(
                            existingCache.classType,
                            existingCache.body
                        )
                        Log.d(TAG, "Retrieved cache successfully with key: $cacheKey")
                        return Response.success(parsed)
                    } catch (e: Exception) {
                        Log.d(
                            TAG,
                            "Cache deserialization failed (cache will be deleted): " + e.message.toString()
                        )
                        apiCacheDao.deleteCacheById(cacheKey)
                    }
                }
            }
        }
        val company = tmdbApi.getFromCompany(
            media_type = MediaType.movie,
            with_companies = companyId,
            page = page
        )
        if (company.isSuccessful && company.body() != null) {
            val expiration = System.currentTimeMillis() + THIRTY_DAYS_MILLIS
            Log.d(TAG, "Creating cache with key: $cacheKey")
            apiCacheDao.addCache(
                ApiCache(
                    id = cacheKey,
                    body = gson.toJson(company.body()),
                    classType = SearchResponse::class.java.name,
                    expiration = expiration
                )
            )
        }
        return company
    }

    suspend fun getPerson(
        personId: Int
    ) = tmdbApi.getPerson(personId)

    suspend fun searchKeyword(
        query: String
    ) = tmdbApi.searchKeyword(
        query = query
    )

    @Suppress("UNCHECKED_CAST")
    private fun <T> parseCache(classType: String, body: String): T {
        val clazz = Class.forName(classType)
        val type = TypeToken.get(clazz).type
        val parsed = gson.fromJson<Any>(body, type)

        return parsed as T
    }
}
