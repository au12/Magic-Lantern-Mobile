package com.au12.mlm.core

import java.io.File
import java.util.Random
import kotlin.test.*

/** Cards are damaged in every way that a phone, a pulled cable or a worn card can, and have to come back. */
class DamageTest {
    /** What one kind of damage may cost at the most. Photos whose only trace was destroyed can't come back. */
    private class Kind(val name: String, val mayLose: Int = 0, val doIt: (Volume, Random) -> Unit)

    private fun dirs(v: Volume): List<Node> { val out = ArrayList<Node>(); fun w(d: Node, k: Int) { if (k > 5 || out.size > 200) return; out += d; for (n in v.list(d).nodes) if (n.dir) w(n, k + 1) }; w(v.root, 0); return out }
    private fun files(v: Volume) = dirs(v).flatMap { v.list(it).nodes }.filter { !it.dir && it.size > 0 }
    private fun <T> Random.pick(l: List<T>) = l[nextInt(l.size)]
    private fun junk(r: Random) = ByteArray(SECTOR).also { r.nextBytes(it) }

    /** A sector of a folder that has something in it. */
    private fun dirSector(v: Volume, r: Random, d: Node = r.pick(dirs(v))): Long {
        val c = v.chain(d).clusters
        val used = (v.list(d).nodes.maxOfOrNull { it.slot + it.slots } ?: 1) * 32
        val s = r.nextInt((used + SECTOR - 1) / SECTOR)
        return v.lba(c[s / v.clusterSectors]) + s % v.clusterSectors
    }

