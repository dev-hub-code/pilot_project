package com.sealease.app.updates

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.sealease.app.BuildConfig
import com.sealease.app.data.ApiJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * The published release, as android/release.sh writes it to www.sealease.in/downloads/android.json. The website's
 * download section reads the same file.
 */
@Serializable
data class AppRelease(
    val versionCode: Int,
    val versionName: String,
    /** Installed versions below this must update before they can be used. */
    val minVersionCode: Int = 1,
    /** The APK, relative to the manifest ("/downloads/sealease.apk") or absolute. */
    val url: String,
    val sizeBytes: Long,
    val sha256: String,
    val publishedAt: String? = null,
    val notes: List<String> = emptyList(),
)

/** What the check found, for the app's own version [installed]. */
sealed interface UpdateStatus {
    data object UpToDate : UpdateStatus
    /** A newer version; [required] when this one is too old to keep using. */
    data class Available(val release: AppRelease, val required: Boolean) : UpdateStatus
}

/** Compares the installed version with a release. Pure, for tests. */
fun updateStatus(installed: Int, release: AppRelease?): UpdateStatus = when {
    release == null || release.versionCode <= installed -> UpdateStatus.UpToDate
    else -> UpdateStatus.Available(release, required = installed < release.minVersionCode)
}

/**
 * Updates for the app installed from the website (not from an app store): finds a newer release, downloads its APK,
 * checks it against the published SHA-256 and hands it to Android's installer. Android itself then checks that the
 * update is signed with the same key as the installed app, and asks the user to confirm.
 */
class AppUpdates(private val context: Context, private val manifestUrl: String = BuildConfig.UPDATE_URL) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Off in debug and lan builds (they are installed by hand), unless a URL was given to the build. */
    val enabled: Boolean get() = manifestUrl.isNotBlank()

    /** The published release, or null when there is none or it cannot be read now (offline: try again later). */
    suspend fun latest(): AppRelease? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        try {
            http.newCall(Request.Builder().url(manifestUrl).header("Cache-Control", "no-cache").build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                ApiJson.decodeFromString(AppRelease.serializer(), response.body.string())
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null // Not a release description (a captive portal's page, a half-written file).
        }
    }

    suspend fun check(): UpdateStatus = updateStatus(BuildConfig.VERSION_CODE, latest())

    /**
     * Downloads the release's APK into the app's cache, reporting progress (0..1), and returns it once its SHA-256 matches
     * the published one. Throws [IOException] when the download fails or the file is not the published one.
     */
    suspend fun download(release: AppRelease, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val url = apkUrl(manifestUrl, release) ?: throw IOException("The update's address is not valid.")
        val folder = File(context.cacheDir, "updates").apply { mkdirs() }
        // Earlier downloads are not needed any more.
        folder.listFiles()?.forEach { it.delete() }
        val target = File(folder, "SeaLease-${release.versionCode}.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("The download failed (${response.code}). Try again.")
            val total = response.body.contentLength().takeIf { it > 0 } ?: release.sizeBytes
            response.body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        done += read
                        progress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (!sha.equals(release.sha256, ignoreCase = true)) {
            target.delete()
            throw IOException("The downloaded file is not the published update. Try again later.")
        }
        target
    }

    /** Whether Android lets this app hand an APK to the installer; the user allows it once, in Settings. */
    fun canInstall(): Boolean = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /** Opens the setting that lets SeaLease install its updates. */
    fun openInstallPermission() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Hands the downloaded APK to Android's installer, which asks the user to confirm. */
    fun install(apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun apkUrl(release: AppRelease): String? = apkUrl(manifestUrl, release)
}

/**
 * The APK's address: the release's url, resolved against the manifest's when relative, with the version added so no
 * cache serves an older file. Only HTTPS (or the manifest's own scheme, for a local test server).
 */
fun apkUrl(manifestUrl: String, release: AppRelease): String? {
    val base = manifestUrl.toHttpUrlOrNull() ?: return null
    val resolved = base.resolve(release.url) ?: return null
    if (resolved.scheme != base.scheme) return null
    return resolved.newBuilder().setQueryParameter("v", release.versionCode.toString()).build().toString()
}
