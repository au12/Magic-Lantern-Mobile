package com.au12.mlm.core

/**
 * How a card is doing: which places can't be read, how fast it reads, and if it is as large as it says. It only reads,
 * so it can't say how fast the card writes.
 */
class Probe(private val card: Blocks, private val v: Volume?, val full: Boolean, private val clock: () -> Long = System::nanoTime) {
    /** One of [CELLS] parts of the card. [speed]: bytes in a second. */
    class Cell(val done: Boolean = false, val speed: Long = 0, val bad: Int = 0, /** Some of its places took very long. */ val slow: Boolean = false)
    class Result(val cells: List<Cell>, val full: Boolean, val stopped: Boolean, /** Bytes in a second, in the middle. */ val speed: Long, val slowest: Long, val read: Long,
        /** Places that can't be read, 512 bytes each. */ val bad: Int, /** The files in which these are. */ val hurt: List<String>,
        /** It repeats itself after so many bytes: its real size. */ val real: Long?) {
        val good get() = bad == 0 && real == null
        val slow get() = cells.count { it.slow }
    }

    /** [tell] gets the cells after each one. When [stop] says so, it ends with what it has. */
    fun run(tell: (List<Cell>, Long, Long) -> Unit = { _, _, _ -> }, stop: () -> Boolean = { false }): Result {
        val cells = Array(CELLS) { Cell() }; val part = card.sectors / CELLS
        val each = if (full) part else minOf(part, 4096L); val total = each * CELLS
        val b = ByteArray(PIECE * SECTOR); val bad = ArrayList<Long>(); var count = 0; var read = 0L; var ended = false; var last = 0L
        val rates = ArrayList<Long>()
        for (c in 0 until CELLS) {
            val end = if (full && c == CELLS - 1) card.sectors else 0
            val from = c * part + if (full) 0 else (part - each) / 2
            val to = if (end > 0) end else from + each
            var s = from; var wrong = 0; var spent = 0L; var got = 0L; var stuck = 0
            while (s < to) {
                if (stop()) { ended = true; break }
                val n = minOf(PIECE.toLong(), to - s).toInt(); val t = clock()
                try { card.read(s, n, b); val d = clock() - t; spent += d; got += n; if (d > 1_500_000_000) stuck++ }
                catch (e: CardError) { // which ones exactly
                    var k = 0
                    while (k < n && !stop()) { val m = if (count > 400) n - k else minOf(8, n - k); try { card.read(s + k, m, b) } catch (e: CardError) { wrong += m; count += m; if (bad.size < 4000) bad += s + k }; k += m }
                }
                s += n; read += n
                val now = clock(); if (now - last > 200_000_000) { last = now; cells[c] = Cell(false, rate(got, spent), wrong); tell(cells.toList(), read, total) }
            }
            cells[c] = Cell(got > 0 || wrong > 0, rate(got, spent), wrong, stuck > 0); if (got > 0) rates += rate(got, spent)
            tell(cells.toList(), read, total)
            if (ended) break
        }
        rates.sort(); val mid = if (rates.isEmpty()) 0 else rates[rates.size / 2]
        for (i in cells.indices) cells[i].let { if (it.done && it.speed in 1 until mid / 4) cells[i] = Cell(true, it.speed, it.bad, true) }
        return Result(cells.toList(), full, ended, mid, rates.firstOrNull() ?: 0, read * SECTOR, count, hurt(bad), if (ended) null else real())
    }
    private fun rate(sectors: Long, nanos: Long) = if (nanos <= 0) 0 else (sectors * SECTOR * 1e9 / nanos).toLong()

    /** Whose places these are. */
    private fun hurt(bad: List<Long>): List<String> {
        if (v == null || bad.isEmpty()) return emptyList()
        val at = HashSet<Int>(); for (s in bad) for (k in 0 until 8) if (s + k >= v.heap) at += ((s + k - v.heap) / v.clusterSectors).toInt() + 2
        val out = LinkedHashSet<String>()
        if (bad.any { it + 7 < v.heap }) out += "The card's own lists"
        fun walk(d: Node, deep: Int) { for (n in try { v.list(d).nodes } catch (e: CardError) { return }) { if (n.first != 0 && v.chain(n).clusters.any { it in at }) out += n.path; if (n.dir && deep < 12) walk(n, deep + 1) } }
        walk(v.root, 0)
        return out.toList()
    }

    /** A card that claims more than it has begins again at its real end: the beginning is found a second time there. */
    private fun real(): Long? {
        val a = v?.start ?: 0; val head = try { card.read(a, 64) } catch (e: CardError) { return null }
        if ((0 until 64).count { s -> (0 until SECTOR).any { head[s * SECTOR + it] != 0.toByte() } } < 2) return null
        var g = 1L
        while (g * GB / SECTOR + a + 64 <= card.sectors) { val s = g * GB / SECTOR; if (try { card.read(a + s, 64).contentEquals(head) } catch (e: CardError) { false }) return g * GB; g *= 2 }
        return null
    }

    companion object {
        const val CELLS = 100
        private const val PIECE = 256
        private const val GB = 1L shl 30

        /** What raw video asks of a card, in bytes a second: 14 bits for each pixel, and nothing left out. */
        class Need(val name: String, val w: Int, val h: Int, val fps: Int) { val bytes get() = w.toLong() * h * fps * 14 / 8 }
        val needs = listOf(Need("1280 × 720", 1280, 720, 24), Need("1920 × 1080", 1920, 1080, 24))
    }
}
