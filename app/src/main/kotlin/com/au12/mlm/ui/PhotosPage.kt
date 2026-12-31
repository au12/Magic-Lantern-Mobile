package com.au12.mlm.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import com.au12.mlm.core.Trace
import kotlinx.coroutines.delay

internal val thumbs = LruCache<String, Bitmap>(240)

/** Everything on the card, or what a search has found: [found]. */
@Composable internal fun PhotosPage(s: UiState, a: Actions, way: Way, found: Boolean = false) {
    val every = if (found) remember(s.rescued) { s.rescued?.map { Shot(listOf(it)) } } else s.roll?.shots
    val new = every.orEmpty().filter { !it.copied }
    val some = new.isNotEmpty() && new.size < every!!.size
    var onlyNew by remember { mutableStateOf(true) }
    val all = if (onlyNew && some) new else every
    var picked by remember(every?.size) { mutableStateOf(emptySet<String>()) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(if (found) "Found on the card" else "Photos and clips", way::back, 900) { if (picked.isNotEmpty()) Quiet("Clear") { picked = emptySet() } }
        if (some) Row(Modifier.widthIn(max = 900.dp).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
            Pick("New, ${new.size}", onlyNew) { onlyNew = true; picked = emptySet() }; Pick("All, ${every!!.size}", !onlyNew) { onlyNew = false; picked = emptySet() }
        }
        if (all.isNullOrEmpty()) Column(Modifier.weight(1f).padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Title(when { s.busy != null -> s.busy.title; found && s.known > 0 -> "Nothing else was found"; found -> "Nothing was found"; else -> "No photos on this card" }, size = 24)
            Body(if (s.busy != null) s.busy.step.ifEmpty { "It only reads" } else if (found) "What was deleted may have been overwritten by new photos." else "Deleted some by accident? More, Recover deleted photos.", Modifier.padding(top = 6.dp).widthIn(max = 400.dp))
        } else LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.widthIn(max = 900.dp).weight(1f).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            items(all, key = { it.path }) { p -> Thumb(p, p.path in picked, s.busy != null, a) { picked = if (p.path in picked) picked - p.path else picked + p.path } }
        }
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val b = s.busy
            if (b != null && found) {
                Small(listOf(b.title, b.step).filter { it.isNotEmpty() }.joinToString(". "), Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
                Bar(b.progress ?: 0f)
                if (b.stopping) Small("Stopping", Modifier.padding(top = 14.dp)) else Quiet("Stop, and look at these", Modifier.padding(top = 6.dp)) { a.stop() }
            } else if (!all.isNullOrEmpty()) {
                val take = if (picked.isEmpty()) all.filter { !it.copied } else all.filter { it.path in picked && (!it.copied || !it.sure) }
                val bytes = take.sumOf { it.size }; val big = take.filter { it.large }
                val hurt = every!!.count { it.hurt != null && !it.copied }
                if (hurt > 0) Small("! ${count(hurt, "photo")} can't be read whole. ${if (hurt == 1) "It is" else "They are"} tried again when you copy.", Modifier.padding(bottom = 8.dp), paint.care)
                if (found && s.known > 0) Small("${count(s.known, "more photo")} ${if (s.known == 1) "is" else "are"} in the card's folders. Those are on the page with its photos.", Modifier.padding(bottom = 8.dp))
                if (take.isEmpty()) Body(if (picked.isEmpty()) "All of them are on this phone, compared with the card." else "These are on this phone already.", color = paint.good)
                else {
                    if (bytes > s.room) Small("That is ${size(bytes)}, and the phone has room for ${size(s.room)}. Choose fewer.", Modifier.padding(bottom = 8.dp), paint.care)
                    if (big.isNotEmpty()) Sheet(Modifier.padding(bottom = 10.dp)) { Option("Read large clips twice", if (s.twice) "Finds a reader that makes mistakes. About ${Trace.time(big.sumOf { it.size } / maxOf(1, s.speed))} more" else "Off: ${count(big.size, "clip")} won't count as safe to erase", s.twice) { a.twice(it) } }
                    Big("Copy ${if (picked.isEmpty() && take.size == every!!.size) "all: " else if (picked.isEmpty()) "the new ones: " else ""}${Roll.count(take)}", Modifier.fillMaxWidth(), enabled = bytes <= s.room && b == null) { way.open(Page.COPY); a.copy(take.map { it.path }); picked = emptySet() }
                    Small("${size(bytes)}, about ${Trace.time(maxOf(5, take.sumOf { if (it.large && !s.twice) it.size else it.size * 2 } / maxOf(1, s.speed)))}. They stay on the card, too." + (if (take.any { x -> x.files.any { it.name.endsWith(".cr3", true) } }) " Raws that your phone's gallery doesn't know go to its Downloads." else ""), Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}
@Composable internal fun Bar(p: Float) = Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(paint.line)) { Box(Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(0f, 1f)).background(paint.lamp, CircleShape)) }

@Composable internal fun Thumb(p: Shot, picked: Boolean, busy: Boolean, a: Actions, press: () -> Unit) {
    var pic by remember(p.path) { mutableStateOf<Bitmap?>(thumbs.get(p.path + p.size)) }
    LaunchedEffect(p.path, busy) { if (pic == null && !busy) a.thumb(p.path)?.let { thumbs.put(p.path + p.size, it); pic = it } }
    val state = if (p.copied) ", on this phone" else if (p.hurt != null) ", can't be read whole" else ""
    Box(Modifier.aspectRatio(1.25f).clip(RoundedCornerShape(10.dp)).background(paint.raised).then(if (picked) Modifier.border(4.dp, paint.lamp, RoundedCornerShape(10.dp)) else Modifier).toggleable(picked, role = Role.Checkbox, onValueChange = { press() }).semantics { contentDescription = p.name + state }) {
        pic?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: SignIcon(if (p.clip) Sign.PLAY else Sign.PHOTOS, paint.quiet, 22, Modifier.align(Alignment.Center))
        Text(if (pic == null) p.name else p.kinds, Modifier.align(Alignment.BottomStart).padding(6.dp).then(if (pic != null) Modifier.background(Color(0xAA000000), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp) else Modifier), color = if (pic == null) paint.quiet else Color.White, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (picked || p.copied) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).background(if (picked) paint.lamp else Color(0xFF1F8A56), CircleShape), Alignment.Center) { SignIcon(Sign.CHECK, if (picked) paint.lampInk else Color.White, 15) }
        else if (p.hurt != null) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).background(paint.care, CircleShape), Alignment.Center) { Text("!", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
    }
}

/** A copy while it runs, and what came of it. It never says more than what was compared. */
@Composable internal fun CopyPage(s: UiState, a: Actions, way: Way) {
    val h = s.haul
    if (h == null) { LaunchedEffect(s.busy == null) { if (s.busy == null) { delay(300); way.back() } }; return }
    if (!h.over) return Copying(s, a, h)
    var where by remember { mutableStateOf(false) }
    val left = h.total - h.done
    val done = { a.copied(); way.tab(Tab.CARD) }
    val may = erase(s, h); val others = s.roll?.new.orEmpty().map { it.path }.ifEmpty { s.rescued.orEmpty().filter { !it.copied }.map { it.path } }
    Sub("Copy", done, calm = true, foot = {
        val more = left > 0 && !h.lost && h.halt == null; val torn = h.hurt.isNotEmpty() && s.card != null; val again = if (h.hurt.size == 1) "Try that one again" else "Try those again"
        val once = h.once > 0 && s.card != null && !h.found && s.roll?.shots.orEmpty().any { it.copied && !it.sure }
        if (h.halt != null && s.card != null && left > 0) Big("Choose what to copy", Modifier.fillMaxWidth(), enabled = s.busy == null) { a.copied(); way.tab(Tab.CARD, if (h.found) Page.RECOVER else Page.PHOTOS) }
        if (more) Big(if (left == 1) "Copy the other one" else "Copy the other $left", Modifier.fillMaxWidth(), enabled = s.busy == null) { a.copyRest() }
        if (torn && !more && h.halt == null) Big(again, Modifier.fillMaxWidth(), enabled = s.busy == null) { a.again() }
        else if (once && !more && h.halt == null) Big("Read ${if (h.once == 1) "it" else "them"} a second time", Modifier.fillMaxWidth(), enabled = s.busy == null) { a.sure() }
        if (more || torn || once || h.halt != null && s.card != null && left > 0) Quiet("Done", Modifier.fillMaxWidth(), onClick = done) else Big(if (s.guide?.at == Guide.Stop.CARD) "Go on with your setup" else "Done", Modifier.fillMaxWidth()) { if (s.guide?.at == Guide.Stop.CARD) { a.copied(); way.turn(Page.GUIDE) } else done() }
    }) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 10.dp).size(76.dp).background((if (h.whole && h.once == 0) paint.good else paint.care).copy(alpha = .18f), CircleShape), Alignment.Center) { if (h.whole) SignIcon(Sign.CHECK, if (h.once == 0) paint.good else paint.care, 38) else Text("${h.safe}", color = paint.care, fontWeight = FontWeight.Bold, fontSize = 30.sp) }
            Title(when {
                h.whole && h.once > 0 -> "${if (h.total == 1) "It is" else if (h.total == 2) "Both are" else "All ${h.total} are"} copied. ${if (h.once == 1) "One was" else "${h.once} were"} read only once"
                h.whole -> if (h.total == 1) "It is safely on your phone" else if (h.total == 2) "Both are safely on your phone" else "All ${h.total} are safely on your phone"
                h.hurt.isNotEmpty() && left == 0 -> "${h.safe} ${if (h.safe == 1) "is" else "are"} safe. ${h.hurt.size} ${if (h.hurt.size == 1) "isn't" else "aren't"} whole"
                else -> "${h.safe} of ${h.total} are safely on your phone"
            }, Modifier.padding(top = 14.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }, 28, true)
            Text(when { h.lost -> "The card or the reader was gone before the rest. Put it back in, and go on from here."; h.halt != null -> h.halt.trimEnd('.') + ". What was copied so far is whole."; h.stopped -> "Stopped before the rest. What is there is whole."; h.once > 0 -> "Every copy was written and read back. A reader that makes mistakes is only found by a second reading."; h.hurt.isNotEmpty() -> "The ${h.safe} were written, read back, and compared with the card."; else -> "Each one was written, read back, and compared with the card." }, Modifier.padding(top = 4.dp, bottom = 16.dp), color = paint.quiet, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        // whoever stops at the check mark must not think that the whole card is safe
        if (h.whole && h.once == 0 && !may.startsWith("Yes")) {
            Text(may.substringAfter(". "), Modifier.fillMaxWidth().padding(bottom = 14.dp), color = paint.care, textAlign = TextAlign.Center, fontSize = 16.sp)
            if (others.isNotEmpty() && s.card != null) Outline("Copy ${if (others.size == 1) "that one" else "those"}, too", Modifier.fillMaxWidth().padding(bottom = 14.dp)) { if (s.busy == null) a.copy(others) }
        }
        if (h.hurt.isNotEmpty()) {
            Group("Not whole")
            Sheet { h.hurt.take(30).forEachIndexed { i, x -> if (i > 0) Divider(16); Column(Modifier.padding(16.dp, 12.dp)) { Strong(x.name); Small("${x.why.trimEnd('.')}. " + if (x.kept) "What could be read is in “${GalleryPhone.DAMAGED}”." else "Nothing of it was kept.") } } }
            Small("Take the card out, clean its contacts, and try again. Another reader helps, too. Don't format this card before.", Modifier.padding(4.dp, 10.dp), paint.care)
        }
        Sheet {
            RowItem(Sign.PHOTOS, "Where they are", if (h.aside == 0) "In your gallery, album “${GalleryPhone.ALBUM}”" else if (h.aside >= h.safe) "In Files, Downloads, folder “${GalleryPhone.ALBUM}”" else "In your gallery and in Downloads", end = if (where) Sign.UP else Sign.DOWN) { where = !where }
            if (where) Small("Photos that Android knows are in the gallery, in the album “${GalleryPhone.ALBUM}”. " + (if (h.aside > 0) "${h.aside} are in Files under Downloads, folder “${GalleryPhone.ALBUM}”: Android doesn't take every raw, or clips in several parts, into the gallery. " else "") + "Nothing on the card was changed.", Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp))
            if (h.last != null) { Divider(); RowItem(Sign.OUT, if (h.aside > 0 && h.aside >= h.safe) "Open Downloads" else "Open the last one", if (h.aside > 0 && h.aside >= h.safe) "In the phone's own app" else "In the phone's gallery", end = Sign.OUT) { a.showCopies() } }
            if (h.had > 0) { Divider(16); Line("On the phone before", "${h.had}, and the same") }
            if (h.once > 0) { Divider(16); Line("Read only once", count(h.once, "large clip")) }
            if (h.whole && !h.found && s.roll?.let { it.new.isEmpty() && it.shots.size > h.total } == true) { Divider(16); Line("On this card", "${s.roll!!.shots.size}, all on this phone", true) }
        }
        Explain("Can I erase the card now?", may)
        if (s.roll?.safe == true && s.card != null && !s.card.hidden && s.guide == null && may.startsWith("Yes")) { Spacer(Modifier.height(10.dp)); Sheet { RowItem(Sign.KEEP, "Fresh start for this card", "Format it in the camera, and get your setup back") { a.copied(); way.tab(Tab.CARD, Page.FRESH) } } }
    }
}