    private val common = listOf(
        Kind("partition table wiped") { v, _ -> v.dev.write(0, 1, ByteArray(SECTOR)) },
        Kind("partition table junk") { v, r -> v.dev.write(0, 1, junk(r)) },
        Kind("partition type") { v, r -> val b = v.dev.read(0); b.p8(450, r.nextInt(256)); v.dev.write(0, 1, b) },
        Kind("first sector wiped") { v, _ -> v.dev.write(v.start, 1, ByteArray(SECTOR)) },
        Kind("first sector junk") { v, r -> v.dev.write(v.start, 1, junk(r)) },
        // Adam's card: its first sector and the copy were damaged, and another copy lay one sector further on
        Kind("first sector in the wrong place") { v, r ->
            val b = v.dev.read(v.start); val gap = if (v is ExFat) 12 else 6
            val room = minOf(60L, if (v is ExFat) b.u32(80) else b.u16(14).toLong()).toInt()
            val to = generateSequence { if (r.nextInt(4) == 0) 1 else 1 - r.nextInt(2) * 60 + r.nextInt(room - 1) }.first { it != 0 && it != gap && it < room && v.start + it > 0 }
            v.dev.write(0, 1, junk(r)); v.dev.write(v.start, 1, junk(r)); v.dev.write(v.start + gap, 1, junk(r)); v.dev.write(v.start + to, 1, b)
        },
        Kind("folder sector wiped", 6) { v, r -> v.dev.write(dirSector(v, r), 1, ByteArray(SECTOR)) },
        Kind("folder sector junk", 6) { v, r -> v.dev.write(dirSector(v, r), 1, junk(r)) },
        Kind("bits in a folder", 1) { v, r -> val s = dirSector(v, r); val b = v.dev.read(s); val o = r.nextInt(SECTOR); b.p8(o, b.u8(o) xor (1 shl r.nextInt(8))); v.dev.write(s, 1, b) },
        Kind("DCIM's entry gone") { v, _ -> v.find("DCIM")?.let { v.drop(it, false) } },
        Kind("a folder's entry gone") { v, r -> v.drop(r.pick(dirs(v).filter { it.parent != null }), false) },
        Kind("a photo's entry gone") { v, r -> v.drop(r.pick(files(v).filter { Photos.isPhoto(it.name) }), false) },
        // on FAT32 this frees a part of the file, and the next one to write takes it
        Kind("a folder called a file") { v, r -> v.turn(r.pick(dirs(v).filter { it.parent != null }), false) },
        Kind("a photo called a folder") { v, r -> v.turn(r.pick(files(v).filter { Photos.isPhoto(it.name) }), true) },
        Kind("chain broken", 1) { v, r -> val c = v.chain(r.pick(files(v).filter { v.chain(it).clusters.size > 2 })).clusters; v.link(c[r.nextInt(c.size - 1)], if (v is ExFat) 0 else r.nextInt(3) - 2) },
        Kind("table sector wiped") { v, r -> fatWrite(v, r, ByteArray(SECTOR)) },
        Kind("table sector junk") { v, r -> fatWrite(v, r, junk(r)) },
        Kind("two files in one place") { v, r -> val f = files(v); val a = r.pick(f.filter { !Photos.isPhoto(it.name) }); val b = r.pick(f.filter { it.first != a.first }); a.first = b.first; a.size = minOf(a.size, b.size); a.valid = a.size; v.update(a) },
        Kind("a folder in itself") { v, _ -> v.find("DCIM")?.let { d -> v.list(d).nodes.firstOrNull { it.dir && it.name == "CANONMSC" }?.let { it.first = d.first; v.update(it) } } },
        Kind("a name twice") { v, r -> val f = r.pick(files(v).filter { Photos.isPhoto(it.name) }); val c = v.allocate(1); v.attach(f.parent!!, f.name, false, c, 100) },
        Kind("never put away") { v, _ -> v.tidy = false },
        Kind("the phone's folders") { v, _ -> v.mkdirs("Android/data/x"); v.mkdirs("LOST.DIR") },
        Kind("the phone moved photos") { v, r -> v.mkdirs("LOST.DIR"); for (k in 0 until 3) { val n = r.pick(files(v).filter { Photos.isPhoto(it.name) && it.parent!!.name != "LOST.DIR" }); val c = v.chain(n).clusters; v.drop(n, false); v.attach(v.find("LOST.DIR")!!, "%d".format(r.nextInt(1 shl 30)), false, c, n.size) } },
        Kind("autoexec cut") { v, _ -> v.write("autoexec.bin", ByteArray(1000)) },
        Kind("ML's folder gone") { v, _ -> v.find("ML")?.let { v.drop(it, false) } },
        Kind("loading lock") { v, _ -> v.write("ML/modules/LOADING.LCK", ByteArray(3)) },
    )

    private fun fatWrite(v: Volume, r: Random, b: ByteArray) {
        val at = v.start + if (v is ExFat) v.dev.read(v.start).u32(80) else v.dev.read(v.start).u16(14).toLong()
        val n = ((v.last - v.freeClusters().coerceAtMost(v.last - 200)) / 128).coerceIn(1, 60)
        v.dev.write(at + r.nextInt(n), 1, b)
    }

