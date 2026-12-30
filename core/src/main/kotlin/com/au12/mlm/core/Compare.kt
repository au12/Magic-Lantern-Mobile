package com.au12.mlm.core

import java.io.File
import java.util.zip.ZipFile

/** All logs of one moment, with the settings and the modules that there were. [time]: when they were taken off the card. */
class LogSet(val name: String, val time: Long, /** By their path on the card. */ val logs: Map<String, ByteArray>, val settings: Map<String, String>, val modules: Map<String, Module>, /** When each log was written, if the card says so. */ val written: Map<String, Long> = emptyMap()) {
    data class Module(val on: Boolean, val size: Long, val sum: String)

    companion object {
        /** From a card. */
        fun of(v: Volume, name: String, time: Long, most: Int = 2 shl 20): LogSet {
            val l = Files.logs(v); val out = LinkedHashMap<String, ByteArray>(); var sum = 0L
            for (f in l) { if (sum > 40_000_000) break; val n = v.find(f.path) ?: continue; out[f.path] = try { v.bytes(n, maxOf(0, n.size - most), most) } catch (e: CardError) { continue }.also { sum += it.size } }
            return LogSet(name, time, out, settings(OnCard.settings(v)), Modules(v).list().associate { m -> m.name to Module(m.on, m.size, v.find("ML/modules/${m.name}.mo")?.let { "%08x".format(Manifest.sum(v.bytes(it)).crc) } ?: "") }, l.associate { it.path to it.time })
        }
        /** From a zip that [Files.packLogs] has made. */
        fun read(f: File, name: String, most: Int = 2 shl 20): LogSet = ZipFile(f).use { z ->
            val logs = LinkedHashMap<String, ByteArray>(); val set = LinkedHashMap<String, ByteArray>(); val at = HashMap<String, Long>(); var mods: Map<String, Module> = emptyMap()
            for (e in z.entries()) {
                val b = z.getInputStream(e).use { it.readBytes() }
                when { e.name == "ABOUT.TXT" -> mods = modules(String(b)); Kit.personal(e.name) -> set[e.name] = b; else -> { logs[e.name] = if (b.size > most) b.copyOfRange(b.size - most, b.size) else b; at[e.name] = e.time } }
            }
            LogSet(name, f.lastModified(), logs, settings(set), mods, at)
        }

        private val LINE = Regex("^(on|off) +(\\S+) +(\\d+) bytes +crc (\\S+).*")
        private fun modules(about: String) = about.lineSequence().mapNotNull { LINE.find(it.trim()) }.associate { m -> m.groupValues.let { it[2] to Module(it[1] == "on", it[3].toLong(), it[4]) } }

        /** Every setting that has a name, and small files as a whole. The switches of the modules aren't settings. */
        private fun settings(files: Map<String, ByteArray>): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            for ((p, b) in files.toSortedMap()) {
                if (p.endsWith(".en", true)) continue
                val s = p.substringAfter('/').substringAfter('/')
                if (!Files.isText(b)) { out[s] = "${b.size} bytes, %08x".format(Manifest.sum(b).crc); continue }
                val text = String(b, Charsets.ISO_8859_1).trim('\u0000', '\n', '\r', ' ')
                val named = text.lineSequence().mapNotNull { l -> Regex("^\\s*([\\w.\\- ]{1,60}?)\\s*=\\s*(.*?)\\s*$").find(l)?.groupValues }.toList()
                if (named.isEmpty()) out[s] = text.take(200) else for (n in named) out["$s: ${n[1]}"] = n[2].take(200)
            }
            return out
        }
    }
}

/** What differs between two sets of logs. */
class Compare(val a: LogSet, val b: LogSet, private val loose: Boolean) {
    enum class Kind { SAME, ONLY_A, ONLY_B, SKIP }
    /** [n]: in SKIP, so many lines are the same and left out. */
    class Line(val kind: Kind, val text: String, val n: Int = 0)
    /** [a] and [b]: the paths in each set. Null: it isn't there. */
    class Pair(val a: String?, val b: String?, val same: Boolean, val less: Int, val more: Int) { val name get() = (b ?: a)!!.substringAfterLast('/') }
    class Change(val what: String, val a: String, val b: String)

    val modules: List<Change> = (a.modules.keys + b.modules.keys).sorted().mapNotNull { m ->
        val x = a.modules[m]; val y = b.modules[m]
        fun say(z: LogSet.Module?) = if (z == null) "not there" else if (z.on) "on" else "off"
        if (x == null || y == null || x.on != y.on) Change(m, say(x), say(y)) else if (x.sum != y.sum) Change(m, "version ${x.sum}", "version ${y.sum}") else null
    }
    val settings: List<Change> = (a.settings.keys + b.settings.keys).sorted().mapNotNull { k -> val x = a.settings[k]; val y = b.settings[k]; if (x == y) null else Change(k, x ?: "not set", y ?: "not set") }

