package com.au12.mlm.core

import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipInputStream

/** What goes on a card: Magic Lantern, Filmback, or both, as they come in their zip. */
class Kit(val id: String, val name: String, val camera: String, val files: Map<String, ByteArray>, private val known: Set<String> = emptySet()) {
    val hasMl get() = files.keys.any { it.startsWith("ML/", true) }
    val hasFilmback get() = files.keys.any { it.startsWith("FILMBACK/", true) || it.equals("ML/modules/filmback.mo", true) }

    /** Without Filmback: only the Magic Lantern that it runs on. */
    fun mlOnly() = Kit(id, name, camera, files.filterKeys { !isFilmback(it) }, known)

    class State(val missing: List<String>, val other: List<String>, val stray: List<String>)

    /** What of this kit isn't on the card as it should be. */
    fun compare(v: Volume, same: MutableSet<String> = HashSet()): State {
        val missing = ArrayList<String>(); val other = ArrayList<String>()
        val lists = HashMap<String, List<Node>?>()
        fun at(path: String): Node? {
            val dir = path.substringBeforeLast('/', "")
            val l = lists.getOrPut(dir.uppercase()) { v.find(dir)?.takeIf { it.dir }?.let { v.list(it).nodes } }
            return l?.firstOrNull { it.name.equals(path.substringAfterLast('/'), true) && !it.dir }
        }
        for ((path, data) in files) {
            val n = at(path)
            if (n == null) { // a module that somebody has switched off stays off
                if (!personal(path) || (path.endsWith(".en", true) && at("ML/modules/${path.substringAfterLast('/').dropLast(3)}.mo") == null)) missing += path; continue }
            if (personal(path)) continue
            val key = "$id/$path/${n.first}/${n.size}/${data.size}"
            if (key in same) continue
            val now = try { v.bytes(n) } catch (e: CardError) { ByteArray(0) }
            if (now.contentEquals(data)) { same += key; continue }
            if (path.startsWith("FILMBACK/FILMS/", true) && now.isNotEmpty() && known.isNotEmpty() && !isKnown(n.name, now)) continue // changed by hand: theirs
            other += path
        }
        val stray = STRAY.filter { at(it) != null }
        return State(missing, other, stray)
    }

    /** Puts everything on the card that isn't there or isn't right. */
    fun install(v: Volume, state: State = compare(v)) {
        for (p in state.stray) v.find(p)?.let { v.drop(it) }
        for (p in state.missing + state.other) { clear(v, p); v.write(p, files.getValue(p)) }
    }

    /** A file where a folder has to be, or the other way round, steps aside under another name. */
    private fun clear(v: Volume, path: String) {
        val parts = path.split('/').filter { it.isNotEmpty() }
        for (k in 1..parts.size) {
            val n = v.find(parts.take(k).joinToString("/")) ?: return
            if (n.dir == (k < parts.size)) continue
            val dir = n.parent!!; val c = v.chain(n).clusters
            v.drop(n, false)
            if (c.isNotEmpty()) v.attach(dir, (0..99).map { "OLD%02d".format(it) }.first { x -> v.list(dir).nodes.none { it.name.equals(x, true) } }, n.dir, c, n.size)
            return
        }
    }

    private fun isKnown(name: String, b: ByteArray) = "${cksum(b)} ${b.size} $name" in known

    companion object {
        private const val LARGEST = 200_000_000L
        val STRAY = listOf("script.req", "extend.m", "ML/modules/LOADING.LCK")
        /** Settings belong to the person: they are only made if they aren't there. */
        fun personal(p: String) = p.startsWith("ML/SETTINGS/", true)
        fun isFilmback(p: String) = p.startsWith("FILMBACK/", true) || p.substringAfterLast('/').startsWith("filmback.", true)

        /** A zip with a folder "card", like Filmback's, or one with autoexec.bin somewhere, like Magic Lantern's. */
        fun read(id: String, name: String, camera: String, zip: InputStream): Kit {
            val all = LinkedHashMap<String, ByteArray>()
            var sum = 0L
            ZipInputStream(zip.buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    val p = e.name.replace('\\', '/').trimStart('/')
                    if (e.isDirectory || p.split('/').any { it == ".." || it.startsWith("._") || it == ".DS_Store" || it == "__MACOSX" }) continue
                    val o = java.io.ByteArrayOutputStream(); val part = ByteArray(1 shl 16)
                    while (true) {
                        val n = z.read(part); if (n < 0) break
                        sum += n; if (sum > LARGEST) throw IllegalArgumentException("That zip is too large to be Magic Lantern")
                        o.write(part, 0, n)
                    }
                    all[p] = o.toByteArray()
                }
            }
            val start = all.keys.filter { it.substringAfterLast('/').equals("autoexec.bin", true) }.minByOrNull { it.length }
                ?: throw IllegalArgumentException("There is no autoexec.bin in that zip, so it isn't Magic Lantern")
            val base = start.dropLast("autoexec.bin".length)
            val files = all.filterKeys { it.startsWith(base) }.mapKeys { it.key.substring(base.length) }.filterKeys { it.isNotEmpty() && it.length < 200 }
            val known = all.entries.firstOrNull { it.key.endsWith("films-known.txt") }?.let { String(it.value, Charsets.ISO_8859_1).lines().toSet() } ?: emptySet()
            return Kit(id, name, camera, files, known)
        }

