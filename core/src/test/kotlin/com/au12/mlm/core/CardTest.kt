package com.au12.mlm.core

import java.io.File
import java.nio.file.Files
import kotlin.test.*

class CardTest {
    private fun healthy(blank: String, kit: Kit): MemoryBlocks {
        val card = Practice.blank(blank)
        assertEquals("", Rig.fsck(card), "blank $blank")
        Practice.fill(card, 30)
        assertEquals("", Rig.fsck(card), "photos on $blank")
        val o = Overlay(card)
        val v = Opening(o).volume!!
        kit.install(v); Flags.write(v, Flags.State.START); v.finish()
        Rig.apply(o, card)
        assertEquals("", Rig.fsck(card), "kit on $blank")
        return card
    }

    @Test fun freshCards() {
        for ((b, kit) in listOf("exfat-128" to Rig.eosr, "exfat-8" to Rig.eosr, "fat32-32" to Rig.eosr, "fat32-1" to Rig.five)) {
            val card = healthy(b, kit)
            val c = Checkup(card, kit)
            assertTrue(c.healthy, "$b: " + c.findings.joinToString { it.id + " " + it.detail })
            assertEquals(30, c.photos); assertEquals("Canon EOS R", c.camera)
            // every file reads back as it was
            for ((p, d) in kit.files) assertContentEquals(d, c.volume!!.bytes(c.volume!!.find(p)!!), p)
        }
    }

    @Test fun formattedCardBecomesReady() {
        for (b in listOf("exfat-128", "fat32-32")) {
            val card = Practice.blank(b); Practice.fill(card, 12)
            val was = Rig.photos(card)
            val c = Checkup(card, Rig.eosr)
            assertEquals(listOf("autoexec", "ml-missing", "fb-missing", "flags"), c.findings.map { it.id })
            val dir = Files.createTempDirectory("j").toFile()
            val j = c.plan(File(dir, "a"), "test")
            j.write(card)
            assertEquals("", Rig.fsck(card))
            assertTrue(Checkup(card, Rig.eosr).healthy)
            assertEquals(was, Rig.photos(card))
            // and all of it back
            val again = Journal.read(File(dir, "a"))!!
            assertEquals(Journal.State.DONE, again.state); assertEquals(Journal.Match.ALL_NEW, again.match(card))
            again.undo(card)
            assertEquals(listOf("autoexec", "ml-missing", "fb-missing", "flags"), Checkup(card, Rig.eosr).findings.map { it.id })
            assertEquals(Journal.Match.ALL_OLD, again.match(card))
        }
    }

    /** The same words in the same places as prepare-card.sh writes them. */
    @Test fun flagsAreFilmbacks() {
        val script = File(Rig.root, "core/src/test/fixtures/prepare-card.sh")
        for (b in listOf("exfat-128", "exfat-8", "fat32-32")) for (kind in listOf("start", "script")) {
            if (b.startsWith("exfat") && kind == "script") continue
            val card = Practice.blank(b)
            val o = Overlay(card); val v = Opening(o).volume!!
            val old = File.createTempFile("old", ""); val new = File.createTempFile("new", "")
            old.writeBytes(card.read(v.start, 24))
            val p = ProcessBuilder("sh", script.path, "--sectors", kind, old.path, new.path).redirectErrorStream(true).start()
            val said = p.inputStream.bufferedReader().readText(); assertEquals(0, p.waitFor(), said)
            Flags.write(v, if (kind == "start") Flags.State.START else Flags.State.SCRIPT)
            assertContentEquals(new.readBytes(), o.read(v.start, 24), "$b $kind")
            assertEquals(if (kind == "start") Flags.State.START else Flags.State.SCRIPT, Flags.read(v))
            Flags.write(v, Flags.State.NONE); assertEquals(Flags.State.NONE, Flags.read(v))
            Rig.apply(o, card); assertEquals("", Rig.fsck(card))
        }
    }

    @Test fun practiceCard() {
        val card = Practice.card(Rig.eosr, broken = true)
        val c = Checkup(card, Rig.eosr)
        println("practice: " + c.findings.map { it.id })
        assertEquals(24, c.photos)
        c.plan(File.createTempFile("journal", ""), "x").write(card)
        assertEquals("", Rig.fsck(card)); assertEquals(24, Rig.photos(card).size); assertTrue(Checkup(card, Rig.eosr).healthy)
    }

    @Test fun photosKnowTheirLength() {
        val card = Practice.blank("fat32-1"); Practice.fill(card, 40, 7, 150_000)
        val v = Opening(Overlay(card)).volume!!
        for (d in v.list(v.find("DCIM")!!).nodes) for (n in v.list(d).nodes) {
            val m = Photos.measure(v.source(n), v.chain(n).clusters.size.toLong() * v.clusterBytes)
            assertEquals(n.name.takeLast(3) to n.size, m?.let { it.ending to it.size }, n.path)
            val a = Photos.about(v.source(n), n.size)
            if (n.name.endsWith("CR3")) { assertEquals("Canon EOS R", a?.model); assertEquals("Firmware Version 1.8.0", a?.firmware); assertNotNull(a?.thumb) }
        }
    }

    @Test fun modules() {
        val card = Practice.card(Rig.eosr, false)
        val o = Overlay(card); val v = Opening(o).volume!!
        val m = Modules(v)
        println(m.list().joinToString { "${it.name}${if (it.on) "*" else ""}${it.missing}" })
        assertEquals(listOf("filmback"), m.list().filter { it.on }.map { it.name })
        assertTrue(m.list().all { it.fits })
        m.switch("lua", true); m.switch("filmback", false); assertEquals(listOf("lua"), m.list().filter { it.on }.map { it.name })
        assertNull(m.check("hello".toByteArray()))
        m.remove("doom"); assertTrue(m.list().none { it.name == "doom" })
        v.finish(); Rig.apply(o, card); assertEquals("", Rig.fsck(card))
    }
}
