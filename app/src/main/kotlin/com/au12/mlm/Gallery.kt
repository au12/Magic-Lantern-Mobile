package com.au12.mlm

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.IOException
import java.io.OutputStream
import java.util.zip.CRC32

/** Puts photos where the phone's gallery finds them. */
object Gallery {
    const val ALBUM = "Camera card"
    /** Logs and other files, in the downloads. */
    const val FILES = "Camera files"
    /** From the film creator. */
    const val PRINTS = "Film prints"

    /** What the phone has kept isn't what it was given. */
    class Differs : IOException("The copy isn't the same")

    /** True if it is in the gallery. Newer Androids refuse a CR3 there, because they don't know it: those go to the downloads. */
    fun save(context: Context, name: String, time: Long, folder: String = ALBUM, /** Of what [write] has written. Given, the file is read back and compared, and written a second time if it isn't the same. */ sum: CRC32? = null, write: (OutputStream) -> Unit): Boolean {
        val (type, home) = if (folder == FILES) "application/octet-stream" to 2 else when (name.substringAfterLast('.').lowercase()) {
            "jpg", "jpeg" -> "image/jpeg" to 0
            "cr3" -> "image/x-canon-cr3" to 0
            "cr2" -> "image/x-canon-cr2" to 0
            "dng" -> "image/x-adobe-dng" to 0
            "hif", "heif" -> "image/heif" to 0
            "mp4" -> "video/mp4" to 1
            "mov" -> "video/quicktime" to 1
            else -> "application/octet-stream" to 2
        }
        val r = context.contentResolver
        fun make(where: Int): Uri? = try {
            r.insert(when (where) {
                0 -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                1 -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                else -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, type)
                put(MediaStore.MediaColumns.RELATIVE_PATH, (if (where == 2) Environment.DIRECTORY_DOWNLOADS else Environment.DIRECTORY_DCIM) + "/" + folder)
                if (time > 0) put(MediaStore.MediaColumns.DATE_TAKEN, time)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            })
        } catch (_: IllegalArgumentException) { null } catch (_: IllegalStateException) { null }
        val first = if (home == 2) null else make(home)
        val uri = first ?: make(2) ?: throw IOException("The phone doesn't take the file")
        try {
            var turn = 0
            do {
                (r.openOutputStream(uri, "wt") ?: throw IOException("The phone doesn't take the file")).use(write)
                val same = sum == null || CRC32().let { c -> (r.openInputStream(uri) ?: throw Differs()).use { i -> val b = ByteArray(1 shl 18); while (true) { val k = i.read(b); if (k < 0) break; c.update(b, 0, k) } }; c.value == sum.value }
                if (!same && turn++ > 0) throw Differs()
            } while (!same)
            r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return first != null
        } catch (e: IOException) { r.delete(uri, null, null); throw e }
    }
}
