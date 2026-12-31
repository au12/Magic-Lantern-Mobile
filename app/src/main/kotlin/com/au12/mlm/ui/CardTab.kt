package com.au12.mlm.ui

import android.graphics.Bitmap
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import com.au12.mlm.core.Cameras
import com.au12.mlm.core.Medium

/** What the camera starts: a setup has a name of its own, and is Magic Lantern all the same. */
internal fun program(c: CardInfo) = if (c.filmback && (c.installed?.modules ?: 0) == 0) "Filmback" else "Magic Lantern"

/** Some cameras take CompactFlash. */
internal fun label(s: UiState) = (if ((s.camera ?: s.mine)?.medium == Medium.CF) "CF " else "") + (s.disk?.let { size(it.bytes) } ?: "")

/** About how long it takes to look at [bytes] without a file: one short read for each cluster. */
internal fun long(bytes: Long, c: CardInfo) = com.au12.mlm.core.Trace.time(maxOf(5, bytes / maxOf(4096, c.clusterBytes) * 17 / 10_000))
internal const val SOME = 10_000_000_000L

/** Where somebody is with the card, in one picture and few words, as long as there is nothing on it to show. */
private class Words(val title: String, val text: String, val button: String? = null, val press: () -> Unit = {}, val second: String? = null, val press2: () -> Unit = {}, val third: String? = null, val press3: () -> Unit = {}, val care: String? = null)

private fun words(s: UiState, a: Actions, way: Way): Words? {
    val d = s.disk; val c = s.card
    val recover = { way.open(Page.RECOVER) }
    return when {
        s.haul?.lost == true && d == null && s.reader != ReaderState.STUCK -> Words("The card is gone", "${s.haul.safe} of ${s.haul.total} are safely on your phone. Put the card back in, then tap “Go on copying”. What is there already isn't copied again.", null, second = "Leave it at that", press2 = { a.copied() })
        s.reader == ReaderState.ASKING && !s.practice -> Words("Allow the reader", "Tap OK in Android's question. It lets this app use the reader. Nothing is written to the card unless you say so.", "Ask again", { a.allowReader() })
        s.reader == ReaderState.REFUSED && !s.practice -> Words("The reader isn't allowed yet", "Android only lets an app use a reader that you have allowed.", "Allow the reader", { a.allowReader() })
        s.torn && d == null -> Words("It stopped while writing", "The card or the reader was gone. Plug it in again with this card, and the app finishes the write or takes it back. Don't use the card in the camera before that.", if (s.reader == ReaderState.STUCK) "Try the reader again" else null, { a.allowReader() })
        s.reader == ReaderState.STUCK && !s.practice -> Words("The reader has stopped answering", "Nothing was changed on the card. Unplug the reader, wait a few seconds, and plug it in again. If it happens again, try another one.", "Try again", { a.allowReader() }, "Send a report", { way.open(Page.REPORT) })
        s.reader == ReaderState.EMPTY && d == null -> Words("Put the card in the reader", "The app only looks at it. If Android offers to set up or format the card, tap Cancel: that would erase it.")
        d == null -> null
        s.unfinished -> Words("A write was interrupted", "The card was taken out while the app was writing. The phone has both the old and the new content, so nothing is lost. Don't use the card before this is settled.", "Finish writing", { a.finish(true) }, "Take it back", { a.finish(false) }, care = if (d.locked) LOCKED else null)
        c == null && s.trouble == null -> Words("Looking at the card", "It is only read.")
        c == null -> Words("This card can't be read right now", s.trouble!!.trimEnd('.') + ". This can be the reader, dirty contacts, or the card itself. Nothing was changed.", "Try again", { a.look() }, "Recover photos from it", recover, "Send a report", { way.open(Page.REPORT) })
        c.findings.any { it.id == "other" } -> c.findings.first { it.id == "other" }.let { Words("Not a camera's card", it.what.trimEnd('.') + ". " + it.fix.trimEnd('.') + ". Nothing was changed.", "Recover photos from it", recover, "How to format it", { way.open(Page.COMPANION, "FORMAT") }) }
        c.adopted -> Words("A phone has formatted this card", "It is encrypted storage of that phone now. The app can't read it, and neither can a camera. Format it in the camera to use it again.", "Look for photos from before", recover, "How to format it", { way.open(Page.COMPANION, "FORMAT") }, care = "Formatting erases the card.")
        !c.readable -> Words(if (c.empty) "This card isn't formatted" else "The list of photos can't be read", if (c.empty) "There is no list of files on it. Is it a new card? Then tap “How to format it”. If there were photos on it, look for them before that." else "The app doesn't find the lists of files that a camera keeps on a card. The photos may still be there. Nothing was changed.",
            if (c.empty) "Look for photos on it" else "Recover photos", recover, if (c.empty) "How to format it" else "Look at a repair", if (c.empty) ({ way.open(Page.COMPANION, "FORMAT") }) else ({ way.open(Page.FIX) }))
        else -> null
    }
}
private const val LOCKED = "The card is locked, so nothing can be written to it. The small switch on its left side does that."

