package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.au12.mlm.*

/** The title of one of the three pages, with the way to the settings. */
@Composable internal fun Headline(text: String, way: Way) = Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Title(text, Modifier.weight(1f).semantics { heading() }, 28); Gear(way) }

/** One short list, and each line says how things stand. */
@Composable internal fun MorePage(s: UiState, a: Actions, way: Way) = Sub("Settings", way::back) {
    Group("Your camera")
    CameraField(if (s.practice) s.camera else s.mine) { a.camera(it) }
    if (s.mine != null && !s.practice) { Spacer(Modifier.height(10.dp)); Sheet { Option("Magic Lantern has run in it", "Then its boot flag is on", s.mine.id in s.ran) { a.ran(s.mine, it) } } }
    Group("Copying photos")
    Sheet { Option("Read large clips twice", "Finds a reader that makes mistakes, and takes twice as long. Photos are always read twice", s.twice) { a.twice(it) } }
    Group("This app")
    Sheet {
        val on = s.reader != ReaderState.NONE && !s.practice
        RowItem(Sign.PLUG, "Card reader", if (!s.possible) "This phone can't talk to one" else if (on) s.readerName.ifEmpty { "Connected" } else "Not connected", if (on) paint.good else null) { if (on) way.tab(Tab.CARD) else way.open(Page.CONNECT) }; Divider()
        RowItem(Sign.PLAY, "Practice card", if (s.practice) "Leave it" else "A card that isn't real, to try everything") { way.tab(Tab.CARD); a.practice(!s.practice) }; Divider()
        RowItem(Sign.REPORT, "Send a report", if (s.detailed) "Every command is being recorded" else "What the app found and did, without anything personal", if (s.detailed) paint.care else null) { way.open(Page.REPORT) }; Divider()
        RowItem(Sign.LAMP, "About", "Version ${BuildConfig.VERSION_NAME}, and who made what") { way.open(Page.ABOUT) }
    }
}

/** What Filmback has written down for its maker. */
@Composable internal fun FilmReport(s: UiState, a: Actions) = RowItem(Sign.REPORT, "Send Filmback's report", if (s.card?.report == true) "It is on the card" else "Not written yet. In the camera: Settings, Help and report") { a.shareFilmback() }

@Composable internal fun AboutPage(a: Actions, back: () -> Unit) = Sub("About", back) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Stage(Show.CARD, Act.SIGN, "ML", Modifier.fillMaxWidth().height(220.dp), "The app's sign: a lantern that shines on a card")
        Title("Magic Lantern Mobile", Modifier.padding(top = 14.dp), 26, true)
        Body("Version ${BuildConfig.VERSION_NAME}")
    }
    Spacer(Modifier.height(18.dp))
    Sheet {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Body("Puts Magic Lantern on a camera's cards, looks after it, and repairs cards. No accounts, no ads. It uses the internet only when you tap to get a build, and only at Magic Lantern's own page and on GitHub.", color = paint.ink)
            Body("Not made by Canon and not by the Magic Lantern team, and neither can help with it. Magic Lantern isn't approved by Canon, and you use it at your own risk.", color = paint.ink)
        }
    }
    Group("Made by others")
    Sheet {
        RowItem(Sign.LAMP, "Magic Lantern", "By its team and many helpers. GPL. magiclantern.fm", end = Sign.OUT) { a.link("https://www.magiclantern.fm") }; Divider()
        RowItem(Sign.FILM, "Filmback", "An optional module for some cameras. GPL, films CC BY-SA", end = Sign.OUT) { a.link("https://github.com/au12/Filmback") }
    }
    Group("This app")
    Sheet { RowItem(Sign.FILE, "Source and help", "Free software, GPL 3. github.com/au12", end = Sign.OUT) { a.link("https://github.com/au12/Magic-Lantern-Mobile") } }
}

