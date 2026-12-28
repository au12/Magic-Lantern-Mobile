package com.au12.mlm

import android.content.Context
import android.os.Build
import com.au12.mlm.core.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** What the app did, line by line, for a report. No names, no serial numbers, no photos. */
class Record(private val context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val file = File(context.filesDir, "record.txt")
    private val lines = ArrayDeque<String>()
    private val stamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

    /** Every command to the reader too. Switches itself off after a week. */
    var detailed: Boolean
        get() = System.currentTimeMillis() < prefs.getLong("detailed", 0)
        set(v) { prefs.edit().putLong("detailed", if (v) System.currentTimeMillis() + 7L * 24 * 3600 * 1000 else 0).apply() }

    init {
        try { if (file.exists()) lines += file.readLines().takeLast(KEEP) } catch (_: java.io.IOException) {}
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            add("crash", e.stackTraceToString().take(4000)); save()
            before?.uncaughtException(t, e)
        }
    }

    @Synchronized fun add(what: String, text: String) {
        lines += "${stamp.format(Date())} $what: ${text.replace("\n", "\n    ")}"
        while (lines.size > KEEP) lines.removeFirst()
    }

    @Synchronized fun save() { try { file.writeText(lines.joinToString("\n")) } catch (_: java.io.IOException) {} }
    @Synchronized fun clear() { lines.clear(); file.delete() }
    @Synchronized private fun all() = lines.joinToString("\n")

    /** One file that says how things stand, and then everything that happened. */
    fun report(s: UiState, sectors: (Long, Int) -> ByteArray?): File {
        val b = StringBuilder()
        b.append("MAGIC LANTERN MOBILE ${BuildConfig.VERSION_NAME}, report of ${stamp.format(Date())}\n")
        b.append("It holds no names, no photos and no serial numbers.\n\nSUMMARY\n")
        b.append("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n")
        b.append("Reader: ${s.reader}${s.readerName.let { if (it.isEmpty()) "" else ", $it" }}\n")
        val c = s.card
        if (c == null) b.append("Card: none looked at\n") else {
            b.append("Card: ${c.sectors} sectors, ${c.kind}, clusters of ${c.clusterBytes / 1024} KB, ${c.free / 1_000_000} MB free${if (c.locked) ", LOCKED" else ""}\n")
            b.append("Photos: ${c.photos}, other files: ${c.files - c.photos}, camera: ${c.model ?: "unknown"}\n")
            b.append("Marked for Magic Lantern: ${c.starts}\n")
            b.append(if (c.findings.isEmpty()) "Nothing is wrong with it.\n" else "Found:\n")
            for (f in c.findings) b.append("  [${f.weight}] ${f.id}: ${f.what}${if (f.detail.isEmpty()) "" else " (${f.detail})"}${if (f.fixed) "" else " NOT FIXABLE"}\n")
        }
        if (s.trouble != null) b.append("Trouble: ${s.trouble}\n")
        b.append("\nWHAT HAPPENED\n").append(all()).append("\n")
        if (c != null) {
            b.append("\nFIRST SECTORS (names and serial number left out)\n")
            fun dump(name: String, lba: Long, hide: List<IntRange>) {
                val d = sectors(lba, 1) ?: return
                b.append("$name, sector $lba\n")
                for (r in hide) for (i in r) d[i] = 0
                for (i in 0 until 512 step 32) if ((i until i + 32).any { d[it] != 0.toByte() }) b.append("%03x ".format(i)).append((i until i + 32).joinToString("") { "%02x".format(d[it]) }).append("\n")
            }
            dump("partition table", 0, listOf(440..443))
            if (c.start > 0) { dump("file system", c.start, if (c.kind == "exFAT") listOf(100..103) else listOf(67..70)); if (c.kind == "exFAT") dump("its sum", c.start + 11, emptyList()) }
        }
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        return File(dir, "magic-lantern-mobile-report-${SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date())}.txt").apply { writeText(b.toString()) }
    }

    private companion object { const val KEEP = 4000 }
}
