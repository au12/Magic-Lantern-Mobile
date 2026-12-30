package com.au12.mlm.core

import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipInputStream

/** What goes on a card: Magic Lantern, Filmback, or both, as they come in their zip. */
class Kit(val id: String, val name: String, val camera: String, val files: Map<String, ByteArray>, private val known: Set<String> = emptySet(), /** It says which modules are on, too. */ val choice: Boolean = false, private val said: Release? = null) {
    /** The same films are known as in [like]. */
    constructor(id: String, name: String, camera: String, files: Map<String, ByteArray>, like: Kit?, choice: Boolean) : this(id, name, camera, files, like?.known ?: emptySet(), choice, like?.said)
    /** Which Filmback is in it, if it says so. */
    val release: Release? by lazy { files.entries.firstOrNull { it.key.equals(Release.PATH, true) }?.let { Release.read(it.value) } ?: said }
    /** The same, with more films that are known to have come with Filmback: those before 0.6 for the 5D don't say it. */
    fun knowing(more: Set<String>) = Kit(id, name, camera, files, known + more, choice, said)
    val modules get() = files.keys.filter { it.startsWith("ML/modules/", true) && it.endsWith(".mo", true) }.map { it.substringAfterLast('/').dropLast(3).lowercase() }
    fun on(module: String) = files.keys.any { it.equals("ML/SETTINGS/$module.en", true) }
    val hasMl get() = files.keys.any { it.startsWith("ML/", true) }
    val hasFilmback get() = files.keys.any { it.startsWith("FILMBACK/", true) || it.equals("ML/modules/filmback.mo", true) }

    /** Without Filmback: only the Magic Lantern that it runs on. */
    fun mlOnly() = Kit(id, name, camera, files.filterKeys { !isFilmback(it) }, known, false, said)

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
            val key = "$id/$path/${n.first}/${n.size}/${n.time}/${data.contentHashCode()}"
            if (key in same) continue
            val now = try { v.bytes(n) } catch (e: CardError) { ByteArray(0) }
            if (now.contentEquals(data)) { same += key; continue }
            if (theirs(path, now)) continue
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

