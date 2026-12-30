package com.au12.mlm.core

/**
 * Finds the module that makes trouble, by halves: some are switched on, somebody starts the camera and says how it went,
 * and that rules out the others. Nothing in here reads a card: it only knows which modules should be on next.
 */
data class Hunt(
    /** What was on when it began, those first that others need. */
    val was: List<String>,
    /** Who needs whom. */
    val needs: Map<String, Set<String>>,
    val phase: Phase = Phase.NONE,
    /** It is one of these. */
    val suspects: List<String> = was,
    /** What is on for this round. */
    val on: Set<String> = emptySet(),
    /** Found to be at fault. */
    val guilty: List<String> = emptyList(),
    val past: List<Round> = emptyList(),
) {
    /** NONE: all of them are off. HALF: some are on. REST: all but the one that is left. The others are answers. */
    enum class Phase { NONE, HALF, REST, FOUND, NO_MODULE, UNCLEAR }
    class Round(val on: Set<String>, val bad: Boolean)

    val over get() = phase == Phase.FOUND || phase == Phase.NO_MODULE || phase == Phase.UNCLEAR
    val round get() = past.size + 1
    /** At most so many starts are still to come, this one included. */
    val left: Int get() { var n = suspects.size; var k = 0; while (n > 1) { n = (n + 1) / 2; k++ }; return when (phase) { Phase.NONE -> k + 2; Phase.HALF -> k + 1; Phase.REST -> 1; else -> 0 } }

    /** Somebody has started the camera with [on]. [bad]: it still went wrong. */
    fun said(bad: Boolean): Hunt {
        val h = copy(past = past + Round(on, bad))
        return when (phase) {
            Phase.NONE -> if (bad) h.end(Phase.NO_MODULE) else h.next(was)
            // on also has what the tested ones need: that is ruled out already, or under suspicion with them
            Phase.HALF -> h.next(suspects.filter { (it in on) == bad })
            Phase.REST -> { val g = guilty + suspects; if (!bad) h.copy(guilty = g).end(Phase.FOUND) else h.copy(guilty = g).next(on.toList()) }
            else -> this
        }
    }

    private fun next(left: List<String>): Hunt = when {
        left.isEmpty() -> end(Phase.UNCLEAR)
        left.size == 1 -> { val gone = needers(guilty + left); copy(suspects = left, phase = Phase.REST, on = was.filterTo(LinkedHashSet()) { it !in gone }) }
        else -> { val half = left.take((left.size + 1) / 2); copy(suspects = left, phase = Phase.HALF, on = needed(half)) }
    }
    private fun end(p: Phase): Hunt { val gone = needers(guilty); return copy(phase = p, on = if (p == Phase.FOUND) was.filterTo(LinkedHashSet()) { it !in gone } else emptySet()) }

    /** With all that they need. */
    private fun needed(l: Collection<String>): Set<String> { val out = LinkedHashSet<String>(); fun add(m: String) { if (out.add(m)) needs[m].orEmpty().forEach(::add) }; l.forEach(::add); return out }
    /** Without those, these can't be on either. */
    fun needers(l: Collection<String>): Set<String> { val out = LinkedHashSet(l); do { val n = out.size; for (m in was) if (needs[m].orEmpty().any { it in out }) out += m } while (out.size > n); return out }

    fun text() = buildString {
        append("hunt 1\n").append(phase).append('\n')
        for (l in listOf(was, suspects, on, guilty)) append(l.joinToString(" ")).append('\n')
        append(needs.entries.filter { it.value.isNotEmpty() }.joinToString(" ") { "${it.key}:${it.value.joinToString(",")}" }).append('\n')
        for (r in past) append(if (r.bad) "bad " else "good ").append(r.on.joinToString(" ")).append('\n')
    }

    companion object {
        /** From the modules on a card. Null: there are none on. */
        fun begin(v: Volume): Hunt? { val m = Modules(v); val on = m.list().filter { it.on }.map { it.name }; return if (on.isEmpty()) null else begin(on, m.needs()) }
        fun begin(on: List<String>, needs: Map<String, Set<String>>): Hunt {
            val mine = on.associateWith { needs[it].orEmpty().filterTo(LinkedHashSet()) { n -> n in on && n != it } }
            // what others need comes first, so that the first half never leans on the second
            val out = LinkedHashSet<String>(); fun add(m: String, above: Set<String>) { if (m in out || m in above) return; mine[m].orEmpty().sorted().forEach { add(it, above + m) }; out += m }
            on.sorted().forEach { add(it, emptySet()) }
            return Hunt(out.toList(), mine)
        }

        fun read(s: String): Hunt? = try {
            val l = s.split('\n'); fun list(i: Int) = l[i].split(' ').filter { it.isNotEmpty() }
            if (l[0] != "hunt 1") null else Hunt(list(2), list(6).associate { it.substringBefore(':') to it.substringAfter(':').split(',').toSet() }, Phase.valueOf(l[1]), list(3), list(4).toSet(), list(5),
                l.drop(7).filter { it.isNotEmpty() }.map { x -> x.split(' ').filter { it.isNotEmpty() }.let { Round(it.drop(1).toSet(), it[0] == "bad") } })
        } catch (e: RuntimeException) { null }

        /** Of the modules in [was], exactly those in [on] are on. */
        fun set(v: Volume, was: Collection<String>, on: Set<String>) {
            val m = Modules(v); val there = m.list().associate { it.name to it.on }
            for (n in was) if (there[n] != null && there[n] != (n in on)) m.switch(n, n in on)
            Start.unlock(v) // or the camera leaves out all of them, and it looks as if it worked
        }
    }
}
