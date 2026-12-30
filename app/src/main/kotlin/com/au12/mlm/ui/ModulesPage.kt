package com.au12.mlm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.au12.mlm.*

/** The modules on the card, by what they are for. The switch is here, and the rest is on each one's own page. */
@Composable internal fun ModulesPage(s: UiState, a: Actions, way: Way) = Sub("Modules", way::back, foot = { if (s.busy == null) Big("Add a module", Modifier.fillMaxWidth()) { a.file(CARD) } else Body(s.busy.title + if (s.busy.writing) ". Please leave the card in" else "") }) {
    Body("Extra parts of Magic Lantern. What is on loads when the camera starts, and takes some of its memory. Tap a name to see what it does.")
    What("How modules work", "modules", way)
    val list = s.modules.orEmpty()
    if (list.isEmpty() && s.busy == null) Body("None are on this card.", Modifier.padding(4.dp, 10.dp))
    for ((g, l) in groups(list) { it.name }) {
        Group(g)
        Sheet { l.forEachIndexed { i, m ->
            if (i > 0) Divider(16)
            ModuleLine(m.name, if (m.fits) null else "Made for another Magic Lantern. It won't load", { way.open(Page.MODULE, "${m.name}@$CARD") }) { Switch(m.on, plain(m.name), s.busy == null) { a.switchModule(m.name, it) } }
        } }
    }
    val more = s.optional
    if (more.isNotEmpty() && s.modules != null) {
        Group("Optional")
        Sheet { more.forEachIndexed { i, m -> if (i > 0) Divider(16); ModuleLine(m, null, { way.open(Page.MODULE, "$m@$CARD") }) { Small("Not on the card", Modifier.padding(end = 8.dp)); SignIcon(Sign.NEXT, paint.quiet, 16) } } }
    }
    if (list.any { it.on } || s.hunt != null) {
        Group("When something goes wrong")
        Sheet { RowItem(Sign.SEARCH, if (s.hunt == null) "Find the module that makes trouble" else "Finding the bad module", if (s.hunt == null) "The app switches, you try it in the camera" else huntLine(s.hunt), if (s.hunt == null) null else paint.care) { way.open(Page.HUNT) } }
    }
}

/** A module with its switch at the end. [wrong]: why it won't load. */
@Composable internal fun ModuleLine(file: String, wrong: String?, open: () -> Unit, end: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "What it does", onClick = open).padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp)) {
        Strong(plain(file))
        if (wrong != null) Small(wrong, color = paint.care) else Small(below(file).ifEmpty { "$file.mo" })
    }
    end()
}
