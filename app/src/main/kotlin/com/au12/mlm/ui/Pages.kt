package com.au12.mlm.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import com.au12.mlm.core.Finding
import com.au12.mlm.core.Weight
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

enum class Page { HOME, OPTIONS, LOG, FIX, PHOTOS, MODULES, MORE, LOAD, SWITCH, HELP, CARD, REPORT }

fun size(bytes: Long): String = when {
    bytes >= 1_000_000_000_000 -> "%.1f TB".format(bytes / 1e12)
    bytes >= 10_000_000_000 -> "${Math.round(bytes / 1e9)} GB"
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1e9)
    bytes >= 1_000_000 -> "${Math.round(bytes / 1e6)} MB"
    else -> "${maxOf(1, bytes / 1000)} KB"
}
private fun count(n: Int, one: String, many: String = one + "s") = if (n == 1) "1 $one" else "%,d $many".format(n)

@Composable fun Everything(s: UiState, a: Actions, start: Page = Page.HOME) {
    var trail by rememberSaveable { mutableStateOf(listOf(start)) }
    val page = trail.last()
    fun open(p: Page) { trail = trail + p }
    fun back() { if (trail.size > 1) trail = trail.dropLast(1) else trail = listOf(Page.HOME) }
    // Without a card there is nothing to show on the card's own pages
    LaunchedEffect(s.card == null, s.disk == null, s.unfinished, s.done) {
        if ((s.card == null && s.busy == null && page in setOf(Page.FIX, Page.MODULES, Page.CARD)) || (s.disk == null && page in setOf(Page.OPTIONS, Page.PHOTOS, Page.LOG)) || s.done != null || s.unfinished) trail = listOf(Page.HOME)
    }
    BackHandler(page != Page.HOME) { back() }
    val motion = LocalMotion.current
    Box(Modifier.fillMaxSize().background(paint.room).safeDrawingPadding()) {
        AnimatedContent(page, transitionSpec = {
            if (!motion) EnterTransition.None togetherWith ExitTransition.None
            else {
                val on = targetState != Page.HOME
                (fadeIn(tween(200)) + slideInHorizontally(tween(260)) { if (on) it / 6 else -it / 6 }) togetherWith (fadeOut(tween(130)) + slideOutHorizontally(tween(260)) { if (on) -it / 8 else it / 8 })
            }
        }, label = "page") { p ->
            when (p) {
                Page.HOME -> Home(s, a, ::open)
                Page.OPTIONS -> OptionsPage(s, a, ::back, ::open)
                Page.LOG -> LogPage(s, a, ::back)
                Page.FIX -> ReviewPage(s, a, ::back, ::open)
                Page.PHOTOS -> PhotosPage(s, a, ::back)
                Page.MODULES -> ModulesPage(s, a, ::back)
                Page.MORE -> MorePage(s, a, ::back, ::open)
                Page.LOAD -> LoadPage(s, a, ::back)
                Page.SWITCH -> SwitchPage(s, a, ::back)
                Page.HELP -> HelpPage(s, a, ::back)
                Page.CARD -> CardPage(s, ::back)
                Page.REPORT -> ReportPage(s, a, ::back)
            }
        }
        AnimatedVisibility(s.message != null, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            val text = remember { mutableStateOf("") }
            if (s.message != null) text.value = s.message
            LaunchedEffect(s.message) { if (s.message != null) { delay(3000L + s.message.length * 60L); a.seen() } }
            Row(Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (paint.dark) Color(0xFFECEDEE) else Color(0xFF15181A)).clickable { a.seen() }.padding(18.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(text.value, color = if (paint.dark) Color(0xFF15181A) else Color(0xFFF4F5F6), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ---------------------------------------------------------------- the first page

private class Words(val title: String, val text: String, val button: String? = null, val press: () -> Unit = {}, val second: String? = null, val press2: () -> Unit = {}, val third: String? = null, val press3: () -> Unit = {}, val care: String? = null)

/** About how long it takes to look at [bytes] without a file: one short read for each cluster. */
private fun long(bytes: Long, c: CardInfo) = com.au12.mlm.core.Trace.time(maxOf(5, bytes / maxOf(4096, c.clusterBytes) * 17 / 10_000))
private const val SOME = 10_000_000_000L

private fun words(s: UiState, a: Actions, open: (Page) -> Unit): Words {
    val c = s.card
    val d = s.disk
    val rescue = { open(Page.PHOTOS); a.rescue() }
    val undo = if (s.undo != null) "Undo" else null
    val lock = if (d?.locked == true) "The card is locked, so nothing can be written to it. The small switch on its left side does that." else null
    return when {
        s.released -> Words("Remove the card", "Everything is written. The card can go back into the camera.", null, second = "Use it again", press2 = { a.check() })
        !s.possible && !s.practice -> Words("No USB host on this phone", "This phone can't talk to a card reader. Another phone or a tablet can.", "Try it with a practice card", { a.practice(true) })
        s.reader == ReaderState.NONE -> Words("Connect a USB card reader", "Plug it into the phone's USB-C port, without a card. The phone's own card slot can't be used.", null, second = "Try it with a practice card", press2 = { a.practice(true) })
        s.reader == ReaderState.ASKING -> Words("Allow the reader", "Tap OK in Android's question. The app then talks to the reader directly, and Android leaves the card alone.", null, second = "Ask again", press2 = { a.allowReader() })
        s.reader == ReaderState.REFUSED -> Words("The reader is not allowed", "Without it, the app can't reach the card.", "Allow the reader", { a.allowReader() })
        s.reader == ReaderState.STUCK -> Words("The reader has stopped answering", "Unplug it, wait a few seconds, and plug it in again. If it happens again, try another reader, and send the report.", "Try again", { a.allowReader() }, "Send the report", { open(Page.REPORT) })
        d == null -> Words("Insert the card", "Into the reader. If Android offers to set up or format it, tap Cancel.")
        s.unfinished -> Words("A write was interrupted", "The card was removed while the app was writing. The phone has both the old and the new content, so nothing is lost.", "Finish writing", { a.finish(true) }, "Roll back", { a.finish(false) }, care = lock)
        s.trouble != null -> Words("It did not work", s.trouble.trimEnd('.') + ".", "Check again", { a.check() }, "Send the report", { open(Page.REPORT) }, "Search the card for photos", rescue)
        c == null -> Words("${size(d.bytes)} card connected", "Nothing has been read or changed yet.", if (s.depth == Depth.FULL) "Check and search the card" else "Check card", { a.check() }, if (s.practice) "Leave practice" else "Release card", { a.eject() },
            care = lock ?: if (s.mounted) "Android had a card or disk open when the reader was plugged in. If it shows a notification with Eject, tap that first." else null)
        c.adopted -> Words("Formatted by Android", "A phone has made this card its own encrypted storage. The photos from before can't be repaired. A search may still find some.", "Search for photos", rescue)
        !c.readable -> Words(if (c.empty) "The card is empty" else "No file system found", if (c.empty) "Nothing is written at its beginning, as on a new card. If photos were on it, search for them before you format it in the camera." else "Too much of it is gone for a repair. The photos may still be there.", "Search for photos", rescue)
        c.strange -> Words("Nothing on it was recognized", "Much of the card is in use, but the app can't make out one photo or folder. It must be wrong about the card, so it won't write to it. The search goes through every sector and copies what it finds to the phone.", "Search for photos", rescue, "Send this app's report", { open(Page.REPORT) }, care = "Don't take photos on this card and don't format it.")
        c.findings.any { it.id == "two" } -> Words("Older photos lie out of sight", "There are two sets of folders on this card, and the camera sees only the newer one. The search copies the photos of both to the phone. Then format the card in the camera, and install again.", "Search for photos", rescue, "Go on without them", { open(Page.FIX) }, care = "Until they are copied, don't take photos on this card.")
        c.incomplete -> Words("Check incomplete", "A part of the card's own lists can't be read, so nothing will be written to it. This can be the reader, dirty contacts, or a failing card.", "Check again", { a.check() }, "Copy the photos first", { a.openPhotos(); open(Page.PHOTOS) })
        c.needsSearch -> Words("The map of used space is wrong", "${count(c.photos, "photo")} are in their folders. ${size(c.unseen)} belong to no file and may hold lost photos, so they have to be searched before the camera writes there.",
            "Search everything, about ${long(c.unseen, c)}", { a.search(com.au12.mlm.core.Wish.ALL) }, if (c.unseen > SOME * 3 / 2) "Free 10 GB first, about ${long(SOME, c)}" else null, { a.search(SOME) }, "Copy the photos first", { a.openPhotos(); open(Page.PHOTOS) },
            care = if (s.battery < 30) "The phone's battery is at ${s.battery} %. The reader is in the port, so it can't charge meanwhile." else "Until then, don't take photos on this card.")
        s.done != null -> Words(s.done, "Read again after writing. ${count(c.photos, "photo")}, no problems." + if (c.unseen > 0) " ${size(c.unseen)} stay reserved until they are searched." else "", if (s.practice) "Leave practice" else "Release card", { a.eject() }, undo, { a.undo() })
        c.formatted && !s.wish.deleted -> Words("The card looks formatted", "Its folders hold no photos, but ${if (c.older > 40) "many" else "at least ${c.older}"} older ones are still in the free space. Android or a camera may have formatted it. The app can find them and put them back into a folder.",
            "Find them, up to ${long(c.free, c)}", { a.bringBack() }, "Leave them, go on", { open(Page.FIX) }, "Copy them to the phone instead", rescue, care = lock ?: "Until then, don't take photos on this card.")
        c.off -> Words("The boot flag is off", "The card is in order, but the camera won't start ${if (s.camera == Camera.EOS_5D) "Filmback" else "Magic Lantern"} from it.", "Set the boot flag", { a.starts(true) }, "Release card", { a.eject() }, care = lock)
        c.fresh -> Words("No problems found", "${what(s).replaceFirstChar { it.uppercase() }} can be installed on this card.", "Review the installation", { open(Page.FIX) }, "Release card", { a.eject() }, care = lock)
        c.issues.isNotEmpty() -> Words(count(c.issues.size, "problem") + " found", (if (c.photos > 0) "${count(c.photos, "photo")} ${if (c.photos == 1) "is" else "are"} there. " else "") + "Nothing has been written yet.", "Review the repair", { open(Page.FIX) }, "Release card", { a.eject() }, care = lock)
        else -> Words("No problems found", listOfNotNull(if (c.starts) "Starts ${if (c.filmback) "Magic Lantern and Filmback" else "Magic Lantern"}" else null, count(c.photos, "photo"), "${size(c.free)} free").joinToString(", ") + ".",
            if (s.practice) "Leave practice" else "Release card", { a.eject() }, if (c.unseen + c.spare > 0 || c.leftovers > 0 || c.older > 0 || s.camera == null) "More that can be done" else "The camera still doesn't see it?", { open(if (c.unseen + c.spare > 0 || c.leftovers > 0 || c.older > 0 || s.camera == null) Page.FIX else Page.HELP) })
    }
}

fun what(s: UiState) = when (s.load) { Load.FILMBACK -> if (s.camera == Camera.EOS_5D) "Filmback" else "Magic Lantern with Filmback"; Load.LANTERN -> "Magic Lantern"; Load.OWN -> s.ownName ?: "your own zip"; Load.NOTHING -> "nothing" }

@Composable fun Home(s: UiState, a: Actions, open: (Page) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    if (s.busy != null && !s.busy.quiet) { Working(s, a); return@BoxWithConstraints }
    val w = words(s, a, open)
    val show = when { s.released -> Show.BYE; s.disk != null -> Show.CARD; s.reader == ReaderState.EMPTY -> Show.INSERT; else -> Show.PLUG }
    val short = maxHeight < 640.dp
    val stage: @Composable (Modifier) -> Unit = { m -> Stage(show, if (s.reader == ReaderState.STUCK) Mood.UNREADABLE else s.mood, label(s), false, m, w.title) }
    val roomy = maxHeight > 740.dp
    if (maxWidth > 700.dp && maxWidth > maxHeight) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        stage(Modifier.weight(1f).fillMaxHeight().padding(24.dp))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) { HomeWords(s, a, w, roomy, open) }
    } else Column(Modifier.fillMaxSize().then(if (short) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        stage(if (short) Modifier.fillMaxWidth().height(200.dp).padding(top = 12.dp) else Modifier.fillMaxWidth().weight(1f).padding(top = 28.dp, bottom = 20.dp))
        HomeWords(s, a, w, roomy, open)
    }
}

/** What is written on the card in the picture. The EOS 5D takes CompactFlash. */
private fun label(s: UiState) = (if (s.camera == Camera.EOS_5D) "CF " else "") + (s.disk?.let { size(it.bytes) } ?: "")

@Composable private fun ColumnScope.HomeWords(s: UiState, a: Actions, w: Words, roomy: Boolean, open: (Page) -> Unit) {
    if (s.practice) Row(Modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(8.dp)).background(paint.raised).clickable { a.practice(false) }.heightIn(min = 34.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Small("Practice card, not a real one", color = paint.ink); Spacer(Modifier.width(8.dp)); SignIcon(Sign.REMOVE, paint.quiet, 13)
    }
    Title(w.title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }.align(Alignment.CenterHorizontally), 32, true)
    Spacer(Modifier.height(6.dp))
    Text(w.text, Modifier.widthIn(max = 440.dp).align(Alignment.CenterHorizontally), color = paint.quiet, textAlign = TextAlign.Center)
    if (w.care != null) Text(w.care, Modifier.widthIn(max = 440.dp).padding(top = 8.dp).align(Alignment.CenterHorizontally), color = paint.care, textAlign = TextAlign.Center, fontSize = 15.sp)
    val ready = s.disk != null && s.card == null && s.busy == null && !s.unfinished && !s.released && s.trouble == null
    if (ready) {
        Spacer(Modifier.height(14.dp))
        Sheet(Modifier.widthIn(max = 460.dp)) {
            RowItem(Sign.FIX, "Options", listOf(if (s.depth == Depth.FULL) "Full search" else "Quick check", s.asked?.title ?: "camera detected", if (s.load == Load.NOTHING) "repair only" else what(s)).joinToString(", ")) { open(Page.OPTIONS) }
        }
    }
    val c = s.card
    if (roomy && c?.readable == true && !c.needsSearch && !c.incomplete && s.trouble == null && !s.unfinished) {
        Spacer(Modifier.height(14.dp))
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(paint.raised).padding(vertical = 8.dp)) {
            val broken = c.findings.any { Part.of(it) == Part.FILES && it.weight != Weight.SMALL }
            Fact("File system", "${c.kind}, ${if (broken) "needs repair" else "in order"}", !broken)
            Fact("Installed", if (c.filmback) "Magic Lantern, Filmback" else if (c.lantern) "Magic Lantern" else "No Magic Lantern", c.issues.none { Part.of(it) == Part.INSTALL && it.id != "flags" })
            Fact("Boot flag", if (c.starts) "Set" else "Not set", c.starts)
            Fact("Free", size(c.free), c.free > 500_000_000)
        }
    }
    Spacer(Modifier.height(16.dp))
    if (s.busy != null) Small(s.busy.title, Modifier.heightIn(min = 54.dp))
    else {
        if (w.button != null) Big(w.button, Modifier.widthIn(max = 460.dp).fillMaxWidth(), onClick = w.press)
        if (w.second != null) Quiet(w.second, Modifier.padding(top = 4.dp), paint.ink, w.press2)
        if (w.third != null) Quiet(w.third, Modifier, paint.quiet, w.press3)
    }
    Spacer(Modifier.height(12.dp))
    val idle = s.busy == null
    val on = s.card?.readable == true && idle && !s.unfinished
    Row(Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(bottom = 14.dp), Arrangement.spacedBy(8.dp)) {
        Tile(Sign.PHOTOS, "Photos", idle && s.disk != null && !s.unfinished && !s.released && (s.card == null || on)) { a.openPhotos(); open(Page.PHOTOS) }
        if (s.camera != Camera.EOS_5D) Tile(Sign.MODULES, "Modules", on && s.card?.lantern == true && s.card.sound) { a.openModules(); open(Page.MODULES) }
        Tile(Sign.LOG, "Log", s.logged > 0) { open(Page.LOG) }
        Tile(Sign.MORE, "More", idle) { open(Page.MORE) }
    }
}

@Composable private fun Fact(name: String, value: String, good: Boolean) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), color = paint.quiet, fontSize = 15.sp)
    Text(value, color = paint.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    Box(Modifier.padding(start = 10.dp).size(8.dp).background(if (good) paint.good else paint.care, CircleShape))
}

