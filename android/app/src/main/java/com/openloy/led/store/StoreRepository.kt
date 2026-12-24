package com.openloy.led.store

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Movie
import com.openloy.led.protocol.Gif89Encoder
import com.openloy.led.ui.LedBorderStyle
import com.openloy.led.ui.LedEffectModifier
import com.openloy.led.ui.MediaUtils
import com.openloy.led.ui.PixelLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class StoreItem(
    val id: String,
    val title: String,
    val category: String,
    val width: Int,
    val height: Int,
    val badge: String,
    val url: String,
    val author: String = "",
    val version: Int = 1,
    val minWidth: Int = 16,
    val minHeight: Int = if (height >= 32) 32 else 16,
    val capCompatible: Boolean = height <= 16
) {
    fun isCompatibleWith(panelW: Int, panelH: Int): Boolean {
        if (panelH < 32 && !capCompatible) return false
        return panelW >= minWidth && panelH >= minHeight
    }
}

class StoreRepository(private val context: Context) {

    companion object {
        const val DEFAULT_CATALOG_URL =
            "https://raw.githubusercontent.com/MiguelDLM/orfanik/main/store/catalog.json"
        private const val CATALOG_API_URL =
            "https://api.github.com/repos/MiguelDLM/orfanik/contents/store/catalog.json"
        private const val DEFAULT_BASE_URL =
            "https://raw.githubusercontent.com/MiguelDLM/orfanik/main/store/"
        private const val CATALOG_TTL_MS = 30 * 1000L

        fun parseCatalogJson(jsonText: String): List<StoreItem> {
            val baseUrl = (extractJsonString(jsonText, "baseUrl") ?: DEFAULT_BASE_URL).let {
                if (it.endsWith("/")) it else "$it/"
            }
            val itemsBlock = extractItemsArray(jsonText) ?: return emptyList()
            val out = mutableListOf<StoreItem>()
            for (objText in splitJsonObjects(itemsBlock)) {
                val id = extractJsonString(objText, "id")?.trim().orEmpty()
                val title = extractJsonString(objText, "title")?.trim().orEmpty().ifEmpty { id }
                val path = extractJsonString(objText, "path")?.trim().orEmpty()
                if (id.isEmpty() || path.isEmpty()) continue
                val fullUrl = if (path.startsWith("http://") || path.startsWith("https://")) {
                    path
                } else {
                    baseUrl + path.trimStart('/')
                }
                val itemW = (extractJsonInt(objText, "width") ?: 32).coerceAtLeast(1)
                val itemH = (extractJsonInt(objText, "height") ?: 16).coerceAtLeast(1)
                val minW = (extractJsonInt(objText, "minWidth") ?: 16).coerceAtLeast(1)
                val minH = (extractJsonInt(objText, "minHeight") ?: if (itemH >= 32) 32 else 16).coerceAtLeast(1)
                val capCompat = extractJsonBoolean(objText, "capCompatible") ?: (itemH <= 16)
                out.add(
                    StoreItem(
                        id = id,
                        title = title,
                        category = extractJsonString(objText, "category") ?: "General",
                        width = itemW,
                        height = itemH,
                        badge = extractJsonString(objText, "badge") ?: "✨",
                        url = fullUrl,
                        author = extractJsonString(objText, "author") ?: "",
                        version = (extractJsonInt(objText, "v") ?: 1).coerceAtLeast(1),
                        minWidth = minW,
                        minHeight = minH,
                        capCompatible = capCompat
                    )
                )
            }
            return out
        }

        private fun extractItemsArray(json: String): String? {
            val keyIdx = json.indexOf("\"items\"")
            if (keyIdx < 0) return null
            val start = json.indexOf('[', keyIdx)
            if (start < 0) return null
            var depth = 0
            var inStr = false
            var esc = false
            for (i in start until json.length) {
                val c = json[i]
                if (esc) { esc = false; continue }
                if (c == '\\' && inStr) { esc = true; continue }
                if (c == '"') { inStr = !inStr; continue }
                if (!inStr) {
                    if (c == '[') depth++
                    else if (c == ']') {
                        depth--
                        if (depth == 0) return json.substring(start + 1, i)
                    }
                }
            }
            return null
        }

        private fun splitJsonObjects(arrayContent: String): List<String> {
            val result = mutableListOf<String>()
            var depth = 0
            var start = -1
            var inStr = false
            var esc = false
            for (i in arrayContent.indices) {
                val c = arrayContent[i]
                if (esc) { esc = false; continue }
                if (c == '\\' && inStr) { esc = true; continue }
                if (c == '"') { inStr = !inStr; continue }
                if (!inStr) {
                    if (c == '{') {
                        if (depth == 0) start = i
                        depth++
                    } else if (c == '}') {
                        depth--
                        if (depth == 0 && start >= 0) {
                            result.add(arrayContent.substring(start, i + 1))
                            start = -1
                        }
                    }
                }
            }
            return result
        }

        private fun extractJsonString(obj: String, key: String): String? {
            val m = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").find(obj)
                ?: return null
            return m.groupValues[1]
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\/", "/")
        }

        private fun extractJsonInt(obj: String, key: String): Int? {
            val m = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(\\d+)").find(obj) ?: return null
            return m.groupValues[1].toIntOrNull()
        }

        private fun extractJsonBoolean(obj: String, key: String): Boolean? {
            val m = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(true|false)", RegexOption.IGNORE_CASE).find(obj)
                ?: return null
            return m.groupValues[1].equals("true", ignoreCase = true)
        }

        fun gifDimensions(gifBytes: ByteArray): Pair<Int, Int>? {
            if (gifBytes.size < 10) return null
            val header = String(gifBytes, 0, 3, Charsets.US_ASCII)
            if (header != "GIF") return null
            val w = (gifBytes[6].toInt() and 0xFF) or ((gifBytes[7].toInt() and 0xFF) shl 8)
            val h = (gifBytes[8].toInt() and 0xFF) or ((gifBytes[9].toInt() and 0xFF) shl 8)
            return if (w > 0 && h > 0) w to h else null
        }
    }