    private val exfat = listOf(
        Kind("sum of the first sectors") { v, r -> v.dev.write(v.start + 11, 1, junk(r)) },
        Kind("flags without a sum") { v, _ -> val b = v.dev.read(v.start); for (i in 122 until 141) b.p8(i, 0x55); v.dev.write(v.start, 1, b) },
        Kind("all first sectors") { v, r -> for (i in 0 until 12) v.dev.write(v.start + i, 1, junk(r)) },
        Kind("the spare first sectors") { v, r -> for (i in 12 until 24) v.dev.write(v.start + i, 1, junk(r)) },
        Kind("map wiped", 1) { v, _ -> v.dev.write((v as ExFat).lba(v.mapFirst), 1, ByteArray(SECTOR)) },
        Kind("map junk", 1) { v, r -> v.dev.write((v as ExFat).lba(v.mapFirst), 1, junk(r)) },
        Kind("map full") { v, _ -> v.dev.write((v as ExFat).lba(v.mapFirst), 1, ByteArray(SECTOR) { -1 }) },
        Kind("main folder and map wiped") { v, _ -> v.dev.write(v.lba(v.root.first), 1, ByteArray(SECTOR)); v.dev.write((v as ExFat).lba(v.mapFirst), 1, ByteArray(SECTOR) { if (it == 0) 15 else 0 }) },
        Kind("capitals junk") { v, r -> v.dev.write((v as ExFat).lba(v.capsFirst) + 3, 1, junk(r)) },
        Kind("the main folder's first sector") { v, r -> v.dev.write(v.lba(v.root.first), 1, if (r.nextBoolean()) junk(r) else ByteArray(SECTOR)) },
        Kind("file's sum") { v, r -> val f = r.pick(files(v)); val c = v.chain(f.parent!!).clusters; val o = f.slot * 32; val s = v.lba(c[o / v.clusterBytes]) + o % v.clusterBytes / SECTOR; val b = v.dev.read(s); b.p8(o % SECTOR + 2, b.u8(o % SECTOR + 2) xor 0x40); v.dev.write(s, 1, b) },
    )
    private val fat32 = listOf(
        Kind("second table junk") { v, r -> val b = v.dev.read(v.start); v.dev.write(v.start + b.u16(14) + b.u32(36) + r.nextInt(3), 1, junk(r)) },
        Kind("info junk") { v, r -> v.dev.write(v.start + 1, 1, junk(r)) },
    )

    private fun base(blank: String, seed: Long): MemoryBlocks {
        val card = Practice.blank(blank)
        Practice.fill(card, 40, seed, 150_000)
        val o = Overlay(card); val v = Opening(o).volume!!
        val kit = if (blank == "fat32-1") Rig.five else Rig.eosr.mlOnly()
        OnCard.install(v, kit, null); Flags.write(v, Flags.State.START); v.finish()
        Rig.apply(o, card)
        return card
    }

