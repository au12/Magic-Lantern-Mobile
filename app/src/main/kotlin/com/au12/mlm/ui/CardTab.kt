package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import androidx.compose.ui.platform.LocalDensity
import com.au12.mlm.core.Medium

/** What the camera starts: a bundle has a name of its own, and is Magic Lantern all the same. */
internal fun program(c: CardInfo) = if (c.filmback && (c.installed?.modules ?: 0) == 0) "Filmback" else "Magic Lantern"

private class Words(val title: String, val text: String, val button: String? = null, val press: () -> Unit = {}, val second: String? = null, val press2: () -> Unit = {}, val third: String? = null, val press3: () -> Unit = {}, val care: String? = null,
    /** A page that explains the words above, and how the way to it is called. */
    val what: String? = null, val topic: String = "")

/** About how long it takes to look at [bytes] without a file: one short read for each cluster. */
internal fun long(bytes: Long, c: CardInfo) = com.au12.mlm.core.Trace.time(maxOf(5, bytes / maxOf(4096, c.clusterBytes) * 17 / 10_000))
internal const val SOME = 10_000_000_000L

private fun words(s: UiState, a: Actions, way: Way, choose: () -> Unit): Words {
    val c = s.card
    val d = s.disk
    val rescue = { way.open(Page.PHOTOS); a.rescue() }
    val undo = if (s.undo != null) "Undo" else null
    val lock = if (d?.locked == true) "The card is locked, so nothing can be written to it. The small switch on its left side does that." else null
    return when {
        s.released -> Words("You can remove the card", "Everything is written. It can go back into the camera.", null, second = "Use it again", press2 = { a.check() })
        (!s.possible || s.reader == ReaderState.NONE) && !s.practice -> {
            val have = s.mine != null && s.packs.orEmpty().any { it.camera == s.mine.id }
            Words("Magic Lantern for your camera", "Focus peaking, raw video, time lapses and more, for the Canon you already have. It starts from the memory card.", if (s.mine == null) "Choose your camera" else if (have && s.possible) "Connect a card reader" else "Get a build for it", if (s.mine == null) choose else if (have && s.possible) ({ way.open(Page.CONNECT) }) else ({ way.open(Page.GET) }),
                care = if (s.possible) null else "This phone can't talk to a card reader. Another phone or a tablet can. Everything else works here, too.")
        }
        s.reader == ReaderState.ASKING -> Words("Allow the reader", "Tap OK in Android's question. The app then talks to the reader directly, and Android leaves the card alone.", null, second = "Ask again", press2 = { a.allowReader() })
        s.reader == ReaderState.REFUSED -> Words("The reader is not allowed", "Without it, the app can't reach the card.", "Allow the reader", { a.allowReader() })
        s.reader == ReaderState.STUCK -> Words("The reader has stopped answering", "Unplug it, wait a few seconds, and plug it in again. If it happens again, try another reader, and send the report.", "Try again", { a.allowReader() }, "Send the report", { way.open(Page.REPORT) })
        d == null -> Words("Insert the card", "Into the reader. If Android offers to set up or format it, tap Cancel.")
        s.unfinished -> Words("A write was interrupted", "The card was removed while the app was writing. The phone has both the old and the new content, so nothing is lost.", "Finish writing", { a.finish(true) }, "Roll back", { a.finish(false) }, care = lock)
        s.trouble != null -> Words("It did not work", s.trouble.trimEnd('.') + ".", "Check again", { a.check() }, "Send the report", { way.open(Page.REPORT) }, "Search the card for photos", rescue)
        c == null -> Words("${size(d.bytes)} card connected", "Nothing has been read or changed yet.", if (s.depth == Depth.FULL) "Check and search the card" else "Check card", { a.check() }, if (s.practice) "Leave practice" else "Take the card out", { a.eject() },
            care = lock ?: if (s.mounted) "Android had a card or disk open when the reader was plugged in. If it shows a notification with Eject, tap that first." else null)
        c.findings.any { it.id == "other" } -> c.findings.first { it.id == "other" }.let { Words("Formatted by a computer".takeIf { _ -> "computer" in it.what } ?: "A card that is too small", it.what.trimEnd('.') + ". " + it.fix.trimEnd('.') + ".", "Search for photos", rescue, "Take the card out", { a.eject() }) }
        c.adopted -> Words("Formatted by Android", "A phone has made this card its own encrypted storage. The photos from before can't be repaired. A search may still find some.", "Search for photos", rescue)
        !c.readable -> Words(if (c.empty) "The card is empty" else "No file system found", if (c.empty) "Nothing is written at its beginning, as on a new card. If photos were on it, search for them before you format it in the camera." else "Too much of it is gone for a repair. The photos may still be there.", "Search for photos", rescue)
        c.strange -> Words("Nothing on it was recognized", "Much of the card is in use, but the app can't make out one photo or folder. It must be wrong about the card, so it won't write to it. The search goes through every sector and copies what it finds to the phone.", "Search for photos", rescue, "Send the report", { way.open(Page.REPORT) }, care = "Don't take photos on this card and don't format it.")
        c.findings.any { it.id == "two" } -> Words("Older photos lie out of sight", "There are two sets of folders on this card, and the camera sees only the newer one. The search copies the photos of both to the phone. Then format the card in the camera, and install again.", "Search for photos", rescue, "Go on without them", { way.open(Page.FIX) }, care = "Don't take photos on this card yet.")
        c.incomplete -> Words("Check incomplete", "A part of the card's own lists can't be read, so nothing will be written to it. This can be the reader, dirty contacts, or a failing card.", "Check again", { a.check() }, "Copy the photos first", { a.openPhotos(); way.open(Page.PHOTOS) })
        c.needsSearch -> Words("The map of used space is wrong", "${count(c.photos, "photo")} are in their folders. ${size(c.unseen)} belong to no file and may hold lost photos, so they have to be searched before the camera writes there.",
            "Search everything, about ${long(c.unseen, c)}", { a.search(com.au12.mlm.core.Wish.ALL) }, if (c.unseen > SOME * 3 / 2) "Free 10 GB first, about ${long(SOME, c)}" else null, { a.search(SOME) }, "Copy the photos first", { a.openPhotos(); way.open(Page.PHOTOS) },
            care = if (s.battery < 30) "The phone's battery is at ${s.battery} %. The reader is in the port, so it can't charge meanwhile." else "Don't take photos on this card yet.")
        s.done != null && s.justSet && c.installed != null -> Words("${program(c)} is on the card", "Written, read back and compared. " + if (s.camera?.id in s.ran) "The camera is ready for it." else "One thing is left to do, once, in ${the(s.named)}.", "Next: in the camera", { way.open(Page.FINISH) }, if (s.practice) "Leave practice" else "Take the card out", { a.eject() }, undo, { a.undo() })
        s.done != null -> Words(s.done, "Read again after writing. ${count(c.photos, "photo")}, no problems." + if (c.unseen > 0) " ${size(c.unseen)} stay reserved until they are searched." else "", if (s.practice) "Leave practice" else "Take the card out", { a.eject() }, undo, { a.undo() })
        c.formatted && !s.wish.deleted -> Words("The card looks formatted", "Its folders hold no photos, but ${if (c.older > 40) "many" else "at least ${c.older}"} older ones are still in the free space. Android or a camera may have formatted it. The app can find them and put them back into a folder.",
            "Find them, up to ${long(c.free, c)}", { a.bringBack() }, "Leave them, go on", { way.open(Page.FIX) }, "Copy them to the phone instead", rescue, care = lock ?: "Don't take photos on this card yet.")
        c.off -> Words("${program(c)} is switched off", "Everything is on the card, but its boot flag isn't set. So the camera starts as if nothing was there.", "Set the boot flag", { a.starts(true) }, if (s.practice) "Leave practice" else "Take the card out", { a.eject() }, care = lock, what = "What is the boot flag?", topic = "start")
        c.fresh -> Words("Ready for Magic Lantern", "The card is in order. ${if (c.photos > 0) "Its photos stay where they are, and the" else "The"} camera itself isn't changed.", "Put Magic Lantern on it", { way.open(Page.PICK) },
            if (s.practice) "Leave practice" else "Take the card out", { a.eject() }, care = lock, what = "What is Magic Lantern?", topic = "what")
        c.issues.isNotEmpty() -> (c.issues.all { Part.of(it) == Part.INSTALL || Part.of(it) == Part.FLAG }).let { only -> Words(if (only) "Magic Lantern isn't whole" else "This card needs a repair",
            count(c.issues.size, "problem") + " found. " + (if (only) "The app can put back what is missing. " else if (c.photos > 0) "${count(c.photos, "photo")} ${if (c.photos == 1) "is" else "are"} there. " else "") + "Nothing has been written yet.", if (only) "Review what is missing" else "Review the repair", { way.open(Page.FIX) }, if (s.practice) "Leave practice" else "Take the card out", { a.eject() }, care = lock) }
        !c.lantern -> Words("No problems found", "Magic Lantern isn't on this card.", if (s.practice) "Leave practice" else "Take the card out", { a.eject() })
        else -> Words("${program(c)} is ready", "Put the card in ${the(s.named)} and switch it on.", if (s.practice) "Leave practice" else "Take the card out", { a.eject() },
            "First steps", { way.open(Page.TOPIC, if (program(c) == "Filmback") "film" else "first") }, "It doesn't start?", { way.open(Page.START) })
    }
}