    /** Has somebody changed this film, or the order of the films? One that no camera could read is only damaged. */
    fun theirs(path: String, now: ByteArray) = path.startsWith("FILMBACK/FILMS/", true) && known.isNotEmpty() && now.isNotEmpty() && path.substringAfterLast('/').let { n ->
        !isKnown(n, now) && if (Films.isFilm(n)) Film.read(n, now) != null else Files.isText(now) }
    /** A film that has never come with Filmback. */
    fun own(path: String, b: ByteArray) = known.isNotEmpty() && Films.isFilm(path.substringAfterLast('/')) && !isKnown(path.substringAfterLast('/'), b)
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
            var count = 0
            // names that aren't in UTF-8 must not stop it
            ZipInputStream(zip.buffered(), Charsets.ISO_8859_1).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    if (++count > 20_000) throw IllegalArgumentException("There are too many files in that zip to be Magic Lantern")
                    val p = e.name.replace('\\', '/').trimStart('/')
                    if (e.isDirectory || p.split('/').any { it == ".." || it.startsWith("._") || it == ".DS_Store" || it == "__MACOSX" || it == "Icon\r" }) continue
                    val o = java.io.ByteArrayOutputStream(); val part = ByteArray(1 shl 16)
                    while (true) {
                        val n = z.read(part); if (n < 0) break
                        sum += n; if (sum > LARGEST) throw IllegalArgumentException("That zip is too large to be Magic Lantern")
                        o.write(part, 0, n)
                    }
                    all[p] = o.toByteArray()
                }
            }
            val starts = all.keys.filter { it.substringAfterLast('/').equals("autoexec.bin", true) }.map { it.dropLast("autoexec.bin".length) }.sortedBy { it.length }
            // the films alone, as au12/Filmback releases them
            val shelf = if (starts.isEmpty()) all.keys.filter { Regex("(^|.*/)FILMBACK/FILMS/[^/]+\\.FLM$", RegexOption.IGNORE_CASE).matches(it) }.map { it.dropLast(it.length - it.uppercase().lastIndexOf("FILMBACK/FILMS/")) }.distinct() else emptyList()
            if (starts.isEmpty() && shelf.size != 1) throw IllegalArgumentException(if (all.keys.any { it.endsWith(".zip", true) }) "There is another zip inside of that zip. Unpack it, and add the one inside" else "There is no autoexec.bin in that zip, so it isn't Magic Lantern")
            val whole = starts.filter { b -> all.keys.any { it.startsWith(b + "ML/", true) || it.startsWith(b + "FILMBACK/", true) } }
            if (whole.size > 1) throw IllegalArgumentException("There are ${whole.size} builds in that zip. Unpack it, and zip only the folder for your camera")
            val base = shelf.firstOrNull() ?: whole.firstOrNull() ?: starts[0]
            // a card doesn't tell large letters from small ones: of two with one name, the last one counts
            val named = LinkedHashMap<String, String>(); val files = LinkedHashMap<String, ByteArray>()
            for ((p, b) in all) if (p.startsWith(base)) {
                val q = p.substring(base.length)
                if (!goes(q, b.size)) continue
                if (!nameable(q)) throw IllegalArgumentException("That zip has a file whose name doesn't work on a card: $q")
                named.put(q.uppercase(), q)?.let { files.remove(it) }; files[q] = b
            }
            val known = all.entries.firstOrNull { it.key.endsWith("films-known.txt") }?.let { String(it.value, Charsets.ISO_8859_1).lines().toSet() } ?: emptySet()
            val said = all.entries.filter { it.key.substringAfterLast('/').equals("VERSION.TXT", true) }.minByOrNull { it.key.length }?.let { Release.read(it.value) }
            return Kit(id, name, camera, if (shelf.isEmpty()) files else files.filterKeys { it.startsWith("FILMBACK/FILMS/", true) || it.equals("FILMBACK/FILMS.PAK", true) }, known, false, said ?: Release.named(name))
        }

        /** No photos, nothing for the camera's photo folders, no papers, and never a firmware of Canon's: Magic Lantern's installer is much smaller. */
        private fun goes(p: String, size: Int): Boolean {
            val top = p.substringBefore('/').uppercase()
            if ('/' in p) return top !in setOf("DCIM", "MISC", "PRIVATE") && (OnCard.inside(p) || !Photos.isPhoto(p))
            if (p.endsWith(".fir", true)) return installer(p, size.toLong())
            return !Photos.isPhoto(p) && p.substringAfterLast('.', "").lowercase() !in setOf("txt", "md", "html", "htm", "pdf", "rtf", "sh", "zip") && top !in setOf("LICENSE", "README", "COPYING", "MAKEFILE")
        }
        fun installer(p: String, size: Long) = p.endsWith(".fir", true) && size < 2_000_000
        /** Can all parts of this path be names on a card? */
        fun nameable(p: String) = p.length < 200 && p.split('/').all { x -> x.isNotEmpty() && x != "." && x != ".." && !x.endsWith('.') && x.trim() == x && x.none { it < ' ' || it in "\"*:<>?|\\" } }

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
        val on = v.find(settings())?.let { d -> v.list(d).nodes.filter { it.name.endsWith(".en", true) }.map { it.name.dropLast(3).lowercase() } }.orEmpty().toSet()
        val files = data(all)
        val out = unfit(files, symbols(all))
        return files.map { (n, b) -> Module(n, n in on, b.size.toLong(), out[n].orEmpty()) }.sortedBy { it.name }
    }

    /** All of them, and which are on, without reading them. */
    fun names(): Map<String, Boolean> {
        val on = v.find(settings())?.let { d -> v.list(d).nodes.filter { it.name.endsWith(".en", true) }.map { it.name.dropLast(3).lowercase() } }.orEmpty().toSet()
        return folder?.takeIf { it.dir }?.let { v.list(it).nodes }.orEmpty().filter { !it.dir && it.name.endsWith(".mo", true) && !it.name.startsWith("._") }.map { it.name.dropLast(3).lowercase() }.sorted().associateWith { it in on }
    }

    /** Switched on, but not on the card. */
    fun gone(): List<String> {
        val have = folder?.takeIf { it.dir }?.let { v.list(it).nodes }.orEmpty().mapTo(HashSet()) { it.name.lowercase() }
        return v.find(settings())?.let { d -> v.list(d).nodes }.orEmpty().filter { !it.dir && it.name.endsWith(".en", true) && !it.name.startsWith("._") }.map { it.name.dropLast(3).lowercase() }.filter { "$it.mo" !in have }.sorted()
    }

    private fun data(all: List<Node>) = all.filter { it.name.endsWith(".mo", true) && !it.name.startsWith("._") }.associate { it.name.dropLast(3).lowercase() to v.bytes(it) }

    private fun symbols(all: List<Node>): Set<String>? {
        val syms = all.filter { it.name.endsWith(".sym", true) }
        // an older version may have left its own
        val sym = syms.takeIf { it.size > 1 }?.let { OnCard.installed(v)?.files?.keys?.let { k -> syms.firstOrNull { s -> k.any { it.equals("ML/modules/${s.name}", true) } } } } ?: syms.maxByOrNull { it.time } ?: return null
        return symbols(v.bytes(sym))
    }

    /** Would [data] work with the Magic Lantern on this card? Null: it isn't a module. */
    fun check(data: ByteArray): List<String>? {
        if (elf(data) == null) return null
        val d = folder ?: return emptyList()
        val all = v.list(d).nodes.filter { !it.dir }
        return unfit(data(all) + ("" to data), symbols(all))[""].orEmpty()
    }

    /** Which modules need which others: a function that one asks for, and only another module has. */
    fun needs(): Map<String, Set<String>> {
        val all = v.list(folder ?: return emptyMap()).nodes.filter { !it.dir }
        val elf = data(all).mapValues { elf(it.value) }; val names = symbols(all).orEmpty()
        return elf.mapValues { (m, e) -> e?.wanted.orEmpty().filter { it !in names }.mapNotNullTo(LinkedHashSet()) { f -> elf.entries.firstOrNull { it.key != m && f in it.value?.given.orEmpty() }?.key } }
    }

    fun switch(name: String, on: Boolean) {
        val path = "${settings()}/$name.en"
        val have = v.find(path)
        if (on && have == null) v.write(path, ByteArray(0)) else if (!on && have != null) v.drop(have)
    }

    fun add(name: String, data: ByteArray) { v.write("ML/modules/${name.lowercase()}.mo", data) }
    fun remove(name: String) { switch(name, false); v.find("ML/modules/$name.mo")?.let { v.drop(it) } }

    companion object {
        /** A program for the processor in these cameras. */
        fun isModule(b: ByteArray) = b.size >= 52 && b.be32(0) == 0x7F454C46L && b.u8(4) == 1 && b.u16(18) == 40

        /** What a Magic Lantern has to offer, from its .sym file. */
        fun symbols(sym: ByteArray): Set<String> { val out = HashSet<String>(); sym.text(0, sym.size).lineSequence().forEach { l -> l.trim().substringAfter(' ', "").trim().let { if (it.isNotEmpty()) out += it } }; return out }

        /**
         * Which of [modules], by name, ask for functions that neither [names] nor another module has, and for which.
         * Without [names], only damaged ones are known.
         */
        fun unfit(modules: Map<String, ByteArray>, names: Set<String>?): Map<String, List<String>> {
            val all = modules.mapValues { elf(it.value) }
            val given = all.values.flatMapTo(HashSet()) { it?.given.orEmpty() }
            return all.mapValues { (_, e) -> if (e == null) listOf("(damaged)") else if (names == null) emptyList() else e.wanted.filter { it !in names && it !in given } }.filterValues { it.isNotEmpty() }
        }

        private class Elf(val wanted: List<String>, val given: List<String>)

        /** The functions that a module wants from outside, and those that it has. Null if it isn't a module for these cameras. */
        private fun elf(b: ByteArray): Elf? = try {
            if (b.size < 52 || b.be32(0) != 0x7F454C46L || b.u8(4) != 1 || b.u16(18) != 40) null else {
                val at = b.u32(32).toInt(); val n = b.u16(48); val size = b.u16(46)
                val out = ArrayList<String>(); val given = ArrayList<String>()
                for (i in 0 until n) {
                    val s = at + i * size
                    if (b.u32(s + 4) != 2L) continue
                    val o = b.u32(s + 16).toInt(); val len = b.u32(s + 20).toInt()
                    val str = b.u32(at + b.u32(s + 24).toInt() * size + 16).toInt()
                    for (k in 1 until len / 16) {
                        val y = o + k * 16
                        val outside = b.u16(y + 14) == 0; val kind = b.u8(y + 12) shr 4
                        if (kind == 0 || outside && kind != 1) continue // only for itself, or it can do without
                        var z = str + b.u32(y).toInt(); val from = z
                        while (b[z] != 0.toByte()) z++
                        if (z > from) (if (outside) out else given) += b.text(from, z - from)
                    }
                }
                Elf(out, given)
            }
        } catch (e: IndexOutOfBoundsException) { null }
    }
}
