package zechs.zplex.ui.casting

import android.content.Context
import androidx.annotation.Keep
import androidx.core.content.ContextCompat
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.PendingResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.InetAddress
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Keep
class MovynexCastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
        .setResumeSavedSession(false)
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

internal suspend fun loadGoogleCast(context: Context): CastContext? {
    if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) {
        return null
    }
    return suspendCancellableCoroutine { continuation ->
        CastContext.getSharedInstance(context.applicationContext, ContextCompat.getMainExecutor(context))
            .addOnCompleteListener { task ->
                if (continuation.isActive) continuation.resume(if (task.isSuccessful) task.result else null)
            }
    }
}

internal suspend fun connectGoogleCast(castContext: CastContext, route: MediaRouter.RouteInfo): RemotePlayback {
    val manager = castContext.sessionManager
    val device = CastDevice.getFromBundle(route.extras) ?: throw IOException("Missing Cast device")
    val address = device.inetAddress ?: throw IOException("Missing Cast address")
    route.select()
    try {
        val client = withTimeout(15_000) {
            while (true) {
                val session = manager.currentCastSession
                val remote = session?.remoteMediaClient
                if (session?.isConnected == true && session.castDevice?.deviceId == device.deviceId && remote != null) {
                    return@withTimeout remote
                }
                delay(150)
            }
            @Suppress("UNREACHABLE_CODE")
            error("Cast session unavailable")
        }
        return GoogleRemotePlayback(castContext, route.name, address, client)
    } catch (error: Exception) {
        if (manager.currentCastSession?.castDevice?.deviceId == device.deviceId) {
            manager.endCurrentSession(true)
        }
        throw error
    }
}

private class GoogleRemotePlayback(
    private val castContext: CastContext,
    override val name: String,
    override val address: InetAddress,
    private val client: RemoteMediaClient,
) : RemotePlayback {
    override suspend fun start(media: CastMediaRelay, title: String, positionMs: Long) {
        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_GENERIC).apply {
            putString(MediaMetadata.KEY_TITLE, title)
        }
        val item = MediaInfo.Builder(media.url)
            .setContentType(media.mimeType)
            .setMetadata(metadata)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .build()
        client.load(
            MediaLoadRequestData.Builder().setMediaInfo(item).setCurrentTime(positionMs)
                .setAutoplay(true).build()
        ).awaitSuccess()
    }

    override suspend fun play() { client.play().awaitSuccess() }
    override suspend fun pause() { client.pause().awaitSuccess() }
    override suspend fun seek(positionMs: Long) {
        client.seek(MediaSeekOptions.Builder().setPosition(positionMs).build()).awaitSuccess()
    }

    override suspend fun state(): RemotePlaybackState {
        val session = castContext.sessionManager.currentCastSession
        if (session?.isConnected != true || session.remoteMediaClient != client) {
            throw IOException("Cast session ended")
        }
        return RemotePlaybackState(
            positionMs = client.approximateStreamPosition,
            durationMs = client.streamDuration,
            playing = client.isPlaying || client.isBuffering,
            finished = client.playerState == MediaStatus.PLAYER_STATE_IDLE,
        )
    }

    override suspend fun stop() {
        if (castContext.sessionManager.currentCastSession?.remoteMediaClient == client) {
            castContext.sessionManager.endCurrentSession(true)
        }
    }
}

private suspend fun PendingResult<RemoteMediaClient.MediaChannelResult>.awaitSuccess() =
    suspendCancellableCoroutine<Unit> { continuation ->
        continuation.invokeOnCancellation { cancel() }
        setResultCallback { result ->
            if (continuation.isActive) {
                if (result.status.isSuccess) continuation.resume(Unit)
                else continuation.resumeWithException(IOException("Cast command failed (${result.status.statusCode})"))
            }
        }
    }