@Composable fun Home(s: UiState, a: Actions, way: Way) {
    val w = words(s, a, way)
    if (w == null && s.disk != null) CardHome(s, a, way) else if (w == null) Start(s, a, way) else Moment(s, a, way, w)
}

@Composable private fun HomeTop(s: UiState, a: Actions, way: Way) = Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
    if (s.practice) Row(Modifier.clip(RoundedCornerShape(8.dp)).background(paint.raised).clickable(onClickLabel = "Leave practice") { a.practice(false) }.heightIn(min = 40.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Small("Practice card. Tap to leave", color = paint.ink); Spacer(Modifier.width(8.dp)); SignIcon(Sign.REMOVE, paint.quiet, 13)
    } else Text("Magic Lantern Mobile", color = paint.quiet, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    Spacer(Modifier.weight(1f)); Gear(way)
}
/** The settings are behind it, on each of the three pages. */
@Composable internal fun Gear(way: Way) = Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { way.open(Page.MORE) }.semantics { contentDescription = "Settings" }, Alignment.Center) { SignIcon(Sign.GEAR, paint.ink, 22) }

/** A picture above, words and buttons below, or beside each other. On a small phone, or with large letters, the picture gives way first. */
@Composable private fun Poster(s: UiState, a: Actions, way: Way, stage: @Composable (Modifier) -> Unit, foot: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val large = LocalDensity.current.fontScale
    if (maxWidth > 640.dp && maxWidth > maxHeight) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        stage(Modifier.weight(0.8f).fillMaxHeight().padding(24.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            HomeTop(s, a, way)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 20.dp), Arrangement.Center, Alignment.CenterHorizontally) { content(); Spacer(Modifier.height(16.dp)); foot() }
        }
    } else {
        val tall = maxHeight > 700.dp * large
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            HomeTop(s, a, way)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                stage(Modifier.fillMaxWidth().padding(top = 4.dp).height(if (tall) 250.dp else if (large > 1.3f) 120.dp else 160.dp))
                Spacer(Modifier.height(10.dp)); content(); Spacer(Modifier.height(14.dp))
            }
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, content = foot)
        }
    }
}

