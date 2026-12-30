package com.au12.mlm.core

import java.io.File
import java.nio.file.Files
import kotlin.test.*

/** Everything that is done to a card on purpose: modules, another Magic Lantern, taking it away. No photo may suffer. */
class ChangeTest {
    private val quiet = Wish(restore = false, phone = false, install = false, flags = false)
    private fun change(card: MemoryBlocks, seen: Searched = Searched(), what: (Volume) -> Unit): Checkup {
        val up = Checkup(card, null as Kit?, quiet, seen, change = what); assertTrue(up.changed, up.findings.map { it.id }.toString())
        Rig.apply(up.overlay, card); assertEquals("", Rig.fsck(card)); return up
    }
    private fun paths(c: Blocks): Set<String> { val v = Opening(Overlay(c)).volume!!; val out = HashSet<String>(); fun w(d: Node) { for (n in v.list(d).nodes) if (n.dir) w(n) else out += n.path }; w(v.root); return out }
    private fun has(c: Blocks, p: String) = Opening(Overlay(c)).volume!!.find(p) != null
    private fun kit(id: String, vararg f: Pair<String, String>) = Kit(id, "Version $id", "EOS R", f.associate { it.first to it.second.toByteArray() })

    /** Deleted photos that the check has promised not to write over. */
    @Test fun deletedPhotosStay() {
        for (blank in listOf("exfat-8", "fat32-1")) {
            val card = Practice.blank(blank); Practice.fill(card, 20, 4, 150_000)
            val o = Overlay(card); val v = Opening(o).volume!!; val places = ArrayList<Long>()
            for (d in v.list(v.find("DCIM")!!).nodes) for (n in v.list(d).nodes) { for (c in v.chain(n).clusters) for (s in 0 until v.clusterSectors) places += v.lba(c) + s; v.drop(n) }
            v.finish(); Rig.apply(o, card)
            val was = places.associateWith { Rig.hash(card.read(it)) }
            val seen = Searched(); assertEquals(20, Checkup(card, null as Kit?, seen = seen).older)
            change(card, seen) { Modules(it).add("big", ByteArray(3_000_000) { 1 }) }
            assertTrue(has(card, "ML/modules/big.mo")); for ((s, h) in was) assertEquals(h, Rig.hash(card.read(s)), "$blank, sector $s")
        }
    }

    /** A change can't take a photo or somebody's file, whatever it tries. */
    @Test fun photosAreProven() {
        val card = Practice.blank("exfat-8"); Practice.fill(card, 5, 4, 50_000)
        run { val o = Overlay(card); val v = Opening(o).volume!!; v.write("NOTES.TXT", ByteArray(100) { 65 }); v.write("DCIM/100CANON/A.M00", ByteArray(100) { 65 }); v.finish(); Rig.apply(o, card) }
        for (p in listOf("NOTES.TXT", "DCIM/100CANON/A.M00", "DCIM/100CANON/IMG_1700.CR3")) {
            assertFailsWith<CardError>(p) { Checkup(card, null as Kit?, quiet) { v -> v.drop(v.find(p)!!) } }
            assertFailsWith<CardError>(p) { Checkup(card, null as Kit?, quiet) { v -> v.write(p, ByteArray(10)) } }
        }
    }

    @Test fun switchedOffStaysOff() {
        val card = Practice.card(Rig.eosr, false); change(card) { Modules(it).switch("filmback", false) }
        assertTrue(Checkup(card, Rig.eosr).healthy, Checkup(card, Rig.eosr).findings.map { it.id + it.detail }.toString())
    }

