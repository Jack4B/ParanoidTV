package com.paranoidtv.app.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.privacy.HttpPrivacy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URL

/**
 * Ręczny, całkowicie prywatny mechanizm aktualizacji APK z GitHub Releases
 * działający identycznie na Android TV (Leelbox L1 — `-tv.apk`) i telefonach (`-mobile.apk`).
 * Zero automatycznych sprawdzeń w tle i zero telemetrii — łączy się z GitHub wyłącznie
 * po kliknięciu użytkownika.
 */
object AppUpdater {

    private const val LATEST_RELEASE_API = "https://api.github.com/repos/Jack4B/ParanoidTV/releases/latest"
    private const val LATEST_RELEASE_WEB = "https://github.com/Jack4B/ParanoidTV/releases/latest"
    private const val DOWNLOAD_BASE_URL = "https://github.com/Jack4B/ParanoidTV/releases/download"

    data class ReleaseInfo(
        val tag: String,
        val versionName: String,
        val apkUrl: String?,
        val assetName: String?,
        val htmlUrl: String,
        val isNewer: Boolean,
    )

    sealed class InstallResult {
        data object Launched : InstallResult()
        data object PermissionRequired : InstallResult()
        data class Failed(val reason: String) : InstallResult()
    }

    suspend fun checkLatest(): ReleaseInfo? = withContext(Dispatchers.IO) {
        checkViaApi() ?: checkViaRedirect()
    }

    internal fun checkViaApi(apiUrl: String = LATEST_RELEASE_API): ReleaseInfo? = runCatching {
        val conn = HttpPrivacy.openNeutralHttpConnection(apiUrl).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 6_000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").takeIf { it.isNotBlank() } ?: return@runCatching null
            val version = tag.removePrefix("v").trim()
            val htmlUrl = json.optString("html_url").ifBlank { LATEST_RELEASE_WEB }

            val expectedSuffix = if (BuildConfig.IS_MOBILE_UI) "-mobile.apk" else "-tv.apk"
            var apkUrl: String? = null
            var assetName: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    if (name.endsWith(expectedSuffix, ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                        assetName = name
                        break
                    }
                }
            }

            ReleaseInfo(
                tag = tag,
                versionName = version,
                apkUrl = apkUrl,
                assetName = assetName,
                htmlUrl = htmlUrl,
                isNewer = isNewerSemver(version, BuildConfig.VERSION_NAME),
            )
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    /**
     * Fallback odporny na limit zapytań REST API GitHub (HTTP 403 ze współdzielonych IP VPN):
     * odczytuje nagłówek `Location` z przekierowania `github.com/.../releases/latest -> .../tag/vX.Y.Z`.
     */
    internal fun checkViaRedirect(webUrl: String = LATEST_RELEASE_WEB): ReleaseInfo? = runCatching {
        val conn = HttpPrivacy.openNeutralHttpConnection(webUrl).apply {
            requestMethod = "HEAD"
            instanceFollowRedirects = false
            connectTimeout = 6_000
            readTimeout = 6_000
        }
        try {
            val code = conn.responseCode
            if (code !in 301..308) return@runCatching null
            val location = conn.getHeaderField("Location") ?: return@runCatching null
            val tag = parseTagFromRedirectLocation(location) ?: return@runCatching null
            val version = tag.removePrefix("v").trim()
            val (assetName, apkUrl) = buildDirectApkAsset(tag, BuildConfig.IS_MOBILE_UI)
            ReleaseInfo(
                tag = tag,
                versionName = version,
                apkUrl = apkUrl,
                assetName = assetName,
                htmlUrl = location,
                isNewer = isNewerSemver(version, BuildConfig.VERSION_NAME),
            )
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    internal fun parseTagFromRedirectLocation(location: String?): String? {
        if (location.isNullOrBlank()) return null
        val marker = "/releases/tag/"
        val idx = location.indexOf(marker)
        if (idx < 0) return null
        return location.substring(idx + marker.length)
            .substringBefore('?')
            .substringBefore('#')
            .trim('/')
            .takeIf { it.isNotBlank() }
    }

    internal fun buildDirectApkAsset(tag: String, isMobile: Boolean): Pair<String, String> {
        val name = if (isMobile) "ParanoidVPN-$tag-mobile.apk" else "ParanoidTV-$tag-tv.apk"
        return name to "$DOWNLOAD_BASE_URL/$tag/$name"
    }

    /**
     * Pobiera podpisany plik APK do pamięci podręcznej (`cacheDir/updates/`) i uruchamia
     * systemowy instalator Androida / Android TV przez `FileProvider`.
     */
    suspend fun downloadAndInstall(
        context: Context,
        release: ReleaseInfo,
        onProgress: (Int) -> Unit,
    ): InstallResult {
        val url = release.apkUrl ?: return InstallResult.Failed("Brak pliku APK dla tego urządzenia w wydaniu ${release.tag}.")

        // Android 8+ (API 26+): wymagane jednorazowe zezwolenie na instalację aktualizacji z tej aplikacji
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            withContext(Dispatchers.Main) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val opened = runCatching { context.startActivity(permIntent) }.isSuccess
                if (!opened) {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
            return InstallResult.PermissionRequired
        }

        val apkFile = withContext(Dispatchers.IO) {
            runCatching {
                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                // Wyczyść poprzednie paczki APK, aby nie zajmować pamięci boxa/telefonu
                updatesDir.listFiles()?.forEach { old -> runCatching { old.delete() } }

                val safeName = (release.assetName ?: "ParanoidTV-${release.versionName}.apk")
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                val target = File(updatesDir, safeName)

                downloadWithRedirects(url, target, onProgress)
                if (!target.exists() || target.length() < 1_000_000L) {
                    target.delete()
                    error("Pobrany plik jest niekompletny.")
                }
                target
            }
        }.getOrElse { err ->
            return InstallResult.Failed(err.message ?: "Błąd pobierania aktualizacji")
        }

        return withContext(Dispatchers.Main) {
            runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.updater", apkFile)
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    clipData = ClipData.newRawUri(null, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(installIntent)
                InstallResult.Launched
            }.getOrElse { err ->
                InstallResult.Failed("Nie udało się uruchomić instalatora: ${err.message ?: err.javaClass.simpleName}")
            }
        }
    }

    internal fun downloadWithRedirects(initialUrl: String, target: File, onProgress: (Int) -> Unit) {
        var currentUrl = initialUrl
        for (hop in 0 until 6) {
            val conn = HttpPrivacy.openNeutralHttpConnection(currentUrl).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 30_000
            }
            try {
                val code = conn.responseCode
                if (code in 301..308) {
                    val location = conn.getHeaderField("Location")
                        ?: error("Przekierowanie bez adresu docelowego (HTTP $code)")
                    currentUrl = URL(URL(currentUrl), location).toString()
                    continue
                }
                if (code !in 200..299) {
                    error("Serwer zwrócił błąd HTTP $code")
                }

                val totalBytes = conn.contentLengthLong
                var downloaded = 0L
                var lastReported = -1
                conn.inputStream.use { input ->
                    FileOutputStream(target).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(100)
                return
            } finally {
                conn.disconnect()
            }
        }
        error("Zbyt wiele przekierowań podczas pobierania APK.")
    }

    internal fun isNewerSemver(candidate: String, current: String): Boolean {
        val a = candidate.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av > bv
        }
        return false
    }
}