/** No card and no reader. */
@Composable private fun Start(s: UiState, a: Actions, way: Way) = Poster(s, a, way, { m -> Stage(Show.ALONE, Act.LOOK, "", m, "A lantern shines through an aperture") }, {
    if (s.guide != null) {
        Big("Go on: step ${s.guide.number} of ${s.guide.stops.size}", Modifier.fillMaxWidth()) { way.open(Page.GUIDE) }
        Quiet("Start over", color = paint.quiet) { a.guide(Guide(s.mine?.id)); way.open(Page.GUIDE) }
    } else Big("Set up a card", Modifier.fillMaxWidth()) { a.guide(Guide(s.mine?.id)); way.open(Page.GUIDE) }
}) {
    Title(if (s.guide != null) "Your setup isn't finished" else "Magic Lantern for your camera", Modifier.semantics { heading() }, 28, true)
    Text(if (s.guide != null) "${name(s.guide.camera).takeIf { s.guide.camera != null }?.let { "$it. " } ?: ""}You stopped at: ${s.guide.at.title.replaceFirstChar { it.lowercase() }}." else "Focus peaking, raw video, time lapses and more, for the Canon you already have. It starts from the memory card.", Modifier.widthIn(max = 440.dp).padding(top = 4.dp), color = paint.quiet, textAlign = TextAlign.Center)
    Sheet(Modifier.widthIn(max = 460.dp).padding(top = 18.dp)) {
        if (s.possible) { RowItem(Sign.PHOTOS, "Copy photos", "Plug in a card reader. Every copy is compared with the card") { way.open(Page.CONNECT) }; Divider() }
        RowItem(Sign.HELP, "Is it safe?", "What changes in the camera, and the way back") { way.open(Page.SAFE) }; Divider()
        RowItem(Sign.PLAY, "Practice first", "A card that isn't real, to try everything") { a.practice(true) }
    }
    if (!s.possible) Small("This phone can't talk to a card reader. Another phone or a tablet can. Everything else works here, too.", Modifier.padding(6.dp, 12.dp), paint.care)
}

@Composable private fun Moment(s: UiState, a: Actions, way: Way, w: Words) = Poster(s, a, way, { m ->
    val show = if (s.disk != null) Show.CARD else if (s.reader == ReaderState.EMPTY) Show.INSERT else Show.PLUG
    Stage(show, if (s.reader == ReaderState.STUCK) Act.STOP else act(s), label(s), m, when (show) { Show.PLUG -> "A card reader below a phone"; Show.INSERT -> "A card below the reader"; else -> "A card in a lantern's light" })
}, {
    if (w.button != null) Big(w.button, Modifier.fillMaxWidth(), enabled = s.busy == null, onClick = w.press)
    if (w.second != null) Quiet(w.second, onClick = w.press2)
    if (w.third != null) Quiet(w.third, color = paint.quiet, onClick = w.press3)
}) {
    Title(w.title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, 28, true)
    if (w.care != null) Text(w.care, Modifier.widthIn(max = 440.dp).padding(top = 4.dp), color = paint.care, textAlign = TextAlign.Center, fontSize = 15.sp)
    Text(w.text, Modifier.widthIn(max = 440.dp).padding(top = 4.dp), color = paint.quiet, textAlign = TextAlign.Center)
    if (s.disk == null && s.guide != null && s.haul?.lost != true) Sheet(Modifier.widthIn(max = 460.dp).padding(top = 16.dp)) { RowItem(Sign.LAMP, "Go on with your setup", "Step ${s.guide.number} of ${s.guide.stops.size}: ${s.guide.at.title.replaceFirstChar { it.lowercase() }}") { way.open(Page.GUIDE) } }
}

/** The card, as it is. Always the same places; only what stands in them changes. */
@Composable private fun CardHome(s: UiState, a: Actions, way: Way) {
    val c = s.card ?: return; val idle = s.busy == null
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 640.dp && maxWidth > maxHeight
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            HomeTop(s, a, way)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (s.done != null) Done(s, a, way) else Strip(s)
                Spacer(Modifier.height(14.dp))
                if (wide) Row(Modifier.widthIn(max = 1000.dp), Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) { PhotoTile(s, a, way); MoreTile(s, a, way) }
                    Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) { LanternTile(s, a, way) }
                } else Column(Modifier.widthIn(max = 560.dp), Arrangement.spacedBy(14.dp)) { PhotoTile(s, a, way); LanternTile(s, a, way); MoreTile(s, a, way) }
                if (!idle) Small(s.busy!!.title, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
}