/** The EOS R's boot flag, at any time: which firmware, on, and off. */
@Composable internal fun SwitchPage(s: UiState, a: Actions, way: Way) = Sub("The camera's boot flag", way::back) {
    val c = s.card; val idle = s.busy == null; val fit = c != null && c.kind == "FAT32" && !c.lantern && !c.locked
    Body("The EOS R turns its boot flag on and off with a script of two lines, which it runs from a card. The app writes that script. The camera does the rest.", Modifier.padding(bottom = 12.dp))
    if (!fit) Care(if (c == null) "Put a card in the reader" else "This card can't be used for it", if (c?.lantern == true) "Magic Lantern is on it. Take another card of 32 GB or less, or remove Magic Lantern from this one first." else if (c?.locked == true) "It is locked by the small switch on its side." else "One of 32 GB or less, formatted in the camera, without Magic Lantern on it.")
    c?.firmware?.takeIf { "build" in it }?.let { Sheet { Line("Firmware, from this card", it, "7.3.9" in it) }; Spacer(Modifier.height(12.dp)) }
    Group("1. On the phone")
    Sheet {
        for ((i, x) in listOf(Triple(com.au12.mlm.core.Scripts.Job.INFO, "Look at the firmware", "Changes nothing. The camera writes down its build, and this page shows it. It has to be 7.3.9"), Triple(com.au12.mlm.core.Scripts.Job.ON, "Turn the boot flag on", "It stays on until it is turned off the same way"), Triple(com.au12.mlm.core.Scripts.Job.OFF, "Turn the boot flag off", "The camera is as it came from the shop, and ignores Magic Lantern")).withIndex()) {
            if (i > 0) Divider(56); Choice(x.second, if (c?.script == x.first) "The script is on the card" else x.third, c?.script == x.first) { if (fit && idle) a.script(x.first) }
        }
    }
    Group("2. In the camera")
    Steps(com.au12.mlm.core.InCamera.steps(com.au12.mlm.core.InCamera.Part.SCRIPT, com.au12.mlm.core.Cameras.byId("R")))
    if (c?.script != null) { Group("3. Back in the reader"); Sheet { RowItem(Sign.CHECK, "The camera has run it", "Takes the script off the card") { if (idle) { if (c.script != com.au12.mlm.core.Scripts.Job.INFO) com.au12.mlm.core.Cameras.byId("R")?.let { a.ran(it, c.script == com.au12.mlm.core.Scripts.Job.ON) }; a.script(null) } } } }
}

@Composable internal fun HelpPage(s: UiState, a: Actions, way: Way) = Sub("The camera doesn't see it", way::back) {
    Body("Try these in order, with a card where this app finds no problems.")
    Spacer(Modifier.height(16.dp))
    Sheet {
        Step(1, "Battery out for ten seconds", "With the camera switched off. A camera that has stumbled over a card can keep refusing it until then."); Divider()
        Step(2, "Clean the contacts", "The metal strips on the back, with a dry cloth. Push the card in until it clicks."); Divider()
        Step(3, "Check the little switch", "On the left side of an SD card. It has to be up, towards the contacts."); Divider()
        Step(4, "Try it without Magic Lantern", "Switch Bootable off: Card, Magic Lantern. If the camera sees the card now, the card is fine and Magic Lantern is what stops."); Divider()
        Step(5, "Try another card", "If that works, copy your photos to the phone. Then format this one in the camera and set it up again here.")
    }
    Spacer(Modifier.height(16.dp))
    Sheet { RowItem(Sign.DOCTOR, "It sees the card, but Magic Lantern doesn't start", "The app looks for the reason") { way.open(Page.START) } }
}

@Composable internal fun ReportPage(s: UiState, a: Actions, back: () -> Unit) = Sub("Report", back, foot = { Big("Share the report", Modifier.fillMaxWidth()) { a.shareReport() } }) {
    Body("One text file: which phone and reader, how the card is formatted, what was found, every line of the log, and the last commands to the reader. It works while the app is waiting for a reader, too. No photos and no serial numbers. It goes only where you send it.")
    Spacer(Modifier.height(16.dp))
    Sheet { Row(Modifier.padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Strong("Record every command"); Small("Each one that the reader gets, with its time. Turns itself off after a week") }
        Switch(s.detailed, "Record every command") { a.detailed(it) }
    } }
}
