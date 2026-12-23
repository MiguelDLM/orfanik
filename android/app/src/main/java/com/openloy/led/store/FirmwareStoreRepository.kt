package com.openloy.led.store

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class FirmwareStoreItem(
    val id: String,
    val name: String,
    val version: String,
    val chip: String,
    val model: String,
    val type: String,
    val badge: String,
    val description: String,
    val url: String,
    val size: Int,
    val sha256: String
)

class FirmwareStoreRepository {

    companion object {
        const val DEFAULT_INDEX_URL =
            "https://raw.githubusercontent.com/MiguelDLM/orfanik/main/store/firmware/index.json"
        private const val DEFAULT_BASE_URL =
            "https://raw.githubusercontent.com/MiguelDLM/orfanik/main/store/firmware/"
        private const val MAX_UFW_BYTES = 4 * 1024 * 1024

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun parseIndexJson(jsonText: String): List<FirmwareStoreItem> {
            val root = JSONObject(jsonText)
            val baseUrl = root.optString("baseUrl", DEFAULT_BASE_URL).let {
                if (it.endsWith("/")) it else "$it/"
            }
            val arr = root.optJSONArray("items") ?: return emptyList()
            val out = mutableListOf<FirmwareStoreItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val path = obj.optString("path").trim()
                val sha = obj.optString("sha256").trim().lowercase()
                if (id.isEmpty() || path.isEmpty() || sha.length != 64) continue
                val url = if (path.startsWith("http://") || path.startsWith("https://")) {
                    path
                } else {
                    baseUrl + path.trimStart('/')
                }
                out.add(
                    FirmwareStoreItem(
                        id = id,
                        name = obj.optString("name", id),
                        version = obj.optString("version", ""),
                        chip = obj.optString("chip", "AC635N"),
                        model = obj.optString("model", "TR2403R005"),
                        type = obj.optString("type", "mod"),
                        badge = obj.optString("badge", "⚡"),
                        description = obj.optString("description", ""),
                        url = url,
                        size = obj.optInt("size", 0),
                        sha256 = sha
                    )
                )
            }
            return out
        }

        fun verifyUfwBytes(bytes: ByteArray, expectedSha256: String? = null): Boolean {
            if (bytes.size < 512 || bytes.size > MAX_UFW_BYTES) return false
            if (expectedSha256 != null && !sha256Hex(bytes).equals(expectedSha256, ignoreCase = true)) {
                return false
            }
            return true
        }
    }

    suspend fun fetchCatalog(indexUrl: String = DEFAULT_INDEX_URL): List<FirmwareStoreItem> =
        withContext(Dispatchers.IO) {
            val sep = if ('?' in indexUrl) '&' else '?'
            val url = "${indexUrl}${sep}t=${System.currentTimeMillis()}"
            val text = httpGetBytes(url).decodeToString()
            parseIndexJson(text)
        }

    suspend fun downloadAndVerify(item: FirmwareStoreItem): ByteArray =
        withContext(Dispatchers.IO) {
            val bytes = httpGetBytes(item.url)
            if (!verifyUfwBytes(bytes, item.sha256)) {
                throw IOException("Verificación SHA-256 fallida para ${item.name}")
            }
            bytes
        }

    private fun httpGetBytes(urlStr: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/octet-stream, application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code al descargar $urlStr")
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size > MAX_UFW_BYTES) {
                throw IOException("Archivo demasiado grande (${bytes.size} B)")
            }
            return bytes
        } finally {
            conn.disconnect()
        }
    }
}
