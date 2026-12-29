package com.au12.mlm.core

import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A file or a folder on the card, as a list shows it. [time]: by the camera's clock, 0 if it says none. */
data class CardFile(val path: String, val dir: Boolean, val size: Long, val time: Long, /** Written when something went badly wrong. */ val crash: Boolean = false) {
    val name get() = path.substringAfterLast('/')
    /** Another size or time is another log, even under the same name. */
    val key get() = "$path:$size:$time"
}

/** What is in a file. [text]: null if it can't be read as text; then [first] has its beginning. [from]: what lies before that was left out. */
class Inside(val text: String?, val first: ByteArray, val from: Long, val size: Long)

/** Looks around on a card, and takes files off it. Nothing in here writes to one. */
object Files {
    private val CRASH = Regex("(CRASH|ASSERT)[^.]*\\.(LOG|TXT)", RegexOption.IGNORE_CASE)
    /** What a program would write its notes into. */
    private val NOTES = setOf("log", "txt", "csv", "json", "out")
    /** Folders under ML that hold what was put there, and no notes. */
    private val PUT = setOf("MODULES", "FONTS", "CROPMKS", "SCRIPTS", "SETTINGS", "DOC")
    const val SHOWN = 512 shl 10
    private const val EACH = 16 shl 20
    const val MOST = 100L shl 20

    private fun of(n: Node) = CardFile(n.path, n.dir, if (n.dir) 0 else n.size, if (n.time > 0) Volume.fromDos(n.time) else 0, !n.dir && CRASH.matches(n.name))
    private fun ending(name: String) = name.substringAfterLast('.', "").lowercase()

    /** Everything in a folder, folders first. */
    fun list(v: Volume, path: String): List<CardFile> {
        val d = v.find(path)?.takeIf { it.dir } ?: throw CardError("This folder isn't on the card any more")
        return v.list(d).nodes.map { of(it) }.sortedWith(compareBy({ !it.dir }, { it.name.uppercase() }))
    }

    /**
     * All notes that Magic Lantern, its modules and Filmback have left on the card, the newest first: whatever they
     * call them, as long as it is text. A module may write to the top of the card, to ML or to any folder in there.
     */
    fun logs(v: Volume): List<CardFile> {
        val put = OnCard.installed(v)?.files?.keys.orEmpty().mapTo(HashSet()) { it.uppercase() }
        val out = ArrayList<Node>()
        fun look(d: Node, deep: Int, any: Boolean) {
            for (n in v.list(d).nodes) if (n.dir) { if (deep in 1..5 && !(deep == 1 && n.name.uppercase() in PUT)) look(n, deep + 1, any || n.name.equals("LOGS", true)) }
                else if (n.size > 0 && !n.name.startsWith("._") && !n.path.equals(OnCard.LIST, true) && !n.name.startsWith("README", true) && n.path.uppercase() !in put && (CRASH.matches(n.name) || ending(n.name) in NOTES || any)) out += n
        }
        look(v.root, 0, false)
        v.find("ML")?.takeIf { it.dir }?.let { look(it, 1, false) }
        v.find("FILMBACK/REPORT.TXT")?.takeIf { !it.dir && it.size > 0 }?.let { out += it }
        return out.sortedByDescending { it.time }.take(500).filter { n -> try { isText(v.bytes(n, 0, 1024)) } catch (e: CardError) { true } }.map { of(it) }
    }

    /** Not text, whatever its name is: a copy of the camera's firmware can lie among the logs. */
    fun isText(b: ByteArray) = b.isEmpty() || b.count { it in 32..126 || it in 9..13 } >= b.size * 0.7

    /** The end is what counts in a log, so that is kept if there is too much. */
    fun inside(v: Volume, path: String): Inside {
        val n = v.find(path)?.takeIf { !it.dir } ?: throw CardError("This file isn't on the card any more")
        val first = v.bytes(n, 0, 4096)
        if (first.isEmpty() || !isText(first)) return Inside(null, first, 0, n.size)
        val from = maxOf(0, n.size - SHOWN)
        return Inside(readable(String(v.bytes(n, from, SHOWN), Charsets.ISO_8859_1)), first, from, n.size)
    }

    /** Every file in a folder and below it. */
    fun tree(v: Volume, path: String): List<CardFile> {
        val out = ArrayList<CardFile>()
        fun go(d: Node, deep: Int) { for (n in v.list(d).nodes) if (!n.dir) out += of(n) else if (deep < 12) go(n, deep + 1) }
        v.find(path)?.takeIf { it.dir }?.let { go(it, 0) }
        return out
    }

