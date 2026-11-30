package de.lennart.embyfuse.audio

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import de.lennart.embyfuse.container
import okhttp3.Request
import java.io.File
import java.io.FileNotFoundException

/**
 * Serves audiobook covers as content:// URIs. Android Auto and other media UIs load artwork themselves
 * and cannot authenticate against the Audiobookshelf server, so the app fetches the image for them.
 */
class CoverProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read-only")
        val id = uri.lastPathSegment?.takeIf { ID.matches(it) } ?: throw FileNotFoundException("bad id")
        val ctx = context ?: throw FileNotFoundException()
        val dir = File(ctx.cacheDir, "covers").apply { mkdirs() }
        val file = File(dir, "$id.img")
        if (!file.exists() || file.length() == 0L) {
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(60)?.forEach { it.delete() }
            val c = ctx.container
            val tmp = File(dir, "$id.part")
            try {
                c.mediaClient.newCall(Request.Builder().url(c.abs.coverUrl(id, 600)).build()).execute().use { r ->
                    if (!r.isSuccessful) throw FileNotFoundException("HTTP ${r.code}")
                    val body = r.body ?: throw FileNotFoundException()
                    tmp.outputStream().use { out -> body.byteStream().copyTo(out) }
                }
                tmp.renameTo(file)
            } catch (e: java.io.IOException) {
                tmp.delete()
                throw FileNotFoundException(e.message)
            }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "image/*"
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0

    companion object {
        private val ID = Regex("[A-Za-z0-9_-]{1,64}")
        fun uri(context: Context, itemId: String): Uri = Uri.parse("content://${context.packageName}.cover/$itemId")
    }
}