/** Begins with yes or no, and looks at the whole card and not only at what was just copied. */
private fun erase(s: UiState, h: Haul): String {
    val r = s.roll; val new = r?.new.orEmpty(); val once = r?.shots.orEmpty().count { it.copied && !it.sure }
    val lost = s.rescued.orEmpty().count { !it.copied }
    return when {
        h.hurt.isNotEmpty() -> "No. ${if (h.hurt.size == 1) "${h.hurt[0].name} isn't" else "${h.hurt.size} photos aren't"} whole on this phone. The card may be the only place where ${if (h.hurt.size == 1) "it is" else "they are"}."
        h.done < h.total -> "No. ${h.total - h.done} ${if (h.total - h.done == 1) "isn't" else "aren't"} on this phone yet."
        s.card == null || r == null -> "Not yet. Put the card back in, and the app looks if all of it is on this phone."
        s.card.hidden -> "No. A part of the card's folders can't be read, so there may be more photos on it than the app can see."
        new.isNotEmpty() -> "No. ${Roll.count(new)} on this card ${if (new.size == 1) "isn't" else "aren't"} on this phone yet."
        lost > 0 -> "Not yet. $lost ${if (lost == 1) "photo that the search found isn't" else "photos that the search found aren't"} on this phone. Formatting erases ${if (lost == 1) "it" else "them"} for good."
        once > 0 -> "Not yet. ${count(once, "clip")} ${if (once == 1) "was" else "were"} read only once. Read ${if (once == 1) "it" else "them"} again first."
        else -> "Yes. Every photo of this card is on this phone, the same as on the card. That is one copy, though: if the phone is lost, so are the photos. Safest is to wait until they are on a computer or in a cloud, too."
    }
}

