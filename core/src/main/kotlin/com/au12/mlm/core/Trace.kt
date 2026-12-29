package com.au12.mlm.core

import java.io.IOException

/** Somebody pressed Stop. */
class Stopped : IOException("Stopped")

/** The reader has stopped answering. Nothing can be said about the card. */
class ReaderStuck(message: String, cause: Throwable? = null) : IOException(message, cause)

/** So much of the card can't be read that it makes no sense to go on. */
class Failing(message: String) : IOException(message)

/**
 * What is going on, line by line, for the log on the screen and in the report. It also knows which command the reader
 * has been given and hasn't answered yet, and it is where Stop is pressed.
 */
class Trace(private val now: () -> Long = { System.nanoTime() / 1_000_000 }, private val out: (Line) -> Unit = {}) {
    /** [text] for everybody, [tech] for whoever wants to know exactly. [live]: replaces the last line of the same kind. */
    class Line(val ms: Long, val tag: String, val text: String, val tech: String = "", val live: Boolean = false)

    private val born = now()
    val ms get() = now() - born

    fun say(tag: String, text: String, tech: String = "", live: Boolean = false) = out(Line(ms, tag, text, tech, live))

    // ---- steps

    @Volatile var step = ""; private set
    @Volatile var stepSince = 0L; private set
    @Volatile var done = 0L; private set
    @Volatile var total = 0L; private set
    private var beatAt = 0L

    fun step(name: String, tech: String = "") {
        step = name; stepSince = ms; done = 0; total = 0; beatAt = ms
        say("STEP", name, tech)
        check()
    }

    /** How far a long step has come. A line in the log every two seconds. */
    fun beat(done: Long, total: Long, text: (String) -> String = { it }, tag: String = "SCAN", tech: () -> String = { "" }) {
        this.done = done; this.total = total
        check()
        val t = ms
        if (t - beatAt < 2000) return
        beatAt = t
        say(tag, text("${if (total > 0) done * 100 / total else 0} %" + (left?.let { ", ${time(it)} left" } ?: "")), tech(), true)
    }

    /** Seconds until the step is through, as far as that can be told. */
    val left: Long? get() {
        val d = done; val t = total; val e = ms - stepSince
        return if (t <= 0 || d <= 0 || e < 3000) null else (e * (t - d) / d) / 1000
    }

    // ---- stop

    @Volatile private var stopped = false
    /** While something is being written, Stop has to wait. */
    @Volatile var holding = false
    val stopping get() = stopped
    fun stop() { stopped = true }
    fun check() { if (stopped && !holding) throw Stopped() }

    // ---- the reader

    /** The command that the reader is working on. Null: the phone is thinking. */
    @Volatile var asked: String? = null; private set
    @Volatile var askedAt = 0L; private set
    @Volatile var answeredAt = 0L; private set
    @Volatile var commands = 0L; private set
    /** Told of every single command. */
    @Volatile var each: ((String) -> Unit)? = null
    private val last = ArrayDeque<String>()

    fun ask(what: String) { check(); askedAt = ms; asked = what }
    fun answer(how: String = "ok") {
        val t = ms; val a = asked ?: return
        asked = null; answeredAt = t; commands++
        each?.invoke("$a, ${t - askedAt} ms, $how")
        synchronized(last) { if (last.size == 200) last.removeFirst(); last.addLast("${stamp(askedAt)} $a ${t - askedAt} ms $how") }
        if (t - askedAt > 1500) say("SLOW", "The reader took ${(t - askedAt) / 100 / 10.0} s for one answer", "$a $how")
    }

    /** The last commands, for a report. */
    fun recent(): List<String> = synchronized(last) { last.toList() } + listOfNotNull(asked?.let { "${stamp(askedAt)} $it: no answer for ${ms - askedAt} ms" })

    companion object {
        fun stamp(ms: Long) = "%02d:%02d.%d".format(ms / 60_000, ms / 1000 % 60, ms / 100 % 10)
        fun time(s: Long) = if (s < 60) "$s s" else if (s < 600) "${s / 60} min ${s % 60} s" else "${(s + 30) / 60} min"
        fun size(b: Long) = when { b >= 1_000_000_000 -> "%.1f GB".format(java.util.Locale.ROOT, b / 1e9); b >= 1_000_000 -> "${b / 1_000_000} MB"; b >= 1000 -> "${b / 1000} KB"; else -> "$b bytes" }
    }
}

/**
 * Stands between the app and the reader: notes each command, remembers places that can't be read instead of asking for
 * them again and again, and gives up when there are too many of them.
 */
class Watched(private val base: Blocks, @Volatile var trace: Trace) : Blocks {
    override val sectors get() = base.sectors
    override val locked get() = base.locked
    val bad = java.util.TreeSet<Long>()
    private var spent = 0L
    /** Go on, however much can't be read. For a search that only takes what it can get. */
    var lenient = false

    /** A new job has its own patience. */
    fun forgive() { spent = 0; bad.clear() }

    override fun read(lba: Long, count: Int, into: ByteArray, at: Int) {
        if (bad.isNotEmpty()) bad.ceiling(lba)?.let { if (it < lba + count) throw BadPlace("Sector $it can't be read", it) }
        val t = trace.ms
        trace.ask("READ lba=$lba n=$count")
        try { base.read(lba, count, into, at); trace.answer() } catch (e: CardError) {
            trace.answer("error: ${e.message}")
            spent += trace.ms - t
            if (count == 1) { bad += lba; trace.say("BAD", "A place on the card can't be read", "lba=$lba, ${e.message}") }
            if (!lenient && (bad.size >= MANY || spent > LONG)) throw Failing(if (bad.size >= MANY) "More than $MANY places on this card can't be read. It is failing" else "The card takes very long and can't read many places. It is failing")
            throw e
        } catch (e: IOException) { trace.answer("$e"); throw e }
    }

    override fun write(lba: Long, count: Int, from: ByteArray, at: Int) {
        trace.ask("WRITE lba=$lba n=$count")
        try { base.write(lba, count, from, at); trace.answer(); for (i in 0 until count) bad.remove(lba + i) } catch (e: IOException) { trace.answer("$e"); throw e }
    }

    override fun flush() { trace.ask("SYNC CACHE"); try { base.flush(); trace.answer() } catch (e: IOException) { trace.answer("$e"); throw e } }

    companion object { const val MANY = 64; const val LONG = 60_000L }
}