        /** The sum of the Unix program cksum. */
        fun cksum(b: ByteArray): Long {
            var c = 0
            fun add(x: Int) { c = c xor (x shl 24); for (i in 0 until 8) c = if (c < 0) (c shl 1) xor 0x04C11DB7 else c shl 1 }
            for (x in b) add(x.toInt() and 0xff)
            var n = b.size; while (n > 0) { add(n and 0xff); n = n ushr 8 }
            return c.inv().toLong() and 0xffffffffL
        }
    }
}

/** Magic Lantern's modules on a card. */
class Modules(private val v: Volume) {
    class Module(val name: String, val on: Boolean, val size: Long, /** Functions it asks for that this Magic Lantern doesn't have. */ val missing: List<String>) {
        val fits get() = missing.isEmpty()
    }

    private val folder get() = v.find("ML/modules")

    /** Where Magic Lantern keeps what is switched on: its settings, or the folder of the preset in use. */
    private fun settings(): String {
        val set = v.find("ML/SETTINGS/CURRENT.SET") ?: return "ML/SETTINGS"
        val name = v.bytes(set, 0, 64).let { it.text(0, it.size) }.trim('\u0000', ' ', '\n', '\r')
        return if (name.isNotEmpty() && name.all { it.isLetterOrDigit() || it in "_-~" } && v.find("ML/SETTINGS/$name")?.dir == true) "ML/SETTINGS/$name" else "ML/SETTINGS"
    }

    fun list(): List<Module> {
        val all = v.list(folder ?: return emptyList()).nodes.filter { !it.dir }
        val names = symbols(all)
        val on = v.find(settings())?.let { d -> v.list(d).nodes.filter { it.name.endsWith(".en", true) }.map { it.name.dropLast(3).lowercase() } }.orEmpty().toSet()
        return all.filter { it.name.endsWith(".mo", true) && !it.name.startsWith("._") }.map {
            Module(it.name.dropLast(3).lowercase(), it.name.dropLast(3).lowercase() in on, it.size, missing(v.bytes(it), names))
        }.sortedBy { it.name }
    }

    private fun symbols(all: List<Node>): Set<String>? {
        val syms = all.filter { it.name.endsWith(".sym", true) }
        // an older version may have left its own
        val sym = syms.takeIf { it.size > 1 }?.let { OnCard.installed(v)?.files?.keys?.let { k -> syms.firstOrNull { s -> k.any { it.equals("ML/modules/${s.name}", true) } } } } ?: syms.maxByOrNull { it.time } ?: return null
        val out = HashSet<String>()
        v.bytes(sym).let { it.text(0, it.size) }.lineSequence().forEach { l -> l.trim().substringAfter(' ', "").trim().let { if (it.isNotEmpty()) out += it } }
        return out
    }

    /** Would [data] work with the Magic Lantern on this card? Null: it isn't a module. */
    fun check(data: ByteArray): List<String>? {
        if (elf(data) == null) return null
        val d = folder ?: return emptyList()
        return missing(data, symbols(v.list(d).nodes.filter { !it.dir }))
    }

    fun switch(name: String, on: Boolean) {
        val path = "${settings()}/$name.en"
        val have = v.find(path)
        if (on && have == null) v.write(path, ByteArray(0)) else if (!on && have != null) v.drop(have)
    }

    fun add(name: String, data: ByteArray) { v.write("ML/modules/${name.lowercase()}.mo", data) }
    fun remove(name: String) { switch(name, false); v.find("ML/modules/$name.mo")?.let { v.drop(it) } }

    private fun missing(b: ByteArray, names: Set<String>?): List<String> {
        val e = elf(b) ?: return listOf("(damaged)")
        return if (names == null) emptyList() else e.filter { it !in names }
    }

    /** The functions that a module wants from outside. Null if it isn't a module for these cameras. */
    private fun elf(b: ByteArray): List<String>? = try {
        if (b.size < 52 || b.be32(0) != 0x7F454C46L || b.u8(4) != 1 || b.u16(18) != 40) null else {
            val at = b.u32(32).toInt(); val n = b.u16(48); val size = b.u16(46)
            val out = ArrayList<String>()
            for (i in 0 until n) {
                val s = at + i * size
                if (b.u32(s + 4) != 2L) continue
                val o = b.u32(s + 16).toInt(); val len = b.u32(s + 20).toInt()
                val str = b.u32(at + b.u32(s + 24).toInt() * size + 16).toInt()
                for (k in 1 until len / 16) {
                    val y = o + k * 16
                    if (b.u16(y + 14) != 0 || b.u8(y + 12) shr 4 != 1) continue // defined, or not global
                    var z = str + b.u32(y).toInt(); val from = z
                    while (b[z] != 0.toByte()) z++
                    if (z > from) out += b.text(from, z - from)
                }
            }
            out
        }
    } catch (e: IndexOutOfBoundsException) { null }
}
