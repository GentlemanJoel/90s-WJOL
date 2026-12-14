package com.joel.wjol

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Where the Setup update button is in its check -> download -> install walk. */
sealed class UpdateState {
    object Idle : UpdateState()
    object Checking : UpdateState()
    object UpToDate : UpdateState()
    data class Available(val version: String, val url: String) : UpdateState()
    data class Downloading(val percent: Int) : UpdateState()
    object Ready : UpdateState()
    object NeedsPermission : UpdateState()
    data class Failed(val message: String) : UpdateState()
}

/**
 * In-app updater. Looks at the repo's latest GitHub Release, and if it is
 * newer than the installed version downloads its APK and hands it to
 * Android's installer. Nothing runs in the background - it only works when the
 * button in Setup is tapped. Needs the repo to be public (anonymous API).
 */
object Updater {
    private const val API = "https://api.github.com/repos/GentlemanJoel/90s-WJOL/releases/latest"
    private val main = Handler(Looper.getMainLooper())

    var state: UpdateState by mutableStateOf(UpdateState.Idle)
        private set

    private fun post(s: UpdateState) = main.post { state = s }

    /** What one tap on the button does, given where it is now. */
    fun onTap(context: Context) {
        when (state) {
            is UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Failed -> check(context)
            is UpdateState.Available -> download(context)
            is UpdateState.Ready, is UpdateState.NeedsPermission -> install(context)
            else -> Unit // Checking / Downloading: already busy
        }
    }

    fun label(): String = when (val s = state) {
        is UpdateState.Idle -> "⟳ Check for update"
        is UpdateState.Checking -> "Checking..."
        is UpdateState.UpToDate -> "✓ Up to date"
        is UpdateState.Available -> "⬇ Update to v${s.version}"
        is UpdateState.Downloading -> "Downloading ${s.percent}%"
        is UpdateState.Ready -> "Tap to install"
        is UpdateState.NeedsPermission -> "Allow installs, then tap again"
        is UpdateState.Failed -> "⚠ ${s.message} - tap to retry"
    }

    private fun installedVersion(context: Context): String =
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
        } catch (e: Exception) {
            "0"
        }

    /** True when [latest] is a higher dotted version than [current]. */
    internal fun isNewer(latest: String, current: String): Boolean {
        val a = latest.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun check(context: Context) {
        if (state is UpdateState.Checking || state is UpdateState.Downloading) return
        val appContext = context.applicationContext
        state = UpdateState.Checking
        Thread {
            try {
                val conn = URL(API).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 20000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "90sWJOL-updater")
                val code = conn.responseCode
                if (code == 404) {
                    post(UpdateState.Failed("No release published yet"))
                    return@Thread
                }
                if (code != 200) {
                    post(UpdateState.Failed("GitHub said $code"))
                    return@Thread
                }
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val latest = json.getString("tag_name").trimStart('v', 'V')
                val assets = json.getJSONArray("assets")
                var apkUrl: String? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.getString("name").endsWith(".apk", ignoreCase = true)) {
                        apkUrl = a.getString("browser_download_url")
                        break
                    }
                }
                when {
                    apkUrl == null -> post(UpdateState.Failed("Release has no APK"))
                    isNewer(latest, installedVersion(appContext)) ->
                        post(UpdateState.Available(latest, apkUrl))
                    else -> post(UpdateState.UpToDate)
                }
            } catch (e: Exception) {
                post(UpdateState.Failed("No connection"))
            }
        }.start()
    }

    private fun apkFile(context: Context): File {
        val dir = File(context.cacheDir, "updates")
        dir.mkdirs()
        return File(dir, "90sWJOL-update.apk")
    }

    fun download(context: Context) {
        val available = state as? UpdateState.Available ?: return
        val appContext = context.applicationContext
        state = UpdateState.Downloading(0)
        Thread {
            try {
                val file = apkFile(appContext)
                file.delete()
                val conn = URL(available.url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.setRequestProperty("User-Agent", "90sWJOL-updater")
                conn.instanceFollowRedirects = true
                if (conn.responseCode != 200) {
                    post(UpdateState.Failed("Download failed (${conn.responseCode})"))
                    return@Thread
                }
                val total = conn.contentLengthLong
                var done = 0L
                var lastPct = -1
                conn.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPct) {
                                    lastPct = pct
                                    post(UpdateState.Downloading(pct))
                                }
                            }
                        }
                    }
                }
                if (total > 0 && done != total) {
                    file.delete()
                    post(UpdateState.Failed("Download cut off"))
                    return@Thread
                }
                post(UpdateState.Ready)
                main.post { install(appContext) }
            } catch (e: Exception) {
                post(UpdateState.Failed("Download failed"))
            }
        }.start()
    }

    fun install(context: Context) {
        val file = apkFile(context)
        if (!file.exists()) {
            state = UpdateState.Failed("Update file missing")
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            // Android makes you allow installs from this app once, in its own settings page.
            state = UpdateState.NeedsPermission
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        state = UpdateState.Ready
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
