package com.au12.mlm.core

/** What a release of Filmback says about itself, in FILMBACK/VERSION.TXT. Words that the app doesn't know don't matter. [camera]: "any" for films alone. */
class Release(val version: String, val camera: String? = null, val firmware: String? = null, val films: String? = null, val lantern: String? = null) {
    companion object {
        const val PATH = "FILMBACK/VERSION.TXT"
        fun read(b: ByteArray): Release? {
            if (b.isEmpty() || b.size > 4096 || !Files.isText(b)) return null
            val l = String(b, Charsets.ISO_8859_1).removePrefix("\u00EF\u00BB\u00BF").lines().map { it.trim() }
            if (!l[0].equals("Filmback", true)) return null
            val m = l.drop(1).filter { ' ' in it }.associate { it.substringBefore(' ').lowercase() to it.substringAfter(' ').trim().take(80) }
            return Release(m["version"]?.takeIf { Regex("[\\w.+-]{1,30}").matches(it) } ?: return null, m["camera"]?.let { if (it.equals("any", true)) "any" else it.uppercase() }, m["firmware"]?.takeIf { Regex("\\d+(\\.\\d+)+").matches(it) }, m["films"], m["lantern"])
        }
        fun of(v: Volume): Release? = v.find(PATH)?.takeIf { !it.dir && it.size in 1..4096 }?.let { try { read(v.bytes(it)) } catch (e: CardError) { null } }
        /** Releases from before there was that file say it in their name: Filmback-5DC-0.5.0.zip. */
        fun named(name: String): Release? = Regex("^Filmback-(5DC|EOSR)-((?:\\d+(?:\\.\\d+)*)?(?:-?[a-z]+\\d*)?)(?:\\s*\\(\\d+\\))?(?:\\.zip)?$", RegexOption.IGNORE_CASE).find(name.substringAfterLast('/'))?.takeIf { it.groupValues[2].isNotEmpty() }
            ?.let { Release(it.groupValues[2], if (it.groupValues[1].equals("5DC", true)) "5D" else "R") }

        /** Which of two is newer, as compareTo says it. 0.10 comes after 0.9, and 0.6.0-test4 before 0.6.0. Null, a version nobody knows, comes before all. */
        fun compare(a: String?, b: String?): Int {
            if (a == null || b == null) return (a != null).compareTo(b != null)
            fun numbers(s: String) = s.substringBefore('-').split('.').map { it.toLongOrNull() ?: 0 }
            val x = numbers(a); val y = numbers(b)
            for (i in 0 until maxOf(x.size, y.size)) (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 }).let { if (it != 0) return it }
            fun test(s: String) = if (s.firstOrNull()?.isDigit() == false) s else s.substringAfter('-', "")
            val p = test(a).lowercase(); val q = test(b).lowercase()
            if (p.isEmpty() || q.isEmpty()) return p.isEmpty().compareTo(q.isEmpty())
            val word = { s: String -> s.takeWhile { !it.isDigit() } }; val number = { s: String -> s.dropWhile { !it.isDigit() }.takeWhile { it.isDigit() }.toLongOrNull() ?: 0 }
            return word(p).compareTo(word(q)).let { if (it != 0) it else number(p).compareTo(number(q)) }
        }
    }
}

/** The parts of a release that can go onto a card by themselves. */
enum class Piece { PROGRAM, FILMS, LANTERN }

/** A newer Filmback in the place of the one on a card, whole or in parts. What belongs to the person stays: settings, own films, the order of the films. */
object Update {
    /**
     * What a release would change. [lantern]: files of Magic Lantern that differ. [needs]: its program doesn't run with the
     * Magic Lantern on the card. [clash]: modules on the card that wouldn't load with the new one. [own]: films that somebody
     * has changed, [off]: that somebody has taken away, [over]: that the camera has no room for.
     */
    class Look(val has: String?, val version: String?, val program: Boolean, val lantern: Int, val needs: Boolean, val clash: List<String>, val fresh: List<String>, val better: List<String>, val own: Int, val off: Int, val over: Int) {
        val films get() = fresh.isNotEmpty() || better.isNotEmpty()
        /** What a tap would do, as long as nobody has chosen otherwise. */
        val advice: Set<Piece> get() = buildSet { if (program) add(Piece.PROGRAM); if (films) add(Piece.FILMS); if (lantern > 0 && (needs || clash.isEmpty())) add(Piece.LANTERN) }
        /** Its films ask for things that the Filmback on the card may not know, from before releases said what they are. */
        val early get() = has == null
        val nothing get() = !program && !films && lantern == 0
    }

