package com.au12.mlm.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Something to put on a card. A build is Magic Lantern as its makers have zipped it, and never changed. A bundle is one
 * of those builds with a choice of modules and files of one's own.
 */
data class Pack(
    val id: String, val name: String, val bundle: Boolean, val camera: String, val firmware: String?, val version: String?,
    /** All its modules, and those that are on. */
    val modules: List<String>, val on: Set<String>,
    /** Files of one's own, by their place on the card, with their size. Only in a bundle. */
    val own: Map<String, Long> = emptyMap(),
    /** The build that a bundle is made of. */
    val base: String? = null, val bytes: Long = 0, val builtIn: Boolean = false,
    /** Has a file that the camera's firmware menu runs, to be able to start from cards from then on. */
    val fir: Boolean = false,
    /** Modules that ask for functions which this Magic Lantern doesn't have, and for which. Empty as well if it doesn't say what it has. */
    val unfit: Map<String, List<String>> = emptyMap(),
    /** Which Filmback is in it, if it says so. */
    val release: String? = null,
) {
    /** Filmback is in it. */
    val filmback get() = "filmback" in modules || (camera == "5D" && modules.isEmpty())
}

/** What a file from outside turned out to be. */
sealed class Incoming {
    class Build(val pack: Pack?, val name: String, val kit: Kit) : Incoming()
    class Bundle(val name: String, val camera: String, val build: String?) : Incoming()
    class Module(val name: String, val data: ByteArray) : Incoming()
    /** Films of Filmback, and nothing to start a camera with. [camera]: null: for all of them. */
    class Films(val name: String, val version: String?, val camera: String?, val kit: Kit) : Incoming()
    /** Nothing for this app. [why] is a whole sentence. */
    class No(val why: String) : Incoming()
}

/** The builds and bundles that the app keeps. [builtIn]: only for practice, and [asset] opens them. */
class Library(private val dir: File, private val builtIn: List<Built> = emptyList(), /** SHIPPED.TXT of au12/Filmback. */ private val shipped: () -> String = { "" }, private val asset: (String) -> InputStream = { throw IOException("Not there") }) {
    private val came by lazy { shipped().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet() }
    class Built(val id: String, val file: String, val name: String, val camera: String, val version: String)

    /** Counts up with every change: a plan that was made before one of them may be out of date. */
    @Volatile var changes = 0; private set

    init { // what a full phone or a sudden end has left halfway
        dir.mkdirs()
        for (f in dir.listFiles().orEmpty()) if (f.name.endsWith(".part") || (f.name.endsWith(".txt") && !File(dir, f.name.dropLast(4) + ".zip").exists())) f.delete()
    }

    private val kits = object : LinkedHashMap<String, Kit>(4, 0.75f, true) { override fun removeEldestEntry(e: Map.Entry<String, Kit>) = size > 2 }
    private val known = HashMap<String, Pack>()
    private fun file(id: String) = File(dir, "$id.zip")