    /** [n] whole, in pieces, without filling the phone's memory. */
    fun copy(v: Volume, path: String, to: OutputStream, beat: (Long) -> Unit = {}) {
        val n = v.find(path)?.takeIf { !it.dir } ?: throw CardError("$path isn't on the card any more")
        val s = v.source(n); var at = 0L
        while (at < n.size) { val b = s.get(at, minOf(1L shl 20, n.size - at).toInt()); if (b.isEmpty()) break; to.write(b); at += b.size; beat(at) }
        if (at < n.size) throw CardError("Parts of ${n.name} can't be read")
    }

    /** Files as they are, in one zip. */
    fun pack(v: Volume, files: List<CardFile>, to: OutputStream, beat: (Int) -> Unit = {}) = ZipOutputStream(to).use { z ->
        files.forEachIndexed { i, f -> beat(i); z.putNextEntry(entry(f.path, f.time)); copy(v, f.path, z); z.closeEntry() }
    }

    /**
     * Everything that somebody needs who looks for a mistake in a module: all logs, the settings, and a page about the
     * card and what is on it. [clean]: names, addresses and serial numbers are left out of all of it. What can't be read is
     * named on that page, and doesn't keep the rest from being saved.
     */
    fun packLogs(v: Volume, logs: List<CardFile>, about: String, clean: Boolean, to: OutputStream, beat: (Int) -> Unit = {}) = ZipOutputStream(to).use { z ->
        val notes = StringBuilder(); var sum = 0L
        val settings = tree(v, "ML/SETTINGS").filter { it.size < 1_000_000 }.take(400)
        (logs + settings).forEachIndexed { i, f ->
            beat(i)
            if (sum > MOST) { notes.append("Left out, too much for one file: ${f.path}\n"); return@forEachIndexed }
            val b = try { val n = v.find(f.path)!!; if (n.size > EACH) notes.append("Only the last ${EACH shr 20} MB: ${f.path}\n"); v.bytes(n, maxOf(0, n.size - EACH), EACH) } catch (e: CardError) { notes.append("Can't be read: ${f.path}\n"); return@forEachIndexed }
            val out = if (!clean) b else if (isText(b)) Start.clean(String(b, Charsets.ISO_8859_1)).toByteArray(Charsets.ISO_8859_1) else { notes.append("Not text, so left out: ${f.path}\n"); return@forEachIndexed }
            sum += out.size; z.putNextEntry(entry(f.path, f.time)); z.write(out); z.closeEntry()
        }
        z.putNextEntry(ZipEntry("ABOUT.TXT")); z.write((about + "\n" + inventory(v) + (if (notes.isEmpty()) "" else "\nNOTES\n$notes")).let { if (clean) Start.clean(it) else it }.toByteArray()); z.closeEntry()
    }

    private fun entry(path: String, time: Long) = ZipEntry(path).also { if (time > 0) it.time = time }

    /** Which modules with which check numbers, and all that lies beside them. A photo's name isn't in it. */
    private fun inventory(v: Volume) = buildString {
        append("MODULES\n")
        for (m in Modules(v).list()) {
            val crc = try { "%08x".format(CRC32().apply { update(v.bytes(v.find("ML/modules/${m.name}.mo")!!)) }.value) } catch (e: Exception) { "????????" }
            append("%-3s %-10s %8d bytes  crc %s%s\n".format(if (m.on) "on" else "off", m.name, m.size, crc, if (m.missing.isEmpty()) "" else "  doesn't find: " + m.missing.joinToString()))
        }
        append("\nFILES\n")
        val f = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT)
        val all = v.list(v.root).nodes.filter { !it.dir && !Photos.isPhoto(it.name) }.map { of(it) } + tree(v, "ML") + tree(v, "FILMBACK").filter { !Photos.isPhoto(it.name) }
        for (x in all.take(3000)) append("%s %10d  %s\n".format(if (x.time > 0) f.format(java.util.Date(x.time)) else "-".padEnd(19), x.size, x.path))
    }

    /** One kind of line end, and nothing that a page can't show. */
    private fun readable(s: String) = s.replace("\r\n", "\n").replace('\r', '\n').filter { it == '\n' || it == '\t' || it in ' '..'~' || it >= '\u00a0' }
}
