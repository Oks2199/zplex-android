package zechs.zplex.ui.shared_viewmodels

import androidx.annotation.Keep
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import zechs.zplex.ui.player.PlaybackItem

@Keep
data class ShowEpisode(
    val tmdbId: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val playback: PlaybackItem? = null,
)

class EpisodeViewModel : ViewModel() {

    private val _showEpisode = MutableLiveData<ShowEpisode>()
    val showEpisode: LiveData<ShowEpisode> get() = _showEpisode

    fun setShowEpisode(
        tmdbId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
        playback: PlaybackItem? = null,
    ) {
        val update = ShowEpisode(tmdbId, seasonNumber, episodeNumber, playback)
        val current = _showEpisode.value
        if (current?.tmdbId == tmdbId && current.seasonNumber == seasonNumber &&
            current.episodeNumber == episodeNumber && current.playback === playback
        ) return
        _showEpisode.value = update
    }
}
