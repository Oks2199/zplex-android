package zechs.zplex.ui.home.adapter

import zechs.zplex.data.model.DiscoveryGenre
import zechs.zplex.data.model.tmdb.entities.Media
import zechs.zplex.ui.home.adapter.watched.WatchedDataModel

interface HomeClickListener {

    fun onClickMedia(media: Media)
    fun onClickWatched(watched: WatchedDataModel)
    fun onLongClickWatched(watched: WatchedDataModel)
    fun onOpenGenre(genre: DiscoveryGenre)
    fun onJumpToGenre(genre: DiscoveryGenre)
    fun onOpenAllGenres()
    fun onChoosePlatforms()
}