    /** A phone opens the card between the pulled cable and the rest of the job. */
    @Test fun cutOffAndTouched() {
        for (blank in listOf("exfat-8", "fat32-1")) {
            val card = Practice.blank(blank); Practice.fill(card, 5, 4, 50_000)
            val f = File.createTempFile("journal", ""); val up = Checkup(card, Rig.five); val j = up.plan(f, "x"); val all = up.changes
            for (r in all.sortedByDescending { it.lba }.drop(3)) card.write(r.lba, r.count, r.data)
            assertEquals(Journal.Match.BETWEEN, j.match(card))
            val v = Opening(Overlay(card)).volume!!; val before = card.copy()
            run { val o = Overlay(card); Opening(o).volume!!.tidy = false; Rig.apply(o, card) }
            assertEquals(Journal.Match.BETWEEN, j.match(card), "$blank, in use")
            j.write(card); assertEquals("", Rig.fsck(card)); assertTrue(Checkup(card, Rig.five).healthy)
            // new files since then: finishing would lose them
            run { val o = Overlay(before); val x = Opening(o).volume!!; x.write("DCIM/100CANON/IMG_9999.JPG", ByteArray(90_000) { 7 }); x.finish(); Rig.apply(o, before) }
            assertEquals(Journal.Match.TOUCHED, j.match(before)); assertEquals(Journal.Match.OTHER, j.match(Practice.blank(blank).also { Practice.fill(it, 30, 9, 90_000); val b = it.read(v.start); b.p8(if (v is ExFat) 100 else 67, 0x55); it.write(v.start, 1, b) }))
            f.delete()
        }
    }

    @Test fun journalsAreKeptInBounds() {
        val dir = Files.createTempDirectory("j").toFile(); val card = MemoryBlocks(1000)
        fun one(k: Int) = Journal.plan(card, listOf(Run(5, ByteArray(100 * SECTOR))), 0, "a|b", File(dir, "%03d.mlm".format(k)))
        for (k in 1..20) one(k)
        val head = Journal.head(File(dir, "001.mlm"))!!; java.io.RandomAccessFile(head.file, "rw").use { it.seek(4); it.write(Journal.State.WRITING.ordinal) }
        File(dir, "x.mlm.part").writeText("x")
        fun left() = dir.list()!!.sorted().map { it.take(3) }
        Journal.tidy(dir); assertEquals(listOf("001") + (9..20).map { "%03d".format(it) }, left())
        Journal.tidy(dir, 350_000); assertEquals(listOf("001", "018", "019", "020"), left())
        Journal.tidy(dir, 0); assertEquals(listOf("001", "020"), left())
        Journal.close(File(dir, "001.mlm")); Journal.tidy(dir, 0); assertEquals(listOf("020"), left())
    }

    private val one = kit("one", "autoexec.bin" to "first", "ML/modules/A_100.sym" to "0 a", "ML/modules/old.mo" to "old", "ML/modules/both.mo" to "both 1", "ML/scripts/x.lua" to "x", "ML/SETTINGS/both.en" to "")
    private val two = kit("two", "autoexec.bin" to "second", "ML/modules/B_200.sym" to "0 b", "ML/modules/both.mo" to "both 2")

    private fun card(k: Kit): MemoryBlocks {
        val card = Practice.blank("exfat-8"); Practice.fill(card, 6, 4, 50_000)
        val up = Checkup(card, k); Rig.apply(up.overlay, card); assertTrue(Checkup(card, k).healthy); assertEquals("", Rig.fsck(card)); return card
    }

    @Test fun anotherVersion() {
        val card = card(one); val was = Rig.photos(card)
        change(card) { v -> v.write("ML/modules/mine.mo", ByteArray(9)); v.write("ML/SETTINGS/magic.cfg", ByteArray(5) { 65 }); v.write("ML/scripts/x.lua", "changed".toByteArray()) }
        // a repair never puts another version on the card
        val up = Checkup(card, two); assertEquals(listOf("ml-own"), up.findings.map { it.id }); assertTrue(up.overlay.isClean); assertTrue(up.healthy); assertTrue("Version one" in up.findings[0].what)
        val now = Checkup(card, two, Wish(replace = true)); Rig.apply(now.overlay, card); assertEquals("", Rig.fsck(card)); assertTrue(Checkup(card, two).healthy)
        val p = paths(card)
        assertTrue(p.containsAll(listOf("ML/modules/mine.mo", "ML/SETTINGS/magic.cfg", "ML/SETTINGS/both.en", "ML/scripts/x.lua", "ML/modules/B_200.sym")), "$p")
        assertTrue(p.none { it == "ML/modules/old.mo" || it == "ML/modules/A_100.sym" }); assertEquals(was, Rig.photos(card))
        assertEquals("two", OnCard.installed(Opening(Overlay(card)).volume!!)!!.id)
    }