/** The card itself, and the one thing everybody wants to know: can it be taken out? */
@Composable private fun Strip(s: UiState) = Row(Modifier.widthIn(max = 1000.dp).fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
    val c = s.card!!
    Stage(Show.CARD, if (s.busy != null) Act.LOOK else Act.IDLE, label(s), Modifier.size(104.dp, 92.dp), "The card")
    Column(Modifier.weight(1f).padding(start = 12.dp)) {
        Title(listOfNotNull("${size(c.bytes)} card", s.named?.takeIf { it !== Cameras.PRACTICE }?.name).joinToString(", "), Modifier.semantics { heading() }, 24)
        Body(if (s.busy?.writing == true) "Writing. Leave it in" else if (s.written) "Written and compared. You can take it out." else "Nothing was changed. You can take it out any time.")
        if (c.hidden) Small("A part of its folders can't be read. There may be more photos on it", color = paint.care)
        if (c.locked) Small("Locked by the small switch on its side", color = paint.care)
    }
}

/** Something was written, and it is right. */
@Composable private fun Done(s: UiState, a: Actions, way: Way) = Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Stage(Show.CARD, Act.DONE, label(s), Modifier.fillMaxWidth().height(170.dp), "Card in order")
    Title(s.done!!, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, 26, true)
    Text("Written, read back and compared. You can take the card out." + if (s.card?.lantern == true && s.camera?.id !in s.ran && s.justSet) " One thing is left to do, in ${the(s.named)}." else "", Modifier.padding(top = 2.dp, bottom = 12.dp), color = paint.quiet, textAlign = TextAlign.Center)
    if (s.justSet && s.changed.isNotEmpty()) { Sheet { s.changed.forEachIndexed { i, x -> if (i > 0) Divider(16); Body(x, Modifier.fillMaxWidth().padding(16.dp, 11.dp)) } }; Spacer(Modifier.height(14.dp)) }
    if (s.justSet) Big("Next: in the camera", Modifier.fillMaxWidth()) { if (s.guide?.at == Guide.Stop.START) way.open(Page.GUIDE) else way.open(Page.COMPANION, if (s.camera?.id in s.ran || s.camera?.id == "R") "NEXT" else "FIRST") }
    else Outline("OK", Modifier.fillMaxWidth()) { a.seen() }
    if (s.undo != null) Quiet("Undo", color = paint.quiet) { a.undo() }
}

@Composable private fun PhotoTile(s: UiState, a: Actions, way: Way) {
    val r = s.roll ?: return; val idle = s.busy == null; val h = s.haul
    Sheet { Column(Modifier.padding(16.dp)) {
        if (r.shots.isEmpty()) { Strong("No photos"); Small("Deleted some by accident? More, Recover deleted photos."); return@Column }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Show them") { way.open(Page.PHOTOS) }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Strong(Roll.count(r.shots))
                val (t, col) = when {
                    r.new.isEmpty() -> "All on this phone, compared with the card" to paint.good
                    r.hurt.isNotEmpty() && r.new.size == r.hurt.size -> "${r.shots.size - r.new.size} on this phone. ${r.hurt.size} can't be read whole" to paint.care
                    r.new.size == r.shots.size -> "None on this phone yet" to paint.quiet
                    else -> "${r.new.size} new. The others are on this phone" to paint.quiet
                }
                Small(t, color = col)
            }
            SignIcon(Sign.NEXT, paint.quiet, 18)
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(6.dp)) { val l = r.new.ifEmpty { r.shots }.take(4); for (x in l) Picture(x, a, s.busy != null, Modifier.weight(1f)); repeat(4 - l.size) { Spacer(Modifier.weight(1f)) } }
        if (h?.lost == true) Big("Go on copying, ${s.photos.orEmpty().filter { it.key in h.rest }.let { x -> Roll.count(r.shots.filter { y -> y.files.any { it in x } }) }}", Modifier.fillMaxWidth().padding(top = 12.dp), enabled = idle) { way.open(Page.COPY); a.copyRest() }
        else if (r.new.isNotEmpty()) {
            val fit = r.new.sumOf { it.size } <= s.room
            val all = "Copy ${if (r.new.size == r.shots.size) "all" else "the new ones"}: ${Roll.count(r.new)}"; val go = { if (idle) { way.open(Page.COPY); a.copy(r.new.map { it.path }) } }
            // one big button on a page
            if (fit) { if (s.done != null) Outline(all, Modifier.fillMaxWidth().padding(top = 12.dp), go) else Big(all, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = idle, onClick = go) }
            else { Small("The phone has room for ${size(s.room)}, and the new ones need ${size(r.new.sumOf { it.size })}.", Modifier.padding(top = 12.dp), paint.care); Big("Choose what to copy", Modifier.fillMaxWidth().padding(top = 8.dp), enabled = idle) { way.open(Page.PHOTOS) } }
            if (fit) Quiet("Choose photos", Modifier.fillMaxWidth()) { way.open(Page.PHOTOS) }
        }
    } }
}

