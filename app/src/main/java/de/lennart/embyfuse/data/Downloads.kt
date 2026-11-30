package de.lennart.embyfuse.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.Constraints
import androidx.work.workDataOf
import de.lennart.embyfuse.container
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class DownloadEntry(
    val id: String,
    val name: String,
    val subtitle: String? = null,
    val imageUrl: String? = null,
    val sourceId: String,
    val file: String,
    val size: Long = 0,
    val done: Boolean = false,
)

class DownloadCenter(private val context: Context) {
    private val sp = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<DownloadEntry>> = _entries

    private fun load(): List<DownloadEntry> = runCatching {
        json.decodeFromString<List<DownloadEntry>>(sp.getString("list", "[]") ?: "[]")
    }.getOrDefault(emptyList())

    @Synchronized
    private fun update(f: (List<DownloadEntry>) -> List<DownloadEntry>) {
        val next = f(_entries.value)
        _entries.value = next
        sp.edit().putString("list", json.encodeToString(next)).apply()
    }

    fun entry(id: String): DownloadEntry? = _entries.value.firstOrNull { it.id == id }

    fun localFile(id: String): File? =
        entry(id)?.takeIf { it.done }?.let { File(it.file) }?.takeIf { it.exists() }

    fun enqueue(item: BaseItem, source: MediaSource, imageUrl: String?) {
        val ext = Net.safeExtension(source.container?.substringBefore(','))
        val dir = File(context.filesDir, "downloads").apply { mkdirs() }
        val target = Net.requireInside(dir, File(dir, "${Net.safeFileName(item.id, item.id.hashCode().toUInt().toString())}.$ext"))
        val subtitle = if (item.type == "Episode")
            listOfNotNull(item.seriesName, item.episodeLabel).joinToString(" · ") else item.year?.toString()
        update { list ->
            list.filter { it.id != item.id } + DownloadEntry(
                id = item.id, name = item.name, subtitle = subtitle, imageUrl = imageUrl,
                sourceId = source.id, file = target.absolutePath,
            )
        }
        val req = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf("id" to item.id))
            .addTag(TAG).addTag("dl:${item.id}")
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("dl:${item.id}", ExistingWorkPolicy.REPLACE, req)
    }

    fun markDone(id: String) {
        update { list ->
            list.map { if (it.id == id) it.copy(done = true, size = File(it.file).length()) else it }
        }
    }

    fun remove(id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("dl:$id")
        entry(id)?.let { File(it.file).delete() }
        update { list -> list.filter { it.id != id } }
    }

    fun workInfos(): Flow<List<WorkInfo>> = WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG)

    companion object {
        const val TAG = "download"
    }
}

class DownloadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val id = inputData.getString("id") ?: return Result.failure()
        val entry = c.downloads.entry(id) ?: return Result.failure()
        val file = File(entry.file)
        setForeground(foregroundInfo(entry.name))
        var last = -1
        return try {
            c.api.download(c.api.streamUrl(id, entry.sourceId), file) { done, total ->
                if (total > 0) {
                    val pct = (done * 100 / total).toInt()
                    if (pct != last) {
                        last = pct
                        setProgressAsync(workDataOf("p" to pct))
                    }
                }
            }
            c.downloads.markDone(id)
            Result.success()
        } catch (e: CancellationException) {
            file.delete()
            throw e
        } catch (e: Exception) {
            c.downloads.remove(id)
            Result.failure()
        }
    }

    private fun foregroundInfo(title: String): ForegroundInfo {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Download")
            .setContentText(title)
            .setOngoing(true)
            .build()
        val notificationId = 1000 + (inputData.getString("id")?.hashCode() ?: 0).let { it and 0xFFFF }
        return if (Build.VERSION.SDK_INT >= 29)
            ForegroundInfo(notificationId, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(notificationId, n)
    }

    companion object {
        private const val CHANNEL = "downloads"
    }
}