    /** The program that starts is Filmback's own in the 5D, and Magic Lantern's in the others. */
    fun piece(k: Kit, p: String) = when { p.startsWith("${Films.FOLDER}/", true) || p.equals("FILMBACK/FILMS.PAK", true) -> Piece.FILMS; Kit.isFilmback(p) || !k.hasMl -> Piece.PROGRAM; else -> Piece.LANTERN }

    /** Does the card's Magic Lantern have everything that [k]'s Filmback asks for? */
    fun runs(v: Volume, k: Kit): Boolean = k.files.entries.firstOrNull { it.key.equals("ML/modules/filmback.mo", true) }?.let { Modules(v).check(it.value)?.isEmpty() == true } ?: true

    private fun same(v: Volume, p: String, b: ByteArray) = v.find(p)?.let { n -> !n.dir && n.size == b.size.toLong() && (b.isEmpty() || v.bytes(n).contentEquals(b)) } == true

    /** The films of Filmback up to 0.5.0. */
    internal const val FIRST = "ACROS100 CINE800T DELTA32 EKTACHR EKTAR100 FP4 GOLD200 HP5 KODACHRM PLAIN PORTR160 PORTR400 PORTR800 PRO400H PROVIA SUPERIA4 TMAX100 TRIX400 ULTRAMAX VELVIA50 VISION5"

    private class Shelf(val write: Set<String>, val fresh: List<String>, val better: List<String>, val own: Int, val off: Int, val over: Int)
    private fun films(v: Volume, k: Kit, was: Kit?, most: Int): Shelf {
        val had = OnCard.installed(v)?.files?.keys?.mapTo(HashSet()) { it.uppercase() }
        // it may be a newer one than was once put on this card. Then only the first films are known to have been there, or all of them if one of the later ones is
        val like = was?.takeIf { it.hasFilmback } ?: k; val old = Release.of(v)?.version != like.release?.version
        val first = FIRST.split(' ').mapTo(HashSet()) { "${Films.FOLDER}/$it.FLM".uppercase() }
        val those = like.files.keys.filter { it.startsWith("${Films.FOLDER}/", true) && it.endsWith(".FLM", true) }.mapTo(HashSet()) { it.uppercase() }
        val before = if (!old || had != null && those.any { it !in first && it in had }) those else those.filterTo(HashSet()) { it in first }
        val order = k.files.entries.firstOrNull { it.key.equals("${Films.FOLDER}/ORDER.TXT", true) }?.let { String(it.value, Charsets.ISO_8859_1) }.orEmpty().lines().map { it.trim().uppercase() }
        val all = Films.sort(k.files.filterKeys { it.startsWith("${Films.FOLDER}/", true) && Films.isFilm(it.substringAfterLast('/')) }.mapNotNull { (p, b) -> Film.read(p.substringAfterLast('/'), b) }, order)
        val write = LinkedHashSet<String>(); val fresh = ArrayList<String>(); val better = ArrayList<String>(); var own = 0; var off = 0; var over = 0
        var room = most - Films.list(v).size
        for (f in all) {
            val p = "${Films.FOLDER}/${f.file}"; val n = v.find(p)?.takeIf { !it.dir && it.size > 0 }
            when {
                n != null -> if (!same(v, p, f.bytes)) { if (k.theirs(p, v.bytes(n))) own++ else { better += f.name; write += p.uppercase() } }
                // the app had put it there, and somebody has taken it off since
                had != null && had.any { it.startsWith("${Films.FOLDER}/", true) } && p.uppercase() in before && p.uppercase() !in had -> off++
                room <= 0 -> over++
                else -> { room--; fresh += f.name; write += p.uppercase() }
            }
        }
        val o = "${Films.FOLDER}/ORDER.TXT"; val n = v.find(o)?.takeIf { !it.dir && it.size > 0 }
        if (write.isNotEmpty() && (n == null || !k.theirs(o, v.bytes(n)))) write += o
        return Shelf(write, fresh, better, own, off, over)
    }