@Composable private fun RowScope.Tile(icon: Sign, text: String, on: Boolean, press: () -> Unit) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(paint.raised.copy(alpha = if (on) 1f else 0.45f)).clickable(enabled = on, role = Role.Button, onClick = press).padding(vertical = 11.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SignIcon(icon, if (on) paint.ink else paint.quiet.copy(alpha = 0.6f), 22); Spacer(Modifier.height(5.dp))
        Text(text, color = if (on) paint.ink else paint.quiet.copy(alpha = 0.75f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ---------------------------------------------------------------- while something is going on

/** The step, how long it has been at it, what the reader was asked, and the log. */
@Composable private fun Working(s: UiState, a: Actions) {
    val busy = s.busy ?: return
    val motion = LocalMotion.current
    var pulse by remember { mutableStateOf(a.pulse()) }
    if (motion) LaunchedEffect(Unit) { while (true) { pulse = a.pulse(); delay(150) } }
    val now = if (motion) pulse else remember(s.logged, busy) { a.pulse() }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Stage(Show.CARD, s.mood, label(s), true, Modifier.size(64.dp, 76.dp))
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Title(busy.title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, 26)
                    Text(busy.step.ifEmpty { now?.step.orEmpty() }.ifEmpty { "Starting" }, color = paint.ink, fontWeight = FontWeight.SemiBold, maxLines = 2)
                }
            }
            val p = busy.progress ?: now?.progress
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(paint.line)) { if (p != null) Box(Modifier.fillMaxHeight().fillMaxWidth(p).background(paint.lamp)) }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) {
                Small("This step: ${com.au12.mlm.core.Trace.time((now?.elapsed ?: 0) / 1000)}" + (p?.let { ", ${(it * 100).toInt()} %" } ?: ""))
                Small(now?.left?.let { "about ${com.au12.mlm.core.Trace.time(it)} left" } ?: "")
            }
            val slow = (now?.since ?: 0) > 3000
            Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(end = 7.dp).size(8.dp).background(if (slow) paint.care else paint.good, CircleShape))
                Small(when {
                    now == null -> ""
                    slow -> "No answer from the reader for ${now.since / 1000} s: ${now.waiting}"
                    now.thinking > 1500 -> "The phone is calculating. Last answer from the reader ${now.thinking / 1000} s ago"
                    else -> "The reader answers. ${"%,d".format(now.commands)} commands"
                }, color = if (slow) paint.care else paint.quiet)
            }
            LogView(s, a, Modifier.weight(1f))
            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp).heightIn(min = 54.dp), Alignment.Center) {
                when {
                    busy.writing -> Text("Writing. Leave the card and the reader connected. If it is interrupted, the app can finish it or take it back.", color = paint.care, textAlign = TextAlign.Center, fontSize = 15.sp)
                    busy.stopping -> Body("Stopping. This can take up to 12 seconds")
                    else -> Outline("Stop", Modifier.fillMaxWidth()) { a.stop() }
                }
            }
        }
    }
}