    /** Magic Lantern from a computer, without a list. */
    @Test fun unknownVersion() {
        val card = Practice.blank("exfat-8"); Practice.fill(card, 6, 4, 50_000)
        run { val o = Overlay(card); val v = Opening(o).volume!!; one.install(v); v.finish(); Rig.apply(o, card) }
        val up = Checkup(card, two); assertEquals(listOf("ml-own", "flags"), up.findings.map { it.id })
        // the same one, with a damaged file: that is repaired, and there is a list from then on
        run { val o = Overlay(card); val v = Opening(o).volume!!; v.write("ML/modules/old.mo", ByteArray(2)); v.finish(); Rig.apply(o, card) }
        val same = Checkup(card, one); assertEquals(listOf("ml-other", "flags"), same.findings.map { it.id }); Rig.apply(same.overlay, card)
        assertEquals("one", OnCard.installed(Opening(Overlay(card)).volume!!)!!.id); assertTrue(Checkup(card, one).healthy)
    }

    /** Magic Lantern alone, then with Filmback: the same version, so nothing has to be replaced, and all of it can go. */
    @Test fun partsOfOne() {
        val card = card(Rig.eosr.mlOnly()); assertTrue(Checkup(card, Rig.eosr).healthy, "left out on purpose"); val up = Checkup(card, Rig.eosr, Wish(replace = true)); assertTrue(up.findings.any { it.id == "fb-missing" }); Rig.apply(up.overlay, card)
        assertTrue(Checkup(card, Rig.eosr.mlOnly()).healthy)
        val v = Opening(Overlay(card)).volume!!; assertTrue(OnCard.installed(v)!!.files.keys.containsAll(Rig.eosr.files.keys.filter { !Kit.personal(it) }))
        assertTrue(Modules(v).list().single { it.on }.name == "filmback")
        change(card) { assertEquals(emptyList(), OnCard.uninstall(it, OnCard.installed(it), false)) }
        assertEquals(setOf("DCIM", "MISC"), Opening(Overlay(card)).volume!!.let { x -> x.list(x.root).nodes.map { it.name }.toSet() })
    }

    @Test fun uninstall() {
        for (keep in listOf(true, false)) {
            val card = card(one); val was = Rig.photos(card)
            change(card) { v -> v.write("ML/modules/mine.mo", ByteArray(9)); v.write("ML/SETTINGS/magic.cfg", ByteArray(5) { 65 }) }
            var left = emptyList<String>()
            val up = Checkup(card, null as Kit?, quiet) { left = OnCard.uninstall(it, OnCard.installed(it), keep) }
            assertEquals(listOf("ML/modules/mine.mo"), left)
            // pulled out at any moment: a card with the mark always has something to start
            val f = File.createTempFile("journal", ""); val j = up.plan(f, "x"); val old = card.copy()
            for (undo in listOf(false, true)) for (cut in 0L..3000L step 3) {
                val c = if (undo) card.copy().also { Rig.apply(up.overlay, it) } else old.copy(); c.pullAfter = cut
                try { if (undo) j.undo(c) else j.write(c); c.pullAfter = -1; break } catch (e: java.io.IOException) { c.pullAfter = -1 }
                val v = Opening(Overlay(c)).volume!!
                if (Flags.read(v) == Flags.State.START) assertContentEquals("first".toByteArray(), v.bytes(v.find("autoexec.bin")!!), "undo $undo, cut $cut")
            }
            j.write(card); assertEquals("", Rig.fsck(card)); f.delete()
            val v = Opening(Overlay(card)).volume!!
            assertEquals(Flags.State.NONE, Flags.read(v)); assertNull(v.find("autoexec.bin")); assertEquals(keep, v.find("ML/SETTINGS/magic.cfg") != null); assertNotNull(v.find("ML/modules/mine.mo")); assertNull(v.find("ML/scripts"))
            assertEquals(was, Rig.photos(card)); assertTrue(Checkup(card, null as Kit?).healthy)
        }
    }