@Composable fun Home(s: UiState, a: Actions, way: Way) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val open = rememberSaveable { mutableStateOf(false) }
    val w = words(s, a, way) { open.value = true }
    val show = when { s.released -> Show.BYE; s.disk != null -> Show.CARD; s.reader == ReaderState.EMPTY -> Show.INSERT; (!s.possible || s.reader == ReaderState.NONE) && !s.practice -> Show.ALONE; else -> Show.PLUG }
    val stage: @Composable (Modifier) -> Unit = { m -> Stage(show, if (s.reader == ReaderState.STUCK) Act.STOP else if (show == Show.ALONE) Act.LOOK else if (s.practice && s.disk == null) Act.IDLE else act(s), label(s), m, picture(s, show)) }
    val large = LocalDensity.current.fontScale
    val choosing = open.value && (!s.possible || s.reader == ReaderState.NONE) && !s.practice
    if (maxWidth > 640.dp && maxWidth > maxHeight) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        stage(Modifier.weight(0.9f).fillMaxHeight().padding(28.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            HomeTop(s, a, way)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp), Arrangement.Center, Alignment.CenterHorizontally) { HomeWords(s, a, w, way, open, !choosing, choosing) }
        }
    } else {
        // on a small phone, or with large letters, the picture gives way first, and then the page scrolls
        val high = maxHeight
        val scroll = choosing || maxHeight < 700.dp * large
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            HomeTop(s, a, way)
            Column(Modifier.weight(1f).then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!choosing || high > 760.dp) stage(if (scroll) Modifier.fillMaxWidth().padding(top = 12.dp).height(if (large > 1.3f) 150.dp else 176.dp) else Modifier.fillMaxWidth().weight(1f).padding(top = 2.dp))
                Spacer(Modifier.height(10.dp))
                HomeWords(s, a, w, way, open, !scroll, choosing)
                Spacer(Modifier.height(14.dp))
            }
            // the next step is always in sight
            if (scroll && !choosing && w.button != null && s.busy == null) Big(w.button, Modifier.padding(horizontal = 20.dp, vertical = 10.dp).widthIn(max = 460.dp).fillMaxWidth(), onClick = w.press)
        }
    }
}