/** The log, like a terminal: time, kind, what happened, and below it the numbers. It follows its end until somebody scrolls back. */
@Composable private fun LogView(s: UiState, a: Actions, modifier: Modifier = Modifier) {
    val lines = remember(s.logged, s.busy == null) { a.log() }
    val list = rememberLazyListState(maxOf(0, lines.size - 1))
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(list.isScrollInProgress) { if (!list.isScrollInProgress) follow = !list.canScrollForward }
    LaunchedEffect(lines.size) { if (follow && lines.isNotEmpty()) list.scrollToItem(lines.size - 1) }
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (paint.dark) Color(0xFF0B0D0E) else Color(0xFFFFFFFF))) {
        SelectionContainer { LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(10.dp, 10.dp)) {
            items(lines.size) { i ->
                val l = lines[i]
                val c = when (l.tag) { "STEP", "JOB" -> paint.lamp.let { if (paint.dark) it else Color(0xFF8A5A00) }; "OK", "DONE" -> paint.good; "WARN", "WAIT", "SLOW", "FOUND", "STOP" -> paint.care; "FAIL", "BAD" -> paint.stop; else -> paint.quiet }
                Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                    Text(com.au12.mlm.core.Trace.stamp(l.ms), Modifier.width(58.dp), color = paint.quiet, fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp)
                    Text(l.tag, Modifier.width(44.dp), color = c, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 17.sp)
                    Column(Modifier.weight(1f)) {
                        Text(l.text, color = paint.ink, fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp)
                        if (l.tech.isNotEmpty()) Text(l.tech, color = paint.quiet, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                }
            }
        } }
        if (!follow && s.busy != null) Box(Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(8.dp)).background(paint.lamp).clickable { follow = true }.heightIn(min = 40.dp).padding(horizontal = 12.dp), Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) { SignIcon(Sign.DOWN, paint.lampInk, 14); Text(" Newest", color = paint.lampInk, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
        }
        LaunchedEffect(follow) { if (follow && lines.isNotEmpty()) list.scrollToItem(lines.size - 1) }
    }
}