    /** Another build takes the place of this one. Pulled out at any moment, the camera finds all of the old one, all of the new one, or nothing to start. */
    @Test fun changedBuildCutOff() {
        for (blank in listOf("exfat-8", "fat32-1")) {
            val card = Practice.blank(blank); Practice.fill(card, 4, 4, 50_000); val photos = Rig.photos(card)
            run { val o = Overlay(card); val v = Opening(o).volume!!; OnCard.install(v, one, null); Flags.write(v, Flags.State.START); v.finish(); Rig.apply(o, card) }
            val up = Checkup(card, two, Wish(replace = true, restore = false, phone = false)); val f = File.createTempFile("journal", ""); up.plan(f, "x", files = true)
            // as the app finds it the next time
            val j = Journal.read(f)!!; val old = card.copy(); val new = card.copy().also { Rig.apply(up.overlay, it) }
            assertEquals(Journal.Match.ALL_OLD, j.match(old)); assertEquals(Journal.Match.ALL_NEW, j.match(new)); var off = 0; var steps = 0; val start = Opening(Overlay(card)).volume!!.start
            for (undo in listOf(false, true)) for (cut in 0L..4000L) {
                val c = (if (undo) new else old).copy(); c.pullAfter = cut
                try { if (undo) j.undo(c) else j.write(c); c.pullAfter = -1; assertEquals(if (undo) Journal.Match.ALL_OLD else Journal.Match.ALL_NEW, j.match(c)); break } catch (e: java.io.IOException) { c.pullAfter = -1 }
                steps++; val m = j.match(c)
                // what a camera sees: it doesn't look at the second copy of the first sectors
                if (c.read(start).let { b -> b.text(92, 8) == "BOOTDISK" || b.text(122, 8) == "BOOTDISK" }) assertTrue(m == Journal.Match.ALL_OLD || m == Journal.Match.ALL_NEW, "$blank, undo $undo, cut $cut: $m") else { off++; assertEquals(Journal.Match.BETWEEN, m, "$blank, undo $undo, cut $cut") }
                // and from there it can go both ways
                if (cut % 5 == 0L) { val a = c.copy(); j.write(a); assertEquals(Journal.Match.ALL_NEW, j.match(a)); assertEquals("", Rig.fsck(a)); j.undo(c); assertEquals(Journal.Match.ALL_OLD, j.match(c)); assertEquals(photos, Rig.photos(c)) }
            }
            assertTrue(off > steps / 2, "$off of $steps")
            // a small change leaves the mark alone, and a journal of 1.3 can still be read
            assertEquals(up.changes.size, Journal.plan(card, up.changes, 0, "a|b", f).let { x -> val w = card.copy(); val n = w.writes; x.write(w); (w.writes - n).toInt() }); f.delete()
        }
    }