    private fun run(blank: String, many: Boolean, android: Boolean = false) {
        val base = base(blank, 7)
        val kit = if (blank == "fat32-1") Rig.five else Rig.eosr.mlOnly()
        val was = Rig.photos(base)
        val kinds = common + if (blank.startsWith("exfat")) exfat else fat32
        val r = Random(blank.hashCode().toLong() + (System.getProperty("mlm.seed") ?: "0").toLong())
        val bad = ArrayList<String>()
        // where each photo lies: one that the damage itself has written over can't come back
        val places = Opening(Overlay(base)).volume!!.let { v -> files(v).filter { Photos.isPhoto(it.name) }.associate { n -> Rig.hash(v.bytes(n)) to v.chain(n).clusters.flatMap { c -> (0 until v.clusterSectors).map { v.lba(c) + it } } } }
        var searched = 0; var lostAll = 0; var overwritten = 0
        val rounds = if (many) (0 until Rig.rounds).map { List(2 + r.nextInt(3)) { r.pick(kinds) } } else kinds.flatMap { k -> List(3) { listOf(k) } }
        var refused = 0
        val only = System.getProperty("mlm.only")?.toInt()
        for ((i, ks) in rounds.withIndex()) {
            val name = "$blank #$i " + ks.joinToString(" + ") { it.name }
            try {
                val card = base.copy()
                for (k in ks) { val o = Overlay(card); val v = Opening(o).volume ?: continue; try { k.doIt(v, r) } catch (e: IllegalArgumentException) { continue } catch (e: CardError) { continue }; Rig.apply(o, card) }
                if (android) { // the damaged card is plugged into a phone, which "repairs" it first
                    val v = Opening(Overlay(card)).volume ?: continue
                    if (card.read(v.start).text(3, 8) != "EXFAT   " && card.read(v.start).text(82, 5) != "FAT32") continue // not mounted at all
                    val (code, out) = if (v is ExFat) Rig.android(card, v.start, card.read(v.start).u64(72).takeIf { it in 1..card.sectors } ?: continue, "fsck.exfat", "-y") else continue
                    if (only == i) println("fsck.exfat -y: $code\n$out")
                    if (code > 1) refused++
                }
                // -Dmlm.only=59: only this card, with everything said about it
                if (only != null && only != i) continue
                val say = if (only == null) Trace() else Trace(out = { l -> println("${l.tag} ${l.text} | ${l.tech}") })
                var c = Checkup(card, kit, trace = say)
                // what the app asks for then
                if (c.needsSearch || c.unseen > 0) { searched++; c = Checkup(card, kit, Wish(search = Wish.ALL), c.seen, say) }
                if (android && c.older > 0) c = Checkup(card, kit, Wish(search = Wish.ALL, deleted = true), c.seen, say)
                if (c.volume == null) { bad += "$name: no volume"; continue }
                val f = File.createTempFile("journal", "")
                val damaged = card.copy()
                val j = c.plan(f, "test"); j.write(card)
                val said = Rig.fsck(card)
                if (said.isNotEmpty()) bad += "$name: fsck: ${said.take(300)} | ${c.findings.map { it.id }}"
                val again = Checkup(card, kit, trace = say)
                // a photo that the damage itself has written into may turn up only later, when the folder on top of it is gone
                val late = again.photos - Opening(Overlay(card)).volume!!.let { v -> files(v).count { Photos.isPhoto(it.name) } }
                val dead0 = was.keys.minus(Rig.photos(card).keys).count { h -> places[h]!!.any { !base.read(it).contentEquals(damaged.read(it)) } }
                if (!again.healthy && !(again.findings.all { it.id == "lost" } && late in 1..dead0)) bad += "$name: first ${c.findings.map { it.id + "(" + it.detail + ")" }} still ${again.findings.map { it.id + "(" + it.detail + ")" }}"
                val now = Rig.photos(card)
                val (dead, lost) = (was.keys - now.keys).partition { h -> places[h]!!.any { !base.read(it).contentEquals(damaged.read(it)) } }
                overwritten += dead.size
                // Android rounds the length of a small photo up to a whole cluster. There is only something behind its end then
                val rounded = if (android && lost.isNotEmpty()) { val v = Opening(Overlay(card)).volume!!; val all = files(v).filter { Photos.isPhoto(it.name) }.map { v.bytes(it) }; val o = Opening(Overlay(base)).volume!!
                    lost.count { h -> val a = o.bytes(o.find(was[h]!!)!!); all.any { b -> b.size >= a.size && a.indices.all { a[it] == b[it] } } } } else 0
                lostAll += lost.size - rounded
                if (lost.size - rounded > ks.sumOf { it.mayLose }) bad += "$name: lost ${lost.size}: ${lost.map { was[it] }.take(4)} | ${c.findings.map { it.id }}"
                if (i % 5 == 0) { Journal.read(f)!!.undo(card); for (s in damaged.used + card.used) if (!damaged.read(s).contentEquals(card.read(s))) { bad += "$name: undo differs at $s"; break } }
                f.delete()
            } catch (e: Exception) { bad += "$name: $e ${e.stackTrace.filter { it.className.contains("mlm") }.take(4)}" }
        }
        println("$blank, ${if (many) "several at once" else "one by one"}: ${rounds.size} cards, ${bad.size} bad, $searched searched, $lostAll photos lost and $overwritten written over by the damage, of ${rounds.size * was.size}${if (android) ", $refused refused by Android" else ""}")
        for (b in bad.take(25)) println("  $b")
        assertEquals(0, bad.size)
    }

    @Test fun exfatOne() = run("exfat-8", false)
    @Test fun androidOne() = run("exfat-8", false, true)
    @Test fun androidMany() = run("exfat-8", true, true)
    @Test fun exfatMany() = run("exfat-8", true)
    @Test fun largeOne() = run("exfat-128", false)
    @Test fun fatOne() = run("fat32-1", false)
    @Test fun fatMany() = run("fat32-1", true)
}
