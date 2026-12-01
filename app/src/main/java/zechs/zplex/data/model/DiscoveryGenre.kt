package zechs.zplex.data.model

import androidx.annotation.StringRes
import zechs.zplex.R

enum class DiscoveryGenre(
    @StringRes val label: Int,
    val movieId: Int,
    val tvId: Int? = null,
    val tvKeywords: List<String> = emptyList()
) {
    ACTION(R.string.genre_action, 28, 10759),
    ADVENTURE(R.string.genre_adventure, 12, 10759),
    COMEDY(R.string.genre_comedy, 35, 35),
    SCIENCE_FICTION(R.string.genre_science_fiction, 878, 10765),
    THRILLER(R.string.genre_thriller, 53, tvKeywords = listOf("thriller", "psychological thriller")),
    CRIME(R.string.discovery_crime, 80, 80),
    HORROR(R.string.genre_horror, 27, tvKeywords = listOf("horror", "supernatural horror")),
    ANIMATION(R.string.genre_animation, 16, 16),
    DRAMA(R.string.genre_drama, 18, 18),
    FANTASY(R.string.genre_fantasy, 14, 10765),
    ROMANCE(R.string.genre_romance, 10749, tvKeywords = listOf("romance")),
    DOCUMENTARY(R.string.genre_documentary, 99, 99),
    HISTORY(R.string.discovery_history, 36, tvKeywords = listOf("historical", "historical drama")),
    WAR(R.string.genre_war, 10752, 10768),
    WESTERN(R.string.genre_western, 37, 37),
    FAMILY(R.string.genre_family, 10751, 10751);

    companion object {
        val homeGenres = listOf(
            ACTION, ADVENTURE, COMEDY, SCIENCE_FICTION, THRILLER, CRIME, HORROR, ANIMATION
        )
    }
}
