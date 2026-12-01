package zechs.zplex.data.remote

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import zechs.zplex.data.model.MediaType
import zechs.zplex.data.model.tmdb.collection.CollectionsResponse
import zechs.zplex.data.model.tmdb.availability.MovieReleaseDatesResponse
import zechs.zplex.data.model.tmdb.availability.MovieWatchProvidersResponse
import zechs.zplex.data.model.tmdb.availability.WatchProviderList
import zechs.zplex.data.model.tmdb.entities.Episode
import zechs.zplex.data.model.tmdb.keyword.KeywordResponse
import zechs.zplex.data.model.tmdb.media.MovieResponse
import zechs.zplex.data.model.tmdb.media.TvResponse
import zechs.zplex.data.model.tmdb.person.PersonResponse
import zechs.zplex.data.model.tmdb.search.SearchResponse
import zechs.zplex.data.model.tmdb.season.SeasonResponse
import zechs.zplex.utils.Constants.TMDB_API_KEY
import zechs.zplex.utils.Constants.TMDB_LANGUAGE
import zechs.zplex.utils.Constants.TMDB_REGION

interface TmdbApi {

    @GET("3/tv/{tv_id}")
    suspend fun getShow(
        @Path("tv_id")
        tv_id: Int,
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("append_to_response")
        append_to_response: String?
    ): Response<TvResponse>

    @GET("3/tv/{tv_id}/watch/providers")
    suspend fun getShowWatchProviders(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String = TMDB_API_KEY
    ): Response<MovieWatchProvidersResponse>

    @GET("3/tv/{tv_id}/season/{season_number}")
    suspend fun getSeason(
        @Path("tv_id")
        movies_id: Int,
        @Path("season_number")
        season_number: Int,
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
    ): Response<SeasonResponse>

    @GET("3/tv/{tv_id}/season/{season_number}/watch/providers")
    suspend fun getSeasonWatchProviders(
        @Path("tv_id") tvId: Int,
        @Path("season_number") seasonNumber: Int,
        @Query("api_key") apiKey: String = TMDB_API_KEY
    ): Response<MovieWatchProvidersResponse>

    @GET("3/tv/{tv_id}/season/{season_number}/episode/{episode_number}")
    suspend fun getEpisode(
        @Path("tv_id")
        movies_id: Int,
        @Path("season_number")
        season_number: Int,
        @Path("episode_number")
        episode_number: Int,
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
    ): Response<Episode>

    @GET("3/search/multi")
    suspend fun getSearch(
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("query")
        query: String,
        @Query("page")
        page: Int = 1,
        @Query("include_adult")
        include_adult: Boolean = false
    ): Response<SearchResponse>

    @GET("3/movie/{movie_id}")
    suspend fun getMovie(
        @Path("movie_id")
        movie_id: Int,
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("append_to_response")
        append_to_response: String?
    ): Response<MovieResponse>

    @GET("3/movie/{movie_id}/release_dates")
    suspend fun getMovieReleaseDates(
        @Path("movie_id") movie_id: Int,
        @Query("api_key") api_key: String = TMDB_API_KEY
    ): Response<MovieReleaseDatesResponse>

    @GET("3/movie/{movie_id}/watch/providers")
    suspend fun getMovieWatchProviders(
        @Path("movie_id") movie_id: Int,
        @Query("api_key") api_key: String = TMDB_API_KEY
    ): Response<MovieWatchProvidersResponse>

    @GET("3/collection/{collection_id}")
    suspend fun getCollection(
        @Path("collection_id")
        collection_id: Int,
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE
    ): Response<CollectionsResponse>

    @GET("3/discover/{media_type}")
    suspend fun getBrowse(
        @Path("media_type")
        media_type: MediaType,
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("sort_by")
        sort_by: String,
        @Query("page")
        page: Int,
        @Query("with_keywords")
        with_keywords: String?,
        @Query("with_genres")
        with_genres: Int?,
        @Query("include_adult")
        include_adult: Boolean = false
    ): Response<SearchResponse>


    @GET("3/movie/upcoming")
    suspend fun getUpcoming(
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("page")
        page: Int,
        @Query("region")
        region: String = TMDB_REGION,
    ): Response<SearchResponse>

    @GET("3/discover/movie")
    suspend fun getInTheatres(
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("release_date.gte")
        release_date_start: String,
        @Query("release_date.lte")
        release_date_end: String,
        @Query("with_release_type")
        with_release_type: String = "3|2",
        @Query("region")
        region: String = TMDB_REGION
    ): Response<SearchResponse>


    @GET("3/trending/all/{time_window}")
    suspend fun getTrending(
        @Path("time_window")
        time_window: String,
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE
    ): Response<SearchResponse>

    @GET("3/movie/now_playing")
    suspend fun getNowPlaying(
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("page")
        page: Int = 1,
        @Query("region")
        region: String = TMDB_REGION
    ): Response<SearchResponse>

    @GET("3/discover/movie")
    suspend fun getStreamingMovies(
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("page")
        page: Int = 1,
        @Query("include_adult")
        include_adult: Boolean = false,
        @Query("include_video")
        include_video: Boolean = false,
        @Query("sort_by")
        sort_by: String = "popularity.desc",
        @Query("watch_region")
        watch_region: String = TMDB_REGION,
        @Query("with_watch_monetization_types")
        with_watch_monetization_types: String = "flatrate|free|ads",
        @Query("with_watch_providers")
        providers: String? = null
    ): Response<SearchResponse>

    @GET("3/discover/tv")
    suspend fun getStreamingShows(
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("page")
        page: Int = 1,
        @Query("include_adult")
        include_adult: Boolean = false,
        @Query("sort_by")
        sort_by: String = "popularity.desc",
        @Query("watch_region")
        watch_region: String = TMDB_REGION,
        @Query("with_watch_monetization_types")
        with_watch_monetization_types: String = "flatrate|free|ads",
        @Query("with_watch_providers")
        providers: String? = null
    ): Response<SearchResponse>

    @GET("3/watch/providers/{media_type}")
    suspend fun getWatchProviderList(
        @Path("media_type") mediaType: MediaType,
        @Query("api_key") apiKey: String = TMDB_API_KEY,
        @Query("language") language: String = TMDB_LANGUAGE,
        @Query("watch_region") watchRegion: String = TMDB_REGION
    ): Response<WatchProviderList>

    @GET("3/discover/{media_type}")
    suspend fun getFromCompany(
        @Path("media_type")
        media_type: MediaType,
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("page")
        page: Int = 1,
        @Query("include_adult")
        include_adult: Boolean = false,
        @Query("include_video")
        include_video: Boolean = false,
        @Query("with_companies")
        with_companies: Int
    ): Response<SearchResponse>

    @GET("3/person/{person_id}")
    suspend fun getPerson(
        @Path("person_id")
        person_id: Int,
        @Query("api_key")
        api_key: String = TMDB_API_KEY,
        @Query("language")
        language: String = TMDB_LANGUAGE,
        @Query("append_to_response")
        append_to_response: String = "combined_credits"
    ): Response<PersonResponse>


    @GET("3/search/keyword")
    suspend fun searchKeyword(
        @Query("query")
        query: String,
        @Query("api_key")
        api_key: String = TMDB_API_KEY
    ): Response<KeywordResponse>

}
