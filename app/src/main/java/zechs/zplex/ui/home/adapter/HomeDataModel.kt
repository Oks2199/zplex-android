package zechs.zplex.ui.home.adapter

import androidx.annotation.Keep
import zechs.zplex.data.model.DiscoveryGenre
import zechs.zplex.ui.home.adapter.watched.WatchedDataModel
import zechs.zplex.ui.shared_adapters.banner.BannerItem

typealias tmdbMedia = zechs.zplex.data.model.tmdb.entities.Media

sealed class HomeDataModel {

    enum class Section(val genre: DiscoveryGenre? = null) {
        CONTINUE_WATCHING,
        DRIVE,
        WATCHLIST,
        TRENDING,
        THEATRES,
        STREAMING,
        MY_PLATFORMS,
        ACTION(DiscoveryGenre.ACTION),
        ADVENTURE(DiscoveryGenre.ADVENTURE),
        COMEDY(DiscoveryGenre.COMEDY),
        SCIENCE_FICTION(DiscoveryGenre.SCIENCE_FICTION),
        THRILLER(DiscoveryGenre.THRILLER),
        CRIME(DiscoveryGenre.CRIME),
        HORROR(DiscoveryGenre.HORROR),
        ANIMATION(DiscoveryGenre.ANIMATION);

        val hasHeadingAction: Boolean get() = genre != null || this == MY_PLATFORMS
    }

    enum class ActionKind { GENRE_SHORTCUTS, ALL_GENRES, PLATFORMS }

    @Keep
    data class Header(
        val section: Section,
        val heading: String,
        val subtitle: String? = null
    ) : HomeDataModel()

    @Keep
    data class Attribution(
        val section: Section,
        val text: String
    ) : HomeDataModel()

    @Keep
    data class DiscoveryTitle(
        val text: String
    ) : HomeDataModel()

    data class Actions(
        val kind: ActionKind,
        val genres: List<DiscoveryGenre> = emptyList()
    ) : HomeDataModel()

    @Keep
    data class Media(
        val section: Section,
        val media: List<tmdbMedia>,
        val watchedMovieIds: Set<Int> = emptySet()
    ) : HomeDataModel()

    @Keep
    data class Banner(
        val banners: List<BannerItem>
    ) : HomeDataModel()

    @Keep
    data class Watched(
        val section: Section = Section.CONTINUE_WATCHING,
        val watched: List<WatchedDataModel>
    ) : HomeDataModel()

}