/** What the picture shows, for whoever hears the page. */
private fun picture(s: UiState, show: Show) = when (show) { Show.ALONE -> "A lantern shines through an aperture"; Show.PLUG -> "A card reader below a phone"; Show.INSERT -> "A card below the reader"; else -> when (s.mood) { Mood.PROBLEMS -> "Card with problems"; Mood.UNREADABLE -> "Card that can't be read"; Mood.READY, Mood.VERIFIED -> "Card in order"; else -> "Card, seen in a lantern's light" } }

/** Some cameras take CompactFlash. */
internal fun label(s: UiState) = (if (s.camera?.medium == Medium.CF) "CF " else "") + (s.disk?.let { size(it.bytes) } ?: "")

@Composable private fun HomeTop(s: UiState, a: Actions, way: Way) = Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 6.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
    if (s.practice) Row(Modifier.clip(RoundedCornerShape(8.dp)).background(paint.raised).clickable(onClickLabel = "Leave practice") { a.practice(false) }.heightIn(min = 40.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Small("Practice card, not a real one", color = paint.ink); Spacer(Modifier.width(8.dp)); SignIcon(Sign.REMOVE, paint.quiet, 13)
    } else Column { if (s.card != null && s.named != null) Strong(s.named!!.name); Text(if (s.card != null) "${size(s.card.bytes)} card" else "Magic Lantern Mobile", color = paint.quiet, fontWeight = FontWeight.SemiBold, fontSize = if (s.named != null && s.card != null) 14.sp else 16.sp, lineHeight = 18.sp) }
    Spacer(Modifier.weight(1f))
    if (s.logged > 0) Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { way.open(Page.LOG) }.heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SignIcon(Sign.LOG, paint.ink, 20); Text("Log", Modifier.padding(start = 7.dp), color = paint.ink, fontWeight = FontWeight.SemiBold)
    }
}