@Composable private fun LogPage(s: UiState, a: Actions, back: () -> Unit) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Top("Log", back) { Quiet("Share") { a.shareLog() } }
    LogView(s, a, Modifier.widthIn(max = 760.dp).weight(1f).padding(horizontal = 16.dp))
    Small("Of the last job. Everything since the app was installed is in the report, under More.", Modifier.padding(16.dp))
}

// ---------------------------------------------------------------- what is checked

@Composable private fun OptionsPage(s: UiState, a: Actions, back: () -> Unit, open: (Page) -> Unit) = Sub("Options", back, foot = { Big(if (s.depth == Depth.FULL) "Check and search the card" else "Check card", Modifier.fillMaxWidth(), enabled = s.busy == null) { back(); a.check() } }) {
    Body("Checking only reads. What was found is shown first, and nothing is written before you say so.")
    Group("How thorough")
    Sheet {
        Choice("Quick check", "Partition table, boot sectors, map of used space, every folder, every file's chain. Lost photos are looked for, but only for about 10 seconds", s.depth == Depth.QUICK) { a.depth(Depth.QUICK) }; Divider(56)
        Choice("Quick check and full search", "Also looks into all space that is used by no file, or that can't be trusted. On a damaged card up to 10 seconds per GB; on a healthy one it adds nothing", s.depth == Depth.FULL) { a.depth(Depth.FULL) }
    }
    Group("Camera")
    Sheet {
        Choice("Detect", "From the photos on the card, or from the Magic Lantern on it", s.asked == null) { a.camera(null) }
        for (c in Camera.entries) { Divider(56); Choice(c.title, c.about, s.asked == c) { a.camera(c) } }
    }
    Group("Install")
    Sheet { RowItem(Sign.LAMP, what(s).replaceFirstChar { it.uppercase() }, if (s.load == Load.NOTHING) "Only the file system is checked and repaired" else "Is compared with what is on the card") { open(Page.LOAD) } }
}