    val logs: List<Pair> = pairs().map { (x, y) ->
        val p = if (x == null || y == null) emptyList() else lines(x, y)
        Pair(x, y, x != null && y != null && p.all { it.kind == Kind.SAME }, p.count { it.kind == Kind.ONLY_A }, p.count { it.kind == Kind.ONLY_B })
    }.sortedWith(compareBy({ it.same }, { it.a == null || it.b == null }, { it.name }))

    /** The same name goes together. Of logs that are numbered through, the newest with the newest. */
    private fun pairs(): List<kotlin.Pair<String?, String?>> {
        val left = a.logs.keys.associateBy { it.uppercase() }.toMutableMap(); val right = b.logs.keys.associateBy { it.uppercase() }.toMutableMap()
        val out = ArrayList<kotlin.Pair<String?, String?>>()
        val numbered = { p: String -> p.uppercase().replace(Regex("\\d+(?=\\.[^.]*$)"), "#") }
        fun newest(s: LogSet, l: Collection<String>) = l.sortedWith(compareByDescending<String> { s.written[it] ?: 0 }.thenByDescending { it })
        val la = left.values.groupBy(numbered); val lb = right.values.groupBy(numbered)
        for ((k, x) in la) { val y = lb[k] ?: continue; if ('#' !in k) out += x[0] to y[0] else newest(a, x).zip(newest(b, y)).forEach { out += it.first to it.second } }
        for ((x, y) in out) { left -= x!!.uppercase(); right -= y!!.uppercase() }
        left.values.forEach { out += it to null }; right.values.forEach { out += null to it }
        return out
    }

    private fun text(s: LogSet, p: String) = String(s.logs.getValue(p), Charsets.ISO_8859_1).replace("\r\n", "\n").replace('\r', '\n').filter { it == '\n' || it == '\t' || it in ' '..'~' || it >= '\u00a0' }.trimEnd('\n').split('\n')
    /** Times and addresses are others at every start. */
    private fun plain(l: String) = if (!loose) l else l.replace(START, "").replace(HEX, "#").replace(LONG, "#").trim()

    fun lines(x: String, y: String): List<Line> = diff(text(a, x), text(b, y), ::plain)

    companion object {
        private val START = Regex("^[\\s\\[(]*\\d[\\d:.,/ -]*\\s*(ms|us|s)?\\b[\\])>:]*\\s*")
        private val HEX = Regex("\\b(0x)[0-9a-fA-F]+\\b")
        private val LONG = Regex("\\b\\d{4,}\\b")
        private const val MOST = 9_000_000L

        /** Line by line, what only one of them has. */
        fun diff(x: List<String>, y: List<String>, key: (String) -> String = { it }): List<Line> {
            val kx = x.map(key); val ky = y.map(key); var top = 0; var end = 0
            while (top < x.size && top < y.size && kx[top] == ky[top]) top++
            while (end < x.size - top && end < y.size - top && kx[x.size - 1 - end] == ky[y.size - 1 - end]) end++
            val out = ArrayList<Line>(); for (i in 0 until top) out += Line(Kind.SAME, y[i])
            val n = x.size - top - end; val m = y.size - top - end
            if (n.toLong() * m <= MOST) {
                // the longest that both have in common, from the end to the beginning
                val long = Array(n + 1) { ShortArray(m + 1) }
                for (i in n - 1 downTo 0) for (k in m - 1 downTo 0) long[i][k] = if (kx[top + i] == ky[top + k]) (long[i + 1][k + 1] + 1).toShort() else maxOf(long[i + 1][k], long[i][k + 1])
                var i = 0; var k = 0
                while (i < n || k < m) when {
                    i < n && k < m && kx[top + i] == ky[top + k] -> { out += Line(Kind.SAME, y[top + k]); i++; k++ }
                    k == m || i < n && long[i + 1][k] >= long[i][k + 1] -> out += Line(Kind.ONLY_A, x[top + i++])
                    else -> out += Line(Kind.ONLY_B, y[top + k++])
                }
            } else {
                // too long for that: whatever the other one doesn't have at all
                val hx = kx.toHashSet(); val hy = ky.toHashSet()
                for (i in top until top + n) if (kx[i] !in hy) out += Line(Kind.ONLY_A, x[i])
                for (k in top until top + m) out += Line(if (ky[k] in hx) Kind.SAME else Kind.ONLY_B, y[k])
            }
            for (i in y.size - end until y.size) out += Line(Kind.SAME, y[i])
            return out
        }

        /** Leaves out what is the same, but for [near] lines around each difference. */
        fun short(l: List<Line>, near: Int = 2): List<Line> {
            val keep = BooleanArray(l.size); for (i in l.indices) if (l[i].kind != Kind.SAME) for (k in maxOf(0, i - near)..minOf(l.size - 1, i + near)) keep[k] = true
            val out = ArrayList<Line>(); var i = 0
            while (i < l.size) if (keep[i]) out += l[i++] else { val from = i; while (i < l.size && !keep[i]) i++; if (i - from == 1) out += l[from] else out += Line(Kind.SKIP, "", i - from) }
            return out
        }
    }
}
