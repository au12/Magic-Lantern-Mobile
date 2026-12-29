package com.au12.mlm

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.IOException
import java.io.OutputStream

/** Puts photos where the phone's gallery finds them. */
object Gallery {
    const val ALBUM = "Camera card"
    /** Logs and other files, in the downloads. */
    const val FILES = "Camera files"

    /** True if it is in the gallery. Newer Androids refuse a CR3 there, because they don't know it: those go to the downloads. */
    fun save(context: Context, name: String, time: Long, folder: String = ALBUM, write: (OutputStream) -> Unit): Boolean {
        val (type, home) = if (folder != ALBUM) "application/octet-stream" to 2 else when (name.substringAfterLast('.').lowercase()) {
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
            (r.openOutputStream(uri) ?: throw IOException("The phone doesn't take the file")).use(write)
            r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return first != null
        } catch (e: IOException) { r.delete(uri, null, null); throw e }
    }
}