@Composable private fun ColumnScope.HomeWords(s: UiState, a: Actions, w: Words, way: Way, open: MutableState<Boolean>, button: Boolean, choosing: Boolean) {
    val c = s.card
    Title(w.title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, 30, true)
    if (!choosing) {
        Spacer(Modifier.height(4.dp))
        // the warning first: on a small phone the rest may be below the edge
        if (w.care != null) Text(w.care, Modifier.widthIn(max = 440.dp).padding(bottom = 6.dp), color = paint.care, textAlign = TextAlign.Center, fontSize = 15.sp)
        Text(w.text, Modifier.widthIn(max = 440.dp), color = paint.quiet, textAlign = TextAlign.Center)
        if (w.what != null) What(w.what, w.topic, way)
    }
    val idle = s.busy == null
    val rows = Modifier.widthIn(max = 460.dp).padding(top = 14.dp)
    if ((!s.possible || s.reader == ReaderState.NONE) && !s.practice) {
        CameraField(s.mine, modifier = rows, open = open) { a.camera(it) }
        if (!open.value) Sheet(Modifier.widthIn(max = 460.dp).padding(top = 10.dp)) {
            if (s.mine == null) {
                RowItem(Sign.BOOK, "How it works", "What Magic Lantern is, and what it can do") { way.open(Page.TOPIC, "what") }
                if (s.possible) { Divider(); RowItem(Sign.PLUG, "Connect a card reader", "To look at a card, or to repair one") { way.open(Page.CONNECT) } }
            } else if (w.button == "Connect a card reader" || !s.possible) RowItem(Sign.LIBRARY, "Library", "What can go on a card") { way.tab(Tab.LIBRARY) }
            else RowItem(Sign.PLUG, "Connect a card reader", "To look at a card, or to repair one") { way.open(Page.CONNECT) }
            Divider()
            RowItem(Sign.PLAY, "Try it with a practice card", "Everything works, and nothing is real") { a.practice(true) }
        }
    }
    if (s.disk != null && c == null && idle && !s.unfinished && !s.released && s.trouble == null) Sheet(rows) {
        RowItem(Sign.SEARCH, "Options", listOf(if (s.depth == Depth.FULL) "Full search" else "Quick check", if (s.pick == NONE) "the file system only" else "Magic Lantern, too").joinToString(", ")) { way.open(Page.OPTIONS) }; Divider()
        RowItem(Sign.PHOTOS, "Photos", "Can be copied before a check, too") { a.openPhotos(); way.open(Page.PHOTOS) }; Divider()
        LogsRow(s, way)
    }
    if (c?.readable == true && idle && !s.unfinished && !s.released && s.trouble == null) Sheet(rows) {
        val broken = c.issues.any { Part.of(it) == Part.FILES || Part.of(it) == Part.RESTORE } || c.incomplete || c.needsSearch
        if (!c.incomplete && !c.needsSearch) {
            if (s.hunt != null && c.sound) { RowItem(Sign.SEARCH, "Finding the bad module", huntLine(s.hunt), paint.care) { a.openModules(); way.open(Page.HUNT) }; Divider() }
            val it = c.installed
            RowItem(Sign.LAMP, it?.name ?: "Magic Lantern", if (it == null && !c.lantern) "Not on this card" else if (it == null) "Not whole" else if (c.issues.any { f -> Part.of(f) == Part.INSTALL }) "Files are missing or damaged" else listOfNotNull(s.named?.let { m -> "For ${the(m)}" }, if (c.starts) "starts" else "boot flag not set").joinToString(", "),
                if (it == null && !c.lantern) null else if (it != null && c.starts && c.issues.none { f -> Part.of(f) == Part.INSTALL }) paint.good else paint.care) { way.open(Page.LANTERN) }
            Divider()
            if (it != null && it.modules > 0) { RowItem(Sign.MODULES, "Modules", if (c.sound) "${it.on} of ${it.modules} on" else "${it.on} of ${it.modules} on. Repair the card first to change them") { if (c.sound) { a.openModules(); way.open(Page.MODULES) } else way.open(Page.FIX) }; Divider() }
        }
        RowItem(Sign.PHOTOS, "Photos", photos(s, c)) { a.openPhotos(); way.open(Page.PHOTOS) }; Divider()
        val new = s.photos.orEmpty().filter { !it.copied }
        if (new.isNotEmpty() && new.size < s.photos!!.size) { RowItem(Sign.KEEP, "Copy the ${count(new.size, "new photo")}", "To the phone, ${size(new.sumOf { it.size })}") { way.open(Page.PHOTOS); a.copy(new.map { it.path }) }; Divider() }
        if (c.filmback && c.sound) { RowItem(Sign.FILM, "Films", "Add, sort, or make your own") { a.openFilms(); way.open(Page.FILMS) }; Divider() }
        val more = if (broken) "" else if (c.unseen > 0) "${size(c.unseen)} not searched yet" else if (c.spare > 0) "${size(c.spare)} can be freed" else if (c.older > 0) "deleted photos can be put back" else "${size(c.free)} free"
        RowItem(Sign.DOCTOR, "Card health", if (c.incomplete) "Can't be read completely" else if (c.needsSearch) "Needs a search first" else if (broken) "Needs a repair" else "In order, $more", if (broken) paint.care else null) { way.open(Page.CARD) }
    }
    Spacer(Modifier.height(16.dp))
    if (s.busy != null) Box(Modifier.heightIn(min = 54.dp), Alignment.Center) { Small(s.busy.title) }
    else {
        if (w.button != null && button) Big(w.button, Modifier.widthIn(max = 460.dp).fillMaxWidth(), onClick = w.press)
        // two short ones stand side by side
        if (w.second != null && w.third != null && w.second.length + w.third.length < 34 && LocalDensity.current.fontScale < 1.3f) Row(Modifier.padding(top = 2.dp)) { Quiet(w.second, onClick = w.press2); Quiet(w.third, color = paint.quiet, onClick = w.press3) }
        else {
            if (w.second != null) Quiet(w.second, Modifier.padding(top = 2.dp), paint.ink, w.press2)
            if (w.third != null) Quiet(w.third, Modifier, paint.quiet, w.press3)
        }
    }
}