@Composable private fun Picture(x: Shot, a: Actions, busy: Boolean, modifier: Modifier) {
    var pic by remember(x.path, x.size) { mutableStateOf<Bitmap?>(thumbs.get(x.path + x.size)) }
    LaunchedEffect(x.path, busy) { if (pic == null && !busy) a.thumb(x.path)?.let { thumbs.put(x.path + x.size, it); pic = it } }
    Box(modifier.aspectRatio(1.2f).clip(RoundedCornerShape(8.dp)).background(paint.line), Alignment.Center) { pic?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: SignIcon(if (x.clip) Sign.PLAY else Sign.PHOTOS, paint.quiet, 18) }
}

/** The name of what is on the card, as well as it is known. */
internal fun build(s: UiState): String { val c = s.card ?: return ""; val i = c.installed; return if (i == null) if (c.lantern) "Magic Lantern, not whole" else "" else if (i.id == null) c.says?.let { "Magic Lantern $it" } ?: i.name else i.name }

@Composable private fun LanternTile(s: UiState, a: Actions, way: Way) {
    val c = s.card!!; val idle = s.busy == null
    if (!c.lantern) {
        s.again?.let { p -> Sheet { Column(Modifier.padding(16.dp)) {
            Strong("Your setup is on this phone"); Small("${p.name}, for ${the(Cameras.byId(p.camera))}. " + listOf(modules(p), if (p.own.keys.any { it.startsWith("ML/SETTINGS/", true) }) "with your settings" else "").filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "Nothing is written before you have seen the plan" } + ".", Modifier.padding(top = 2.dp, bottom = 12.dp))
            if (s.roll?.new.isNullOrEmpty()) Big("Put it on this card", Modifier.fillMaxWidth(), enabled = idle) { a.pick(p.id); way.open(Page.PLAN) } else Outline("Put it on this card", Modifier.fillMaxWidth()) { if (idle) { a.pick(p.id); way.open(Page.PLAN) } }
        }
            if (s.others.isNotEmpty()) { Divider(); s.others.forEach { o -> RowItem(Sign.BUNDLE, o.name, "From another card of this camera", end = Sign.NEXT) { if (idle) { a.pick(o.id); way.open(Page.PLAN) } } } }
        } }
        val go = { if (s.guide == null) a.guide(Guide(s.camera?.id?.takeIf { s.named != null } ?: s.mine?.id)); way.open(Page.GUIDE) }
        Sheet { RowItem(Sign.LAMP, if (s.guide != null) "Go on with your setup" else if (s.again != null) "Set up something else" else "Set up Magic Lantern", if (s.guide != null) "Step ${s.guide.number} of ${s.guide.stops.size}: ${s.guide.at.title.replaceFirstChar { it.lowercase() }}" else "It isn't on this card. Photos stay") { go() } }
        return
    }
    Sheet {
        RowItem(Sign.LAMP, program(c), listOfNotNull(build(s).removePrefix("Magic Lantern").trim(',', ' ').takeIf { it.isNotEmpty() && it != program(c) }, s.named?.takeIf { it !== Cameras.PRACTICE }?.name, if (c.starts) "bootable" else "not bootable").joinToString(", "), if (c.starts && c.installed != null) paint.good else paint.care) { way.open(Page.LANTERN) }
        if (!c.starts) { Divider(16); Column(Modifier.padding(16.dp)) { Small("The camera ignores what is on this card, because the card isn't marked as bootable."); Outline("Make it bootable", Modifier.fillMaxWidth().padding(top = 10.dp)) { if (idle) a.starts(true) } } }
        if (c.installed != null && c.installed.modules > 0) { Divider(); RowItem(Sign.MODULES, "Modules", "${c.installed.on} of ${c.installed.modules} on") { a.openModules(); way.open(Page.MODULES) } }
        if (s.hunt != null) { Divider(); RowItem(Sign.SEARCH, "Find the bad module", huntLine(s.hunt), paint.care) { a.openModules(); way.open(Page.HUNT) } }
        if (c.filmback) {
            Divider(); RowItem(Sign.FILM, "Films", "Add, sort, or make your own") { a.openFilms(); way.open(Page.FILMS) }
            if (s.named?.id in FILMY) { Divider(); s.newer?.let { p -> RowItem(Sign.KEEP, "Update Filmback to ${p.release}", "The card has ${c.release ?: "an earlier one"}", paint.care) { way.open(Page.BUILD, p.id) } } ?: RowItem(Sign.KEEP, "Look for a Filmback update", "The card has ${c.release ?: "an earlier one"}. Asks GitHub") { way.open(Page.GET) } }
        }
        s.before?.let { p -> Divider(); RowItem(Sign.UNDO, "Go back to the one from before", "${p.name}, with its settings") { if (idle) { a.goBack(); way.open(Page.PLAN) } } }
        if (c.installer && "5D" in s.ran) { Divider(); RowItem(Sign.REMOVE, "Take the installer off", "It has done its work. Run again, it would turn the camera's boot flag off", paint.care) { if (idle) a.installerDone() } }
        if (s.guide != null) { Divider(); RowItem(Sign.CAMERA, "Go on with your setup", "Step ${s.guide.number} of ${s.guide.stops.size}: ${s.guide.at.title.replaceFirstChar { it.lowercase() }}") { way.open(Page.GUIDE) } }
    }
}

