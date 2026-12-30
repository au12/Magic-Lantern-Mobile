package com.au12.mlm.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import com.au12.mlm.core.Learn
import com.au12.mlm.core.StartStep
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/** Why does it not start? The app looks at everything that the card can say, and asks for the rest. */
@Composable internal fun StartPage(s: UiState, a: Actions, way: Way) = Sub("It doesn't start", way::back) {
    val c = s.card
    val steps = s.start
    val motion = LocalMotion.current
    val idle = s.busy == null
    if (steps == null) {
        Body("The app goes through everything that has to be right on the card, one after the other. It only reads.")
        Spacer(Modifier.height(16.dp))
        if (c == null || !c.readable) Sheet { RowItem(Sign.PLUG, "No card in the reader", "Put it in, and come back here") { way.tab(Tab.CARD) } }
        else Big(if (idle) "Look at this card" else s.busy!!.title, Modifier.fillMaxWidth(), enabled = idle) { a.diagnose() }
    } else {
        val bad = steps.firstOrNull { it.ok == false }; val ask = steps.count { it.ok == null }
        // one after the other, as they are gone through
        var shown by remember(steps) { mutableIntStateOf(if (motion) 0 else steps.size) }
        LaunchedEffect(steps) { while (shown < steps.size) { delay(240); shown++ } }
        var opened by remember(steps) { mutableStateOf((bad ?: steps.firstOrNull { it.ok == null })?.id) }
        Title(if (bad != null) "Here is something" else if (ask > 0) "The card looks right" else "Everything looks right", Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, 26)
        Body(if (bad != null) "The first line that isn't right is most likely the reason." else if (ask > 0) "What is left can only be seen in the camera." else "Then it is something in the camera. Try the hints below.", Modifier.padding(top = 2.dp, bottom = 14.dp))
        Sheet {
            steps.forEachIndexed { i, x ->
                AnimatedVisibility(i < shown, enter = if (motion) fadeIn(tween(260)) + expandVertically(tween(260)) else EnterTransition.None) {
                    Column {
                        if (i > 0) Divider(60)
                        StartRow(x, opened == x.id && shown >= steps.size) { opened = if (opened == x.id) null else x.id }
                        if (opened == x.id && shown >= steps.size) Column(Modifier.fillMaxWidth().padding(start = 60.dp, end = 16.dp, bottom = 16.dp)) {
                            Body(x.why)
                            x.help?.let { Body(it, Modifier.padding(top = 8.dp), paint.ink) }
                            if (x.fixable && x.ok == false) Big(if (x.id == "flag") "Make it bootable" else "Look at the repair", Modifier.fillMaxWidth().padding(top = 12.dp), enabled = idle) { way.open(Page.FIX) }
                        }
                    }
                }
            }
        }
        Quiet("Look again", color = amber()) { a.diagnose() }
    }
    if (c?.installed != null && c.installed.modules > 0 || s.resting.isNotEmpty()) {
        Group("Try it without modules")
        Sheet {
            if (s.resting.isEmpty()) RowItem(Sign.MODULES, "Switch all modules off", if (c?.installed?.on == 0) "They are all off already" else "If it starts then, one of them is the reason") { if (idle && c?.installed?.on != 0) a.safe(true) }
            else RowItem(Sign.MODULES, "Switch the same ones on again", s.resting.joinToString { plain(it) }) { if (idle) a.safe(false) }
        }
        if (s.resting.isEmpty() && (c?.installed?.on ?: 0) > 0 || s.hunt != null) { Spacer(Modifier.height(8.dp)); Sheet { RowItem(Sign.SEARCH, "Find the bad module", if (s.hunt != null) huntLine(s.hunt) else "The app switches half of them, you try the camera, until one is left", if (s.hunt != null) paint.care else null) { a.openModules(); way.open(Page.HUNT) } } }
        if (s.resting.isNotEmpty()) Small("All modules are off now. Try the card in the camera. If it starts, one of them is the reason. Switch them on again, and let the app find out which.", Modifier.padding(4.dp, 8.dp))
    }
    Group("What the camera has written down")
    Sheet { LogsRow(s, way) }
    Group("More help")
    Sheet {
        for ((i, id) in listOf("nostart", "freeze", "ask").withIndex()) Learn.topic(id)?.let { t -> if (i > 0) Divider(); RowItem(Sign.BOOK, if (id == "nostart") "Common reasons" else t.title, t.line) { way.open(Page.TOPIC, id) } }
        Divider(); RowItem(Sign.CARD, "The camera doesn't see the card at all", "Contacts, the lock, another card") { way.open(Page.HELP) }
    }
}

@Composable private fun StartRow(x: StartStep, open: Boolean, press: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = press).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    val c = when (x.ok) { true -> paint.good; false -> paint.care; null -> paint.quiet }
    Box(Modifier.size(28.dp).background(c.copy(alpha = .18f), CircleShape).semantics { contentDescription = when (x.ok) { true -> "Right"; false -> "Not right"; null -> "To look at in the camera" } }, Alignment.Center) {
        if (x.ok == null) Text("?", color = paint.ink, fontWeight = FontWeight.Bold) else SignIcon(if (x.ok == true) Sign.CHECK else Sign.REMOVE, c, 15)
    }
    Strong(x.what, Modifier.weight(1f).padding(horizontal = 16.dp))
    SignIcon(if (open) Sign.UP else Sign.DOWN, paint.quiet, 16)
}
