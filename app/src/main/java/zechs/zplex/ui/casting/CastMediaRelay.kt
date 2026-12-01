package zechs.zplex.ui.casting

import android.webkit.MimeTypeMap
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import zechs.zplex.data.repository.DriveRepository
import zechs.zplex.ui.player.PlaybackItem
import zechs.zplex.utils.Constants.DRIVE_API
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.FilterInputStream
import java.io.InputStream
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

internal class CastMediaRelay private constructor(
    private val address: InetAddress,
    private val device: InetAddress,
    private val size: Long,
    val mimeType: String,
    private val localFile: File?,
    private val driveRequest: Request?,
    private val client: OkHttpClient,
) : NanoHTTPD(address.hostAddress, 0), Closeable {

    private val path = "/video/${UUID.randomUUID()}"
    val url: String get() = "http://${address.hostAddress}:$listeningPort$path"
    private val calls = mutableSetOf<okhttp3.Call>()
    private var closed = false

    init {
        setServerSocketFactory(::CastServerSocket)
    }

    override fun serve(session: IHTTPSession): Response {
        if (session.uri != path || session.remoteIpAddress != device.hostAddress) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "")
        }
        if (session.method == Method.OPTIONS) return response(Response.Status.OK, null, 0)
        if (session.method != Method.GET && session.method != Method.HEAD) {
            return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "")
        }

        val rangeHeader = session.headers["range"]
        val range = if (rangeHeader == null) 0L until size else parseMediaRange(rangeHeader, size)
        if (range == null) {
            return response(Response.Status.RANGE_NOT_SATISFIABLE, null, 0)
                .apply { addHeader("Content-Range", "bytes */$size") }
        }
        val length = range.last - range.first + 1
        val status = if (rangeHeader == null) Response.Status.OK else Response.Status.PARTIAL_CONTENT
        val stream = if (session.method == Method.HEAD) null else try {
            openStream(range, rangeHeader != null)
        } catch (_: IOException) {
            return response(Response.Status.SERVICE_UNAVAILABLE, null, 0)
        }
        return response(status, stream, length).apply {
            if (rangeHeader != null) {
                addHeader("Content-Range", "bytes ${range.first}-${range.last}/$size")
            }
        }
    }

    private fun openStream(range: LongRange, partial: Boolean): InputStream {
        if (localFile != null) {
            val input = FileInputStream(localFile)
            try {
                input.channel.position(range.first)
                return input
            } catch (error: IOException) {
                input.close()
                throw error
            }
        }
        val request = checkNotNull(driveRequest).newBuilder().apply {
            if (partial) header("Range", "bytes=${range.first}-${range.last}")
        }.build()
        val call = client.newCall(request)
        synchronized(calls) {
            if (closed) throw IOException("Cast ended")
            calls.add(call)
        }
        try {
            val upstream = call.execute()
            val body = upstream.body
            if (upstream.code != (if (partial) 206 else 200)) {
                upstream.close()
                throw IOException("Drive did not provide the requested stream")
            }
            return object : FilterInputStream(body.byteStream()) {
                override fun close() {
                    try {
                        upstream.close()
                    } finally {
                        synchronized(calls) { calls.remove(call) }
                    }
                }
            }
        } catch (error: IOException) {
            synchronized(calls) { calls.remove(call) }
            throw error
        }
    }

    private fun response(
        status: Response.Status,
        stream: InputStream?,
        length: Long,
    ): Response = newFixedLengthResponse(status, mimeType, stream ?: ByteArrayInputStream(byteArrayOf()), length)
        .apply {
            addHeader("Accept-Ranges", "bytes")
            addHeader("Cache-Control", "no-store")
            addHeader("Access-Control-Allow-Origin", "*")
            addHeader("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
            addHeader("Access-Control-Allow-Headers", "Range")
            addHeader("Access-Control-Expose-Headers", "Accept-Ranges, Content-Length, Content-Range")
            addHeader("transferMode.dlna.org", "Streaming")
            setGzipEncoding(false)
        }

    override fun close() {
        synchronized(calls) {
            closed = true
            calls.forEach { it.cancel() }
            calls.clear()
        }
        stop()
    }

    suspend fun startServing() = withContext(Dispatchers.IO) { start(SOCKET_READ_TIMEOUT, true) }

    companion object {
        suspend fun prepare(
            item: PlaybackItem,
            token: String,
            device: InetAddress,
            drive: DriveRepository,
            client: OkHttpClient,
        ): CastMediaRelay = withContext(Dispatchers.IO) {
            val address = DatagramSocket().use { socket ->
                socket.connect(device, 9)
                socket.localAddress
            }
            require(!address.isAnyLocalAddress && !address.isLoopbackAddress && address is java.net.Inet4Address)
            val localFile = if (item.offline) File(item.fileId).also { require(it.isFile) } else null
            val metadata = if (localFile == null) drive.getFile(item.fileId, token) else null
            val size = localFile?.length() ?: metadata?.size?.toLongOrNull() ?: 0L
            require(size > 0)
            val extension = (localFile?.name ?: metadata?.name.orEmpty()).substringAfterLast('.', "")
                .lowercase(java.util.Locale.ROOT)
            val mimeType = when (extension) {
                "mkv" -> "video/x-matroska"
                "mp4", "m4v" -> "video/mp4"
                else -> metadata?.mimeType?.takeIf { it.startsWith("video/") }
                    ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
                    ?: "application/octet-stream"
            }
            val request = if (localFile == null) {
                val url = "$DRIVE_API/files".toHttpUrl().newBuilder()
                    .addPathSegment(item.fileId)
                    .addQueryParameter("supportsAllDrives", "true")
                    .addQueryParameter("alt", "media")
                    .build()
                Request.Builder().url(url).header("Authorization", "Bearer $token").build()
            } else null
            CastMediaRelay(address, device, size, mimeType, localFile, request, client)
        }
    }
}

private class CastServerSocket : ServerSocket() {
    override fun accept(): Socket {
        val client = object : Socket() {
            override fun getInetAddress(): InetAddress? {
                val peer = super.getInetAddress() ?: return null
                // NanoHTTPD asks for the hostname before serving the request. The relay only needs the IP.
                return InetAddress.getByAddress(peer.hostAddress, peer.address)
            }
        }
        implAccept(client)
        return client
    }
}

private val byteRangePattern = Regex("bytes=(\\d*)-(\\d*)")

internal fun parseMediaRange(header: String, size: Long): LongRange? {
    if (size <= 0) return null
    val (first, last) = byteRangePattern.matchEntire(header.trim())?.destructured ?: return null
    if (first.isEmpty()) {
        val suffix = last.toLongOrNull()?.takeIf { it > 0 } ?: return null
        return (size - suffix).coerceAtLeast(0) until size
    }
    val start = first.toLongOrNull()?.takeIf { it < size } ?: return null
    val end = if (last.isEmpty()) size - 1 else last.toLongOrNull()?.coerceAtMost(size - 1) ?: return null
    return (start..end).takeUnless { it.isEmpty() }
}
