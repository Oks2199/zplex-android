package zechs.zplex.ui.casting

import android.content.Context
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val MEDIA_RENDERER = "urn:schemas-upnp-org:device:MediaRenderer:1"
private const val AV_TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:"
private const val MEDIA_LOAD_TIMEOUT_SECONDS = 12L
private val XML_MEDIA_TYPE = "text/xml; charset=utf-8".toMediaType()

internal class DlnaCasting(private val context: Context) {
    private val http = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false)
        .callTimeout(4, TimeUnit.SECONDS)
        .build()

    suspend fun discover(): List<DlnaRenderer> = withContext(Dispatchers.IO) {
        val wifi = context.getSystemService(WifiManager::class.java)
        val lock = wifi?.createMulticastLock("Movynex-SSDP")?.apply { acquire() }
        try {
            val locations = linkedMapOf<HttpUrl, InetAddress>()
            DatagramSocket().use { socket ->
                socket.soTimeout = 400
                val destination = InetAddress.getByName("239.255.255.250")
                val search = (
                    "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                        "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $MEDIA_RENDERER\r\n\r\n"
                    ).toByteArray(Charsets.US_ASCII)
                repeat(2) { socket.send(DatagramPacket(search, search.size, destination, 1900)) }
                val end = SystemClock.elapsedRealtime() + 2_500
                while (SystemClock.elapsedRealtime() < end && locations.size < 24) {
                    coroutineContext.ensureActive()
                    val packet = DatagramPacket(ByteArray(4096), 4096)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val message = String(packet.data, 0, packet.length, Charsets.US_ASCII)
                    if (!message.startsWith("HTTP/1.1 200")) continue
                    val location = message.lineSequence().firstOrNull {
                        it.substringBefore(':').equals("location", ignoreCase = true)
                    }?.substringAfter(':')?.trim()?.toHttpUrlOrNull() ?: continue
                    if (packet.address.isSiteLocalAddress && location.isDeviceUrl(packet.address)) {
                        locations[location] = packet.address
                    }
                }
            }
            coroutineScope {
                locations.map { (location, address) ->
                    async { runCatching { describe(location, address) }.getOrNull() }
                }.awaitAll().filterNotNull().distinctBy { it.id }
            }
        } finally {
            lock?.release()
        }
    }

    private fun describe(location: HttpUrl, address: InetAddress): DlnaRenderer? {
        val doc = http.newCall(Request.Builder().url(location).build()).execute().use { response ->
            if (!response.isSuccessful) return null
            readXml(response.body.byteStream())
        }
        val device = doc.descendants("device").firstOrNull {
            it.value("deviceType").startsWith(MEDIA_RENDERER.substringBeforeLast(':') + ":")
        } ?: return null
        val transport = device.child("serviceList")?.children?.firstOrNull { service ->
            val type = service.value("serviceType")
            type.startsWith(AV_TRANSPORT) && type.removePrefix(AV_TRANSPORT) in listOf("1", "2", "3")
        } ?: return null
        val base = doc.value("URLBase").toHttpUrlOrNull()?.takeIf { it.isDeviceUrl(address) } ?: location
        val control = base.resolve(transport.value("controlURL"))?.takeIf { it.isDeviceUrl(address) }
            ?: return null
        val name = device.value("friendlyName").ifBlank { address.hostAddress.orEmpty() }
        val id = device.value("UDN").ifBlank { control.toString() }
        return DlnaRenderer(id, name, address, control, transport.value("serviceType"), http)
    }
}

private fun HttpUrl.isDeviceUrl(address: InetAddress): Boolean =
    host == address.hostAddress && username.isEmpty() && password.isEmpty()

