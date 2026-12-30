package com.au12.mlm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.au12.mlm.*
import kotlinx.coroutines.delay

enum class Page { HOME, LOG, FIX, PHOTOS, COPY, RECOVER, PLAN, FRESH, GUIDE, WEB, COMPANION, SAFE, MODULES, LANTERN, CARD, LIBRARY, GET, BUILD, BUNDLE, MORE, SWITCH, HELP, REPORT, ABOUT, LEARN, TOPIC, MODULE, ALL, START, CONNECT, LOGS, FILES, FILE, HUNT, COMPARE, DIFF, TEST, FILMS, FILM, LAB }
enum class Tab(val title: String, val sign: Sign, val page: Page) { CARD("Card", Sign.CARD, Page.HOME), LIBRARY("Builds", Sign.LIBRARY, Page.LIBRARY), LEARN("Help", Sign.BOOK, Page.LEARN) }

/** Where somebody is, and how to go on. A place is a page, and what it is about. */
class Way(private val trail: List<String>, private val set: (List<String>) -> Unit) {
    val page = Page.valueOf(trail.last().substringBefore(':')); val about = trail.last().substringAfter(':', "")
    val tab = Tab.entries.first { it.page == Page.valueOf(trail.first().substringBefore(':')) }
    val root = trail.size == 1
    private fun name(p: Page, about: String) = if (about.isEmpty()) p.name else "${p.name}:$about"
    fun open(p: Page, about: String = "") = set(trail + name(p, about))
    /** In place of this page, so that Back doesn't lead to it. */
    fun turn(p: Page, about: String = "") = set(trail.dropLast(1) + name(p, about))
    fun back() = set(if (trail.size > 1) trail.dropLast(1) else listOf(Page.HOME.name))
    fun tab(t: Tab, p: Page? = null, about: String = "") = set(listOfNotNull(t.page.name, p?.let { name(it, about) }))
}

private val NEEDS_CARD = setOf(Page.MODULES, Page.CARD, Page.LANTERN, Page.HUNT, Page.PLAN)
private val NEEDS_DISK = setOf(Page.FIX, Page.PHOTOS, Page.RECOVER, Page.LOGS, Page.FILES, Page.FILE, Page.TEST)
/** These show by themselves what is going on. */
private val SHOWS = setOf(Page.PHOTOS, Page.COPY, Page.RECOVER, Page.MODULES, Page.MODULE, Page.LOG, Page.HUNT, Page.TEST)

@Composable fun Everything(s: UiState, a: Actions, start: String = Page.HOME.name) {
    var trail by rememberSaveable { mutableStateOf(if (Tab.entries.any { it.page.name == start }) listOf(start) else listOf(Page.HOME.name, start)) }
    val way = Way(trail) { trail = it }
    LaunchedEffect(s.card == null, s.disk == null, s.unfinished, s.done) {
        if ((s.card == null && s.busy == null && way.page in NEEDS_CARD) || (s.disk == null && way.page in NEEDS_DISK) || s.done != null || s.unfinished) way.tab(Tab.CARD)
    }
    // what was just made or kept is shown in the library
    val made = s.packs?.firstOrNull { it.id == s.made }
    LaunchedEffect(made?.id, s.arrival == null) { if (made != null && s.arrival == null) { val g = s.guide; if (g?.at == Guide.Stop.BUILD && (way.page == Page.GUIDE || way.page == Page.WEB) && made.camera == g.camera) { a.guide(g.copy(pack = made.id)); way.tab(Tab.CARD, Page.GUIDE) } else way.tab(Tab.LIBRARY, if (made.bundle) Page.BUNDLE else Page.BUILD, made.id); a.opened() } }
    // the way to the first start goes on by itself where the app can see that a step is done
    LaunchedEffect(s.justSet) { val g = s.guide; if (s.justSet && g?.at == Guide.Stop.PLAN) a.guide(g.copy(at = Guide.Stop.START)) }
    val once = remember { Once() }
    val working = s.busy != null && !s.busy.quiet && way.page !in SHOWS
    val arrived = s.arrival != null && !working
    BackHandler(arrived || s.news || way.page != Page.HOME) { if (arrived) a.discard() else if (s.news) a.newsSeen() else way.back() }
    val motion = LocalMotion.current
    CompositionLocalProvider(LocalOnce provides once) { BoxWithConstraints(Modifier.fillMaxSize().background(paint.room).safeDrawingPadding()) {
        val wide = maxWidth > 700.dp && maxWidth > maxHeight
        Row(Modifier.fillMaxSize()) {
            if (wide && !working && !s.news) Rail(way, a, s)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(when { working -> "WORK"; s.news && !arrived -> "NEWS"; arrived -> "ARRIVAL"; else -> trail.last() }, Modifier.weight(1f), transitionSpec = {
                    if (!motion) EnterTransition.None togetherWith ExitTransition.None
                    else fadeIn(tween(200)) + slideInHorizontally(tween(240)) { it / 14 } togetherWith fadeOut(tween(110))
                }, label = "page") { p ->
                    when (p) {
                        "WORK" -> Working(s, a)
                        "NEWS" -> NewsPage(a, way)
                        "ARRIVAL" -> ArrivalPage(s, a, way)
                        else -> Shown(Page.valueOf(p.substringBefore(':')), p.substringAfter(':', ""), s, a, way)
                    }
                }
                if (!wide && !working && !arrived && !s.news && way.root) Bar(way, a, s)
            }
        }
        AnimatedVisibility(s.message != null, Modifier.align(Alignment.BottomCenter).padding(bottom = if (wide || !way.root || working) 0.dp else 74.dp), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            val text = remember { mutableStateOf("") }
            if (s.message != null) text.value = s.message
            LaunchedEffect(s.message) { if (s.message != null) { delay(3000L + s.message.length * 60L); a.seen() } }
            Row(Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (paint.dark) Color(0xFFECEDEE) else Color(0xFF15181A)).clickable(onClickLabel = "Close") { a.seen() }.padding(18.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(text.value, color = if (paint.dark) Color(0xFF15181A) else Color(0xFFF4F5F6), fontWeight = FontWeight.SemiBold)
            }
        }
    } }
}

