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

enum class Page { HOME, FIX, PHOTOS, MODULES, MORE, LOAD, SWITCH, HELP, CARD, REPORT }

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
    LaunchedEffect(s.card == null, s.unfinished, s.done) { if ((s.card == null && s.busy == null && page in setOf(Page.FIX, Page.PHOTOS, Page.MODULES, Page.CARD)) || s.done != null || s.unfinished) trail = listOf(Page.HOME) }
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
                Page.FIX -> FixPage(s, a, ::back, ::open)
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
            Row(Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (paint.dark) Color(0xFFF3F1E8) else Color(0xFF13211F)).clickable { a.seen() }.padding(18.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(text.value, color = if (paint.dark) Color(0xFF13211F) else Color(0xFFF3F1E8), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ---------------------------------------------------------------- the first page

private class Words(val title: String, val text: String, val button: String? = null, val press: () -> Unit = {}, val second: String? = null, val press2: () -> Unit = {})

private fun words(s: UiState, a: Actions, open: (Page) -> Unit): Words {
    val c = s.card
    val b = s.busy
    return when {
        b != null -> Words(b.title, b.step.ifEmpty { "One moment" })
        s.released -> Words("Take the card out", "It is ready for the camera.", null, second = "Look at it again", press2 = { a.look() })
        !s.possible && !s.practice -> Words("No USB on this phone", "This phone can't talk to a card reader. Another phone or a tablet can.", "Try a practice card", { a.practice(true) })
        s.reader == ReaderState.NONE -> Words("Plug in your card reader", "Leave the card out for now. A USB reader is needed: the phone's own card slot can't be used for this.", null, second = "Try it with a practice card", press2 = { a.practice(true) })
        s.reader == ReaderState.ASKING -> Words("May the app use the reader?", "Tap OK in Android's question. It keeps Android away from your card.", null, second = "No question to be seen?", press2 = { a.allowReader() })
        s.reader == ReaderState.REFUSED -> Words("The reader is not allowed yet", "The app needs it to reach your card.", "Allow the reader", { a.allowReader() })
        s.trouble != null && c == null -> Words("Something is in the way", s.trouble + ".", "Look again", { a.look() }, "Search the card for photos") { open(Page.PHOTOS); a.rescue() }
        c == null -> Words("Now slide the card in", "If Android asks to set up or format the card, say no.")
        s.unfinished -> Words("A job was cut off", "The card was taken away while the app was writing. The app still has everything it needs.", "Finish it", { a.finish(true) }, "Take it back instead") { a.finish(false) }
        s.trouble != null -> Words("That did not work", s.trouble + ".", "Look again", { a.look() })
        c.adopted -> Words("Android took this card", "A phone has made it into its own storage and scrambled it, so no app can read the photos that were on it. A search may still find some.", "Search for photos", { open(Page.PHOTOS); a.rescue() })
        !c.readable -> Words(if (c.empty) "This card is empty" else "This card can't be read", if (c.empty) "Nothing is written at its beginning, as on a new card. If photos were on it, search for them before you format it in the camera." else "Too much is gone to repair it. The photos may still be there.", "Search for photos", { open(Page.PHOTOS); a.rescue() })
        c.fresh -> Words("Ready to be set up", "The card is fine. ${what(s)} isn't on it yet.", "Set it up", { open(Page.FIX) })
        c.off -> Words("${if (s.camera == Camera.EOS_5D) "Filmback" else "Magic Lantern"} is asleep", "The card is fine, but it isn't marked as one that the camera may start from.", "Wake it up", { a.starts(true) }, "Take the card out", { a.eject() })
        c.issues.isNotEmpty() -> Words(count(c.issues.size, "thing") + " to fix", (if (c.photos > 0) "Your ${count(c.photos, "photo")} ${if (c.photos == 1) "is" else "are"} still there. " else "") + "Nothing gets wiped.", "Fix issues", { open(Page.FIX) })
        s.done != null -> Words(s.done, if (s.practice) "Read again after writing, and all is in order." else "Read again after writing, and all is in order. Put it in the camera.", if (s.practice) "Done practicing" else "Take the card out", { a.eject() })
        else -> Words("This card is fine", listOfNotNull(if (c.starts) "Starts ${if (c.filmback) "Magic Lantern and Filmback" else "Magic Lantern"}" else null, count(c.photos, "photo")).joinToString(", ") + ".", if (s.practice) "Done practicing" else "Take the card out", { a.eject() }, if (s.practice) null else "The camera doesn't see it?") { open(Page.HELP) }
    }
}

fun what(s: UiState) = when (s.load) { Load.FILMBACK -> if (s.camera == Camera.EOS_5D) "Filmback" else "Magic Lantern with Filmback"; Load.LANTERN -> "Magic Lantern"; Load.OWN -> s.ownName ?: "Your own zip"; Load.NOTHING -> "Nothing" }

@Composable fun Home(s: UiState, a: Actions, open: (Page) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val w = words(s, a, open)
    val show = when { s.released -> Show.BYE; s.card != null || (s.reader == ReaderState.CARD) -> Show.CARD; s.reader == ReaderState.EMPTY -> Show.INSERT; else -> Show.PLUG }
    val label = s.card?.let { size(it.bytes) } ?: ""
    val stage: @Composable (Modifier) -> Unit = { m -> Stage(show, s.mood, label, s.busy?.progress, m, w.title) }
    val short = maxHeight < 620.dp
    if (maxWidth > 700.dp && maxWidth > maxHeight) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        stage(Modifier.weight(1f).fillMaxHeight().padding(24.dp))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) { HomeWords(s, a, w, open) }
    } else Column(Modifier.fillMaxSize().then(if (short) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        stage(if (short) Modifier.fillMaxWidth().height(236.dp) else Modifier.fillMaxWidth().weight(1f).padding(top = 28.dp, bottom = 12.dp))
        HomeWords(s, a, w, open)
    }
}

@Composable private fun ColumnScope.HomeWords(s: UiState, a: Actions, w: Words, open: (Page) -> Unit) {
    if (s.practice && s.busy == null) Row(Modifier.padding(bottom = 6.dp).clip(CircleShape).background(paint.raised).clickable { a.practice(false) }.heightIn(min = 36.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Small("Practice card", color = paint.ink); Spacer(Modifier.width(8.dp)); SignIcon(Sign.REMOVE, paint.quiet, 14)
    }
    Title(w.title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }.align(Alignment.CenterHorizontally), 34, true)
    Spacer(Modifier.height(6.dp))
    Text(w.text, Modifier.widthIn(max = 420.dp).heightIn(min = 44.dp).align(Alignment.CenterHorizontally), color = paint.quiet, textAlign = TextAlign.Center)
    if (s.card != null && s.busy == null && s.card.readable && !s.unfinished) CameraRow(s, a)
    Spacer(Modifier.height(16.dp))
    val busy = s.busy
    if (busy != null) {
        Box(Modifier.heightIn(min = 60.dp), Alignment.Center) {
            when {
                busy.writing -> Small("Please leave the card in", color = paint.care)
                busy.progress != null && (busy.title.startsWith("Copying") || busy.title.startsWith("Searching")) -> Outline("Stop") { a.stop() }
                else -> {}
            }
        }
    } else {
        if (w.button != null) Big(w.button, Modifier.widthIn(max = 440.dp).fillMaxWidth(), onClick = w.press) else Spacer(Modifier.height(12.dp))
        if (w.second != null) Quiet(w.second, Modifier.padding(top = 4.dp), paint.quiet, w.press2)
    }
    Spacer(Modifier.height(14.dp))
    val on = s.card?.readable == true && s.busy == null && !s.unfinished
    Row(Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(10.dp)) {
        Tile(Sign.PHOTOS, "Photos", on) { a.openPhotos(); open(Page.PHOTOS) }
        if (s.camera != Camera.EOS_5D) Tile(Sign.MODULES, "Modules", on && s.card?.lantern == true) { a.openModules(); open(Page.MODULES) }
        Tile(Sign.MORE, "More", s.busy == null) { open(Page.MORE) }
    }
}

@Composable private fun RowScope.Tile(icon: Sign, text: String, on: Boolean, press: () -> Unit) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(paint.raised.copy(alpha = if (on) 1f else 0.45f)).clickable(enabled = on, role = Role.Button, onClick = press).padding(vertical = 13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SignIcon(icon, if (on) paint.ink else paint.quiet.copy(alpha = 0.6f)); Spacer(Modifier.height(5.dp))
        Text(text, color = if (on) paint.ink else paint.quiet.copy(alpha = 0.75f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable private fun CameraRow(s: UiState, a: Actions) {
    val model = s.card?.model
    val c = s.camera
    when {
        c != null && !(s.card?.fresh == true && model == null) -> {}
        model != null -> Small("The photos are from ${model.removePrefix("Canon ")}. The app has no Magic Lantern for it, so it only checks the card.", Modifier.widthIn(max = 420.dp).padding(top = 8.dp))
        else -> Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Small("Camera"); for (o in Camera.entries) Pick(o.title, c == o) { a.camera(o) } }
    }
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

@Composable private fun FixPage(s: UiState, a: Actions, back: () -> Unit, open: (Page) -> Unit) {
    val c = s.card ?: return
    val order = c.findings.sortedBy { it.weight.ordinal }
    Sub(if (c.fresh) "Set up" else "Fix issues", back, foot = {
        when {
            c.locked -> Body("The card is locked. Take it out, move the little switch on its side, and put it in again.", color = paint.care)
            c.fixable -> Big(if (c.fresh) "Set it up now" else "Fix it now", Modifier.fillMaxWidth()) { back(); a.fix() }
            else -> Body("The app can't fix this. What to do is written above.", color = paint.care)
        }
    }) {
        Body(if (c.fresh) "This is what goes on the card. Photos and other files stay as they are." else "Only what is broken gets written. The app keeps the old state on the phone first, reads everything back afterwards, and can undo it.")
        Spacer(Modifier.height(16.dp))
        Sheet { order.forEachIndexed { i, f -> if (i > 0) Divider(); FindingRow(f, c.fresh) } }
        if (c.photos > 0) {
            Spacer(Modifier.height(12.dp))
            Sheet { RowItem(Sign.PHOTOS, "Copy photos to the phone first", "Not needed, but nice to have. ${count(c.photos, "photo")}") { a.openPhotos(); open(Page.PHOTOS) } }
        }
        if (s.camera != null) {
            Spacer(Modifier.height(12.dp))
            Sheet { RowItem(Sign.LAMP, "What goes on it", if (s.load == Load.NOTHING) "Nothing, only repair the card" else "${what(s)}, for the ${s.camera.title}") { open(Page.LOAD) } }
        }
    }
}

@Composable private fun FindingRow(f: Finding, calm: Boolean) = Row(Modifier.fillMaxWidth().padding(16.dp)) {
    val color = when { calm && f.fixed -> paint.good; f.weight == Weight.STOPS -> paint.stop; f.weight == Weight.HARMS -> paint.care; else -> paint.quiet }
    SignBox(if (calm && f.fixed) Sign.ADD else if (f.fixed) Sign.FIX else Sign.HELP, color)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Strong(f.what)
        Body(f.fix, Modifier.padding(top = 2.dp))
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
            Body(s.trouble ?: if (s.busy != null) "A whole card takes a while. Keep the phone charged." else "Deleted some by accident? Don't take new ones on this card, and search it.", Modifier.padding(top = 6.dp).widthIn(max = 400.dp))
            if (s.busy == null && !lost) Outline("Search for deleted photos", Modifier.padding(top = 16.dp)) { a.rescue() }
        } else LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.widthIn(max = 900.dp).weight(1f).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            items(all, key = { it.path }) { p -> Thumb(p, p.path in picked, s.busy != null, a) { picked = if (p.path in picked) picked - p.path else picked + p.path } }
            if (!lost && s.busy == null) item(span = { GridItemSpan(maxLineSpan) }) { Quiet("Search for deleted photos", color = paint.quiet) { a.rescue() } }
        }
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val b = s.busy
            if (b != null) {
                Small(listOf(b.title, b.step).filter { it.isNotEmpty() }.joinToString(". "), Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
                Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(paint.line)) { Box(Modifier.fillMaxHeight().fillMaxWidth(b.progress ?: 0f).background(paint.lamp, CircleShape)) }
                Quiet("Stop", Modifier.padding(top = 6.dp)) { a.stop() }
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
            RowItem(Sign.LAMP, "What goes on it", if (s.camera == null) "Pick a camera" else if (s.load == Load.NOTHING) "Nothing" else "${what(s)}, for the ${s.camera.title}") { open(Page.LOAD) }; Divider()
            if (c.lantern) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SignBox(Sign.PLAY)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Strong("Start $prog"); Small(if (c.starts) "The camera starts it from this card" else "The camera starts without it") }
                Switch(c.starts, "Start $prog", s.busy == null) { a.starts(it) }
            }
            if (c.lantern) Divider()
            RowItem(Sign.SEARCH, "Check it again", "Reads the whole structure anew") { a.look(); back() }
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
        if (!s.practice) { Divider(); RowItem(Sign.PLAY, "Practice card", "A broken card that isn't real. Fix it as often as you like") { a.practice(true); back() } }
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

@Composable private fun LoadPage(s: UiState, a: Actions, back: () -> Unit) = Sub("What goes on it", back) {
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
    Box(Modifier.size(32.dp).background(paint.lamp, CircleShape), Alignment.Center) { Text("$n", color = paint.lampInk, fontWeight = FontWeight.Bold) }
    Column(Modifier.padding(start = 14.dp)) { Strong(title); Body(text, Modifier.padding(top = 2.dp)) }
}

@Composable private fun HelpPage(s: UiState, a: Actions, back: () -> Unit) = Sub("The camera doesn't see it", back) {
    Body("Try these in order, with a card that this app calls fine.")
    Spacer(Modifier.height(16.dp))
    Sheet {
        Step(1, "Battery out for ten seconds", "With the camera switched off. A camera that has stumbled over a card can keep refusing it until then."); Divider()
        Step(2, "Wipe the contacts", "The golden strips on the back, with a dry cloth. Push the card in until it clicks."); Divider()
        Step(3, "Check the little switch", "On the card's side. It has to be up."); Divider()
        Step(4, "Try it without Magic Lantern", "Turn off “Start Magic Lantern” under More. If the camera sees the card now, the card is fine and Magic Lantern is what stops."); Divider()
        Step(5, "Try another card", "If that works, copy your photos to the phone. Then format this one in the camera and set it up again here.")
    }
}

@Composable private fun CardPage(s: UiState, back: () -> Unit) = Sub("What is on it", back) {
    val c = s.card ?: return@Sub
    Sheet {
        @Composable fun line(k: String, v: String) = Row(Modifier.fillMaxWidth().padding(16.dp, 13.dp), Arrangement.SpaceBetween) { Body(k); Text(v, color = paint.ink, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.padding(start = 16.dp)) }
        line("Size", size(c.bytes)); line("Free", size(c.free)); line("Format", "${c.kind}, ${c.clusterBytes / 1024} KB blocks"); line("Photos", "%,d".format(c.photos)); line("Other files", "%,d".format(c.files - c.photos))
        line("Camera", c.model?.removePrefix("Canon ") ?: "Not known"); line("Magic Lantern", if (c.lantern) (if (c.starts) "Starts" else "There, not started") else "Not there"); line("Reader", s.readerName.ifEmpty { "Not known" })
    }
}

@Composable private fun ReportPage(s: UiState, a: Actions, back: () -> Unit) = Sub("Report", back, foot = { Big("Share the report", Modifier.fillMaxWidth()) { a.shareReport() } }) {
    Body("One text file: which phone and reader, how the card was formatted, what was wrong, and everything the app did. No photos and no serial numbers. It goes only where you send it.")
    Spacer(Modifier.height(16.dp))
    Sheet { Row(Modifier.padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Strong("Write down every step"); Small("Each command to the reader too. Turns itself off after a week") }
        Switch(s.detailed, "Write down every step") { a.detailed(it) }
    } }
}
