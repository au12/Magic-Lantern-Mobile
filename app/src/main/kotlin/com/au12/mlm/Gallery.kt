package com.au12.mlm

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.MediaStore
import com.au12.mlm.core.Place
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32

/** Where copies of photos go, and what became of them. The tests have a folder in its place. */
interface Phone : Place {
    /** Everything of the app's that is there now, with its length. A copy that somebody has deleted isn't in it. */
    fun now(): Map<String, Long>
    /** What was begun and never finished goes away. */
    fun clean() {}
    /** A name for the folder of a clip's parts that isn't taken: two files of one name would lose it. */
    fun folder(set: String): String = set
    /** Not in the gallery, but in the downloads: newer Androids don't take a CR3 as a picture. */
    fun aside(id: String): Boolean = false
}

/** Android's own store of pictures, videos and downloads. The app sees only what it has put there itself, and needs no permission. */
class GalleryPhone(private val context: Context) : Phone {
    private val r get() = context.contentResolver
    private val homes = listOf(
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY))

    override fun free() = try { StatFs(Environment.getExternalStorageDirectory().path).availableBytes } catch (_: IllegalArgumentException) { context.filesDir.usableSpace }

    private inner class One(private var uri: Uri, private val where: Int, private val set: String?) : Place.Copy {
        override fun write(): OutputStream {
            // until the last byte is on the phone's memory, not only handed over
            val fd = try { r.openFileDescriptor(uri, "rwt") } catch (e: SecurityException) { null } ?: throw IOException("The phone doesn't take the file")
            return object : ParcelFileDescriptor.AutoCloseOutputStream(fd) { private var shut = false; override fun close() { if (!shut) { shut = true; flush(); try { fd.fileDescriptor.sync() } catch (_: IOException) {} }; super.close() } }.buffered(1 shl 18)
        }
        override fun read(): InputStream = r.openInputStream(uri) ?: throw IOException("The phone doesn't give the file back")
        override fun finish(damaged: Boolean): String {
            if (r.update(uri, ContentValues().apply {
                if (damaged) put(MediaStore.MediaColumns.RELATIVE_PATH, home(where, DAMAGED, set))
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null) < 1) throw IOException("The phone has lost the file again")
            return uri.toString()
        }
        override fun drop() { r.delete(uri, null, null) }
    }
    private fun home(where: Int, album: String, set: String?) = (if (where == 2) Environment.DIRECTORY_DOWNLOADS else Environment.DIRECTORY_DCIM) + "/" + album + (if (set == null) "" else "/$set")

    override fun create(name: String, time: Long, size: Long, set: String?): Place.Copy = make(name, time, ALBUM, set)

    /** [set]: all parts of a clip go into the downloads: there they stay together under their own names. */
    private fun make(name: String, time: Long, album: String, set: String?): One {
        val (type, first) = if (album == FILES || set != null) "application/octet-stream" to 2 else when (name.substringAfterLast('.').lowercase()) {
            "jpg", "jpeg" -> "image/jpeg" to 0
            "cr3" -> "image/x-canon-cr3" to 0
            "cr2" -> "image/x-canon-cr2" to 0
            "dng" -> "image/x-adobe-dng" to 0
            "hif", "heif" -> "image/heif" to 0
            "mp4" -> "video/mp4" to 1
            "mov" -> "video/quicktime" to 1
            else -> "application/octet-stream" to 2
        }
        for (where in listOf(first, 2).distinct()) {
            val u = try { r.insert(homes[where], ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, type)
                put(MediaStore.MediaColumns.RELATIVE_PATH, home(where, album, set))
                if (time > 0) put(MediaStore.MediaColumns.DATE_TAKEN, time)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }) } catch (_: IllegalArgumentException) { null } catch (_: IllegalStateException) { null }
            if (u != null) return One(u, where, set)
        }
        throw IOException("The phone doesn't take the file $name")
    }

    private fun ask(where: String?, args: Array<String>?, from: (Uri) -> Uri = { it }, what: (id: String, size: Long, name: String, pending: Boolean) -> Unit) {
        for (h in homes) try {
            r.query(from(h), arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.IS_PENDING), where, args, null)?.use { c ->
                while (c.moveToNext()) what(ContentUris.withAppendedId(h, c.getLong(0)).toString(), c.getLong(1), c.getString(2) ?: "", c.getInt(3) == 1) }
        } catch (_: RuntimeException) {}
    }
    override fun now(): Map<String, Long> = HashMap<String, Long>().also { m -> ask(null, null) { id, size, _, pending -> if (!pending) m[id] = size } }
    override fun like(name: String, size: Long): List<String> {
        val out = ArrayList<String>(); val base = name.substringBeforeLast('.')
        // the second IMG_0001.JPG is called IMG_0001 (1).JPG there
        ask("${MediaStore.MediaColumns.SIZE} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} NOT LIKE ?", arrayOf(size.toString(), "%$DAMAGED%")) { id, _, n, pending -> if (!pending && n.startsWith(base, true)) out += id }
        return out
    }
    override fun open(id: String): InputStream? = try { r.openInputStream(Uri.parse(id)) } catch (_: IOException) { null } catch (_: SecurityException) { null }
    @Suppress("DEPRECATION") // the way for Android 10, and it still works
    override fun clean() { ask("${MediaStore.MediaColumns.IS_PENDING} = 1 AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?", arrayOf(context.packageName), MediaStore::setIncludePending) { id, _, _, _ -> try { r.delete(Uri.parse(id), null, null) } catch (_: RuntimeException) {} } }
    override fun folder(set: String): String {
        val had = HashSet<String>()
        try { r.query(homes[2], arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("${home(2, ALBUM, set)}%"), null)?.use { c -> while (c.moveToNext()) c.getString(0)?.let { had += it.trimEnd('/').substringAfterLast('/') } } } catch (_: RuntimeException) {}
        return if (set !in had) set else (2..999).map { "$set, $it" }.first { it !in had }
    }
    /** The copy itself in the gallery, or the phone's list of downloads. */
    fun show(id: String): android.content.Intent = (if (aside(id)) android.content.Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS) else android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(Uri.parse(id), r.getType(Uri.parse(id)))).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    override fun aside(id: String) = "/downloads/" in id

    /** A file that isn't a photo from the card: logs, or a print. It is read back and compared. True if it is in the gallery. */
    fun save(name: String, time: Long, album: String, write: (OutputStream) -> Unit): Boolean {
        val c = make(name, time, album, null)
        try {
            var turn = 0
            while (true) {
                val sum = CRC32()
                c.write().use { o -> write(object : OutputStream() {
                    override fun write(b: Int) { o.write(b); sum.update(b) }
                    override fun write(b: ByteArray, at: Int, n: Int) { o.write(b, at, n); sum.update(b, at, n) }
                }) }
                val back = c.read().use { i -> val k = CRC32(); val b = ByteArray(1 shl 18); while (true) { val n = i.read(b); if (n < 0) break; k.update(b, 0, n) }; k.value }
                if (back == sum.value) break
                if (++turn == 2) throw IOException("The phone doesn't keep $name as it is")
            }
            return !aside(c.finish(false))
        } catch (e: IOException) { c.drop(); throw e }
    }

    companion object {
        const val ALBUM = "Camera card"
        /** Copies of what the card doesn't give whole. */
        const val DAMAGED = "Camera card, damaged"
        /** Logs and other files, in the downloads. */
        const val FILES = "Camera files"
        /** From the film creator. */
        const val PRINTS = "Film prints"
    }
}