private fun photos(s: UiState, c: CardInfo): String {
    val new = s.photos?.count { !it.copied }
    return if (c.photos == 0) "None" else "%,d".format(c.photos) + if (new == null) "" else if (new == 0) ", all on the phone" else ", $new not on the phone"
}

/** How a card gets to the phone, with a picture of it. */
@Composable internal fun ConnectPage(s: UiState, a: Actions, way: Way) = Sub("Connect a card reader", way::back) {
    LaunchedEffect(s.reader) { if (s.reader != ReaderState.NONE) way.tab(Tab.CARD) }
    Stage(Show.PLUG, Act.IDLE, "", Modifier.fillMaxWidth().height(230.dp), "A card reader below a phone")
    Spacer(Modifier.height(16.dp))
    if (!s.possible) Care("Not with this phone", "It can't talk to USB devices. Another phone or a tablet can.")
    Sheet {
        Step(1, "Plug the reader into the phone", "A USB-C reader for SD cards, or for CompactFlash if your camera takes those. The phone's own card slot can't be used."); Divider(60)
        Step(2, "Allow it", "Android asks once if this app may use the reader. Tap OK."); Divider(60)
        Step(3, "Put the card in", "If Android offers to set up or format it, tap Cancel. That would wipe the photos.")
    }
    Small("This page closes as soon as a reader is there.", Modifier.padding(4.dp, 12.dp))
}