    private val cacheDir: File by lazy {
        File(context.filesDir, "store_cache").apply { mkdirs() }
    }
    private val gifsDir: File by lazy {
        File(cacheDir, "gifs").apply { mkdirs() }
    }
    private val catalogCacheFile: File by lazy { File(cacheDir, "catalog.json") }
    private val catalogEtagFile: File by lazy { File(cacheDir, "catalog.etag") }

    fun cachedIds(): Set<String> =
        gifsDir.listFiles()?.filter { it.extension == "gif" }?.map { it.nameWithoutExtension }?.toSet() ?: emptySet()

    fun isItemFreshlyCached(item: StoreItem): Boolean {
        val safe = sanitizeId(item.id)
        val gif = File(gifsDir, "$safe.gif")
        if (!gif.exists() || gif.length() <= 10) return false
        val ver = File(gifsDir, "$safe.ver")
        val savedVer = if (ver.exists()) ver.readText().trim().toIntOrNull() ?: 1 else 1
        return savedVer == item.version
    }

    fun cachedIdsFor(items: List<StoreItem>): Set<String> =
        items.filter { isItemFreshlyCached(it) }.map { it.id }.toSet()

    fun getCachedGif(id: String): ByteArray? {
        val f = File(gifsDir, "${sanitizeId(id)}.gif")
        return if (f.exists() && f.length() > 10) f.readBytes() else null
    }

    suspend fun fetchCatalog(forceRefresh: Boolean = false): Result<List<StoreItem>> = withContext(Dispatchers.IO) {
        val cacheFresh = catalogCacheFile.exists() &&
            (System.currentTimeMillis() - catalogCacheFile.lastModified() < CATALOG_TTL_MS)

        if (!forceRefresh && cacheFresh) {
            runCatching { parseCatalogJson(catalogCacheFile.readText()) }.let {
                if (it.isSuccess && it.getOrNull()?.isNotEmpty() == true) return@withContext it
            }
        }

        val networkResult = runCatching {
            val etag = if (catalogCacheFile.exists() && catalogEtagFile.exists()) {
                catalogEtagFile.readText().trim().takeIf { it.isNotEmpty() }
            } else null

            val apiRes = httpGetWithEtag(CATALOG_API_URL, etag)
            val text = when {
                apiRes.notModified && catalogCacheFile.exists() -> {
                    catalogCacheFile.setLastModified(System.currentTimeMillis())
                    catalogCacheFile.readText()
                }
                apiRes.body != null -> {
                    val bodyStr = apiRes.body.toString(Charsets.UTF_8)
                    catalogCacheFile.writeText(bodyStr)
                    apiRes.etag?.let { catalogEtagFile.writeText(it) }
                    bodyStr
                }
                else -> {
                    val fallbackUrl = "${DEFAULT_CATALOG_URL}?cb=${System.currentTimeMillis()}"
                    val bodyStr = httpGetBytes(fallbackUrl).toString(Charsets.UTF_8)
                    catalogCacheFile.writeText(bodyStr)
                    bodyStr
                }
            }
            parseCatalogJson(text)
        }
        if (networkResult.isSuccess) return@withContext networkResult

        if (catalogCacheFile.exists()) {
            val fallback = runCatching { parseCatalogJson(catalogCacheFile.readText()) }
            if (fallback.isSuccess) return@withContext fallback
        }
        networkResult
    }