/** A folder in place of the gallery: for the practice card, and in the tests. */
class FolderPhone(private val dir: File, var most: Long = Long.MAX_VALUE) : Phone {
    fun empty() { dir.deleteRecursively() }
    override fun free() = minOf(dir.parentFile!!.usableSpace, if (most == Long.MAX_VALUE) most else most - dir.walkTopDown().filter { it.isFile }.sumOf { it.length() })
    override fun create(name: String, time: Long, size: Long, set: String?) = object : Place.Copy {
        private val f = File(if (set == null) dir else File(dir, set), "$name.part").apply { parentFile!!.mkdirs() }
        override fun write(): OutputStream = f.outputStream()
        override fun read(): InputStream = f.inputStream()
        override fun finish(damaged: Boolean): String {
            val to = File(if (damaged) File(dir, "damaged").apply { mkdirs() } else f.parentFile!!, name).let { t -> if (!t.exists()) t else (1..9999).map { File(t.parentFile, "${t.nameWithoutExtension} ($it).${t.extension}") }.first { !it.exists() } }
            if (!f.renameTo(to)) throw IOException("The file can't be kept"); return to.path
        }
        override fun drop() { f.delete() }
    }
    private fun all() = dir.walkTopDown().filter { it.isFile && !it.name.endsWith(".part") }
    override fun like(name: String, size: Long) = all().filter { it.length() == size && it.name.startsWith(name.substringBeforeLast('.')) && "damaged" !in it.relativeTo(dir).path.split('/') }.map { it.path }.toList()
    override fun open(id: String): InputStream? = File(id).takeIf { it.exists() }?.inputStream()
    override fun now() = all().associate { it.path to it.length() }
    override fun folder(set: String) = if (!File(dir, set).exists()) set else (2..999).map { "$set, $it" }.first { !File(dir, it).exists() }
    override fun clean() { dir.walkTopDown().filter { it.name.endsWith(".part") }.forEach { it.delete() } }
}
