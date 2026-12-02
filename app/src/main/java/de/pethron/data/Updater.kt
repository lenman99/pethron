package de.pethron.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import de.pethron.MainActivity
import de.pethron.container
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.util.concurrent.TimeUnit

class UpdateInfo(val version: String, val url: String, val notes: String, val size: Long)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    class Available(val info: UpdateInfo) : UpdateState
    class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    class Installing(val info: UpdateInfo) : UpdateState
    class Failed(val message: String) : UpdateState
}

/** Looks for newer GitHub releases of the app, downloads the APK and hands it to the system installer. */
class Updater(private val context: Context) {
    val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    private val sp = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    val currentVersion: String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"

    var autoInstall: Boolean
        get() = sp.getBoolean("auto", false)
        set(v) { sp.edit().putBoolean("auto", v).apply() }

    private var checkedThisProcess = false

    /** Called once on app start: checks, notifies, and installs right away when auto-install is on. */
    suspend fun checkOnStart() {
        if (checkedThisProcess) return
        checkedThisProcess = true
        check(manual = false)
        val s = state.value
        if (s is UpdateState.Available && autoInstall) downloadAndInstall(s.info)
    }

    suspend fun check(manual: Boolean) {
        if (state.value is UpdateState.Downloading || state.value is UpdateState.Installing) return
        state.value = UpdateState.Checking
        state.value = try {
            val info = withContext(Dispatchers.IO) { latest() }
            if (info != null && newer(info.version, currentVersion)) {
                if (!manual) notifyAvailable(info)
                UpdateState.Available(info)
            } else UpdateState.UpToDate
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (manual) UpdateState.Failed("Update-Suche fehlgeschlagen: ${e.message}") else UpdateState.Idle
        }
    }

    private fun latest(): UpdateInfo? {
        val req = Request.Builder().url("https://api.github.com/repos/$REPO/releases?per_page=20")
            .header("Accept", "application/vnd.github+json").build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code} (Repository öffentlich?)")
            val arr = JSONArray(r.body!!.string())
            var best: UpdateInfo? = null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optBoolean("draft")) continue
                val v = o.optString("tag_name").removePrefix("v")
                val assets = o.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    if (a.optString("name").endsWith(".apk")) {
                        if (best == null || newer(v, best.version)) {
                            best = UpdateInfo(v, a.getString("browser_download_url"), o.optString("body"), a.optLong("size"))
                        }
                        break
                    }
                }
            }
            return best
        }
    }

    suspend fun downloadAndInstall(info: UpdateInfo) {
        if (state.value is UpdateState.Downloading || state.value is UpdateState.Installing) return
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            state.value = UpdateState.Failed("Bitte „Installation aus dieser Quelle“ für Pethron erlauben und es erneut versuchen.")
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        try {
            state.value = UpdateState.Downloading(info, 0f)
            val file = withContext(Dispatchers.IO) { download(info) }
            state.value = UpdateState.Installing(info)
            withContext(Dispatchers.IO) { install(file) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            state.value = UpdateState.Failed("Update fehlgeschlagen: ${e.message}")
        }
    }

    private fun download(info: UpdateInfo): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val file = File(dir, "Pethron-${info.version}.apk")
        client.newCall(Request.Builder().url(info.url).build()).execute().use { r ->
            if (!r.isSuccessful) error("Download HTTP ${r.code}")
            val total = r.body!!.contentLength().takeIf { it > 0 } ?: info.size
            r.body!!.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var last = 0f
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val p = if (total > 0) done.toFloat() / total else 0f
                        if (p - last >= 0.01f) { last = p; state.value = UpdateState.Downloading(info, p) }
                    }
                }
            }
        }
        return file
    }

    private fun install(file: File) {
        val pi = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            file.inputStream().use { input ->
                s.openWrite("pethron.apk", 0, file.length()).use { out -> input.copyTo(out); s.fsync(out) }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val cb = PendingIntent.getBroadcast(
                context, id, Intent(context, UpdateReceiver::class.java).setAction(ACTION).setPackage(context.packageName), flags,
            )
            s.commit(cb.intentSender)
        }
    }

    private fun notifyAvailable(info: UpdateInfo) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Updates", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(
            NOTIF_ID,
            NotificationCompat.Builder(context, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Pethron ${info.version} ist verfügbar").setContentText("Du hast ${currentVersion}.")
                .setContentIntent(open).setAutoCancel(true).build(),
        )
    }

    companion object {
        const val REPO = "lenman99/pethron"
        const val ACTION = "de.pethron.UPDATE_RESULT"
        private const val CHANNEL = "updates"
        private const val NOTIF_ID = 4201

        fun newer(a: String, b: String): Boolean {
            val x = a.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            val y = b.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) {
                val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
                if (d != 0) return d > 0
            }
            return false
        }
    }
}

class UpdateReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        val updater = context.applicationContext.container.updater
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { context.startActivity(it) }
            }
            PackageInstaller.STATUS_SUCCESS -> updater.state.value = UpdateState.Idle
            else -> updater.state.value = UpdateState.Failed(
                "Installation fehlgeschlagen: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "unbekannt"}",
            )
        }
    }
}