// ---------------------------------------------------------------- what is checked

@Composable internal fun OptionsPage(s: UiState, a: Actions, way: Way) = Sub("Options", way::back, foot = { Big(if (s.depth == Depth.FULL) "Check and search the card" else "Check card", Modifier.fillMaxWidth(), enabled = s.busy == null) { way.back(); a.check() } }) {
    Body("Checking only reads. What was found is shown first, and nothing is written before you say so.")
    Group("How thorough")
    Sheet {
        Choice("Quick check", "Partition table, boot sectors, map of used space, every folder, every file's chain. Lost photos are looked for, but only for about 10 seconds", s.depth == Depth.QUICK) { a.depth(Depth.QUICK) }; Divider(56)
        Choice("Quick check and full search", "Also looks into all space that is used by no file, or that can't be trusted. On a damaged card up to 10 seconds per GB; on a healthy one it adds nothing", s.depth == Depth.FULL) { a.depth(Depth.FULL) }
    }
    Group("Camera")
    CameraField(s.chosen) { a.camera(it) }
    Small("If the card turns out to be from another one, the app goes by the card.", Modifier.padding(4.dp, 8.dp))
    Group("Magic Lantern")
    Sheet {
        val repair = s.pick == NONE
        Option("Check it, too", if (repair) "Only the file system is looked after" else "What is on the card is compared with the library", !repair) { a.pick(if (it) null else NONE) }
    }
}

// ---------------------------------------------------------------- the file system

@Composable internal fun CardPage(s: UiState, a: Actions, way: Way) = Sub("Card health", way::back) {
    val c = s.card ?: return@Sub
    Sheet {
        Line("Size", size(c.bytes)); Line("Free", size(c.free)); Line("Format", if (c.kind.isEmpty()) "Not known" else "${c.kind}, ${c.clusterBytes / 1024} KB clusters"); Line("Photos", "%,d".format(c.photos)); Line("Other files", "%,d".format(c.files - c.photos))
        if (s.named != null) Line("Newest photo from", c.model?.removePrefix("Canon ")?.replaceFirstChar { it.uppercase() } ?: "Not known"); c.firmware?.let { Line("Camera's firmware", it.removePrefix("Firmware Version ")) }; Line("Reader", s.readerName.ifEmpty { "Not known" })
    }
    Group("What can be done")
    Sheet {
        RowItem(Sign.FIX, "Review", if (c.issues.isEmpty()) "No problems. What else can be repaired or freed" else "${count(c.issues.size, "problem")} found") { way.open(Page.FIX) }; Divider()
        RowItem(Sign.SPEED, "Test the card", "Places that can't be read, its speed, its real size. Only reads") { way.open(Page.TEST) }; Divider()
        RowItem(Sign.SEARCH, "Check it again", "Only reads") { way.tab(Tab.CARD); a.check() }; Divider()
        RowItem(Sign.PHOTOS, "Search for deleted photos", "Reads the whole card, and copies what it finds to the phone") { way.open(Page.PHOTOS); a.rescue() }
        if (s.undo != null) { Divider(); RowItem(Sign.UNDO, "Undo the last change", s.undo.replaceFirstChar { it.uppercase() }) { way.tab(Tab.CARD); a.undo() } }
    }
}

// ---------------------------------------------------------------- Magic Lantern on this card