@Composable private fun Pick(text: String, on: Boolean, press: () -> Unit) = Box(
    Modifier.clip(CircleShape).background(if (on) paint.ink else paint.raised).selectable(on, role = Role.RadioButton, onClick = press).heightIn(min = 44.dp).padding(horizontal = 18.dp), Alignment.Center,
) { Text(text, color = if (on) paint.room else paint.ink, fontWeight = FontWeight.SemiBold) }

// ---------------------------------------------------------------- pages behind it

@Composable private fun Sub(title: String, back: () -> Unit, foot: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(title, back)
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), content = content)
        if (foot != null) Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp), content = foot)
    }
}

@Composable private fun Top(title: String, back: () -> Unit, more: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = back).semantics { contentDescription = "Back" }, Alignment.Center) { SignIcon(Sign.BACK, paint.ink) }
        Title(title, Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }, 28)
        more()
    }

@Composable private fun Group(text: String) = Text(text, Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp), color = paint.quiet, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)

/** Everything that would be changed, in the parts that can be chosen. */
@Composable private fun ReviewPage(s: UiState, a: Actions, back: () -> Unit, open: (Page) -> Unit) {
    val c = s.card ?: return
    val planning = s.busy != null
    val parts = c.findings.groupBy { Part.of(it) }
    val w = s.wish
    val set = { x: com.au12.mlm.core.Wish -> a.wish(x) }
    Sub(if (c.fresh) "Installation" else "Review", back, foot = {
        when {
            s.disk?.locked == true -> Body("The card is locked. Take it out, move the small switch on its left side up, and put it in again.", color = paint.care)
            planning -> Big("Updating the plan", Modifier.fillMaxWidth(), enabled = false) {}
            c.plan.sectors == 0 || !c.fixable -> Big("Nothing to write", Modifier.fillMaxWidth(), enabled = false) {}
            else -> {
                Small("${count(c.plan.sectors, "sector")} (${size(c.plan.sectors * 512L)}) in ${count(c.plan.places, "place")}, none of them a photo's. Their old content is saved on the phone first, and can be put back.", Modifier.padding(bottom = 10.dp))
                Big(if (c.fresh) "Install" else "Write the changes", Modifier.fillMaxWidth()) { back(); a.fix() }
            }
        }
    }) {
        Body("Nothing has been written yet. Choose what is to be done.")
        parts[Part.FILES]?.let { l ->
            Group("Repair the file system")
            Sheet { l.sortedBy { it.weight.ordinal }.forEachIndexed { i, f -> if (i > 0) Divider(); FindingRow(f) } }
            Small("These repairs depend on each other, so they are done together, and before anything else.", Modifier.padding(4.dp, 8.dp))
        }
        val lost = c.lost > 0 || parts[Part.RESTORE] != null
        if (lost || c.spare > 0 || c.leftovers > 0 || c.unseen > 0 || c.older > 0) Group("On the card")
        if (lost || c.spare > 0 || c.leftovers > 0 || c.unseen > 0 || c.older > 0) Sheet {
            var first = true
            @Composable fun line(content: @Composable () -> Unit) { if (!first) Divider(16); first = false; content() }
            if (lost) line { Option("Put lost photos back", (if (c.lostBytes > 0) "${count(c.lost, if (c.lostFolders > 0) "photo or folder" else "photo", if (c.lostFolders > 0) "photos and folders" else "photos")} found that no folder lists. " else "Photos that are in no folder the camera looks at. ") + (if (w.restore) "They go to DCIM" else "Left alone. Their place stays reserved"), w.restore, !planning) { set(w.copy(restore = it)) } }
            if (c.leftovers > 0) line { Option("Remove empty phone folders", "Android left them. They do no harm", w.phone, !planning) { set(w.copy(phone = it)) } }
            if (c.older > 0) line {
                if (w.deleted) Option("Put back deleted photos", "${count(c.photos, "photo")} are in the folders then", true, !planning) { set(w.copy(deleted = false)) }
                else RowItem(Sign.SEARCH, "Put back deleted photos", "At least ${c.older} are still in the free space. Those you deleted on purpose come back too. Up to ${long(c.free, c)}") { back(); a.bringBack() }
            }
            if (c.spare > 0) line { Option("Free ${size(c.spare)}", "Marked as used, but no file and no photo was found there. Parts of files that the app doesn't know would be given up", w.release, !planning) { set(w.copy(release = it)) } }
            if (c.unseen > 0) line { RowItem(Sign.SEARCH, "Search ${size(c.unseen)} for lost photos", "Marked as used, but it belongs to no file. About ${long(c.unseen, c)}") { back(); a.search(com.au12.mlm.core.Wish.ALL) } }
        }
        Group("Magic Lantern")
        if (s.camera == null) {
            Body(c.model?.let { "The photos are from ${it.removePrefix("Canon ")}. The app has no Magic Lantern for it. Which camera is this card for?" } ?: "Which camera is this card for?", Modifier.padding(bottom = 10.dp))
            Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(8.dp)) { for (o in Camera.entries) Pick(o.title, false) { a.camera(o) } }
        } else Sheet {
            val it7 = s.camera == Camera.EOS_R && c.firmware?.contains("7.4.0") == true
            val l = parts[Part.INSTALL].orEmpty()
            if (it7) Column(Modifier.padding(16.dp)) { Strong("Not for this camera", color = paint.care); Body("This EOS R has firmware 1.8.0 in its build 7.4.0. Magic Lantern only runs on build 7.3.9.") }
            else if (s.load != Load.NOTHING) Option("Install ${what(s)}", if (!w.install) "Files on the card stay as they are" else if (l.isEmpty()) "All files are there and right" else l.joinToString(". ") { f -> f.what }, w.install, !planning) { set(w.copy(install = it)) }
            if (w.install && l.any { it.detail.isNotEmpty() } && !it7) Small(l.filter { it.detail.isNotEmpty() }.joinToString("\n") { it.detail }, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
            Divider(16)
            Option("Set the boot flag", if (c.starts) "It is set: the camera starts from this card" else "The camera only starts Magic Lantern from a card with this mark", c.starts || w.flags, !planning && !c.starts) { set(w.copy(flags = it)) }
            Divider(16)
            RowItem(Sign.CAMERA, "For the ${s.camera.title}", if (s.load == Load.NOTHING) "Installs nothing" else what(s).replaceFirstChar { it.uppercase() }) { open(Page.LOAD) }
        }
        if (c.photos > 0) {
            Group("To be on the safe side")
            Sheet { RowItem(Sign.PHOTOS, "Copy photos to the phone first", "${count(c.photos, "photo")}. A repair doesn't touch them") { a.openPhotos(); open(Page.PHOTOS) } }
        }
    }
}