@Composable private fun Copying(s: UiState, a: Actions, h: Haul) {
    val motion = LocalMotion.current
    var pulse by remember { mutableStateOf(a.pulse()) }
    if (motion) LaunchedEffect(Unit) { while (true) { pulse = a.pulse(); delay(200) } }
    var more by remember { mutableStateOf(false) }
    val p = pulse
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).widthIn(max = 620.dp).fillMaxWidth().then(if (more) Modifier else Modifier.verticalScroll(rememberScrollState())), if (more) Arrangement.Top else Arrangement.Center, Alignment.CenterHorizontally) {
            Spacer(Modifier.height(16.dp))
            if (!more) Stage(Show.CARD, Act.LOOK, label(s), Modifier.fillMaxWidth().height(190.dp), "A card in a lantern's light", p?.progress)
            Title("${h.safe} of ${h.total} safe", Modifier.padding(top = 10.dp).semantics { heading() }, 32, true)
            Small(h.now.ifEmpty { "Beginning" }, Modifier.padding(bottom = 14.dp))
            Bar(p?.progress ?: 0f)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween) { Small("${((p?.progress ?: 0f) * 100).toInt()} % of ${size(h.bytes)}"); Small(p?.left?.let { "about ${Trace.time(it)} left" } ?: "") }
            if ((p?.since ?: 0) > 3000) Small("No answer from the reader for ${p!!.since / 1000} s. The app tries again by itself.", Modifier.padding(top = 8.dp), paint.care)
            Body("Each one is read, written, read back from the phone and read from the card again. It counts only if all of that is the same.", Modifier.padding(top = 14.dp))
            Quiet(if (more) "Hide details" else "Details", color = amber()) { more = !more }
            if (more) LogView(s, a, Modifier.weight(1f))
        }
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (s.busy?.stopping == true) Body("Stopping") else Outline("Stop", Modifier.fillMaxWidth()) { a.stop() }
            Small("You can use other apps meanwhile. Leave the card in.", Modifier.padding(top = 8.dp))
        }
    }
}