internal class DlnaRenderer(
    val id: String,
    override val name: String,
    override val address: InetAddress,
    private val controlUrl: HttpUrl,
    private val serviceType: String,
    private val http: OkHttpClient,
) : RemotePlayback {
    private var mediaUrl: String? = null

    override suspend fun start(media: CastMediaRelay, title: String, positionMs: Long) {
        val metadata = """
            <DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/"
                xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">
              <item id="1" parentID="0" restricted="1"><dc:title>${escapeXml(title)}</dc:title>
                <upnp:class>object.item.videoItem</upnp:class>
                <res protocolInfo="http-get:*:${escapeXml(media.mimeType)}:*">${escapeXml(media.url)}</res>
              </item>
            </DIDL-Lite>
        """.trimIndent()
        mediaUrl = media.url
        action("SetAVTransportURI", "CurrentURI" to media.url, "CurrentURIMetaData" to metadata)
        play()
        // Play can return while the receiver is still opening the stream.
        while (transportState() != "PLAYING") delay(250)
        if (positionMs > 0) {
            var failure: IOException? = null
            for (attempt in 1..3) {
                delay(500)
                try {
                    seek(positionMs)
                    failure = null
                    break
                } catch (error: IOException) {
                    failure = error
                }
            }
            failure?.let { throw CastSeekException(it) }
        }
    }

    override suspend fun play() { action("Play", "Speed" to "1") }
    override suspend fun pause() { action("Pause") }
    override suspend fun seek(positionMs: Long) {
        val seconds = positionMs.coerceAtLeast(0) / 1000
        val time = String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
        action("Seek", "Unit" to "REL_TIME", "Target" to time)
    }
    override suspend fun stop() {
        val uri = mediaUrl ?: return
        mediaUrl = null
        val info = action("GetMediaInfo")
        val currentUri = info.descendants("CurrentURI").firstOrNull()?.text
        if (currentUri == uri) action("Stop")
    }

    override suspend fun state(): RemotePlaybackState {
        val state = transportState()
        val position = action("GetPositionInfo")
        val trackUri = position.descendants("TrackURI").firstOrNull()?.text.orEmpty()
        if (trackUri.isNotEmpty() && trackUri != "NOT_IMPLEMENTED" && trackUri != mediaUrl) {
            throw IOException("The receiver changed media")
        }
        return RemotePlaybackState(
            parseDlnaTime(position.descendants("RelTime").firstOrNull()?.text.orEmpty()),
            parseDlnaTime(position.descendants("TrackDuration").firstOrNull()?.text.orEmpty()),
            state == "PLAYING" || state == "TRANSITIONING",
            state == "STOPPED" || state == "NO_MEDIA_PRESENT"
        )
    }

    private suspend fun transportState(): String {
        val info = action("GetTransportInfo")
        if (info.descendants("CurrentTransportStatus").firstOrNull()?.text == "ERROR_OCCURRED") {
            throw IOException("The receiver reported a playback error")
        }
        return info.descendants("CurrentTransportState").firstOrNull()?.text.orEmpty()
    }

    private suspend fun action(name: String, vararg args: Pair<String, String>): XmlNode =
        withContext(Dispatchers.IO) {
            val xml = buildString {
                append("""<?xml version="1.0" encoding="utf-8"?>""")
                append("""<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>""")
                append("""<u:$name xmlns:u="$serviceType"><InstanceID>0</InstanceID>""")
                args.forEach { (key, value) -> append("<$key>${escapeXml(value)}</$key>") }
                append("</u:$name></s:Body></s:Envelope>")
            }
            val request = Request.Builder().url(controlUrl)
                .header("SOAPACTION", "\"$serviceType#$name\"")
                .post(xml.toRequestBody(XML_MEDIA_TYPE)).build()
            val call = http.newCall(request)
            if (name == "SetAVTransportURI") {
                // Some renderers fetch the media headers before acknowledging this command.
                call.timeout().timeout(MEDIA_LOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            }
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("UPnP $name failed (${response.code})")
                readXml(response.body.byteStream())
            }
        }
}

internal class CastSeekException(cause: Throwable) : IOException(cause)

internal fun parseDlnaTime(value: String): Long {
    val parts = value.trim().split(':')
    if (parts.size != 3) return 0
    val hours = parts[0].toLongOrNull()?.takeIf { it in 0..9999 } ?: return 0
    val minutes = parts[1].toLongOrNull()?.takeIf { it in 0..59 } ?: return 0
    val seconds = parts[2].toDoubleOrNull()?.takeIf { it >= 0 && it < 60 } ?: return 0
    return (hours * 3600 + minutes * 60) * 1000 + (seconds * 1000).toLong()
}

private fun escapeXml(text: String): String = android.text.TextUtils.htmlEncode(text)

private data class XmlNode(
    val name: String,
    val children: MutableList<XmlNode> = mutableListOf(),
    val content: StringBuilder = StringBuilder(),
) {
    val text: String get() = content.toString().trim()
    fun child(name: String): XmlNode? = children.firstOrNull { it.name == name }
    fun value(name: String): String = child(name)?.text.orEmpty()
    fun descendants(name: String): Sequence<XmlNode> =
        children.asSequence().flatMap { if (it.name == name) sequenceOf(it) + it.descendants(name) else it.descendants(name) }
}

private fun readXml(stream: InputStream): XmlNode {
    val document = ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (true) {
        val count = stream.read(buffer)
        if (count == -1) break
        if (document.size() + count > 131_072) throw IOException("UPnP document too large")
        document.write(buffer, 0, count)
    }
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setInput(document.toByteArray().inputStream(), null)
    val root = XmlNode("")
    val stack = ArrayDeque<XmlNode>().apply { add(root) }
    while (true) {
        when (parser.nextToken()) {
            XmlPullParser.DOCDECL -> throw IOException("Unexpected XML document type")
            XmlPullParser.START_TAG -> {
                if (stack.size >= 24) throw IOException("UPnP document too deep")
                val node = XmlNode(parser.name)
                stack.last().children.add(node)
                stack.addLast(node)
            }
            XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> stack.last().content.append(parser.text)
            XmlPullParser.END_TAG -> stack.removeLast()
            XmlPullParser.END_DOCUMENT -> return root.children.singleOrNull() ?: throw IOException("Invalid UPnP response")
        }
    }
}