    @Synchronized fun all(): List<Pack> {
        val mine = dir.listFiles { f -> f.name.endsWith(".zip") }.orEmpty().sortedByDescending { it.lastModified() }.mapNotNull { f ->
            val id = f.name.dropLast(4)
            try { known.getOrPut(id) { look(id) } } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null }
        }
        return mine + builtIn.map { b -> known.getOrPut(b.id) { look(b.id) } }
    }
    fun find(id: String?) = id?.let { i -> all().firstOrNull { it.id == i } }

    private fun look(id: String): Pack {
        builtIn.firstOrNull { it.id == id }?.let { b -> return describe(id, b.name, b.camera, Cameras.byId(b.camera)?.firmware?.firstOrNull(), b.version, base(id)).copy(builtIn = true) }
        if (id.startsWith("s")) return bundle(id).pack
        val m = lines(File(dir, "$id.txt").readText())
        return describe(id, m["name"] ?: id, m["camera"] ?: "", m["firmware"]?.ifEmpty { null }, m["version"]?.ifEmpty { null }, base(id))
    }
    private fun describe(id: String, name: String, camera: String, fw: String?, version: String?, k: Kit) = Pack(id, name, false, camera, fw, version,
        k.files.keys.filter { isModule(it) }.map { short(it) }.sorted(),
        k.files.keys.filter { Kit.personal(it) && it.endsWith(".en", true) }.map { short(it) }.toSet(),
        bytes = k.files.values.sumOf { it.size.toLong() }, fir = k.files.keys.any { it.endsWith(".fir", true) }, unfit = unfit(k.files), release = if (k.hasFilmback) k.release?.version else null)

    private fun unfit(files: Map<String, ByteArray>): Map<String, List<String>> {
        val sym = files.entries.singleOrNull { it.key.startsWith("ML/modules/", true) && it.key.endsWith(".sym", true) } ?: return emptyMap()
        return Modules.unfit(files.filterKeys { isModule(it) }.mapKeys { short(it.key) }, Modules.symbols(sym.value))
    }

    /** A build, as it came. */
    @Synchronized private fun base(id: String): Kit = kits.getOrPut(id) {
        val b = builtIn.firstOrNull { it.id == id }
        val cam = b?.camera ?: ""
        val k = (if (b != null) asset(b.file) else file(id).inputStream()).use { Kit.read(id, b?.name ?: id, cam, it) }
        k.knowing(came)
    }

    // ---- from outside

    /** Looks at a file that somebody has chosen. Nothing is kept yet. */
    fun inspect(f: File, name: String): Incoming {
        val head = f.inputStream().use { i -> ByteArray(4).also { i.read(it) } }
        if (f.length() > MOST) return Incoming.No("“$name” is too large to be Magic Lantern")
        if (head.be32(0) == 0x7F454C46L) {
            if (f.length() > MODULE) return Incoming.No("“$name” is too large for a module")
            // a second download is called “mfnec (1).mo”, or “mfnec-1.mo”
            val n = short(name).replace(Regex("\\s*(\\(\\d+\\)|-\\d+)$"), "").filter { it.isLetterOrDigit() || it == '_' }
            return if (!Modules.isModule(f.readBytes())) Incoming.No("“$name” isn't a module for these cameras") else if (n.length !in 1..8) Incoming.No("A module's name has 8 letters at the most") else Incoming.Module(n, f.readBytes())
        }
        if (head.be32(0) != 0x504B0304L) return Incoming.No("“$name” is neither a zip nor a module, so the app can't use it")
        try { // the table at a zip's end is missing if a download was cut short
            zip(f).use { z -> if (z.getEntry(LIST) != null) return list(z).let { b -> Incoming.Bundle(b.name, b.camera, find(b.base)?.name) } }
        } catch (e: IllegalArgumentException) { return Incoming.No(e.message ?: "The setup is damaged") } catch (e: IOException) { return Incoming.No("The zip isn't whole. Download it again") }
        val k = try { f.inputStream().use { Kit.read("new", name, "", it) } } catch (e: IllegalArgumentException) {
            return Incoming.No((e.message ?: "The zip can't be used") + if (zipHas(f, ".c", ".h")) ". It may be the source code instead of a build" else "") } catch (e: IOException) { return Incoming.No("The zip isn't whole. Download it again") }
        if (k.files.keys.none { it.equals("autoexec.bin", true) }) return Incoming.Films("Filmback's films", k.release?.version, k.release?.camera?.takeIf { it != "any" }, k.knowing(came))
        if (!k.hasMl && !k.hasFilmback) return Incoming.No("There is no ML folder in that zip, so Magic Lantern couldn't run from it")
        // what lies beside the modules says for sure which camera it is made for
        val r = k.release?.takeIf { k.hasFilmback }
        val who = k.files.keys.filter { it.startsWith("ML/modules/", true) && it.endsWith(".sym", true) }.mapNotNull { Cameras.byName(it) }.distinct().singleOrNull()
            ?: r?.camera?.let { Cameras.byId(it) }?.let { c -> r.firmware?.let { c to it } ?: c.firmware.singleOrNull()?.let { c to it } }
            ?: (if (k.files.keys.any { it.equals("FILMBACK/FILMBACK.BIN", true) } && !k.hasMl) Cameras.byId("5D")!!.let { it to it.firmware[0] } else null) ?: Cameras.byName(name)
        val nice = if (r != null) "Filmback ${r.version}" else name.substringAfterLast('/').removeSuffix(".zip").removeSuffix(".ZIP")
        return Incoming.Build(who?.let { describe("b" + sum(f), nice, it.first.id, it.second, r?.version ?: date(name), k) }, nice, k)
    }
    private fun zipHas(f: File, vararg ends: String) = try { zip(f).use { z -> z.entries().asSequence().any { e -> ends.any { e.name.endsWith(it, true) } } } } catch (e: IOException) { false }

    /** Keeps a build. [camera]: what the person says, if the zip doesn't. */
    @Synchronized fun add(f: File, i: Incoming.Build, camera: CameraModel? = null, firmware: String? = null): Pack {
        val cam = i.pack?.camera ?: camera?.id ?: throw IllegalArgumentException("Choose the camera first")
        val id = "b" + sum(f)
        if (i.pack != null && i.pack.id != id) throw IllegalArgumentException("Another file has come in between. Add it again")
        val p = i.pack
        // it is there already, perhaps under a name of one's own
        find(id)?.let { if (it.camera == cam) return it }
        // first what it is, then the file itself: without the file, the words are thrown away the next time
        words(id, "name ${one(i.name)}\ncamera $cam\nfirmware ${p?.firmware ?: firmware ?: ""}\nversion ${p?.version ?: ""}\n")
        put(id) { o -> f.inputStream().use { it.copyTo(o) } }
        forget(id)
        return find(id) ?: throw IOException("The build couldn't be kept. Is the phone full?")
    }

    private fun put(id: String, write: (OutputStream) -> Unit) {
        val part = File(dir, "$id.part")
        try {
            part.outputStream().use { o -> write(o); o.flush(); o.fd.sync() }
            if (!part.renameTo(file(id))) throw IOException("The app can't write to its own folder")
        } finally { part.delete() }
        forget(id)
    }
    private fun words(id: String, text: String) {
        val part = File(dir, "$id.txt.part")
        try { part.outputStream().use { o -> o.write(text.toByteArray()); o.fd.sync() }; if (!part.renameTo(File(dir, "$id.txt"))) throw IOException("The app can't write to its own folder") } finally { part.delete() }
        forget(id)
    }
    /** A bundle that is made of it has to be described again, too. */
    private fun forget(id: String) { changes++; known.remove(id); kits.remove(id); known.values.filter { it.bundle }.map { it.id }.forEach { known.remove(it) } }

    /** What depends on a build goes with it, so [uses] is asked first. */
    fun uses(id: String) = all().filter { it.base == id }
    @Synchronized fun delete(id: String) { for (u in uses(id)) delete(u.id); file(id).delete(); File(dir, "$id.txt").delete(); forget(id) }
    @Synchronized fun rename(id: String, name: String) {
        if (one(name).isEmpty()) return
        if (id.startsWith("s")) edit(id) { it.name = one(name) } else File(dir, "$id.txt").takeIf { it.exists() }?.let { f -> words(id, f.readLines().joinToString("\n") { if (it.startsWith("name ")) "name ${one(name)}" else it }) }
    }

    // ---- bundles

    private class Inside(var name: String, var camera: String, var base: String, val on: LinkedHashSet<String>, val own: LinkedHashMap<String, ByteArray>)
    private class Whole(val inside: Inside, val pack: Pack)

    private fun parse(b: ByteArray): Inside {
        val l = String(b, Charsets.UTF_8).lines()
        if (l.firstOrNull() != HEAD) throw IllegalArgumentException("That setup is from another version of the app")
        val m = lines(l.drop(1).joinToString("\n"))
        return Inside(m["name"] ?: "Setup", m["camera"] ?: "", m["build"] ?: "", LinkedHashSet(m["on"].orEmpty().split(' ').filter { x -> x.isNotEmpty() && x.length < 40 && x.all { it.isLetterOrDigit() || it in "_-~" } }), LinkedHashMap())
    }
    private fun bundle(id: String): Whole {
        val f = file(id)
        val i = zip(f).use { z -> list(z).also { own(z, it) } }; i.base = stand(i.base)
        val b = if (i.base == NONE) null else (known.getOrPut(i.base) { look(i.base) })
        val mods = (b?.modules.orEmpty() + i.own.keys.filter { isModule(it) }.map { short(it) }).distinct().sorted()
        return Whole(i, Pack(id, i.name, true, i.camera, b?.firmware ?: Cameras.byId(i.camera)?.firmware?.firstOrNull(), b?.version, mods, i.on.filter { it in mods }.toSet(), i.own.mapValues { it.value.size.toLong() }, i.base, (b?.bytes ?: 0) + i.own.values.sumOf { it.size.toLong() }, fir = b?.fir == true || i.own.keys.any { it.endsWith(".fir", true) }, unfit = unfit(b?.let { base(it.id).files.filterKeys { p -> p.startsWith("ML/modules/", true) && i.own.keys.none { it.equals(p, true) } } }.orEmpty() + i.own)))
    }
    /** Up to 1.3 the app had a build in it, and bundles may be made of that. The newest one in the library takes its place. */
    private fun stand(id: String): String = if (file(id).exists() || builtIn.any { it.id == id }) id else when (id) { "eosr", "eosr-ml" -> newest("R") ?: id; "5d" -> newest("5D") ?: id; else -> id }
    /** Bundles that can't be used because their build isn't there: up to 1.3 the app brought the one for the EOS R along. Name and camera. */
    @Synchronized fun waiting(): List<Pair<String, String>> = dir.listFiles().orEmpty().filter { it.name.startsWith("s") && it.name.endsWith(".zip") }.mapNotNull { f -> try { zip(f).use { list(it) } } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null } }
        .filter { it.base != NONE && !file(stand(it.base)).exists() && builtIn.none { b -> b.id == it.base } }.map { it.name to it.camera }
    private fun newest(camera: String) = dir.listFiles().orEmpty().filter { it.name.startsWith("b") && it.name.endsWith(".zip") }.map { it.name.dropLast(4) }.mapNotNull { try { known.getOrPut(it) { look(it) } } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null } }.filter { it.camera == camera }.maxWithOrNull { a, b -> Release.compare(a.release, b.release) }?.id
    /** All that is in [z] under [OWN], and nothing that doesn't belong on a card. */
    private fun own(z: ZipFile, i: Inside) {
        var sum = 0L
        for (e in z.entries()) if (!e.isDirectory && e.name.startsWith(OWN)) {
            val p = place(e.name.substring(OWN.length)) ?: continue
            val b = z.getInputStream(e).use { limited(it, LARGEST - sum) }; sum += b.size
            if (p.endsWith(".fir", true) && !Kit.installer(p, b.size.toLong())) continue
            i.own.keys.firstOrNull { it.equals(p, true) }?.let { i.own.remove(it) }; i.own[p] = b
        }
    }
    private fun list(z: ZipFile) = parse(z.getInputStream(z.getEntry(LIST) ?: throw IOException("The setup is damaged")).use { limited(it, 1_000_000) })
    private fun store(id: String, i: Inside) = put(id) { o -> pack(o, i, true, null) }
    private fun pack(o: OutputStream, i: Inside, settings: Boolean, build: (() -> InputStream)?) {
        ZipOutputStream(o).also { z ->
            z.putNextEntry(ZipEntry(LIST)); z.write("$HEAD\nname ${i.name}\ncamera ${i.camera}\nbuild ${i.base}\non ${i.on.joinToString(" ")}\n".toByteArray()); z.closeEntry()
            if (build != null) { z.putNextEntry(ZipEntry(BUILD)); build().use { it.copyTo(z) }; z.closeEntry() }
            for ((p, b) in i.own) if (settings || !Kit.personal(p)) { z.putNextEntry(ZipEntry(OWN + p)); z.write(b); z.closeEntry() }
            z.finish()
        }
    }
    @Synchronized private fun edit(id: String, what: (Inside) -> Unit): Pack {
        val i = bundle(id).inside; what(i)
        if (i.own.values.sumOf { it.size.toLong() } > LARGEST) throw IllegalArgumentException("The setup would be too large")
        store(id, i); return find(id)!!
    }
    private fun fresh() = generateSequence { "s%08x".format((Math.random() * Int.MAX_VALUE).toInt()) }.first { !file(it).exists() }

    /** A bundle of one's own from a build, or another one from a bundle. */
    @Synchronized fun copy(from: String, name: String): Pack {
        val p = find(from) ?: throw IOException("It isn't there any more")
        val i = if (p.bundle) bundle(from).inside.also { it.name = one(name) } else Inside(one(name), p.camera, from, LinkedHashSet(p.on), LinkedHashMap())
        val id = fresh(); store(id, i); return find(id)!!
    }
    fun switch(id: String, module: String, on: Boolean) = edit(id) {
        if (on) it.on += module else it.on -= module
    }
    /** Puts a file where Magic Lantern looks for its kind. */
    fun addFile(id: String, name: String, data: ByteArray): Pack {
        val n = name.substringAfterLast('/').filter { it.isLetterOrDigit() || it in "._-~" }
        if (short(n).isEmpty() || !Kit.nameable(n)) throw IllegalArgumentException("“$name” isn't a name for a card")
        val folder = when (n.substringAfterLast('.', "").lowercase()) {
            "mo" -> { if (!Modules.isModule(data)) throw IllegalArgumentException("“$name” isn't a module for these cameras"); if (short(n).length !in 1..8) throw IllegalArgumentException("A module's name has 8 letters at the most"); "ML/modules" }
            "lua" -> "ML/scripts"; "rbf" -> "ML/fonts"; "bmp" -> "ML/cropmks"; "flm" -> "FILMBACK/FILMS"
            else -> throw IllegalArgumentException("The app doesn't know where Magic Lantern looks for “$name”. It takes modules (.mo), scripts (.lua), cropmarks (.bmp), fonts (.rbf) and films (.flm)")
        }
        if (data.isEmpty() || data.size > MODULE) throw IllegalArgumentException("“$name” is ${if (data.isEmpty()) "empty" else "too large"}")
        return edit(id) { i -> val p = "$folder/${if (folder == "ML/modules") n.lowercase() else n}"; i.own.keys.firstOrNull { it.equals(p, true) }?.let { i.own.remove(it) }; i.own[p] = data; if (folder == "ML/modules") i.on += short(n) }
    }
    fun dropFile(id: String, path: String) = edit(id) { i -> i.own.remove(path); if (isModule(path) && find(i.base)?.modules?.contains(short(path)) != true) i.on -= short(path) }

    /** What is on a card, as a bundle. A build that the app has is not kept twice. */
    @Synchronized fun save(raw: OnCard.Raw, name: String, camera: String, had: Manifest?, settings: Map<String, ByteArray> = emptyMap()): Pack {
        if (!raw.part && raw.files.keys.none { it.equals("autoexec.bin", true) }) throw IllegalArgumentException("There is no Magic Lantern on this card")
        val from = find(had?.id)?.let { if (it.bundle) find(it.base) else it }
        val same = from != null && had != null && base(from.id).files.filterKeys { !Kit.personal(it) }.all { (p, b) -> had.files.entries.firstOrNull { it.key.equals(p, true) }?.value == Manifest.sum(b) }
        if (raw.part && !same) throw IllegalArgumentException("All of it has to be read")
        val own = LinkedHashMap<String, ByteArray>()
        if (same) { val b = base(from!!.id).files.mapKeys { it.key.uppercase() }; for ((p, d) in raw.files) if (b[p.uppercase()]?.contentEquals(d) != true) place(p)?.let { own[it] = d } }
        else for ((p, d) in raw.files) place(p)?.let { own[it] = d }
        for ((p, d) in settings) if (!p.endsWith(".en", true)) own[p] = d
        val i = Inside(one(name), camera, if (same) from!!.id else NONE, LinkedHashSet(raw.modules.filter { it.value }.keys), own)
        val id = fresh(); store(id, i); return find(id)!!
    }

    /** Everything needed to use it elsewhere, the build too. Settings only if somebody wants that. */
    @Synchronized fun export(id: String, out: OutputStream, settings: Boolean = false) {
        val p = find(id) ?: throw IOException("It isn't there any more")
        if (!p.bundle) { open(id).use { it.copyTo(out) }; return }
        val i = bundle(id).inside
        pack(out, i, settings, if (i.base == NONE) null else ({ open(i.base) }))
    }
    private fun open(id: String): InputStream {
        val b = builtIn.firstOrNull { it.id == id }
        return if (b == null) file(id).inputStream() else asset(b.file)
    }

    /** Takes over somebody's bundle, and its build if the app doesn't have it. */
    @Synchronized fun take(f: File, scratch: File): Pack {
        val i: Inside
        zip(f).use { z ->
            i = list(z)
            if (Cameras.byId(i.camera) == null) throw IllegalArgumentException("The app doesn't know the camera that this setup is for")
            own(z, i)
            if (i.base == NONE && i.own.keys.none { it.equals("autoexec.bin", true) }) throw IllegalArgumentException("There is no Magic Lantern in that setup")
            if (i.base != NONE && find(i.base)?.takeIf { !it.bundle && it.camera == i.camera } == null) {
                val e = z.getEntry(BUILD) ?: throw IllegalArgumentException("The build isn't in that setup")
                try {
                    scratch.outputStream().use { o -> z.getInputStream(e).use { s -> val b = ByteArray(1 shl 16); var n = 0L; while (true) { val k = s.read(b); if (k < 0) break; n += k; if (n > LARGEST) throw IllegalArgumentException("That setup is too large"); o.write(b, 0, k) } } }
                    when (val x = inspect(scratch, "${i.name} build.zip")) {
                        is Incoming.Build -> { if (x.pack != null && x.pack.camera != i.camera) throw IllegalArgumentException("The build in that setup is for another camera"); i.base = add(scratch, x, Cameras.byId(i.camera)).id }
                        else -> throw IllegalArgumentException("The build in that setup is damaged")
                    }
                } finally { scratch.delete() }
            }
        }
        i.name = one(i.name); val id = fresh(); store(id, i); return find(id)!!
    }

    // ---- to a card

    @Synchronized fun kit(id: String): Kit {
        val p = find(id) ?: throw IOException("It isn't there any more")
        val name = p.name
        if (!p.bundle) return base(id).let { Kit(id, name, p.camera, it.files, it, false) }
        val i = bundle(id).inside; val b = if (i.base == NONE) null else base(i.base)
        val out = LinkedHashMap<String, ByteArray>()
        val mine = i.own.keys.mapTo(HashSet()) { it.uppercase() }
        b?.files?.forEach { (f, d) -> if (f.uppercase() !in mine && !(Kit.personal(f) && f.endsWith(".en", true))) out[f] = d }
        out += i.own
        val have = out.keys.filter { isModule(it) }.mapTo(HashSet()) { short(it) }
        for (m in i.on) if (m in have) out["ML/SETTINGS/$m.en"] = ByteArray(0)
        return Kit(id, name, p.camera, out, b, true)
    }

    companion object {
        /** A build says about itself “2025-06-20.6D.116”, and its zip is called “magiclantern.2025-06-20.6D.116”. */
        private val SAID = setOf("magiclantern", "magic", "lantern", "nightly")
        /** What stays of a build's name if its date and version go: two with the same line are the same Magic Lantern, older and newer. Null: that can't be said. */
        fun line(name: String): String? = name.lowercase().removeSuffix(".zip").replace(Regex("\\(\\d+\\)"), " ").replace(Regex("20\\d\\d[-.]?(\\d\\d|[a-z]{3})[-.]?\\d\\d([-.t]?\\d{4,6})?"), " ").replace(Regex("(?<![a-z0-9])v?\\d+(\\.\\d+)+(-?(test|beta|rc|alpha)\\d*)?"), " ")
            .split(Regex("[^a-z0-9]+")).filter { it.length > 1 && !it.all(Char::isDigit) && it !in SAID }.joinToString(" ").ifEmpty { null }
        /** [b] is a newer or older version of [a], so that its settings are worth keeping. */
        fun sameLine(a: String?, b: String?) = a != null && b != null && line(a).let { it != null && it == line(b) }
        private const val HEAD = "Magic Lantern Mobile bundle 1"
        const val LIST = "bundle.txt"
        private const val BUILD = "build.zip"; private const val OWN = "own/"; private const val NONE = "none"
        private const val LARGEST = 200_000_000L; private const val MOST = 300_000_000L; private const val MODULE = 20_000_000
        /** Names that aren't in UTF-8 must not stop it. */
        private fun zip(f: File) = ZipFile(f, Charsets.ISO_8859_1)
        private fun isModule(p: String) = p.startsWith("ML/modules/", true) && p.endsWith(".mo", true)
        private fun short(p: String) = p.substringAfterLast('/').substringBeforeLast('.').lowercase()
        private fun one(s: String) = s.replace(Regex("\\s+"), " ").trim().take(60)
        private fun lines(t: String) = t.lines().filter { ' ' in it }.associate { it.substringBefore(' ') to it.substringAfter(' ').trim() }
        /** Only into its own folders, whatever a bundle says. */
        private fun place(p: String): String? = p.replace('\\', '/').takeIf { x -> Kit.nameable(x) && (OnCard.own(x) || (Kit.personal(x) && x.split('/').none { it.isEmpty() || it == ".." })) && (x.contains('/') || x.equals("autoexec.bin", true) || x.endsWith(".fir", true)) && !x.equals(OnCard.LIST, true) }
        private fun limited(s: InputStream, most: Long): ByteArray { val o = ByteArrayOutputStream(); val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) return o.toByteArray(); o.write(b, 0, n); if (o.size() > most) throw IllegalArgumentException("That setup is too large") } }
        private fun sum(f: File): String { val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } }; return d.digest().joinToString("") { "%02x".format(it) }.take(16) }
        private fun date(n: String): String? = Regex("(20\\d\\d)-?(\\d\\d)-?(\\d\\d)").find(n)?.let { "${it.groupValues[1]}-${it.groupValues[2]}-${it.groupValues[3]}" }
            ?: Regex("(20\\d\\d)([A-Z][a-z]{2})(\\d\\d)").find(n)?.let { m -> val k = "JanFebMarAprMayJunJulAugSepOctNovDec".indexOf(m.groupValues[2]); if (k < 0 || k % 3 != 0) null else "%s-%02d-%s".format(m.groupValues[1], k / 3 + 1, m.groupValues[3]) }
    }
}