/** Only for whoever asks for it. */
@Composable internal fun RecoverPage(s: UiState, a: Actions, way: Way) {
    if (s.rescued != null || s.busy?.title == SEARCHING) return PhotosPage(s, a, way, true)
    Sub("Recover deleted photos", way::back, foot = { Big("Search the card", Modifier.fillMaxWidth(), enabled = s.busy == null && s.disk != null) { a.rescue() }; s.disk?.let { Small("${size(it.bytes)}, up to ${Trace.time(maxOf(10, it.bytes / maxOf(1, s.speed)))}. You see what it finds while it searches, and can stop any time.", Modifier.padding(top = 8.dp)) } }) {
        Body("When a photo is deleted, or a card is formatted, the photo itself often stays until something new is written in its place. The app reads the whole card, shows every photo it finds, and copies those you choose to the phone.")
        Spacer(Modifier.height(16.dp))
        Sheet {
            Now(Sign.CARD, "Nothing is written to the card", "Found photos go to the phone only"); Divider(62)
            Now(Sign.PHOTOS, "It shows what the folders don't have", "Photos that are still in the card's folders are left out here. Their page has them"); Divider(62)
            Now(Sign.CAMERA, "Take no new photos on this card before", "Each new one can take the place of an old one")
        }
        Explain("Does it work after formatting?", "A normal format in the camera often leaves the photos. A low-level format, or many new photos, may not. Clips in several parts are found in pieces.")
    }
}
internal const val SEARCHING = "Searching the whole card"

/** Something that may need explaining, right where the question comes up. */
@Composable internal fun Explain(question: String, answer: String, modifier: Modifier = Modifier, more: @Composable () -> Unit = {}) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(question) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        Asking(question, open) { open = !open }
        if (open) Column(Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 8.dp).clip(RoundedCornerShape(10.dp)).background(paint.raised).padding(16.dp)) { for ((i, p) in answer.split('\n').withIndex()) Body(p, if (i > 0) Modifier.padding(top = 8.dp) else Modifier, paint.ink); more() }
    }
}
