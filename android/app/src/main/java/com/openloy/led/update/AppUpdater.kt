package com.openloy.led.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class AppRelease(
    val tag: String,
    val version: String,
    val name: String,
    val notes: String,
    val htmlUrl: String,
    val apkUrl: String?,
    val apkName: String?,
    val apkSize: Long,
    val apkSha256: String?
) {
    fun isNewerThan(installedVersion: String): Boolean = compareVersions(version, installedVersion) > 0

    companion object {
        fun parse(json: String): AppRelease {
            val o = JSONObject(json)
            if (o.optBoolean("draft") || o.optBoolean("prerelease")) {
                throw IllegalStateException("No es una release publicada")
            }
            val tag = o.getString("tag_name")
            var apkUrl: String? = null
            var apkName: String? = null
            var size = 0L
            var sha: String? = null
            val assets = o.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val n = a.optString("name", "")
                    val state = a.optString("state", "uploaded")
                    if (!n.lowercase(Locale.ROOT).endsWith(".apk") || state != "uploaded") continue
                    apkName = n
                    apkUrl = a.getString("browser_download_url")
                    size = a.optLong("size", 0L)
                    val d = a.optString("digest", "")
                    if (d.startsWith("sha256:") && d.length == 7 + 64) {
                        sha = d.substring(7).lowercase(Locale.ROOT)
                    }
                    break
                }
            }
            return AppRelease(
                tag = tag,
                version = stripV(tag),
                name = o.optString("name", tag),
                notes = o.optString("body", ""),
                htmlUrl = o.optString("html_url", ""),
                apkUrl = apkUrl,
                apkName = apkName,
                apkSize = size,
                apkSha256 = sha
            )
        }

        private fun stripV(v: String?): String {
            val t = v?.trim().orEmpty()
            return if (t.startsWith("v", ignoreCase = true)) t.substring(1) else t
        }

        fun compareVersions(a: String, b: String): Int {
            val x = core(a)
            val y = core(b)
            val len = maxOf(x.size, y.size)
            for (i in 0 until len) {
                val p = if (i < x.size) x[i].trim().toLongOrNull() ?: 0L else 0L
                val q = if (i < y.size) y[i].trim().toLongOrNull() ?: 0L else 0L
                if (p != q) return if (p < q) -1 else 1
            }
            return 0
        }

        private fun core(v: String): List<String> {
            var t = stripV(v)
            for (sep in charArrayOf('-', '+', ' ')) {
                val idx = t.indexOf(sep)
                if (idx >= 0) t = t.substring(0, idx)
            }
            return if (t.isEmpty()) emptyList() else t.split('.')
        }
    }
}

object AppUpdater {
    const val LATEST_URL = "https://api.github.com/repos/MiguelDLM/orfanik/releases/latest"
    const val RELEASES_PAGE = "https://github.com/MiguelDLM/orfanik/releases"
    private const val USER_AGENT = "Orfanik-Android"

    fun installedVersion(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.1"
        } catch (_: PackageManager.NameNotFoundException) {
            "0.1"
        }
    }

    suspend fun checkLatest(): Result<AppRelease> = withContext(Dispatchers.IO) {
        runCatching {
            val con = open(LATEST_URL)
            val json = try {
                con.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
            } finally {
                con.disconnect()
            }
            AppRelease.parse(json)
        }
    }

    suspend fun downloadAndVerify(
        context: Context,
        release: AppRelease,
        onProgress: (done: Long, total: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val url = release.apkUrl ?: throw IOException("La release no incluye un archivo .apk")
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeVer = release.version.replace(Regex("[^0-9A-Za-z.]"), "_")
            val out = File(dir, "orfanik-$safeVer.apk")
            val part = File(out.path + ".part")
            dir.listFiles()?.forEach { f -> if (f != part) f.delete() }

            val sha = MessageDigest.getInstance("SHA-256")
            val con = open(url)
            val total = if (con.contentLengthLong > 0) con.contentLengthLong else release.apkSize
            var done = 0L
            var lastUi = 0L
            try {
                con.inputStream.use { input ->
                    FileOutputStream(part).use { fo ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            fo.write(buf, 0, n)
                            sha.update(buf, 0, n)
                            done += n
                            if (done - lastUi >= 128 * 1024 || (total > 0 && done == total)) {
                                lastUi = done
                                withContext(Dispatchers.Main) { onProgress(done, total) }
                            }
                        }
                    }
                }
            } finally {
                con.disconnect()
            }

            if (release.apkSize > 0 && done != release.apkSize) {
                part.delete()
                throw IOException("Tamaño inesperado ($done / ${release.apkSize} B)")
            }
            val gotSha = sha.digest().joinToString("") { "%02x".format(it) }
            if (release.apkSha256 != null && release.apkSha256 != gotSha) {
                part.delete()
                throw IOException("Error de verificación SHA-256 del APK")
            }
            if (!part.renameTo(out)) {
                throw IOException("No se pudo guardar el APK descargado")
            }
            if (!sameSigner(context, out)) {
                out.delete()
                throw IOException("El APK está firmado con otra clave distinta a la app instalada")
            }
            out
        }
    }

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun installPermissionSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installApkIntent(context: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", apk)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    @Suppress("DEPRECATION")
    private fun sameSigner(context: Context, apk: File): Boolean {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNATURES or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else 0
        val theirs = pm.getPackageArchiveInfo(apk.path, flags) ?: return true
        val ours = try {
            pm.getPackageInfo(context.packageName, flags)
        } catch (_: PackageManager.NameNotFoundException) {
            return true
        }
        val a = signatures(ours)
        val b = signatures(theirs)
        if (a.isEmpty() || b.isEmpty()) return true
        return a.map { it.toCharsString() }.sorted() == b.map { it.toCharsString() }.sorted()
    }

    @Suppress("deprecation")
    private fun signatures(info: PackageInfo): Array<Signature> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && info.signingInfo != null) {
            val s = if (info.signingInfo!!.hasMultipleSigners()) {
                info.signingInfo!!.apkContentsSigners
            } else {
                info.signingInfo!!.signingCertificateHistory
            }
            if (!s.isNullOrEmpty()) return s
        }
        return info.signatures ?: emptyArray()
    }

    private fun open(url: String): HttpURLConnection {
        val con = (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", if (url.startsWith("https://api.github.com/")) "application/vnd.github+json" else "*/*")
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        val code = con.responseCode
        if (code != HttpURLConnection.HTTP_OK) {
            con.disconnect()
            throw IOException("HTTP $code")
        }
        return con
    }
}