@Composable private fun MoreTile(s: UiState, a: Actions, way: Way) = Sheet {
    var ask by remember { mutableStateOf(false) }
    s.undo?.takeIf { s.done == null }?.let { u ->
        if (ask) Sure("Put the card back as it was before? This works as long as the camera hasn't written to it since.", "Undo it", press = { ask = false; a.undo() }) { ask = false }
        else RowItem(Sign.UNDO, "Undo the last change", "${u.replaceFirstChar { it.uppercase() }}${if (s.undone > 0) ", " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(s.undone)) else ""}", end = Sign.DOWN) { if (s.busy == null) ask = true }
        Divider()
    }
    RowItem(Sign.MORE, "More", "${size(s.card!!.free)} free. Recover, repair, test, logs") { way.open(Page.CARD) } }

/** Everything that isn't needed every day, and that nobody is asked to do. */
@Composable internal fun OthersPage(s: UiState, a: Actions, way: Way) = Sub("More", way::back) {
    val c = s.card ?: return@Sub
    Group("Photos")
    Sheet {
        RowItem(Sign.SEARCH, "Recover deleted photos", "Searches the card and copies what it finds to the phone") { way.open(Page.RECOVER) }
        if (s.photos != null) { Divider(); RowItem(Sign.KEEP, "Fresh start for this card", "Photos safe, format in the camera, then your setup goes back on") { way.open(Page.FRESH) } }
    }
    Group("The card")
    Sheet {
        RowItem(Sign.SPEED, "Test the card", "Bad places, speed, real size. Only reads") { way.open(Page.TEST) }; Divider()
        RowItem(Sign.FIX, "Check and repair", "If a camera or a computer has trouble with it") { way.open(Page.FIX) }
    }
    Group("For debugging")
    Sheet {
        LogsRow(s, way); Divider()
        if (c.lantern) { RowItem(Sign.DOCTOR, "It doesn't start", "The app looks for the reason") { way.open(Page.START) }; Divider() }
        RowItem(Sign.LOG, "The app's own log", "What it did with this card") { way.open(Page.LOG) }
    }
    Group("About this card")
    Sheet {
        Line("Size", size(c.bytes)); Line("Free", size(c.free)); Line("Format", "${c.kind}, ${c.clusterBytes / 1024} KB clusters"); Line("Bootable", if (c.starts) "Yes" else "No")
        if (s.named != null) Line("Newest photo from", c.model?.removePrefix("Canon ")?.replaceFirstChar { it.uppercase() } ?: "Not known"); c.firmware?.let { Line("Camera's firmware", it.removePrefix("Firmware Version ")) }; Line("Reader", s.readerName.ifEmpty { "Not known" })
        if (c.loose.isNotEmpty()) Line("Other files", if (c.loose.size >= 500) "500 or more" else "${c.loose.size}")
    }
}

