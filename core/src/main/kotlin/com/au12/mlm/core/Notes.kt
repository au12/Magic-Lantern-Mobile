package com.au12.mlm.core

import java.io.File

/** What a module says about itself: its makers write a name, a version and when it was built into it. */
class Notes(private val all: Map<String, String>) {
    private fun word(vararg k: String) = k.firstNotNullOfOrNull { x -> all.entries.firstOrNull { it.key.equals(x, true) }?.value?.trim()?.takeIf { it.isNotEmpty() } }
    val name get() = word("Name")
    /** Built when, in UTC. */
    val built get() = word("Build date")?.let { Regex("\\d{4}-\\d\\d-\\d\\d( \\d\\d:\\d\\d)?").find(it)?.value ?: it.take(40) }
    /** Which state of its source: a version, or the first letters of a commit. */
    val version get() = (word("Version") ?: word("Last update")?.lineSequence()?.firstOrNull())?.take(60)
    /** In a line. Empty if it says nothing. */
    val line get() = listOfNotNull(version, built?.let { "built $it" }).joinToString(", ")

    companion object {
        /** From a module's file. Where the texts lie is only written down for whoever loads it, so this reads it as the camera does. */
        fun of(b: ByteArray): Notes = Notes(try { read(b) } catch (e: IndexOutOfBoundsException) { emptyMap() })

        private fun read(b: ByteArray): Map<String, String> {
            if (!Modules.isModule(b)) return emptyMap()
            val at = b.u32(32).toInt(); val size = b.u16(46); val n = b.u16(48)
            fun head(i: Int) = at + i * size
            fun file(i: Int) = b.u32(head(i) + 16).toInt()
            fun text(from: Int): String { var z = from; while (b[z] != 0.toByte()) z++; return String(b, from, z - from, Charsets.UTF_8) }
            val names = file(b.u16(50))
            val own = (0 until n).firstOrNull { text(names + b.u32(head(it)).toInt()) == ".module_strings" } ?: return emptyMap()
            val out = LinkedHashMap<String, String>(); val where = java.util.TreeMap<Int, Int>()
            for (i in 0 until n) if (b.u32(head(i) + 4) == 9L && b.u32(head(i) + 28).toInt() == own) {
                val from = file(i); val syms = file(b.u32(head(i) + 24).toInt())
                for (k in 0 until b.u32(head(i) + 20).toInt() / 8) {
                    val o = b.u32(from + k * 8).toInt(); val info = b.u32(from + k * 8 + 4)
                    val y = syms + (info ushr 8).toInt() * 16; val home = b.u16(y + 14)
                    if (home == 0 || home >= n) continue
                    where[o] = file(home) + b.u32(y + 4).toInt() + b.u32(file(own) + o).toInt()
                }
            }
            for ((o, a) in where) if (o % 8 == 0) { val v = where[o + 4] ?: continue; if (out.size < 60) out[text(a)] = text(v) }
            return out
        }
    }
}

/** Modules that made room for another version, kept on the phone: the newest few of each. */
class Kept(private val dir: File) {
    /** [id]: when it was put aside. */
    class One(val id: String, val module: String, val time: Long, val size: Long, val sum: Long, /** What it was called for itself. */ val line: String, val file: File)

    fun list(module: String? = null): List<One> = (if (module != null) listOf(File(dir, module)) else dir.listFiles { f -> f.isDirectory }.orEmpty().toList()).flatMap { d ->
        d.listFiles { f -> f.name.endsWith(".mo") }.orEmpty().mapNotNull { f -> try { val b = f.readBytes(); One("${d.name}/${f.name}", d.name, f.name.dropLast(3).toLong(), b.size.toLong(), Manifest.sum(b).crc, Notes.of(b).line, f) } catch (e: Exception) { null } }
    }.sortedByDescending { it.time }

    /** The same one isn't kept twice. */
    fun keep(module: String, b: ByteArray, time: Long) {
        if (!OK.matches(module)) return
        val d = File(dir, module).apply { mkdirs() }; val s = Manifest.sum(b)
        list(module).filter { it.sum == s.crc && it.size == s.size }.forEach { it.file.delete() }
        val part = File(d, "new"); part.writeBytes(b)
        if (!part.renameTo(File(d, "%015d.mo".format(time)))) throw java.io.IOException("The phone can't keep the old $module")
        list(module).drop(MOST).forEach { it.file.delete() }
    }
    fun find(id: String) = list(id.substringBefore('/')).firstOrNull { it.id == id }
    fun drop(id: String) { find(id)?.file?.delete() }

    companion object { const val MOST = 5; private val OK = Regex("[a-z0-9_~-]{1,20}") }
}