    @Test fun readBackAndSettings() {
        val card = card(one)
        change(card) { v -> v.write("ML/modules/mine.mo", ByteArray(9)); v.write("ML/SETTINGS/magic.cfg", ByteArray(5) { 65 }); v.write("ML/LOGS/a.log", ByteArray(5)); v.write("ML/LOGS/VID.MLV", ByteArray(5)) }
        val v = Opening(Overlay(card)).volume!!; val raw = OnCard.read(v); val set = OnCard.settings(v)
        assertEquals(one.files.keys - "ML/SETTINGS/both.en" + "ML/modules/mine.mo", raw.files.keys); assertEquals(setOf("ML/modules/mine.mo"), raw.own); assertEquals(mapOf("old" to false, "both" to true, "mine" to false), raw.modules)
        assertEquals(setOf("ML/SETTINGS/both.en", "ML/SETTINGS/magic.cfg"), set.keys)
        change(card) { x -> Modules(x).switch("old", true); Modules(x).switch("both", false); x.write("ML/SETTINGS/magic.cfg", ByteArray(1)) }
        change(card) { x -> OnCard.restore(x, set + mapOf("DCIM/x" to ByteArray(1), "ML/SETTINGS/../../x" to ByteArray(1))) }
        assertEquals(set.mapValues { it.value.toList() }, OnCard.settings(Opening(Overlay(card)).volume!!).mapValues { it.value.toList() }); assertFalse(has(card, "DCIM/x"))
    }

    /** The list is only a file: nobody can write one that takes photos away. */
    @Test fun listsThatLie() {
        val m = Manifest("a", "b\nc", "d", mapOf("DCIM/100CANON/IMG_1.CR3" to Manifest.Sum(1, 1), "ML/SETTINGS/x" to Manifest.Sum(1, 1), "ML/../DCIM/a" to Manifest.Sum(1, 1), "ML/a b.txt" to Manifest.Sum(5, 0xffffffffL)))
        val r = Manifest.read(m.text().toByteArray())!!; assertEquals(mapOf("ML/a b.txt" to Manifest.Sum(5, 0xffffffffL)), r.files); assertEquals("b c", r.name); assertNull(Manifest.read("hello".toByteArray()))
    }

    @Test fun clips() {
        fun piece(t: String, n: Int) = ByteArray(n).also { it.putText(0, t); it.p32(4, n.toLong()) }
        fun clip(part: Int) = piece("MLVI", 52).also { it.p16(24, part) } + piece("RAWI", 180) + piece("VIDF", 9000) + piece("NULL", 40) + piece("AUDF", 700)
        fun size(b: ByteArray) = Photos.measure({ at, n -> b.copyOfRange(at.toInt().coerceAtMost(b.size), minOf(b.size.toLong(), at + n).toInt()) }, b.size.toLong())?.let { it.ending to it.size }
        assertEquals("MLV" to 9972L, size(clip(0) + ByteArray(5000))); assertEquals("M01" to 9972L, size(clip(2) + clip(0))); assertNull(size(piece("MLVI", 52) + ByteArray(5000)))
        assertTrue(Photos.isPhoto("a.M00") && Photos.isPhoto("a.LRV") && Photos.isPhoto("a.CRM") && !Photos.isPhoto("a.mo"))
        assertEquals(listOf("D/A.MLV", "D/A.M00", "D/A.M01"), Photos.family("D/A.M00", listOf("D/A.M01", "D/A.MLV", "D/B.MLV", "D/A.M00", "D/A.WAV")))
        // a DNG as Magic Lantern writes it: one list, the picture behind it
        val d = ByteArray(5000); d.putText(0, "II"); d.p16(2, 42); d.p32(4, 8); d.p16(8, 3)
        fun tag(i: Int, t: Int, type: Int, v: Long) { val o = 10 + i * 12; d.p16(o, t); d.p16(o + 2, type); d.p32(o + 4, 1); d.p32(o + 8, v) }
        tag(0, 0x111, 4, 1000); tag(1, 0x117, 4, 3000); tag(2, 0xC612, 1, 0x0301)
        assertEquals("DNG" to 4000L, size(d)); d.p16(34, 0xC613); assertNull(size(d))
    }

