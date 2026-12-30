package de.pethron.audio

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small on-device log of what Android Auto asks the media service, readable in the settings (no adb needed). */
object AaLog {
    private fun file(ctx: Context) = File(ctx.cacheDir, "aa.log")

    @Synchronized
    fun add(ctx: Context, msg: String, error: Throwable? = null) {
        Log.w("AudioService", msg, error)
        runCatching {
            val f = file(ctx)
            if (f.length() > 40_000) f.writeText(f.readText().takeLast(20_000))
            val time = SimpleDateFormat("dd.MM. HH:mm:ss", Locale.GERMANY).format(Date())
            f.appendText("$time $msg" + (error?.let { " [${it::class.java.simpleName}: ${it.message}]" } ?: "") + "\n")
        }
    }

    fun read(ctx: Context): String = runCatching { file(ctx).readText().lines().takeLast(60).joinToString("\n") }.getOrDefault("")

    fun clear(ctx: Context) { file(ctx).delete() }
}