@Composable private fun Option(title: String, text: String, on: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 10.dp)) { Strong(title); Small(text) }
    Switch(on, title, enabled, change)
}

@Composable private fun FindingRow(f: Finding) = Row(Modifier.fillMaxWidth().padding(16.dp)) {
    val color = when (f.weight) { Weight.STOPS -> paint.stop; Weight.HARMS -> paint.care; else -> paint.quiet }
    SignBox(if (f.fixed) Sign.FIX else Sign.HELP, color)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Strong(f.what)
        Body(f.fix, Modifier.padding(top = 2.dp))
        Text(f.tech.take(200), Modifier.padding(top = 4.dp), color = paint.quiet, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

private val thumbs = LruCache<String, Bitmap>(240)

@Composable private fun PhotosPage(s: UiState, a: Actions, back: () -> Unit) {
    val lost = s.rescued != null
    val all = s.rescued ?: s.photos
    var picked by remember(all?.size) { mutableStateOf(emptySet<String>()) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(if (lost) "Photos found" else "Photos", back) { if (picked.isNotEmpty()) Quiet("None") { picked = emptySet() } }
        if (all.isNullOrEmpty()) Column(Modifier.weight(1f).padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Title(when { s.busy != null -> s.busy.title; lost -> "No photos found"; s.trouble != null -> "That did not work"; else -> "No photos on this card" }, size = 24)
            Body(s.trouble ?: if (s.busy != null) s.busy.step.ifEmpty { "What it is doing is in the log" } else "Deleted some by accident? Take no new ones on this card, and search it.", Modifier.padding(top = 6.dp).widthIn(max = 400.dp))
            if (s.busy == null && !lost) Outline("Search for deleted photos", Modifier.padding(top = 16.dp)) { a.rescue() }
        } else LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.widthIn(max = 900.dp).weight(1f).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            items(all, key = { it.path }) { p -> Thumb(p, p.path in picked, s.busy != null, a) { picked = if (p.path in picked) picked - p.path else picked + p.path } }
            if (!lost && s.busy == null) item(span = { GridItemSpan(maxLineSpan) }) { Quiet("Search for deleted photos", color = paint.quiet) { a.rescue() } }
        }
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val b = s.busy
            if (b != null) {
                Small(listOf(b.title, b.step).filter { it.isNotEmpty() }.joinToString(". "), Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(paint.line)) { Box(Modifier.fillMaxHeight().fillMaxWidth(b.progress ?: 0f).background(paint.lamp, CircleShape)) }
                if (b.stopping) Small("Stopping", Modifier.padding(top = 14.dp)) else Quiet("Stop", Modifier.padding(top = 6.dp)) { a.stop() }
            } else if (!all.isNullOrEmpty()) {
                val new = all.filter { !it.copied }
                val take = if (picked.isEmpty()) new else all.filter { it.path in picked }
                if (take.isEmpty()) Body("All of them are on the phone.", color = paint.good)
                else Big(if (picked.isEmpty()) (if (new.size == all.size) "Copy all ${all.size} to the phone" else "Copy the ${new.size} new ones") else "Copy ${count(take.size, "photo")}", Modifier.fillMaxWidth()) { a.copy(take.map { it.path }); picked = emptySet() }
                if (take.isNotEmpty()) Small("${size(take.sumOf { it.size })}. They stay on the card too.", Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable private fun Thumb(p: PhotoItem, picked: Boolean, busy: Boolean, a: Actions, press: () -> Unit) {
    var pic by remember(p.path) { mutableStateOf<Bitmap?>(thumbs.get(p.path + p.size)) }
    LaunchedEffect(p.path, busy) { if (pic == null && !busy) a.thumb(p.path)?.let { thumbs.put(p.path + p.size, it); pic = it } }
    Box(Modifier.aspectRatio(1.25f).clip(RoundedCornerShape(10.dp)).background(paint.raised).then(if (picked) Modifier.border(4.dp, paint.lamp, RoundedCornerShape(10.dp)) else Modifier).toggleable(picked, role = Role.Checkbox, onValueChange = { press() }).semantics { contentDescription = p.name }) {
        pic?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        val kind = p.name.substringAfterLast('.').uppercase()
        Text(if (pic == null) p.name else kind, Modifier.align(Alignment.BottomStart).padding(6.dp).then(if (pic != null) Modifier.background(Color(0xAA000000), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp) else Modifier), color = if (pic == null) paint.quiet else Color.White, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (picked || p.copied) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).background(if (picked) paint.lamp else Color(0xFF1F8A56), CircleShape), Alignment.Center) { SignIcon(Sign.CHECK, if (picked) paint.lampInk else Color.White, 15) }
    }
}

private val known = mapOf(
    "filmback" to "Film rolls and prints in the camera", "lua" to "Runs small scripts", "file_man" to "Looks through the card in the camera", "bench" to "Measures card and memory speed",
    "adv_int" to "Intervals with changing settings", "arkanoid" to "A game", "doom" to "A game, really", "ettr" to "Exposes to the right", "dual_iso" to "Two ISOs in one frame",
    "mlv_lite" to "Raw video", "mlv_rec" to "Raw video", "mlv_play" to "Plays raw video", "silent" to "Pictures without the shutter", "deflick" to "Evens out time lapses", "selftest" to "Tests for developers", "raw_rec" to "Raw video",
)

@Composable private fun ModulesPage(s: UiState, a: Actions, back: () -> Unit) {
    var asking by remember { mutableStateOf<String?>(null) }
    Sub("Modules", back, foot = { if (s.busy == null) Big("Add a module", Modifier.fillMaxWidth()) { a.addModule() } else Body(s.busy.title + if (s.busy.writing) ". Please leave the card in" else "") }) {
        Body("Extra parts of Magic Lantern. What is on loads when the camera starts, and takes some of its memory.")
        Spacer(Modifier.height(16.dp))
        val list = s.modules.orEmpty()
        if (list.isEmpty() && s.busy == null) Body("None are on this card.")
        if (list.isNotEmpty()) Sheet {
            list.forEachIndexed { i, m ->
                if (i > 0) Divider(16)
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable(enabled = s.busy == null) { asking = if (asking == m.name) null else m.name }.padding(vertical = 6.dp)) {
                        Strong(m.name)
                        if (!m.fits) Small("Made for another Magic Lantern. It won't load", color = paint.care) else Small(known[m.name] ?: size(m.size))
                    }
                    Switch(m.on, m.name, s.busy == null) { a.switchModule(m.name, it) }
                }
                if (asking == m.name) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Small("Take it off the card?", Modifier.weight(1f)); Quiet("Remove", color = paint.stop) { asking = null; a.removeModule(m.name) }; Quiet("Keep") { asking = null }
                }
            }
        }
        if (list.isNotEmpty()) Small("Tap a name to remove it. A module is a file that ends in .mo, made for exactly this Magic Lantern.", Modifier.padding(4.dp, 12.dp))
    }
}

@Composable private fun MorePage(s: UiState, a: Actions, back: () -> Unit, open: (Page) -> Unit) = Sub("More", back) {
    val c = s.card
    val prog = if (s.camera == Camera.EOS_5D) "Filmback" else "Magic Lantern"
    if (c?.readable == true) {
        Group("This card")
        Sheet {
            RowItem(Sign.CARD, "What is on it", "${size(c.bytes)}, ${size(c.free)} free") { open(Page.CARD) }; Divider()
            RowItem(Sign.LAMP, "What is installed", if (s.camera == null) "No camera chosen" else if (s.load == Load.NOTHING) "Nothing" else "${what(s).replaceFirstChar { it.uppercase() }}, for the ${s.camera.title}") { open(Page.LOAD) }; Divider()
            if (c.lantern) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SignBox(Sign.PLAY)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Strong("Boot flag"); Small(if (c.starts) "Set. The camera starts $prog from this card" else "Not set. The camera starts without $prog") }
                Switch(c.starts, "Boot flag", s.busy == null) { a.starts(it) }
            }
            if (c.lantern) Divider()
            RowItem(Sign.SEARCH, "Check it again", "Only reads") { a.check(); back() }; Divider()
            RowItem(Sign.FIX, "Review", "What can be repaired, installed or freed") { open(Page.FIX) }
            if (s.undo != null) { Divider(); RowItem(Sign.UNDO, "Undo the last change", s.undo.replaceFirstChar { it.uppercase() }) { a.undo(); back() } }
        }
    }
    Group("Camera")
    Sheet { RowItem(Sign.CAMERA, "Prepare an EOS R", "Once for each camera: check its firmware, let it start from cards") { open(Page.SWITCH) } }
    Group("Help")
    Sheet {
        RowItem(Sign.HELP, "The camera doesn't see the card", "What to try, in order") { open(Page.HELP) }; Divider()
        if (c?.filmback == true) { RowItem(Sign.FILM, "Send Filmback's report", if (c.report) "It is on the card" else "Not written yet. In the camera: Settings, Help and report") { a.shareFilmback() }; Divider() }
        RowItem(Sign.REPORT, "Send this app's report", "What it found and did, without anything personal") { open(Page.REPORT) }
        if (!s.practice) { Divider(); RowItem(Sign.PLAY, "Practice card", "A damaged card that isn't real, to try everything") { a.practice(true); back() } }
    }
    Column(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Small("Magic Lantern Mobile ${BuildConfig.VERSION_NAME}")
        Quiet("github.com/au12/Magic-Lantern-Mobile", color = paint.quiet) { a.link("https://github.com/au12/Magic-Lantern-Mobile") }
        Small("Free software. Not made by Canon, nor by the Magic Lantern team.")
    }
}

