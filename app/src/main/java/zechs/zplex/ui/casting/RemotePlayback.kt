package zechs.zplex.ui.casting

import java.net.InetAddress

internal data class RemotePlaybackState(
    val positionMs: Long,
    val durationMs: Long,
    val playing: Boolean,
    val finished: Boolean = false,
)

internal interface RemotePlayback {
    val name: String
    val address: InetAddress
    suspend fun start(media: CastMediaRelay, title: String, positionMs: Long)
    suspend fun play()
    suspend fun pause()
    suspend fun seek(positionMs: Long)
    suspend fun state(): RemotePlaybackState
    suspend fun stop()
}