    suspend fun downloadGif(item: StoreItem): Result<ByteArray> = withContext(Dispatchers.IO) {
        val safe = sanitizeId(item.id)
        val local = File(gifsDir, "$safe.gif")
        val verFile = File(gifsDir, "$safe.ver")
        if (isItemFreshlyCached(item)) {
            return@withContext Result.success(local.readBytes())
        }
        runCatching {
            val sep = if ('?' in item.url) '&' else '?'
            val url = "${item.url}${sep}v=${item.version}"
            val bytes = httpGetBytes(url)
            require(gifDimensions(bytes) != null) { "Archivo GIF inválido" }
            local.writeBytes(bytes)
            verFile.writeText(item.version.toString())
            bytes
        }
    }

    @Suppress("DEPRECATION")
    fun decodeGifFrames(gifBytes: ByteArray, targetW: Int, targetH: Int): List<IntArray> {
        val movie = Movie.decodeByteArray(gifBytes, 0, gifBytes.size) ?: return emptyList()
        val mw = movie.width().coerceAtLeast(1)
        val mh = movie.height().coerceAtLeast(1)
        val duration = movie.duration().coerceAtLeast(100)
        val stepMs = (duration / 12).coerceIn(70, 180)
        val frameTimes = (0 until duration step stepMs).take(24).ifEmpty { listOf(0) }

        val srcBmp = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(srcBmp)
        val frames = frameTimes.map { t ->
            canvas.drawColor(Color.BLACK)
            movie.setTime(t)
            movie.draw(canvas, 0f, 0f)
            val scaled = MediaUtils.scaleCenterFit(srcBmp, targetW, targetH)
            MediaUtils.bitmapToRgbArray(scaled)
        }
        srcBmp.recycle()
        return frames
    }

    @Suppress("DEPRECATION")
    fun prepareGifForPanel(
        gifBytes: ByteArray,
        targetW: Int,
        targetH: Int,
        effect: LedEffectModifier = LedEffectModifier.NONE,
        border: LedBorderStyle = LedBorderStyle.NONE
    ): ByteArray {
        val dims = gifDimensions(gifBytes)
        if (dims != null && dims.first == targetW && dims.second == targetH &&
            effect == LedEffectModifier.NONE && border == LedBorderStyle.NONE
        ) {
            return gifBytes
        }

        val movie = Movie.decodeByteArray(gifBytes, 0, gifBytes.size)
            ?: return gifBytes
        val mw = movie.width().coerceAtLeast(1)
        val mh = movie.height().coerceAtLeast(1)
        val duration = movie.duration().coerceAtLeast(100)
        val stepMs = (duration / 12).coerceIn(70, 180)
        val frameTimes = (0 until duration step stepMs).take(24).ifEmpty { listOf(0) }

        val srcBmp = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(srcBmp)

        val frames = frameTimes.mapIndexed { idx, t ->
            canvas.drawColor(Color.BLACK)
            movie.setTime(t)
            movie.draw(canvas, 0f, 0f)
            val scaled = MediaUtils.scaleCenterFit(srcBmp, targetW, targetH)
            val rgb = MediaUtils.bitmapToRgbArray(scaled)
            val withFx = PixelLibrary.applyEffectModifier(rgb, targetW, targetH, effect, idx)
            val withBorder = PixelLibrary.applyBorderFrame(withFx, targetW, targetH, border, idx)
            Gif89Encoder.Frame(withBorder, delayMs = stepMs)
        }
        srcBmp.recycle()
        return Gif89Encoder.encode(targetW, targetH, frames, loopForever = true)
    }

    private fun sanitizeId(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    private data class EtagResponse(
        val notModified: Boolean,
        val body: ByteArray?,
        val etag: String?
    )

    private fun httpGetWithEtag(urlStr: String, etag: String?): EtagResponse {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Accept", "application/vnd.github.raw")
                setRequestProperty("User-Agent", "Orfanik-Android")
                if (!etag.isNullOrEmpty()) {
                    setRequestProperty("If-None-Match", etag)
                }
            }
            try {
                when (conn.responseCode) {
                    304 -> EtagResponse(notModified = true, body = null, etag = etag)
                    in 200..299 -> EtagResponse(
                        notModified = false,
                        body = conn.inputStream.use { it.readBytes() },
                        etag = conn.getHeaderField("ETag")
                    )
                    else -> EtagResponse(notModified = false, body = null, etag = null)
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            EtagResponse(notModified = false, body = null, etag = null)
        }
    }

    private fun httpGetBytes(urlStr: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            requestMethod = "GET"
            useCaches = false
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("Accept", "*/*")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }
}