@Composable internal fun LanternPage(s: UiState, a: Actions, way: Way) = Sub("On this card", way::back) {
    val c = s.card ?: return@Sub
    val on = c.installed
    var sure by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    if (on == null && !c.lantern) Body("Magic Lantern isn't on this card.")
    else Sheet {
        Line("Installed", on?.name ?: "Not whole", on != null && c.issues.none { Part.of(it) == Part.INSTALL })
        s.named?.let { Line("Camera", it.name) }
        if (c.filmback) c.release?.let { Line("Filmback", it) }
        s.packs?.firstOrNull { it.id == on?.id }?.firmware?.let { Line("Made for firmware", it) }
        if (on != null && on.id == null) Small("It wasn't installed by this app, so the app leaves it as it is.", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
    }
    if (c.lantern && !c.starts) What("What is the boot flag?", "start", way, Modifier.padding(top = 4.dp)) else What("What are builds and bundles?", "builds", way, Modifier.padding(top = 4.dp))
    Spacer(Modifier.height(8.dp))
    Sheet {
        RowItem(Sign.LIBRARY, if (on == null) "Put Magic Lantern on it" else "Replace it", "Choose from the library. You see the plan first") { way.open(Page.PICK) }
        if (c.lantern) {
            Divider(16)
            Option("Boot flag", if (c.starts) "Set. The camera starts from this card" else "Not set. The camera ignores what is on the card", c.starts, s.busy == null) { a.starts(it) }
        }
        if (on != null) {
            Divider(); RowItem(Sign.CAMERA, "In the camera", if (s.camera?.id in s.ran) "It has started from a card before" else "What to do there, once") { way.open(Page.FINISH) }
            Divider(); RowItem(Sign.DOCTOR, "It doesn't start", "The app looks for the reason") { way.open(Page.START) }
            Divider(); LogsRow(s, way)
            if (c.filmback && c.sound) {
                s.newer?.let { p -> Divider(); RowItem(Sign.FILM, "Update Filmback", "${p.release} is in the library. The card has ${c.release ?: "an earlier one"}", paint.care) { way.open(Page.BUILD, p.id) } }
                if (s.newer == null && s.named?.id in FILMY) { Divider(); RowItem(Sign.FILM, "Look for a newer Filmback", (c.release ?: "An earlier one") + " is on the card") { way.open(Page.GET) } }
                Divider(); RowItem(Sign.FILM, "Films", "Add, sort, or make your own") { a.openFilms(); way.open(Page.FILMS) }
            }
            Divider(); if (naming) SaveCard(s, a) { naming = false } else RowItem(Sign.BUNDLE, "Save it in the library", "As a bundle, for this or another card", end = Sign.DOWN) { naming = true }
            if (program(c) == "Filmback") { Divider(); FilmReport(s, a) }
        }
        if (c.lantern) {
            Divider()
            if (sure) Sure("Magic Lantern's files and the boot flag are taken away. Photos stay, and so do your settings.", "Remove", press = { sure = false; way.tab(Tab.CARD); a.uninstall(true) }) { sure = false }
            else RowItem(Sign.REMOVE, "Take it off the card", "The camera starts as it always did", danger = true, end = Sign.DOWN) { sure = true }
        }
    }
    warnings(s).forEach { Spacer(Modifier.height(16.dp)); Care(it.title, it.text, it.stop) }
    if (on != null || s.backups.isNotEmpty()) SavedSettings(s, a, way)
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
                    Small(if (!fits) "These are for ${the(com.au12.mlm.core.Cameras.byId(b.camera))}. Settings of another camera can confuse Magic Lantern." else if (!on) "Put Magic Lantern on the card first." else "They take the place of the ${if (b.files == 1) "settings" else "${b.files} settings files"} on the card. Everything else stays.")
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
                        Outline("Delete", Modifier.weight(1f)) { gone = true }
                        Big("Put on the card", Modifier.weight(1.4f), enabled = fits && on && idle) { open = null; a.restoreSettings(b.id) }
                    }
                }
            }
            Divider()
        }
        if (naming) Naming("Settings of ${day.format(java.util.Date())}", "Save", { naming = false; a.saveSettings(it) }) { naming = false }
        else if (on) RowItem(Sign.ADD, "Save the settings of this card", "Before you try something, or for a second card", end = Sign.DOWN) { if (idle) naming = true }
        else Small("Put Magic Lantern on the card to use them.", Modifier.padding(16.dp))
    }
    What("What is in the settings?", "settings", way, Modifier.padding(top = 4.dp))
}

@Composable internal fun SaveCard(s: UiState, a: Actions, close: () -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    Column {
        Option("With Magic Lantern's settings", "Good for the same camera, not for another one", settings) { settings = it }
        Naming(s.card?.installed?.name?.let { "$it, from a card" } ?: "From a card", "Save", { close(); a.saveCard(it, settings) }, close)
    }
}
