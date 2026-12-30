package com.au12.mlm.core

import java.io.File

/** What a film recipe says about itself. The camera's own program reads the rest. */
class Film(val file: String, val name: String, val maker: String, val desc: String, val kind: String, val accent: Int, val accent2: Int, val bytes: ByteArray) {
    val sum = Manifest.sum(bytes).crc
    companion object {
        const val MOST = 4096
        /** Null: a camera couldn't use it. */
        fun read(file: String, b: ByteArray): Film? {
            if (b.isEmpty() || b.size > MOST || !Files.isText(b)) return null
            val all = HashMap<String, String>(); var raw = false
            for (l in String(b, Charsets.ISO_8859_1).lineSequence()) {
                val t = l.trim(); if (t.startsWith("[")) raw = t.uppercase().startsWith("[RAW]")
                if (raw || t.isEmpty() || t.startsWith("#")) continue
                all[t.substringBefore(' ').substringBefore('\t').uppercase()] = t.substringAfter(' ', t.substringAfter('\t', "")).trim()
            }
            val name = all["NAME"]?.takeIf { it.isNotEmpty() } ?: return null
            fun color(k: String, d: Int) = all[k]?.split(Regex("\\s+"))?.mapNotNull { it.toIntOrNull()?.coerceIn(0, 255) }?.takeIf { it.size >= 3 }?.let { (it[0] shl 16) or (it[1] shl 8) or it[2] } ?: d
            return Film(file, name.take(40), all["MAKER"].orEmpty().take(40), all["DESC"].orEmpty().take(120), if ("BW" in all) "BW" else (all["KIND"] ?: "NEGATIVE").uppercase(), color("ACCENT", 0xE6A03C), color("ACCENT2", 0xEBEBEB), b)
        }
    }
}

/** Filmback's films on a card, in the order in which the camera shows them. */
object Films {
    const val FOLDER = "FILMBACK/FILMS"
    private const val ORDER = "$FOLDER/ORDER.TXT"
    /** What the camera takes for a film: its name has 24 letters at most. */
    fun isFilm(n: String) = n.length in 5..24 && n[0] != '.' && n[0] != '_' && (n.endsWith(".FLM", true) || n.endsWith(".FS", true))
    /** How many a camera can read. Filmback for the 5D stopped at 40 up to 0.5.0. [version]: of the Filmback, null if it doesn't say. */
    fun most(camera: String?, version: String?) = if (camera == "5D" && Release.compare(version, "0.6.0-a") < 0) 40 else 56

    fun count(k: Kit) = k.files.keys.count { it.startsWith("$FOLDER/", true) && isFilm(it.substringAfterLast('/')) }

    fun list(v: Volume): List<Film> {
        val d = v.find(FOLDER)?.takeIf { it.dir } ?: return emptyList()
        val all = v.list(d).nodes.filter { !it.dir && isFilm(it.name) && it.size in 1..Film.MOST.toLong() }.mapNotNull { Film.read(it.name, v.bytes(it)) }
        val order = v.find(ORDER)?.takeIf { !it.dir }?.let { String(v.bytes(it, 0, Film.MOST), Charsets.ISO_8859_1) }.orEmpty().lines().map { it.trim().uppercase() }
        return sort(all, order)
    }
    /** As the camera does it: first those in ORDER.TXT, then the others by name. */
    fun sort(all: List<Film>, order: List<String>): List<Film> = all.sortedWith(compareBy<Film>({ f -> order.indexOf(f.file.uppercase()).let { if (it < 0) Int.MAX_VALUE else it } }, { it.file.uppercase() }))

