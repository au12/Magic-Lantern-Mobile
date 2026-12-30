package com.au12.mlm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import com.au12.mlm.core.Compare
import com.au12.mlm.core.Hunt
import com.au12.mlm.core.Probe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A version of a module, as it describes itself. */
@Composable internal fun VersionLines(title: String, v: Version, more: String?) = Column(Modifier.fillMaxWidth().padding(16.dp, 12.dp).semantics(mergeDescendants = true) {}) {
    Strong(title)
    Body(v.line.ifEmpty { "It doesn't say its version" }, color = paint.ink)
    Small("%,d bytes, crc %08x".format(v.size, v.sum) + if (more != null) ". $more" else "", Modifier.padding(top = 2.dp))
}

// ---------------------------------------------------------------- which module makes trouble

internal fun huntLine(h: Hunt) = when (h.phase) {
    Hunt.Phase.FOUND -> "Found: ${h.guilty.joinToString { plain(it) }}"
    Hunt.Phase.NO_MODULE -> "It isn't a module"; Hunt.Phase.UNCLEAR -> "It isn't one alone"
    else -> "Start ${h.round}. How did the camera do?"
}

/** Halves the modules until the one that makes trouble is left. The camera is asked by whoever holds it. */
@Composable internal fun HuntPage(s: UiState, a: Actions, way: Way) {
    val h = s.hunt; val idle = s.busy == null; val on = s.card?.installed?.on ?: 0
    LaunchedEffect(Unit) { a.openModules() }
    val busy: @Composable () -> Unit = { Small(s.busy?.title.orEmpty() + if (s.busy?.writing == true) ". Leave the card in" else "", Modifier.fillMaxWidth().padding(vertical = 18.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
    Sub("Find the bad module", way::back, foot = {
        if (s.trouble != null) Small(s.trouble, Modifier.padding(bottom = 8.dp), paint.care)
        if (!idle) busy()
        else if (h == null) Big("Begin: switch all modules off", Modifier.fillMaxWidth(), enabled = on > 0) { a.hunt() }
        else if (!h.over) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Big("It still goes wrong", Modifier.weight(1f), paint.raised, paint.ink) { a.hunted(true) }
                Big("It works now", Modifier.weight(1f)) { a.hunted(false) }
            }
            Small("Answer after you have tried it in the camera.", Modifier.padding(top = 8.dp))
        } else Big("Done", Modifier.fillMaxWidth()) { a.huntOver(false); way.back() }
    }) {
        if (h == null) {
            Body("Something goes wrong in the camera, and one of the modules may be the reason. The app finds out which, in a few starts.")
            Spacer(Modifier.height(16.dp))
            Sheet {
                Step(1, "The app switches modules", "First all of them off, then half of them on, and so on."); Divider(60)
                Step(2, "You try the camera", "Put the card in, switch it on, and do what went wrong before."); Divider(60)
                Step(3, "You say how it went", "Put the card back in the reader and check it. The app asks on the first page.")
            }
            Small(if (on == 0) "No module is switched on, so none of them can be the reason." else "${count(on, "module")} on. That takes ${Hunt.begin((1..on).map { "$it" }, emptyMap()).left} starts at most. In the end the others are on again, and nothing else is changed.", Modifier.padding(4.dp, 12.dp))
        } else if (!h.over) {
            Title(if (h.phase == Hunt.Phase.NONE) "All modules are off" else if (h.phase == Hunt.Phase.REST) "Only ${plain(h.suspects[0])} is off" else "${count(h.on.size, "module")} on", size = 26)
            Body("Start ${h.round}, and ${if (h.left <= 1) "the last one" else "at most ${h.left - 1} more after it"}.", Modifier.padding(top = 2.dp, bottom = 14.dp))
            Sheet {
                Step(1, "Take the card out", "And put it in the camera.") { Outline("Take the card out", Modifier.padding(top = 10.dp)) { way.tab(Tab.CARD); a.eject() } }; Divider(60)
                Step(2, "Do what went wrong", if (h.phase == Hunt.Phase.NONE) "Does the camera start, and does Magic Lantern open? Then use it for a while, as when it went wrong." else "The same as before, for as long as it took then."); Divider(60)
                Step(3, "Answer below", "The app then switches the next ones.")
            }
            if (h.phase != Hunt.Phase.NONE) { Group("On for this start"); Names(h.on, way) }
            if (h.phase != Hunt.Phase.REST) { Group(if (h.phase == Hunt.Phase.NONE) "It could be one of these" else "It is one of these"); Names(h.suspects, way) }
            Past(h)
            Quiet("Give up, and switch all of them on again", color = paint.quiet) { if (idle) { a.huntOver(true); way.back() } }
        } else {
            when (h.phase) {
                Hunt.Phase.FOUND -> {
                    Title(if (h.guilty.size == 1) "It is ${plain(h.guilty[0])}" else "It is these ${h.guilty.size}", Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, 28)
                    Body("With ${if (h.guilty.size == 1) "it" else "them"} off, everything worked. All the others are on again.", Modifier.padding(top = 2.dp, bottom = 14.dp))
                    Names(h.guilty, way)
                    val gone = h.was.filter { it !in h.on && it !in h.guilty }
                    if (gone.isNotEmpty()) { Group("Off, too, because they need it"); Names(gone, way) }
                    Group("What now")
                    Sheet {
                        Step(1, "Leave it off", "If you can do without it."); Divider(60)
                        Step(2, "Try another version", "Tap its name above, then Replace it with a file."); Divider(60)
                        Step(3, "Tell its makers", "The logs say what it did last. Save them before the next try.") { Outline("Logs and files", Modifier.padding(top = 10.dp)) { way.open(Page.LOGS) } }
                    }
                }
                Hunt.Phase.NO_MODULE -> {
                    Title("It isn't a module", Modifier.semantics { heading() }, 28)
                    Body("It went wrong with all of them off, too. They are on again, as they were. Look at the settings, the firmware and the card next.", Modifier.padding(top = 2.dp, bottom = 14.dp))
                    Sheet { RowItem(Sign.DOCTOR, "It doesn't start", "The app looks for the reason") { way.open(Page.START) }; Divider(); RowItem(Sign.SPEED, "Test the card", "A failing card can look like this") { way.open(Page.TEST) } }
                }
                else -> {
                    Title("It isn't one alone", Modifier.semantics { heading() }, 28)
                    Body("It went wrong with whatever was on, but not with all of them off. So it is something that modules share, most often the memory that they take, or a mistake that comes and goes. They are on again, as they were. Use only those that you need, and try again with those.", Modifier.padding(top = 2.dp, bottom = 14.dp))
                    Sheet { RowItem(Sign.BOOK, "Err 70 and “memory”", "When the camera runs out of room") { way.open(Page.TOPIC, "err70") }; Divider(); RowItem(Sign.MODULES, "Modules", "Switch some of them off") { way.open(Page.MODULES) } }
                }
            }
            Past(h)
        }
    }
}
@Composable private fun Names(l: Collection<String>, way: Way) = Sheet { l.sortedBy { plain(it).lowercase() }.forEachIndexed { i, m -> if (i > 0) Divider(16); ModuleLine(m, null, { way.open(Page.MODULE, "$m@$CARD") }) { SignIcon(Sign.NEXT, paint.quiet, 16) } } }
@Composable private fun Past(h: Hunt) {
    if (h.past.isEmpty()) return
    Group("So far")
    Sheet { h.past.forEachIndexed { i, r -> if (i > 0) Divider(16); Line("${i + 1}. ${if (r.on.isEmpty()) "All off" else count(r.on.size, "module") + " on"}", if (r.bad) "Went wrong" else "Worked", !r.bad) } }
}

// ---------------------------------------------------------------- two sets of logs

private fun names(s: UiState, id: String) = if (id == CARD) "On the card now" else s.sets.firstOrNull { it.id == id }?.name ?: "Not chosen"

/** Two sets of logs beside each other. What is the same is left out. */
@Composable internal fun ComparePage(s: UiState, a: Actions, way: Way) {
    var x by rememberSaveable { mutableStateOf("") }; var y by rememberSaveable { mutableStateOf("") }
    var loose by rememberSaveable { mutableStateOf(true) }
    var open by remember { mutableIntStateOf(0) }; var naming by remember { mutableStateOf(false) }; var sure by remember { mutableStateOf(false) }
    val all = s.sets.map { it.id } + if (s.disk != null) listOf(CARD) else emptyList()
    LaunchedEffect(all) { // the newest two, the card last
        if (y !in all) y = (if (CARD in all) CARD else s.sets.firstOrNull()?.id) ?: ""
        if (x !in all || x == y) x = s.sets.map { it.id }.firstOrNull { it != y } ?: ""
    }
    val got = asked(s, x, y, loose, s.sets.size) { if (x.isEmpty() || y.isEmpty() || x == y) null else a.compare(x, y, loose) }
    val c = got?.getOrNull()?.takeIf { x.isNotEmpty() && y.isNotEmpty() && x != y }
    Sub("Compare logs", way::back) {
        Body("Keep the logs of a good start. When something goes wrong, compare them with those of the bad one.")
        Spacer(Modifier.height(14.dp))
        Sheet {
            for ((n, id) in listOf(1 to x, 2 to y)) {
                RowItem(if (n == 1) Sign.CHECK else Sign.SEARCH, names(s, id), if (n == 1) "The one to go by" else "Compared with it", end = if (open == n) Sign.UP else Sign.DOWN) { open = if (open == n) 0 else n; sure = false }
                if (open == n) {
                    for (z in all) Choice(names(s, z), if (z == CARD) "Read from the card" else day(s.sets.first { it.id == z }.time), id == z) { if (n == 1) { if (y == z) y = x; x = z } else { if (x == z) x = y; y = z }; open = 0 }
                    if (all.isEmpty()) Small("None yet. Keep the logs of a card first.", Modifier.padding(16.dp, 8.dp))
                    if (id.isNotEmpty() && id != CARD) { if (sure) Sure("Delete “${names(s, id)}” from this phone?", "Delete", press = { sure = false; open = 0; a.dropLogs(id) }) { sure = false } else Quiet("Delete “${names(s, id)}”", color = paint.quiet) { sure = true } }
                }
                Divider()
            }
            if (naming) Naming(if (s.sets.isEmpty()) "Good start" else "Logs ${s.sets.size + 1}", "Keep", { naming = false; a.keepLogs(it) }) { naming = false }
            else if (s.disk != null) RowItem(Sign.KEEP, "Keep the logs on the card", "On this phone, under a name", end = Sign.DOWN) { if (s.busy == null) naming = true }
            else RowItem(Sign.PLUG, "Connect a card reader", "To keep or compare the logs of a card") { way.open(Page.CONNECT) }
        }
        if (s.trouble != null) Small(s.trouble, Modifier.padding(4.dp, 10.dp), paint.care)
        got?.exceptionOrNull()?.let { Small(it.message ?: "They can't be read", Modifier.padding(4.dp, 10.dp), paint.care) }
        if (x.isEmpty() || y.isEmpty()) Small("Two sets are needed: one kept on the phone, and another one, or a card in the reader.", Modifier.padding(4.dp, 12.dp))
        else if (c == null && got?.isFailure != true) Small("Comparing", Modifier.padding(4.dp, 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
        if (c != null) {
            Spacer(Modifier.height(10.dp))
            Sheet { Option("Leave out times and addresses", "They are others at every start", loose) { loose = it } }
            val same = c.logs.count { it.same }; val other = c.logs.filter { !it.same }
            Group("Logs")
            Sheet {
                other.forEachIndexed { i, p ->
                    if (i > 0) Divider()
                    val t = if (p.a == null) "Only in “${c.b.name}”" else if (p.b == null) "Only in “${c.a.name}”" else listOfNotNull(if (p.less > 0) "${count(p.less, "line")} gone" else null, if (p.more > 0) "${count(p.more, "line")} new" else null).joinToString(", ")
                    RowItem(Sign.REPORT, p.name, t, paint.care) { if (p.a != null && p.b != null) way.open(Page.DIFF, listOf(x, y, "$loose", p.a, p.b).joinToString("|")) else if ((p.a == null && y == CARD) || (p.b == null && x == CARD)) way.open(Page.FILE, (p.a ?: p.b)!!) }
                }
                if (other.isEmpty()) Small(if (c.logs.isEmpty()) "There are no logs in either of them." else "All ${c.logs.size} say the same.", Modifier.padding(16.dp))
                else if (same > 0) { Divider(16); Small("${count(same, "other")} ${if (same == 1) "says" else "say"} the same.", Modifier.padding(16.dp, 12.dp)) }
            }
            Changes("Modules", c.modules); Changes("Settings", c.settings)
            Small("${c.modules.let { if (it.isEmpty()) "The same modules are on, in the same versions. " else "" }}${if (c.settings.isEmpty()) "The settings are the same." else ""}", Modifier.padding(4.dp, 12.dp))
        }
    }
}
@Composable private fun Changes(title: String, l: List<Compare.Change>) {
    if (l.isEmpty()) return
    var all by remember(l) { mutableStateOf(false) }
    Group("$title, ${l.size} differ")
    Sheet { (if (all) l else l.take(15)).forEachIndexed { i, x ->
        if (i > 0) Divider(16)
        Column(Modifier.fillMaxWidth().padding(16.dp, 10.dp).semantics(mergeDescendants = true) {}) { Strong(if (title == "Modules") plain(x.what) else x.what); Row { Small("was "); Small(x.a, Modifier.weight(1f, false), paint.care); Small(", now "); Small(x.b, Modifier.weight(1f, false), paint.good) } }
    } }
    if (!all && l.size > 15) Quiet("Show all ${l.size}", color = amber()) { all = true }
}

/** One log in two versions, line by line. */
@Composable internal fun DiffPage(s: UiState, a: Actions, way: Way, about: String) {
    val k = remember(about) { about.split('|') }
    val c = asked(s, about) { a.compare(k[0], k[1], k[2] == "true") }?.getOrNull()
    var full by rememberSaveable { mutableStateOf(false) }
    val lines by produceState<List<Compare.Line>?>(null, c, full) { value = c?.let { withContext(Dispatchers.Default) { it.lines(k[3], k[4]).let { l -> if (full) l else Compare.short(l) } } } }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(k[4].substringAfterLast('/'), way::back, 780)
        Column(Modifier.widthIn(max = 780.dp).weight(1f).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) { Pick("What differs", !full) { full = false }; Pick("All lines", full) { full = true } }
            Row(Modifier.padding(bottom = 10.dp)) { Small("− ${names(s, k[0])}", Modifier.weight(1f, false), paint.care); Spacer(Modifier.width(16.dp)); Small("+ ${names(s, k[1])}", Modifier.weight(1f, false), paint.good) }
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp)).background(if (paint.dark) Color(0xFF0B0D0E) else Color.White)) {
                val l = lines
                if (l == null) Small("Comparing", Modifier.padding(16.dp))
                else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 10.dp)) { items(l.size) { i ->
                    val x = l[i]
                    if (x.kind == Compare.Kind.SKIP) Small("${count(x.n, "line")} the same", Modifier.fillMaxWidth().padding(vertical = 8.dp).background(paint.raised).padding(12.dp, 3.dp))
                    else {
                        val t = when (x.kind) { Compare.Kind.ONLY_A -> paint.care; Compare.Kind.ONLY_B -> paint.good; else -> paint.quiet }
                        Row(Modifier.fillMaxWidth().background(if (x.kind == Compare.Kind.SAME) Color.Transparent else t.copy(alpha = .13f)).padding(horizontal = 10.dp, vertical = 1.dp)) {
                            Mono11(when (x.kind) { Compare.Kind.ONLY_A -> "−"; Compare.Kind.ONLY_B -> "+"; else -> " " }, t, Modifier.width(16.dp)); Mono11(x.text.replace("\t", "    "), if (x.kind == Compare.Kind.SAME) paint.quiet else paint.ink, Modifier.weight(1f))
                        }
                    }
                } }
            }
        }
    }
}