@Composable private fun Choice(title: String, text: String, on: Boolean, press: () -> Unit) = Row(Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = press).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(24.dp).border(2.dp, if (on) paint.lamp else paint.quiet, CircleShape), Alignment.Center) { if (on) Box(Modifier.size(12.dp).background(paint.lamp, CircleShape)) }
    Column(Modifier.padding(start = 16.dp)) { Strong(title); Small(text) }
}

@Composable private fun LoadPage(s: UiState, a: Actions, back: () -> Unit) = Sub("What is installed", back) {
    Body("The app has everything inside, so this works without a connection.")
    Group("Camera")
    Sheet { Camera.entries.forEachIndexed { i, c -> if (i > 0) Divider(56); Choice(c.title, c.about, s.camera == c) { a.camera(c) } } }
    Group("On the card")
    Sheet {
        val r = s.camera != Camera.EOS_5D
        Choice(if (r) "Magic Lantern with Filmback" else "Filmback", if (r) "Magic Lantern 5.130 and the third test version of Filmback" else "Version 0.5.0, a test version. It starts by itself, without Magic Lantern", s.load == Load.FILMBACK) { a.load(Load.FILMBACK) }
        if (r) { Divider(56); Choice("Magic Lantern alone", "Version 5.130 by riz", s.load == Load.LANTERN) { a.load(Load.LANTERN) } }
        Divider(56); Choice("Your own zip", s.ownName ?: "Another build, as a zip on this phone", s.load == Load.OWN) { if (s.ownName == null || s.load == Load.OWN) a.ownZip() else a.load(Load.OWN) }
        Divider(56); Choice("Nothing", "Only check and repair the card", s.load == Load.NOTHING) { a.load(Load.NOTHING) }
    }
}

