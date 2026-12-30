package com.au12.mlm

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.au12.mlm.core.*
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * What the app did, line by line, for a report. No names, no serial numbers, no photos. Each line is in the file as
 * soon as it is written: what a job was doing when the app was closed is there afterwards.
 */
class Record(private val context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val file = File(context.filesDir, "record.txt")
    private val older = File(context.filesDir, "record.1.txt")
    private val running = File(context.filesDir, "running.txt")
    private val stamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    /** What was going on when the app was closed last time. Null: nothing. */
    var cutOff: String? = null; private set

    /** Every command to the reader too. Switches itself off after a week. */
    var detailed: Boolean
        get() = System.currentTimeMillis() < prefs.getLong("detailed", 0)
        set(v) { prefs.edit().putLong("detailed", if (v) System.currentTimeMillis() + 7L * 24 * 3600 * 1000 else 0).apply() }

    init {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            add("crash", e.stackTraceToString().take(4000))
            before?.uncaughtException(t, e)
        }
    }

    fun start() {
        add("start", "${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
        val job = try { if (running.exists()) running.readText() else null } catch (_: IOException) { null }
        running.delete()
        if (Build.VERSION.SDK_INT >= 30) try {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 1).firstOrNull()?.let {
                val why = when (it.reason) {
                    ApplicationExitInfo.REASON_ANR -> "it did not respond"; ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"; ApplicationExitInfo.REASON_USER_REQUESTED -> "closed by the user"; else -> "reason ${it.reason}"
                }
                add("exit", "the app ended before: $why, ${it.description ?: ""}, ${it.pss / 1024} MB, ${stamp.format(Date(it.timestamp))}")
            }
        } catch (_: RuntimeException) {}
        if (job != null) { cutOff = job; add("exit", "it was in the middle of: $job") }
    }

    /** A job begins or ends. */
    fun job(name: String?) { try { if (name == null) running.delete() else running.writeText(name) } catch (_: IOException) {} }

    @Synchronized fun add(what: String, text: String) {
        try {
            if (file.length() > LIMIT) { older.delete(); file.renameTo(older) }
            file.appendText("${stamp.format(Date())} $what: ${text.replace("\n", "\n    ")}\n")
        } catch (_: IOException) {}
    }

    @Synchronized private fun all(): String {
        fun tail(f: File, n: Long) = try { if (!f.exists()) "" else RandomAccessFile(f, "r").use { r -> val from = maxOf(0, r.length() - n); r.seek(from); ByteArray((r.length() - from).toInt()).also { r.readFully(it) }.toString(Charsets.UTF_8).let { if (from > 0) it.substringAfter('\n') else it } } } catch (_: IOException) { "" }
        val new = tail(file, LIMIT)
        return tail(older, LIMIT - new.length) + new
    }

    /** One file that says how things stand, and then everything that happened. It doesn't wait for the reader. */
    fun report(s: UiState, last: List<String> = emptyList(), sectors: (Long, Int) -> ByteArray?): File {
        val b = StringBuilder()
        b.append("MAGIC LANTERN MOBILE ${BuildConfig.VERSION_NAME}, report of ${stamp.format(Date())}\n")
        b.append("It holds no names, no photos and no serial numbers.\n\nSUMMARY\n")
        b.append("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n")
        b.append("Reader: ${s.reader}${s.readerName.let { if (it.isEmpty()) "" else ", $it" }}${if (s.practice) ", PRACTICE CARD" else ""}\n")
        if (s.busy != null) b.append("Right now: ${s.busy.title}\n")
        val c = s.card
        if (c == null) b.append("Card: ${s.disk?.let { "${it.sectors} sectors, not looked at" } ?: "none"}\n") else {
            b.append("Card: ${c.sectors} sectors, ${c.kind}, clusters of ${c.clusterBytes / 1024} KB, ${c.free / 1_000_000} MB free${if (c.locked) ", LOCKED" else ""}\n")
            b.append("Photos: ${c.photos}, other files: ${c.files - c.photos}, camera: ${c.model ?: "unknown"}\n")
        }
        // only if somebody has asked for a check or a plan
        val k = s.check
        if (k == null) { if (c != null) b.append("Only looked at, not checked\n"); for (f in c?.findings.orEmpty()) b.append("  [${f.weight}] ${f.id}: ${f.what} (${f.tech})\n") } else {
            b.append(if (s.planning) "Planned: ${s.pack?.name}\n" else "Checked:\n")
            if (k.strange) b.append("NOTHING RECOGNIZED: much is in use, but no photo and no folder was found\n")
            else if (k.incomplete) b.append("CHECK INCOMPLETE: a part of the lists can't be read\n")
            if (k.needsSearch) b.append("The map of used space is wrong. A search is needed first\n")
            if (k.unseen > 0) b.append("Belongs to no file, not searched: ${k.unseen / 1_000_000} MB\n")
            if (k.spare > 0) b.append("Marked as used, nothing found there: ${k.spare / 1_000_000} MB\n")
            b.append(if (k.findings.isEmpty()) "No problems found.\n" else "Found:\n")
            for (f in k.findings) b.append("  [${f.weight}] ${f.id}: ${f.what} (${f.tech})${if (f.fixed) "" else " NOT FIXABLE"}\n")
        }
        if (c != null) {
            b.append("Bootable: ${c.starts}, Magic Lantern: ${if (!c.lantern) "none" else c.installed?.let { "${it.name}${if (it.id == null) ", not from this app" else ""}, ${it.on} of ${it.modules} modules on" } ?: "not whole"}\n")
            s.photos?.let { p -> b.append("On this phone: ${p.count { it.copied }} of ${p.size}, read twice: ${p.count { it.sure }}, not whole: ${p.count { it.hurt != null }}\n") }
        }
        s.guide?.let { b.append("Setting up: ${it.camera ?: "no camera"}, step ${it.number} of ${it.stops.size}, ${it.at.name.lowercase()}\n") }
        if (s.trouble != null) b.append("Trouble: ${s.trouble}\n")
        b.append("\nWHAT HAPPENED (times in UTC)\n").append(all()).append("\n")
        if (last.isNotEmpty()) b.append("\nLAST COMMANDS TO THE READER\n").append(last.joinToString("\n")).append("\n")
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

    private companion object { const val LIMIT = 1_500_000L }
}
