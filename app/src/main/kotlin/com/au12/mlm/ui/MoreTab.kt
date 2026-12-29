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

@Composable internal fun MorePage(s: UiState, a: Actions, way: Way) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    val c = s.card
    Column(Modifier.widthIn(max = 620.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Title("More", Modifier.padding(top = 16.dp).semantics { heading() }, 28)
        Group("Camera")
        Sheet {
            RowItem(Sign.DOCTOR, "It doesn't start", "The app looks for the reason, and shows Magic Lantern's logs") { way.open(Page.START) }; Divider()
            RowItem(Sign.CAMERA, "Prepare an EOS R", "Once for each camera: check its firmware, let it start from cards") { way.open(Page.SWITCH) }; Divider()
            RowItem(Sign.HELP, "The camera doesn't see the card", "What to try, in order") { way.open(Page.HELP) }
        }
        Group("The app")
        Sheet {
            if (s.undo != null) { RowItem(Sign.UNDO, "Undo the last change", s.undo.replaceFirstChar { it.uppercase() }) { way.tab(Tab.CARD); a.undo() }; Divider() }
            if (!s.practice) { RowItem(Sign.PLAY, "Practice card", "A damaged card that isn't real, to try everything") { way.tab(Tab.CARD); a.practice(true) }; Divider() }
            RowItem(Sign.REPORT, "Send this app's report", "What it found and did, without anything personal") { way.open(Page.REPORT) }; Divider()
            if (c?.filmback == true || c?.report == true) { RowItem(Sign.FILM, "Send Filmback's report", if (c.report) "It is on the card" else "Not written yet. In the camera: Settings, Help and report") { a.shareFilmback() }; Divider() }
            RowItem(Sign.LAMP, "About", "Version ${BuildConfig.VERSION_NAME}, and who made what") { way.open(Page.ABOUT) }
        }
    }
}

@Composable internal fun AboutPage(a: Actions, back: () -> Unit) = Sub("About", back) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Stage(Show.CARD, Act.SIGN, "ML", Modifier.fillMaxWidth().height(220.dp), "The app's sign: a lantern that shines on a card")
        Title("Magic Lantern Mobile", Modifier.padding(top = 14.dp), 26, true)
        Body("Version ${BuildConfig.VERSION_NAME}")
    }
    Spacer(Modifier.height(18.dp))
    Sheet {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Body("Puts Magic Lantern on a camera's cards, looks after it, and repairs cards. No internet, no accounts, no ads.", color = paint.ink)
            Body("Not made by Canon and not by the Magic Lantern team, and neither can help with it. Magic Lantern isn't approved by Canon, and you use it at your own risk.", color = paint.ink)
        }
    }
    Group("Made by others")
    Sheet {
        RowItem(Sign.LAMP, "Magic Lantern", "By its team and many helpers. GPL. magiclantern.fm", end = Sign.OUT) { a.link("https://www.magiclantern.fm") }; Divider()
        RowItem(Sign.FILM, "Filmback", "The films in the camera, for the EOS R and the first EOS 5D", end = Sign.OUT) { a.link("https://github.com/au12/Filmback") }
    }
    Group("This app")
    Sheet { RowItem(Sign.FILE, "Source and help", "Free software, GPL 3. github.com/au12", end = Sign.OUT) { a.link("https://github.com/au12/Magic-Lantern-Mobile") } }
}

@Composable internal fun SwitchPage(s: UiState, a: Actions, way: Way) = Sub("Prepare an EOS R", way::back) {
    Body("An EOS R only starts Magic Lantern after a switch inside it has been turned on once. Skip this if Magic Lantern has run in this camera before. The camera does the work, with its own scripts; this page writes them on a card.")
    Group("What you need")
    Sheet { Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) {
        Body("A spare card of 32 GB or less, formatted in the camera, without Magic Lantern on it.", color = paint.ink)
        Body("Firmware 1.8.0 in its build 7.3.9. Build 7.4.0 doesn't work with this Magic Lantern.", color = paint.ink)
    } }
    s.card?.firmware?.takeIf { "build" in it }?.let { Group("From this card"); Sheet { Column(Modifier.padding(16.dp)) { Strong("Firmware $it", color = if ("7.3.9" in it) paint.good else paint.care) } } }
    Group("Write on the card")
    if (s.card == null) Body("Put the spare card in the reader and check it first.", Modifier.padding(4.dp, 0.dp, 4.dp, 10.dp), paint.care)
    Sheet {
        RowItem(Sign.SEARCH, "1. Look at the firmware", "Harmless. The camera writes down its build, and this page shows it") { a.newCamera("info") }; Divider()
        RowItem(Sign.PLAY, "2. Turn the switch on", "Stays on in the camera until it is turned off the same way") { a.newCamera("on") }; Divider()
        RowItem(Sign.REMOVE, "Turn the switch off", "The camera is as it came from the shop") { a.newCamera("off") }
    }
    Body("Then in the camera: switch it on, press PLAY, press SET once, wait a few seconds and switch it off.", Modifier.padding(4.dp, 14.dp))
}

@Composable internal fun HelpPage(s: UiState, a: Actions, way: Way) = Sub("The camera doesn't see it", way::back) {
    Body("Try these in order, with a card where this app finds no problems.")
    Spacer(Modifier.height(16.dp))
    Sheet {
        Step(1, "Battery out for ten seconds", "With the camera switched off. A camera that has stumbled over a card can keep refusing it until then."); Divider()
        Step(2, "Clean the contacts", "The metal strips on the back, with a dry cloth. Push the card in until it clicks."); Divider()
        Step(3, "Check the little switch", "On the left side of an SD card. It has to be up, towards the contacts."); Divider()
        Step(4, "Try it without Magic Lantern", "Turn off the boot flag: Card, Magic Lantern. If the camera sees the card now, the card is fine and Magic Lantern is what stops."); Divider()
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