@Composable private fun SwitchPage(s: UiState, a: Actions, back: () -> Unit) = Sub("Prepare an EOS R", back) {
    Body("An EOS R only starts Magic Lantern after a switch inside it has been turned on once. Skip this if Magic Lantern has run in this camera before. The camera does the work, with its own scripts; this page writes them on a card.")
    Group("What you need")
    Sheet { Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) {
        Body("A spare card of 32 GB or less, formatted in the camera, without Magic Lantern on it.", color = paint.ink)
        Body("Firmware 1.8.0 in its build 7.3.9. Build 7.4.0 doesn't work with this Magic Lantern.", color = paint.ink)
    } }
    s.card?.firmware?.let { Group("From this card"); Sheet { Column(Modifier.padding(16.dp)) { Strong("Firmware $it", color = if ("7.3.9" in it) paint.good else paint.care) } } }
    Group("Write on the card")
    Sheet {
        RowItem(Sign.SEARCH, "1. Look at the firmware", "Harmless. The camera writes down its build, and this page shows it") { a.newCamera("info") }; Divider()
        RowItem(Sign.PLAY, "2. Turn the switch on", "Stays on in the camera until it is turned off the same way") { a.newCamera("on") }; Divider()
        RowItem(Sign.REMOVE, "Turn the switch off", "The camera is as it came from the shop") { a.newCamera("off") }
    }
    Body("Then in the camera: switch it on, press PLAY, press SET once, wait a few seconds and switch it off.", Modifier.padding(4.dp, 14.dp))
}

@Composable private fun Step(n: Int, title: String, text: String) = Row(Modifier.fillMaxWidth().padding(16.dp)) {
    Box(Modifier.size(30.dp).background(paint.line, RoundedCornerShape(8.dp)), Alignment.Center) { Text("$n", color = paint.ink, fontWeight = FontWeight.Bold) }
    Column(Modifier.padding(start = 14.dp)) { Strong(title); Body(text, Modifier.padding(top = 2.dp)) }
}

@Composable private fun HelpPage(s: UiState, a: Actions, back: () -> Unit) = Sub("The camera doesn't see it", back) {
    Body("Try these in order, with a card where this app finds no problems.")
    Spacer(Modifier.height(16.dp))
    Sheet {
        Step(1, "Battery out for ten seconds", "With the camera switched off. A camera that has stumbled over a card can keep refusing it until then."); Divider()
        Step(2, "Clean the contacts", "The metal strips on the back, with a dry cloth. Push the card in until it clicks."); Divider()
        Step(3, "Check the little switch", "On the left side of an SD card. It has to be up, towards the contacts."); Divider()
        Step(4, "Try it without Magic Lantern", "Turn off the boot flag under More. If the camera sees the card now, the card is fine and Magic Lantern is what stops."); Divider()
        Step(5, "Try another card", "If that works, copy your photos to the phone. Then format this one in the camera and set it up again here.")
    }
}

@Composable private fun CardPage(s: UiState, back: () -> Unit) = Sub("What is on it", back) {
    val c = s.card ?: return@Sub
    Sheet {
        @Composable fun line(k: String, v: String) = Row(Modifier.fillMaxWidth().padding(16.dp, 13.dp), Arrangement.SpaceBetween) { Body(k); Text(v, color = paint.ink, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.padding(start = 16.dp)) }
        line("Size", size(c.bytes)); line("Free", size(c.free)); line("Format", "${c.kind}, ${c.clusterBytes / 1024} KB clusters"); line("Photos", "%,d".format(c.photos)); line("Other files", "%,d".format(c.files - c.photos))
        line("Camera", c.model?.removePrefix("Canon ") ?: "Not known"); line("Magic Lantern", if (c.lantern) (if (c.starts) "Starts" else "There, not started") else "Not there"); line("Reader", s.readerName.ifEmpty { "Not known" })
    }
}

@Composable private fun ReportPage(s: UiState, a: Actions, back: () -> Unit) = Sub("Report", back, foot = { Big("Share the report", Modifier.fillMaxWidth()) { a.shareReport() } }) {
    Body("One text file: which phone and reader, how the card is formatted, what was found, every line of the log, and the last commands to the reader. It works while the app is waiting for a reader, too. No photos and no serial numbers. It goes only where you send it.")
    Spacer(Modifier.height(16.dp))
    Sheet { Row(Modifier.padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Strong("Record every command"); Small("Each one that the reader gets, with its time. Turns itself off after a week") }
        Switch(s.detailed, "Record every command") { a.detailed(it) }
    } }
}