/** How a card gets to the phone, with a picture of it. */
@Composable internal fun ConnectPage(s: UiState, a: Actions, way: Way) = Sub("Connect a card reader", way::back) {
    LaunchedEffect(s.reader) { if (s.reader != ReaderState.NONE) way.tab(Tab.CARD) }
    Reader(s)
    Small("This page closes as soon as a reader is there.", Modifier.padding(4.dp, 12.dp))
}
@Composable internal fun Reader(s: UiState) {
    Stage(Show.PLUG, Act.IDLE, "", Modifier.fillMaxWidth().height(230.dp), "A card reader below a phone")
    Spacer(Modifier.height(16.dp))
    if (!s.possible) Care("Not with this phone", "It can't talk to USB devices. Another phone or a tablet can.")
    Sheet {
        Step(1, "Plug the reader into the phone", "A USB-C reader for SD cards, or for CompactFlash if your camera takes those. The phone's own card slot can't be used."); Divider(60)
        Step(2, "Allow it", "Android asks once if this app may use the reader. Tap OK."); Divider(60)
        Step(3, "Put the card in", "If Android offers to set up or format it, tap Cancel. That would erase the photos.")
    }
}

// ---------------------------------------------------------------- Magic Lantern on this card

@Composable internal fun LanternPage(s: UiState, a: Actions, way: Way) = Sub("On this card", way::back) {
    val c = s.card ?: return@Sub
    val on = c.installed; val idle = s.busy == null
    var sure by remember { mutableStateOf(false) }
    var keep by remember { mutableStateOf(true) }
    var naming by remember { mutableStateOf(false) }
    var mark by remember { mutableStateOf(false) }
    if (!c.lantern) { Body("Magic Lantern isn't on this card."); return@Sub }
    Sheet {
        Line("Build", build(s), on != null)
        s.named?.let { Line("Camera", it.name) }
        if (c.filmback) c.release?.let { Line("Filmback", it) }
        s.packs?.firstOrNull { it.id == on?.id }?.firmware?.let { Line("Made for firmware", it) }
        Divider(16)
        if (mark) Sure(if (c.starts) "Take the mark off that lets the camera start from this card? Magic Lantern, settings and photos stay." else "Mark the card, so that the camera starts Magic Lantern from it? A few letters are written at its beginning. Photos stay.", if (c.starts) "Take it off" else "Mark it", press = { mark = false; a.starts(!c.starts) }) { mark = false }
        else Option("Bootable", if (c.starts) "The camera starts it from this card" else "The camera ignores it, and starts as Canon made it", c.starts, idle) { mark = true }
    }
    if (on != null && on.id == null) Small("It wasn't put here by this app. The app leaves it as it is, unless you change the build.", Modifier.padding(4.dp, 8.dp))
    What("What does bootable mean?", "start", way, Modifier.padding(top = 4.dp))
    Spacer(Modifier.height(8.dp))
    Sheet {
        RowItem(Sign.LIBRARY, "Change the build", "Update, or put another one in its place. You see the plan first") { way.tab(Tab.LIBRARY) }
        s.before?.let { p -> Divider(); RowItem(Sign.UNDO, "Go back to the one from before", "${p.name}, with its settings") { if (idle) { a.goBack(); way.open(Page.PLAN) } } }
        Divider(); RowItem(Sign.CAMERA, "In the camera", if (s.camera?.id in s.ran) "How it starts from this card" else "Start it for the first time") { way.open(Page.COMPANION, if (s.camera?.id in s.ran || s.camera?.id == "R") "NEXT" else "FIRST") }
        Divider(); RowItem(Sign.DOCTOR, "It doesn't start", "The app looks for the reason") { way.open(Page.START) }
        Divider(); if (naming) SaveCard(s, a) { naming = false } else RowItem(Sign.BUNDLE, "Save it as a setup", "Build, modules and files, for this or another card", end = Sign.DOWN) { if (idle) naming = true }
        if (program(c) == "Filmback") { Divider(); FilmReport(s, a) }
    }
    SavedSettings(s, a, way)
    Group("The way back")
    Sheet {
        if (sure) Column {
            Option("Keep Magic Lantern's settings", "They stay in ML/SETTINGS, for the next time", keep) { keep = it }
            Sure("Magic Lantern's files go, and the card isn't bootable any more. Photos stay.", "Remove", "Don't remove", press = { sure = false; way.tab(Tab.CARD); a.uninstall(keep) }) { sure = false }
        } else RowItem(Sign.REMOVE, "Remove from this card", "The camera starts from it as Canon made it", danger = true, end = Sign.DOWN) { if (idle) sure = true }
        Divider(); RowItem(Sign.CAMERA, "Turn off the camera's boot flag", if (s.camera?.id == "R") "Rarely needed. Remove Magic Lantern first, or use another card" else "Rarely needed. If you want it, do it before you remove this") { if (s.camera?.id == "R") way.open(Page.SWITCH) else way.open(Page.COMPANION, "OFF") }
    }
}