    /**
     * Makes the shelf on the card just this. Films that aren't in [want] go; the others are written if they differ. What
     * the app has on its list goes off it where it isn't [kit]'s any more, so that no repair brings a film back.
     */
    fun set(v: Volume, want: List<Film>, kit: Kit?) {
        val now = list(v); val names = want.map { it.file.uppercase() }
        if (names.toSet().size != names.size || want.any { !isFilm(it.file) || !Kit.nameable(it.file) || Film.read(it.file, it.bytes) == null }) throw CardError("Two films have the same file name")
        OnCard.adopt(v, kit)
        val touched = LinkedHashSet<String>()
        for (f in now) if (f.file.uppercase() !in names) { v.find("$FOLDER/${f.file}")?.let { v.drop(it) }; touched += "$FOLDER/${f.file}" }
        for (f in want) if (now.firstOrNull { it.file.equals(f.file, true) }?.sum != f.sum) { v.write("$FOLDER/${f.file}", f.bytes); touched += "$FOLDER/${f.file}" }
        if (list(v).map { it.file.uppercase() } != names) { v.write(ORDER, want.joinToString("") { it.file + "\n" }.toByteArray(Charsets.ISO_8859_1)); touched += ORDER }
        OnCard.mine(v, touched, kit)
    }

    /** The number that `cksum` gives, as in Filmback's SHIPPED.TXT. */
    fun cksum(b: ByteArray): Long {
        var c = 0
        fun put(x: Int) { c = c xor (x shl 24); repeat(8) { c = if (c < 0) (c shl 1) xor 0x04C11DB7 else c shl 1 } }
        for (x in b) put(x.toInt()); var n = b.size; while (n > 0) { put(n and 255); n = n ushr 8 }
        return c.inv().toLong() and 0xFFFFFFFFL
    }
    /** The numbers in SHIPPED.TXT: all films that have ever come with Filmback. */
    fun known(text: String): Set<Long> = text.lineSequence().mapNotNull { it.trim().substringBefore(' ').toLongOrNull() }.toHashSet()
    /** What the app has newer: films in [on] that came with Filmback, that nobody has changed, and that [shipped] has otherwise. */
    fun newer(on: List<Film>, shipped: List<Film>, known: Set<Long>): List<Film> = on.mapNotNull { f -> shipped.firstOrNull { it.file.equals(f.file, true) && it.sum != f.sum }?.takeIf { cksum(f.bytes) in known } }

    /** A name for a file that a camera can show, and that nothing else has. */
    fun fileName(name: String, taken: Collection<String>): String {
        val all = taken.mapTo(HashSet()) { it.uppercase().substringBeforeLast('.') }
        val base = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(8).ifEmpty { "FILM" }
        if (base !in all) return "$base.FLM"
        for (i in 2..999) { val x = base.take(8 - "$i".length) + i; if (x !in all) return "$x.FLM" }
        return "$base.FLM"
    }
}

/** Films on the phone: one's own ones, and those that were taken off a card. */
class FilmStore(private val dir: File) {
    fun list(): List<Film> = dir.listFiles().orEmpty().filter { Films.isFilm(it.name) }.sortedByDescending { it.lastModified() }.mapNotNull { try { Film.read(it.name, it.readBytes()) } catch (e: java.io.IOException) { null } }
    /**
     * Keeps [bytes], under the name of [like] if it is that film with changes. [taken]: names that others have. Null: it isn't a film.
     */
    fun keep(bytes: ByteArray, like: String?, taken: Collection<String>): Film? {
        val f = Film.read("X.FLM", bytes) ?: return null; val all = list()
        all.firstOrNull { it.sum == f.sum }?.let { return it }
        // the same film, made anew
        val file = all.firstOrNull { it.name.equals(f.name, true) }?.file ?: like?.takeIf { x -> Films.isFilm(x) && taken.none { it.equals(x, true) } } ?: Films.fileName(f.name, taken + all.map { it.file })
        dir.mkdirs(); val part = File(dir, "new.part"); part.writeBytes(bytes)
        if (!part.renameTo(File(dir, file))) throw java.io.IOException("The phone can't keep this film")
        return Film.read(file, bytes)
    }
    fun drop(file: String) { if (Films.isFilm(file) && '/' !in file) File(dir, file).delete() }
}