// ---------------------------------------------------------------- is the card any good

private fun speed(b: Long) = "%.1f MB/s".format(b / 1e6)

/** Reads the card and times it. Each square is a hundredth of it. */
@Composable internal fun TestPage(s: UiState, a: Actions, way: Way) {
    val t = s.test; val r = t?.result; val busy = s.busy; val bytes = s.disk?.bytes ?: 0
    // reading all of it: by what was timed, or by what a phone's reader does at best
    val whole = (bytes / maxOf(1, r?.speed?.takeIf { it > 0 && !s.practice } ?: 80_000_000L)).let { if (it < 60) "a minute" else if (it < 5400) "${(it + 59) / 60} minutes" else "%.1f hours".format(it / 3600.0) }
    Sub("Test the card", way::back, foot = {
        if (busy != null) {
            val p = if (t != null && t.total > 0) t.read.toFloat() / t.total else 0f
            Small("${busy.title}, ${(p * 100).toInt()} %", Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(paint.line)) { Box(Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(0f, 1f)).background(paint.lamp, CircleShape)) }
            if (busy.stopping) Small("Stopping", Modifier.padding(top = 14.dp)) else Quiet("Stop", Modifier.fillMaxWidth().padding(top = 6.dp)) { a.stop() }
        } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            val again = r != null && !r.full && !bad(r)
            val quick: @Composable RowScope.() -> Unit = { Big(if (r != null) "Test it again" else "Quick test, about a minute", Modifier.weight(1f)) { a.test(false) } }
            if (!again) { if (r != null && bad(r)) Outline("Test it again", Modifier.weight(1f)) { a.test(false) } else quick() }
            if (r != null) { if (again) Outline("Test it again", Modifier.weight(1f)) { a.test(false) }; if (again) Big("Read all of it, about $whole", Modifier.weight(1.5f)) { a.test(true) } }
        }
    }) {
        if (t == null) {
            Body("The app reads the card and times it. Nothing is written, and your photos stay as they are.")
            Spacer(Modifier.height(14.dp))
            Sheet { Now(Sign.DOCTOR, "Places that can't be read", "And which photos lie there"); Divider(56); Now(Sign.SPEED, "How fast it reads", "In each part of it"); Divider(56); Now(Sign.CARD, "If it is as large as it says", "A counterfeit card begins again at its real end") }
            Small("The quick test takes samples from a hundred parts. After it, all of the card can be read, which finds every bad place and takes $whole or more.", Modifier.padding(4.dp, 12.dp))
        } else {
            if (r != null) {
                val bad = r.bad > 0; val fake = r.real != null
                Title(if (fake) "It is smaller than it says" else if (bad) "This card is failing" else if (r.stopped) "Stopped" else "Nothing wrong was found", Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, 26)
                Body(if (fake) "It says ${size(bytes)}, but begins again after ${size(r.real!!)}. What is written beyond that overwrites older photos. Copy them to the phone, and don't use it any more."
                    else if (bad) "${count(r.bad, "place")} of 512 bytes can't be read. Copy your photos to the phone, and don't use this card any more. Try a second reader first if you have one."
                    else if (r.stopped) "This is what it had found until then." else if (r.full) "Every place on it was read." else "Samples from all of its parts were read. Only the long test sees every place.", Modifier.padding(top = 2.dp, bottom = 14.dp))
            } else Spacer(Modifier.height(4.dp))
            Cells(t.cells, if (busy != null) t.cells.indexOfLast { it.speed > 0 || it.bad > 0 } else -1, !s.practice)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), Arrangement.spacedBy(16.dp)) { Mark(paint.good, "Good"); if (!s.practice) Mark(paint.lamp, "Slow"); Mark(paint.stop, "Can't be read"); if (busy != null) Mark(paint.line, "To come") }
            if (r != null) {
                Spacer(Modifier.height(10.dp))
                if (bad(r)) Sheet { RowItem(Sign.PHOTOS, "Copy the photos to the phone", "Before anything else") { a.openPhotos(); way.open(Page.PHOTOS) } }
                if (r.hurt.isNotEmpty()) { Group("${count(r.hurt.size, "file")} in these places"); Sheet { r.hurt.take(20).forEachIndexed { i, f -> if (i > 0) Divider(16); Line(f.substringAfterLast('/'), f.substringBeforeLast('/', "")) }; if (r.hurt.size > 20) Small("and ${r.hurt.size - 20} more", Modifier.padding(16.dp, 10.dp)) } }
                Group("Reading speed")
                if (s.practice) Sheet { Small("A practice card is only in the phone's memory, so it has no speed.", Modifier.padding(16.dp)) }
                else {
                    Sheet { Line("In the middle", speed(r.speed)); Line("Slowest part", speed(r.slowest), r.slow == 0); Line("Read", size(r.read)) }
                    Group("Raw video asks for")
                    Sheet { Probe.needs.forEachIndexed { i, n -> if (i > 0) Divider(16); Line("${n.name}, ${n.fps} fps, 14 bit", speed(n.bytes), r.speed > n.bytes) } }
                    Small("A camera writes, and a card writes slower than it reads. So an orange dot is a no, unless the reader is the slow one, and a green one is only a maybe. For the real number use the module Benchmarks in the camera.", Modifier.padding(4.dp, 10.dp))
                }
            }
        }
        What("What a card test can tell", "cardtest", way, Modifier.padding(top = 4.dp))
    }
}
private fun bad(r: Probe.Result) = r.bad > 0 || r.real != null
@Composable private fun Mark(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.padding(end = 6.dp).size(11.dp).background(c, RoundedCornerShape(3.dp))); Small(t) }

@Composable private fun Cells(l: List<Probe.Cell>, at: Int, timed: Boolean) {
    val good = paint.good; val slow = paint.lamp; val stop = paint.stop; val line = paint.line; val ink = paint.ink
    val said = "${l.count { it.done }} of ${Probe.CELLS} parts read, ${l.count { it.bad > 0 }} with places that can't be read"
    Canvas(Modifier.fillMaxWidth().widthIn(max = 560.dp).aspectRatio(20 / 5.2f).semantics { contentDescription = said }) {
        val g = 3.dp.toPx(); val w = (size.width - 19 * g) / 20; val h = (size.height - 4 * g) / 5
        for (i in 0 until Probe.CELLS) {
            val c = l.getOrNull(i); val o = Offset((i % 20) * (w + g), (i / 20) * (h + g))
            drawRoundRect(if (c == null || (!c.done && i != at)) line else if (c.bad > 0) stop else if (c.slow && timed) slow else if (i == at && !c.done) ink else good, o, Size(w, h), CornerRadius(3.dp.toPx()))
        }
    }
}