/** Magic Lantern's settings, kept on the phone. */
@Composable private fun SavedSettings(s: UiState, a: Actions, way: Way) {
    var naming by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    var gone by remember { mutableStateOf(false) }
    val on = s.card?.installed != null; val idle = s.busy == null && s.shelving == null
    val day = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
    Group("Its settings, saved on this phone")
    Sheet {
        for (b in s.backups.sortedByDescending { it.time }) {
            val fits = s.camera == null || b.camera == s.camera.id
            RowItem(Sign.KEEP, b.name, "${name(b.camera)}, ${day.format(java.util.Date(b.time))}", end = if (open == b.id) Sign.UP else Sign.DOWN) { open = if (open == b.id) null else b.id; gone = false }
            if (open == b.id) {
                if (gone) Sure("Delete “${b.name}” from this phone? The settings on cards stay.", "Delete", press = { open = null; a.deleteSettings(b.id) }) { gone = false }
                else Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                    Small(if (!fits) "These are for ${the(Cameras.byId(b.camera))}. Settings of another camera can confuse Magic Lantern." else "They take the place of the ${if (b.files == 1) "settings" else "${b.files} settings files"} on the card. Everything else stays.")
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
                        Outline("Delete", Modifier.weight(1f)) { gone = true }
                        Big("Put on the card", Modifier.weight(1.4f), enabled = fits && on && idle) { open = null; a.restoreSettings(b.id) }
                    }
                }
            }
            Divider()
        }
        if (naming) Naming("Settings of ${day.format(java.util.Date())}", "Save", { naming = false; a.saveSettings(it) }) { naming = false }
        else RowItem(Sign.ADD, "Save the settings of this card", "Before you try something, or for a second card", end = Sign.DOWN) { if (idle) naming = true }
    }
    What("What is in the settings?", "settings", way, Modifier.padding(top = 4.dp))
}

@Composable internal fun SaveCard(s: UiState, a: Actions, close: () -> Unit) {
    var settings by rememberSaveable { mutableStateOf(true) }
    Column {
        Option("With Magic Lantern's settings", "Good for the same camera, not for another one", settings) { settings = it }
        Naming(s.card?.installed?.name?.let { "$it, from a card" } ?: "From a card", "Save", { close(); a.saveCard(it, settings) }, close)
    }
}