/** Once, for whoever had an older version. */
@Composable private fun NewsPage(a: Actions, way: Way) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).widthIn(max = 520.dp).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Stage(Show.ALONE, Act.LOOK, "", Modifier.fillMaxWidth().height(210.dp).padding(top = 12.dp), "A lantern shines through an aperture")
        Title("New in version 2.0", Modifier.padding(top = 8.dp, bottom = 12.dp).semantics { heading() }, 30, true)
        Sheet {
            for ((i, x) in listOf(Triple(Sign.CARD, "A card is only looked at", "Put it in, see what is on it, take it out. Repairs are under More, for when you want one"),
                Triple(Sign.PHOTOS, "Copies you can trust", "Each photo is read, written, read back and compared. What isn't whole is named, and never counted"),
                Triple(Sign.LAMP, "Magic Lantern, step by step", "From your camera's name to its menu on the screen. Builds come straight from their makers")).withIndex()) { if (i > 0) Divider(56); Now(x.first, x.second, x.third) }
        }
    }
    Column(Modifier.widthIn(max = 520.dp).padding(horizontal = 20.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Big("Go on", Modifier.fillMaxWidth()) { a.newsSeen() }
        Quiet("Show me with a practice card") { a.newsSeen(); way.tab(Tab.CARD); a.practice(true) }
    }
}

@Composable private fun Shown(p: Page, about: String, s: UiState, a: Actions, way: Way) = when (p) {
    Page.HOME -> Home(s, a, way)
    Page.LOG -> LogPage(s, a, way::back)
    Page.FIX -> RepairPage(s, a, way)
    Page.PHOTOS -> PhotosPage(s, a, way)
    Page.MODULES -> ModulesPage(s, a, way)
    Page.LANTERN -> LanternPage(s, a, way)
    Page.CARD -> OthersPage(s, a, way)
    Page.COPY -> CopyPage(s, a, way)
    Page.RECOVER -> RecoverPage(s, a, way)
    Page.PLAN -> PlanPage(s, a, way, { a.unplan(); way.back() })
    Page.FRESH -> FreshPage(s, a, way)
    Page.GUIDE -> GuidePage(s, a, way)
    Page.WEB -> WebPage(s, a, way, about)
    Page.COMPANION -> CompanionPage(s, a, way, about)
    Page.SAFE -> SafePage(s, a, way)
    Page.LIBRARY -> LibraryPage(s, a, way)
    Page.GET -> GetPage(s, a, way)
    Page.BUILD, Page.BUNDLE -> PackPage(s, a, way, about)
    Page.MORE -> MorePage(s, a, way)
    Page.SWITCH -> SwitchPage(s, a, way)
    Page.HELP -> HelpPage(s, a, way)
    Page.LEARN -> LearnPage(way)
    Page.TOPIC -> TopicPage(way, about)
    Page.MODULE -> ModulePage(s, a, way, about)
    Page.ALL -> AllModulesPage(way)
    Page.START -> StartPage(s, a, way)
    Page.CONNECT -> ConnectPage(s, a, way)
    Page.LOGS -> LogsPage(s, a, way)
    Page.FILES -> FolderPage(s, a, way, about)
    Page.FILE -> FilePage(s, a, way, about)
    Page.HUNT -> HuntPage(s, a, way)
    Page.COMPARE -> ComparePage(s, a, way)
    Page.DIFF -> DiffPage(s, a, way, about)
    Page.TEST -> TestPage(s, a, way)
    Page.FILMS -> FilmsPage(s, a, way)
    Page.FILM -> FilmPage(s, a, way, about)
    Page.LAB -> LabPage(s, a, way)
    Page.REPORT -> ReportPage(s, a, way::back)
    Page.ABOUT -> AboutPage(a, way::back)
}

@Composable private fun TabItem(t: Tab, way: Way, modifier: Modifier, press: () -> Unit) = Column(
    modifier.selectable(way.tab == t, role = Role.Tab, onClick = press).heightIn(min = 64.dp).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
) {
    val on = way.tab == t
    Box(Modifier.size(56.dp, 28.dp).background(if (on) paint.line else Color.Transparent, CircleShape), Alignment.Center) { SignIcon(t.sign, if (on) amber() else paint.quiet, 21) }
    Text(t.title, Modifier.padding(top = 2.dp), color = if (on) paint.ink else paint.quiet, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
}
/** Amber that can be read on both grounds. */
@Composable fun amber() = if (paint.dark) paint.lamp else Color(0xFF8A5A00)

@Composable private fun Bar(way: Way, a: Actions, s: UiState) = Column(Modifier.background(if (paint.dark) Color(0xFF16191B) else Color.White)) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(paint.line))
    Row(Modifier.fillMaxWidth()) { for (t in Tab.entries) TabItem(t, way, Modifier.weight(1f)) { if (s.message != null) a.seen(); way.tab(t) } }
}
@Composable private fun Rail(way: Way, a: Actions, s: UiState) = Row(Modifier.fillMaxHeight().background(if (paint.dark) Color(0xFF16191B) else Color.White)) {
    Column(Modifier.width(92.dp).fillMaxHeight(), Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) { for (t in Tab.entries) TabItem(t, way, Modifier.fillMaxWidth()) { if (s.message != null) a.seen(); way.tab(t) } }
    Box(Modifier.width(1.dp).fillMaxHeight().background(paint.line))
}