    /** [was]: the build that the card's list speaks of. Only reads. */
    fun look(v: Volume, k: Kit, was: Kit?): Look {
        val program = k.files.any { (p, b) -> piece(k, p) == Piece.PROGRAM && !Kit.personal(p) && !same(v, p, b) }
        val gone = OnCard.installed(v).let { had -> OnCard.leftOut(k, had, k.files.keys.filter { v.find(it) == null }) }
        val lantern = if (!k.hasMl) 0 else k.files.count { (p, b) -> piece(k, p) == Piece.LANTERN && !Kit.personal(p) && p !in gone && !same(v, p, b) }
        val clash = if (lantern == 0) emptyList() else {
            val on = Modules(v).list().filter { it.on && it.fits && it.name !in k.modules }.map { it.name }
            val sym = k.files.entries.firstOrNull { it.key.startsWith("ML/modules/", true) && it.key.endsWith(".sym", true) }?.let { Modules.symbols(it.value) }
            val all = k.files.filterKeys { it.startsWith("ML/modules/", true) && it.endsWith(".mo", true) }.mapKeys { it.key.substringAfterLast('/').dropLast(3).lowercase() } + on.mapNotNull { m -> v.find("ML/modules/$m.mo")?.let { m to v.bytes(it) } }
            Modules.unfit(all, sym).keys.filter { it in on }
        }
        val now = Release.of(v)?.version; val s = films(v, k, was, Films.most(k.camera, if (program) k.release?.version else now))
        return Look(now, k.release?.version, program, lantern, !runs(v, k), clash, s.fresh, s.better, s.own, s.off, s.over)
    }

    /** Puts [pieces] of [k] on the card, and writes down what is there now. */
    fun apply(v: Volume, k: Kit, was: Kit?, pieces: Set<Piece>) {
        if (Piece.PROGRAM in pieces && Piece.LANTERN !in pieces && !runs(v, k)) throw CardError("This Filmback needs the Magic Lantern that comes with it. Switch that on, too")
        if (pieces == setOf(Piece.FILMS) && Release.of(v) == null) throw CardError("The Filmback on this card is too old for these films. Put a newer one on it first")
        val added = k.hasMl && v.find("ML/modules/filmback.mo") == null
        if (k.hasMl && v.find("ML/modules") == null) throw CardError("Magic Lantern has to be on the card first")
        val had = OnCard.installed(v); val names = k.files.keys.mapTo(HashSet()) { it.uppercase() }
        val s = if (Piece.FILMS in pieces) films(v, k, was, Films.most(k.camera, if (Piece.PROGRAM in pieces) k.release?.version else Release.of(v)?.version)) else null
        val files = k.files.filterKeys { p -> val x = piece(k, p)
            x in pieces && !(Kit.personal(p) && Kit.isFilmback(p)) && (x != Piece.FILMS || p.equals("FILMBACK/FILMS.PAK", true) || p.uppercase() in s!!.write) }
        // what this release doesn't have any more goes, if nobody has changed it. Films stay
        val old = had?.files.orEmpty().filterKeys { it.uppercase() !in names && piece(k, it).let { x -> x != Piece.FILMS && x in pieces } }
        OnCard.take(v, old)
        if (Piece.LANTERN in pieces) for (n in v.find("ML/modules")?.takeIf { it.dir }?.let { v.list(it).nodes }.orEmpty()) if (!n.dir && n.name.endsWith(".sym", true) && "ML/MODULES/${n.name.uppercase()}" !in names) v.drop(n)
        Kit(k.id, k.name, k.camera, files, k, false).install(v)
        if (added && Piece.PROGRAM in pieces) Modules(v).switch("filmback", true)
        // one module that asks for something which isn't there keeps all of them from loading
        if (Piece.LANTERN in pieces) for (m in Modules(v).list()) if (m.on && !m.fits && m.name !in k.modules) Modules(v).switch(m.name, false)
        val new = Manifest.of(k).files.filterKeys { p -> p in files || had != null && had.files.keys.any { it.equals(p, true) } || (had == null || piece(k, p) == Piece.LANTERN) }.filter { (p, x) -> v.find(p)?.let { n -> !n.dir && n.size == x.size && Manifest.sum(v.bytes(n)) == x } == true }
        val rest = had?.files.orEmpty().filterKeys { p -> p !in old && new.keys.none { it.equals(p, true) } }
        // from now on it is this release, if all that isn't Filmback is as it comes with it. Otherwise it stays what it was, a bundle too, with another Filmback in it
        if (Piece.PROGRAM in pieces && whole(v, k) && !(k.hasMl && had != null && was?.choice == true)) v.write(OnCard.LIST, Manifest(k.id, k.name, k.camera, rest.filterKeys { it.uppercase() !in names || piece(k, it) == Piece.FILMS } + new).text().toByteArray())
        else if (had != null) v.write(OnCard.LIST, Manifest(had.id, had.name, had.camera, rest + new).text().toByteArray())
    }
    /** Is the Magic Lantern on the card just [k]'s, but for modules that somebody has taken off? */
    fun whole(v: Volume, k: Kit) = k.files.all { (p, b) -> Kit.personal(p) || (k.hasMl && Kit.isFilmback(p)) || Films.FOLDER.let { p.startsWith("$it/", true) } || same(v, p, b) || (p.endsWith(".mo", true) && v.find(p) == null) }
}