    /** Canon's notes are in a JPEG and in a CR2 as they are in a CR3. Whatever else has that number says nothing. */
    @Test fun firmwareInPhotos() {
        fun tiff(maker: String, said: String): ByteArray {
            val b = ByteArray(600); b.putText(0, "II"); b.p16(2, 42); b.p32(4, 16); b.putText(8, "CR")
            fun dir(at: Int, vararg t: List<Any>) { b.p16(at, t.size); t.forEachIndexed { i, (tag, type, n, v) -> val o = at + 2 + i * 12; b.p16(o, tag as Int); b.p16(o + 2, type as Int); b.p32(o + 4, (n as Int).toLong()); b.p32(o + 8, (v as Int).toLong()) } }
            dir(16, listOf(0x10F, 2, maker.length + 1, 200), listOf(0x110, 2, 13, 220), listOf(0x8769, 4, 1, 100)); b.putText(200, maker); b.putText(220, "Canon EOS 6D")
            dir(100, listOf(0x927C, 7, 200, 300)); dir(300, listOf(7, 2, 32, 400)); b.putText(400, said); return b
        }
        fun about(b: ByteArray) = Photos.about({ at, n -> b.copyOfRange(at.toInt().coerceAtMost(b.size), minOf(b.size.toLong(), at + n).toInt()) }, b.size.toLong())
        fun jpeg(t: ByteArray) = byteArrayOf(-1, 0xD8.toByte(), -1, 0xE1.toByte(), 2, 0x60) + "Exif".toByteArray() + ByteArray(2) + t + byteArrayOf(-1, 0xD9.toByte())
        for (b in listOf(tiff("Canon", "Firmware Version 1.1.6"), jpeg(tiff("Canon", "Firmware Version 1.1.6")))) { val a = about(b)!!; assertEquals("Canon EOS 6D" to "1.1.6", a.model to a.firmware) }
        for (b in listOf(tiff("Other", "Firmware Version 1.1.6"), tiff("Canon", "Something"), tiff("Canon", "2012.10.1"))) assertNull(about(b)!!.firmware)
    }

    /** One build after another on a card that a computer has set up: there is no list of what was there. */
    @Test fun afterAComputer() {
        val card = Practice.blank("exfat-8"); Practice.fill(card, 6, 4, 50_000); val was = Rig.photos(card)
        val old = LibraryTest.module("only_in_the_old_one"); val good = LibraryTest.module("printf")
        run { val o = Overlay(card); val v = Opening(o).volume!!
            for ((p, b) in mapOf("autoexec.bin" to "old".toByteArray(), "ML-SETUP.FIR" to ByteArray(700), "ML/modules/6D_116.sym" to "1 only_in_the_old_one".toByteArray(), "ML/modules/old.mo" to old, "ML/modules/mine.mo" to good, "ML/SETTINGS/old.en" to ByteArray(0), "ML/SETTINGS/mine.en" to ByteArray(0), "ML/SETTINGS/magic.cfg" to ByteArray(9) { 66 })) v.write(p, b)
            v.finish(); Rig.apply(o, card) }
        val new = Kit("new", "New", "5D3", mapOf("autoexec.bin" to "new".toByteArray(), "ML/modules/5D3_113.sym" to "1 printf\n2 malloc".toByteArray(), "ML/modules/lua.mo" to good))
        val up = Checkup(card, new, Wish(replace = true)); Rig.apply(up.overlay, card); assertEquals("", Rig.fsck(card)); assertTrue(Checkup(card, new).healthy)
        val p = paths(card); assertFalse("ML/modules/6D_116.sym" in p, "$p"); assertTrue(p.containsAll(listOf("ML/modules/old.mo", "ML/modules/mine.mo", "ML/SETTINGS/magic.cfg")))
        val m = Modules(Opening(Overlay(card)).volume!!).list(); assertEquals(listOf("mine"), m.filter { it.on }.map { it.name }); assertEquals(listOf("only_in_the_old_one"), m.single { !it.fits }.missing)
        assertEquals(was, Rig.photos(card))
        change(card) { assertEquals(listOf("ML/modules/old.mo", "ML/modules/mine.mo"), OnCard.uninstall(it, OnCard.installed(it), true)) }; assertFalse(has(card, "ML-SETUP.FIR"))
    }
}
