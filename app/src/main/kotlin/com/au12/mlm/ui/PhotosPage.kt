package com.au12.mlm.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*

private val thumbs = LruCache<String, Bitmap>(240)

@Composable internal fun PhotosPage(s: UiState, a: Actions, back: () -> Unit) {
    val lost = s.rescued != null
    val every = s.rescued ?: s.photos
    val some = every.orEmpty().count { it.copied }.let { it > 0 && it < every!!.size }
    var onlyNew by remember { mutableStateOf(true) }
    val all = if (onlyNew && some) every!!.filter { !it.copied } else every
    var picked by remember(every?.size) { mutableStateOf(emptySet<String>()) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Top(if (lost) "Photos found" else "Photos", back, 900) { if (picked.isNotEmpty()) Quiet("None") { picked = emptySet() } }
        if (some) Row(Modifier.widthIn(max = 900.dp).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
            Pick("New, ${every!!.count { !it.copied }}", onlyNew) { onlyNew = true; picked = emptySet() }; Pick("All, ${every.size}", !onlyNew) { onlyNew = false; picked = emptySet() }
        }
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
                else Big(if (picked.isEmpty()) (if (new.size == every!!.size) "Copy all ${all.size} to the phone" else "Copy the ${new.size} new ones") else "Copy ${count(take.size, "photo")}", Modifier.fillMaxWidth()) { a.copy(take.map { it.path }); picked = emptySet() }
                if (take.isNotEmpty()) Small("${size(take.sumOf { it.size })}. Each copy is compared with the card. They stay there, too.", Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable internal fun Thumb(p: PhotoItem, picked: Boolean, busy: Boolean, a: Actions, press: () -> Unit) {
    var pic by remember(p.path) { mutableStateOf<Bitmap?>(thumbs.get(p.path + p.size)) }
    LaunchedEffect(p.path, busy) { if (pic == null && !busy) a.thumb(p.path)?.let { thumbs.put(p.path + p.size, it); pic = it } }
    Box(Modifier.aspectRatio(1.25f).clip(RoundedCornerShape(10.dp)).background(paint.raised).then(if (picked) Modifier.border(4.dp, paint.lamp, RoundedCornerShape(10.dp)) else Modifier).toggleable(picked, role = Role.Checkbox, onValueChange = { press() }).semantics { contentDescription = p.name }) {
        pic?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        val kind = p.name.substringAfterLast('.').uppercase()
        Text(if (pic == null) p.name else kind, Modifier.align(Alignment.BottomStart).padding(6.dp).then(if (pic != null) Modifier.background(Color(0xAA000000), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp) else Modifier), color = if (pic == null) paint.quiet else Color.White, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (picked || p.copied) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).background(if (picked) paint.lamp else Color(0xFF1F8A56), CircleShape), Alignment.Center) { SignIcon(Sign.CHECK, if (picked) paint.lampInk else Color.White, 15) }
    }
}
