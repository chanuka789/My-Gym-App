package com.spotter.coach.ui

import android.annotation.SuppressLint
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.spotter.coach.SpotterApp
import com.spotter.coach.coach.*
import com.spotter.coach.data.*
import com.spotter.coach.domain.Plan
import com.spotter.coach.domain.Progress
import com.spotter.coach.health.DayHealth
import com.spotter.coach.three.Clip
import com.spotter.coach.three.Poser
import com.spotter.coach.three.Scene3D
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.time.LocalDate
import kotlin.math.ceil

/** The newest 3D card is alive by itself. Older ones wait for a tap. */
val LocalNewest3D = compositionLocalOf<String?> { null }
fun Block.is3D() = this is MoveCard || this is MachineCard || this is MadeCard

/** One part of an answer as something that works, not only text. */
@Composable fun Part(app: SpotterApp, nav: NavHostController, b: Block, key: String, message: Long, index: Int, live: Boolean, failed: Boolean = false, send: (String) -> Unit) {
    fun change(n: Block) { if (message > 0) app.coach.change(message, index, n) }
    when (b) {
        is Think, is Step -> Unit
        is Say -> if (b.text.isNotBlank()) Box(Modifier.fillMaxWidth()) { if (failed) Txt(b.text, T.body, Red) else MdText(b.text) }
        is MoveCard -> Move3D(app, nav, b, key); is MachineCard -> Machine3D(app, nav, b, key) { change(it) }; is MadeCard -> Made3D(app, b, key)
        is ChartCard -> Card { Txt(b.title, T.h); Spacer(Modifier.height(6.dp)); val l = b.lines.map { it.name to it.values }; if (b.kind == "bar") BarsChart(b.labels, l, unit = b.unit) else LinesChart(b.labels, l, unit = b.unit); if (b.note.isNotBlank()) Txt(b.note, T.small, Soft, Modifier.padding(top = 10.dp)) }
        is TableCard -> Column { if (b.title.isNotBlank()) Txt(b.title, T.h, modifier = Modifier.padding(bottom = 8.dp)); Grid(b.columns, b.rows) }
        is ListCard -> Ticks(b, ::change); is TimerCard -> Interval(app, b, key); is PlanCard -> PlanView(app, nav, b); is WorkoutCard -> WorkoutView(app, nav, b); is DayCard -> DayView(app, nav, b); is HeartCard -> Card { HeartNow(app, nav); if (b.note.isNotBlank()) Txt(b.note, T.small, Soft, Modifier.padding(top = 10.dp)) }
        is MuscleCard -> Card { Txt(b.title, T.h); Spacer(Modifier.height(10.dp)); BodyMap(b.main, b.second); Spacer(Modifier.height(8.dp)); Txt("Works most: " + b.main.joinToString { muscleName(it) }, T.small); if (b.second.isNotEmpty()) Txt("Helps: " + b.second.joinToString { muscleName(it) }, T.small, Soft) }
        is ChangeCard -> Changed(app, b, ::change); is AppCard -> Mini(b); is LinkCard -> Links(b); is AskCard -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { b.questions.forEach { q -> Box(Modifier.heightIn(min = 44.dp).tap(CircleShape) { send(q) }.glass(CircleShape).padding(horizontal = 16.dp, vertical = 9.dp), Alignment.Center) { Txt(q, T.small, max = 1) } } }
    }
}

// ------------------------------------------------------------------ live 3D
@Composable private fun Live3D(app: SpotterApp, key: String, scene: Scene3D?, spots: List<Adjust>, breath: Boolean, still: String?, badge: String?, onExpand: (() -> Unit)?) {
    val alive = LocalLive3D.current; val newest = LocalNewest3D.current; LaunchedEffect(newest) { if (newest == key) alive.value = null }; val on = (alive.value ?: newest) == key
    Box(Modifier.fillMaxWidth().height(316.dp).background(if (Pal.light) Color(0xFFD9DADD) else Color(0xFF101012))) {
        if (on && scene != null) StageBox(app, scene, spots, breath, still.orEmpty(), badge, true, onExpand)
        else { if (still != null) Pic(still, null, Modifier.fillMaxSize()); Box(Modifier.fillMaxSize().clickable { alive.value = key }, Alignment.Center) { Box(Modifier.size(62.dp).clip(CircleShape).background(OnStage), Alignment.Center) { Glyph(Ic.play, "Play in 3D", size = 26.dp, tint = Color.White) } } }
    }
}
private val MODES = listOf("Set up", "Move", "Mistakes", "Muscles"); private val KEYS = listOf("setup", "move", "mistake", "muscles")
@Composable private fun Shell(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).animateContentSize(spring(.9f, 500f)), content = content)

@Composable private fun Guide3D(app: SpotterApp, nav: NavHostController, e: Exercise, key: String, first: String, note: String) {
    val c = app.catalog; val q = c.eq(e.eq) ?: return; val scope = rememberCoroutineScope(); var mode by rememberSaveable(key, e.id) { mutableStateOf(first.takeIf { it in KEYS } ?: "move") }; val session by remember { app.dao.activeSession() }.collectAsStateWithLifecycle(null)
    Live3D(app, key, remember(e.id, mode) { sceneOf(e, q, if (mode == "muscles") "move" else mode) }, if (mode == "setup" && q.solo) q.adjusts else emptyList(), mode == "move" && e.kind == "rep", thumb("ex_${e.id}"), if (mode == "mistake") "Wrong" else null) { nav.navigate("exercise/${e.id}") }
    Column(Modifier.padding(14.dp), Arrangement.spacedBy(13.dp)) {
        if (note.isNotBlank()) Row { Glyph(Ic.spark, null, Modifier.padding(top = 2.dp), 17.dp); Spacer(Modifier.width(10.dp)); MdText(note, Modifier.weight(1f)) }
        Segments(MODES, KEYS.indexOf(mode)) { mode = KEYS[it] }
        when (mode) { "setup" -> Steps((if (q.solo && q.adjusts.isNotEmpty()) q.adjusts.map { it.label } else emptyList()).ifEmpty { q.setup + e.setup }); "move" -> Steps(e.move); "mistake" -> Steps(e.wrong, false, Red); "muscles" -> { BodyMap(e.muscles, e.second); Txt(e.muscles.joinToString { muscleName(it) }, T.strong); if (e.second.isNotEmpty()) Txt("Helps: " + e.second.joinToString { muscleName(it) }, T.small, Soft) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { SoftButton(if (session != null) "Add to workout" else "Start now", Modifier.weight(1f), Ic.play) { scope.launch { app.workouts.startWith(e); nav.navigate("session") { launchSingleTop = true } } }; SoftButton("Full guide", Modifier.weight(1f), Ic.expand) { nav.navigate("exercise/${e.id}") } }
    }
}
@Composable private fun Move3D(app: SpotterApp, nav: NavHostController, b: MoveCard, key: String) { val e = app.catalog.ex(b.exercise) ?: return; Shell { Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) { Txt(app.catalog.title(e), T.h, max = 2); Txt("${app.catalog.eq(e.eq)?.name}  ·  ${Fmt.plan(e, e.sets)}", T.small, Soft, max = 1) }; Guide3D(app, nav, e, key, b.mode, b.note) } }

@Composable private fun Machine3D(app: SpotterApp, nav: NavHostController, b: MachineCard, key: String, change: (MachineCard) -> Unit) {
    val c = app.catalog; val q = c.eq(b.machine) ?: return; val list = c.exercisesFor(q.id); var pick by rememberSaveable(key, q.id) { mutableIntStateOf(0) }; val e = list.getOrNull(pick) ?: list.firstOrNull() ?: return; val scope = rememberCoroutineScope()
    Shell {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) { b.photo?.let { Pic(it, "Your photo", Modifier.size(54.dp).clip(RoundedCornerShape(16.dp))); Spacer(Modifier.width(12.dp)) }; Column(Modifier.weight(1f)) { if (b.photo != null) Txt(when (b.sure) { "high" -> "I recognised this machine"; "medium" -> "This is probably"; else -> "I am not sure. Maybe" }, T.micro, Soft); Txt(q.name, T.h, max = 2); if (b.photo == null) Txt("${list.size} ${if (list.size == 1) "exercise" else "exercises"}", T.small, Soft) } }
        if (b.others.isNotEmpty() && b.sure != "high") Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) { Txt("Not this one? Choose the right machine:", T.small, Soft); Spacer(Modifier.height(8.dp)); Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { b.others.mapNotNull(c::eq).forEach { o -> Row(Modifier.tap(RoundedCornerShape(18.dp)) { change(b.copy(machine = o.id, sure = "high", others = (b.others - o.id) + q.id)); b.photo?.let { p -> scope.launch { val n = app.dao.machineNote(o.id) ?: MachineNote(o.id); app.dao.upsert(n.copy(photoPath = n.photoPath ?: p, inMyGym = true)) } } }.glass(RoundedCornerShape(18.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) { Thumb(thumb("eq_${o.id}"), 42); Txt(o.name, T.small, modifier = Modifier.padding(horizontal = 10.dp), max = 1) } } } }
        if (list.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) { list.forEachIndexed { i, x -> Chip(x.name, i == pick) { pick = i } } }
        Guide3D(app, nav, e, key, "move", b.note)
    }
}

/** Every made movement is calculated once and then kept. */
private val madeCache = android.util.LruCache<String, Pair<Scene3D, Int>>(12)
@Composable private fun Made3D(app: SpotterApp, b: MadeCard, key: String) {
    val id = remember(b) { "made" + b.motion.toString().hashCode() }
    val scene by produceState(madeCache.get(id), id) { if (value == null) value = withContext(Dispatchers.Default) { runCatching { val m = app.poser.make(b.motion) { eq -> runCatching { app.assets.open("clips/setup_$eq.bin").use { Clip.read(ByteBuffer.wrap(it.readBytes())) } }.getOrNull() }; val q = app.catalog.eq(m.equipment)!!; Scene3D(q, id, true, m.lo, m.hi, -35f, .92f, made = m.clip) to m.fixes }.getOrNull()?.also { madeCache.put(id, it) } } }
    Shell {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(b.title, T.h, max = 2); Txt("New movement, made by your coach", T.small, Soft) }; Glyph(Ic.spark, null, size = 20.dp, tint = Soft) }
        Live3D(app, key, scene?.first, emptyList(), false, null, null, null)
        if (b.steps.isNotEmpty() || b.note.isNotBlank()) Column(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) { if (b.steps.isNotEmpty()) Steps(b.steps); if (b.note.isNotBlank()) Txt(b.note, T.small, Soft) }
    }
}

// ------------------------------------------------------------------ lists and timers
@Composable private fun Ticks(b: ListCard, change: (ListCard) -> Unit) { var on by remember(b) { mutableStateOf(b.items.indices.map { b.ticks.getOrElse(it) { false } }) }; val haptic = LocalHapticFeedback.current
    Card { Row(verticalAlignment = Alignment.CenterVertically) { Txt(b.title, T.h, modifier = Modifier.weight(1f)); Txt("${on.count { it }} of ${b.items.size}", T.small, Soft) }; Spacer(Modifier.height(8.dp))
        b.items.forEachIndexed { i, s -> val k = on.getOrElse(i) { false }; Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { on = on.toMutableList().also { it[i] = !k }; haptic.performHapticFeedback(HapticFeedbackType.ContextClick); change(b.copy(ticks = on)) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(26.dp).then(if (k) Modifier.clip(CircleShape).background(Ink) else Modifier.glass(CircleShape)), Alignment.Center) { if (k) Glyph(Ic.check, "Done", size = 14.dp, tint = Night) }; Spacer(Modifier.width(13.dp)); Txt(s, T.body.copy(textDecoration = if (k) TextDecoration.LineThrough else null), if (k) Faint else Ink) } } } }

/** Work and rest in turns. It keeps the right time when the screen is off. */
@Composable private fun Interval(app: SpotterApp, b: TimerCard, key: String) {
    var start by rememberSaveable(key) { mutableLongStateOf(0L) }; var held by rememberSaveable(key) { mutableLongStateOf(0L) }; var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; val haptic = LocalHapticFeedback.current; val one = b.seconds + b.rest; val total = b.seconds * b.rounds + b.rest * (b.rounds - 1)
    val gone = (if (start > 0) (now - start) / 1000f else held / 1000f).coerceIn(0f, total.toFloat()); val done = gone >= total; val round = if (one == 0) 0 else (gone / one).toInt().coerceAtMost(b.rounds - 1); val inRound = gone - round * one; val resting = !done && inRound >= b.seconds; val left = if (done) 0f else if (resting) one - inRound else b.seconds - inRound; val stage = if (done) -1 else round * 2 + if (resting) 1 else 0; var before by remember { mutableIntStateOf(stage) }
    LaunchedEffect(start) { while (start > 0) { now = System.currentTimeMillis(); if (now - start >= total * 1000L) { held = total * 1000L; start = 0 }; delay(100) } }
    LaunchedEffect(stage) { if (stage != before && (start > 0 || done)) { app.sounds.bell(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }; before = stage }
    Card { Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(104.dp), Alignment.Center) { Ring(if (done) 1f else 1 - left / (if (resting) b.rest else b.seconds).coerceAtLeast(1), Modifier.fillMaxSize(), if (resting) Soft else Ink, 6.dp); Txt(if (done) "Done" else Fmt.time(ceil(left).toInt()), if (left >= 600) T.h else T.num.copy(fontSize = androidx.compose.ui.unit.TextUnit(25f, androidx.compose.ui.unit.TextUnitType.Sp))) }; Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { Txt(b.title, T.h, max = 2); Txt(if (b.rounds > 1) (if (done) "${b.rounds} rounds finished" else if (resting) "Rest. Next: round ${round + 2} of ${b.rounds}" else "Round ${round + 1} of ${b.rounds}") else if (done) "Finished" else "Timer", T.small, Soft); Spacer(Modifier.height(10.dp)); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { SoftButton(if (start > 0) "Pause" else if (done) "Again" else if (held > 0) "Go on" else "Start", icon = if (start > 0) Ic.pause else Ic.play) { if (start > 0) { held = System.currentTimeMillis() - start; start = 0 } else { now = System.currentTimeMillis(); if (done) held = 0; start = now - held } }; if (held > 0 && start == 0L && !done) RoundGlass(Ic.again, "Start from the beginning") { held = 0 } } }
    } }
}

// ------------------------------------------------------------------ plan, workout, health
@Composable private fun PlanView(app: SpotterApp, nav: NavHostController, b: PlanCard) {
    val p by app.settings.prefs.collectAsStateWithLifecycle(Prefs()); val d = Plan.days(app.catalog, p).firstOrNull { it.key == b.day }; val scope = rememberCoroutineScope(); if (d == null) return Card { Txt("Plan day ${b.day} is not in the plan any more.", T.body, Soft) }; val gone = b.before.filter { x -> d.items.none { it.exercise.id == x } }.mapNotNull(app.catalog::ex)
    Card(pad = 14.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(d.title, T.h); Txt("Plan day ${d.key}, about ${d.minutes} minutes", T.small, Soft) }; Glyph(Ic.today, null, size = 21.dp, tint = Soft) }; Spacer(Modifier.height(8.dp))
        d.items.forEach { i -> val new = b.before.isNotEmpty() && i.exercise.id !in b.before; Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { nav.navigate("exercise/${i.exercise.id}") }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) { Thumb(thumb("ex_${i.exercise.id}"), 44); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Txt(app.catalog.title(i.exercise), T.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), max = 1); Txt(Fmt.plan(i), T.micro, Soft) }; if (new) Box(Modifier.clip(CircleShape).background(Ink).padding(horizontal = 9.dp, vertical = 3.dp)) { Txt("New", T.micro, Night) } } }
        if (gone.isNotEmpty()) Txt("Removed: " + gone.joinToString { it.name }, T.small, Faint, Modifier.padding(top = 6.dp)); Spacer(Modifier.height(10.dp)); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { SoftButton("Start", Modifier.weight(1f), Ic.play) { scope.launch { app.workouts.start(d); nav.navigate("session") } }; SoftButton("Open plan", Modifier.weight(1f)) { nav.navigate("day/${d.key}") } } }
}

@Composable private fun WorkoutView(app: SpotterApp, nav: NavHostController, b: WorkoutCard) {
    val sets by remember(b.session) { app.dao.setsFlow(b.session) }.collectAsStateWithLifecycle(emptyList()); val active by remember { app.dao.activeSession() }.collectAsStateWithLifecycle(null); val s by produceState<Session?>(null, b.session, active, sets) { value = app.dao.session(b.session) }; val p by app.settings.prefs.collectAsStateWithLifecycle(Prefs()); val scope = rememberCoroutineScope(); val x = s ?: return Card { Txt("This workout was deleted.", T.body, Soft) }; val run = x.endedAt == null; val done = sets.count { it.done }
    Card(pad = 14.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(x.title, T.h); Txt(if (run) "Running now  ·  $done of ${sets.size} sets" else "${Fmt.day(x.startedAt)}  ·  ${((x.endedAt ?: x.startedAt) - x.startedAt) / 60000} min  ·  ${sets.size} sets", T.small, Soft) }; if (run) Box(Modifier.size(38.dp), Alignment.Center) { Ring(if (sets.isEmpty()) 0f else done / sets.size.toFloat(), Modifier.fillMaxSize()); Glyph(Ic.guide, null, size = 16.dp) } }; Spacer(Modifier.height(8.dp))
        sets.groupBy { it.exerciseId }.entries.sortedBy { it.value.first().exerciseOrder }.forEach { (id, l) -> val e = app.catalog.ex(id); val open = l.firstOrNull { !it.done }; Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) { Thumb(thumb("ex_$id"), 44); Column(Modifier.weight(1f).padding(horizontal = 12.dp).clickable { nav.navigate("exercise/$id") }) { Txt(e?.let(app.catalog::title) ?: id, T.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), max = 1); Txt(l.groupBy { Fmt.set(it, e, p.useLb) }.entries.joinToString("   ") { (t, g) -> if (g.size > 1) "${g.size} × $t" else t }, T.micro, Soft, max = 1) }; if (run) Box(Modifier.size(42.dp).tap(CircleShape, squish = .85f) { scope.launch { if (open != null) app.workouts.setDone(open, true) else app.workouts.setDone(l.last(), false) } }.then(if (open == null) Modifier.background(Ink) else Modifier.glass(CircleShape)), Alignment.Center) { if (open == null) Glyph(Ic.check, "All sets done", size = 17.dp, tint = Night) else Txt("${l.count { it.done }}/${l.size}", T.micro) } } }
        if (b.note.isNotBlank()) Txt(b.note, T.small, Soft, Modifier.padding(top = 6.dp)); Spacer(Modifier.height(10.dp)); SoftButton(if (run) "Open the workout" else "See all details", Modifier.fillMaxWidth(), if (run) Ic.play else null) { nav.navigate(if (run) "session" else "history/${x.id}") { launchSingleTop = true } } }
}

@Composable private fun DayView(app: SpotterApp, nav: NavHostController, b: DayCard) {
    val date = remember(b) { runCatching { LocalDate.parse(b.date) }.getOrDefault(LocalDate.now()) }; val h by produceState<DayHealth?>(null, date) { value = runCatching { app.health.day(date) }.getOrDefault(DayHealth(date)) }
    Card(onClick = { nav.navigate("health/$date") }, pad = 16.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Txt(if (date == LocalDate.now()) "Today" else Fmt.day(date), T.h, modifier = Modifier.weight(1f)); Glyph(Ic.more, null, size = 18.dp, tint = Faint) }; val x = h
        if (x == null) Txt("Reading your watch data…", T.small, Soft, Modifier.shimmer()) else if (x.isEmpty) Txt("No watch data for this day.", T.small, Soft)
        else { Spacer(Modifier.height(10.dp)); Row { Fact(Ic.flame, x.totalKcal?.let { "%,d".format(it) } ?: "–", "kcal", Modifier.weight(1f)); Fact(Ic.shoe, x.steps?.let { "%,d".format(it) } ?: "–", "steps", Modifier.weight(1f)); Fact(Ic.moon, if (x.sleepMin > 0) Fmt.hm(x.sleepMin) else "–", "sleep", Modifier.weight(1f)) }; if (x.beats.size > 3) { Spacer(Modifier.height(6.dp)); HeartLine(x, 110) } } }
}
@Composable fun Fact(i: androidx.compose.ui.graphics.vector.ImageVector, v: String, l: String, modifier: Modifier = Modifier) = Column(modifier) { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(i, null, size = 15.dp, tint = Soft); Spacer(Modifier.width(5.dp)); Txt(l, T.micro, Soft, max = 1) }; Txt(v, T.h, max = 1) }

// ------------------------------------------------------------------ changes, links, small apps
@Composable private fun Changed(app: SpotterApp, b: ChangeCard, change: (ChangeCard) -> Unit) { val scope = rememberCoroutineScope(); var gone by remember(b) { mutableStateOf(b.undone) }; var msg by remember { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(28.dp).clip(CircleShape).background(veil(.12f)), Alignment.Center) { Glyph(if (gone) Ic.undo else Ic.check, null, size = 15.dp, tint = if (gone) Soft else Good) }; Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Txt(if (gone) "Put back: ${b.title}" else b.title, T.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)); val d = msg ?: b.detail; if (d.isNotBlank()) Txt(d, T.small, Soft, max = 6) }
        if (b.undo != null && !gone) Box(Modifier.heightIn(min = 40.dp).tap(CircleShape) { scope.launch { if (app.coach.tools.undo(b.undo)) { gone = true; change(b.copy(undone = true)) } else msg = "This cannot be put back any more." } }.glass(CircleShape).padding(horizontal = 14.dp, vertical = 8.dp), Alignment.Center) { Txt("Undo", T.small) } } }
@Composable private fun Links(b: LinkCard) { val open = LocalUriHandler.current; Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { b.links.forEach { l -> Row(Modifier.widthIn(max = 250.dp).heightIn(min = 42.dp).tap(CircleShape) { runCatching { open.openUri(l.url) } }.glass(CircleShape).padding(horizontal = 13.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.globe, null, size = 15.dp, tint = Soft); Spacer(Modifier.width(8.dp)); Txt(l.title, T.small, max = 1) } } } }

private fun Color.css() = "rgba(%d,%d,%d,%.3f)".format(java.util.Locale.US, (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt(), alpha)
/** The page of the coach in a closed box: no internet, no files, no way to other apps. */
@SuppressLint("SetJavaScriptEnabled")
@Composable private fun Mini(b: AppCard) {
    var h by remember(b) { mutableIntStateOf(b.height) }; val light = Pal.light; var broken by remember { mutableStateOf(false) }
    val css = ":root{--ink:${Ink.css()};--soft:${Soft.css()};--night:${Night.copy(1f).css()};--glass:${veil(.08f).css()};--line:${veil(.16f).css()};--red:${Red.css()};color-scheme:${if (light) "light" else "dark"};accent-color:var(--ink)}*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}html,body{margin:0;background:transparent;color:var(--ink);font:16px/1.45 sans-serif}body{padding:4px 2px 8px}button,input,select,textarea{font:inherit;color:inherit}button{background:var(--ink);color:var(--night);border:0;border-radius:99px;padding:12px 18px;font-weight:600}input,select,textarea{background:var(--glass);border:1px solid var(--line);border-radius:14px;padding:11px 13px;max-width:100%}canvas,svg,img{max-width:100%}"
    Card(pad = 14.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Txt(b.title, T.h, modifier = Modifier.weight(1f)); Glyph(Ic.app, null, size = 18.dp, tint = Soft) }; Spacer(Modifier.height(10.dp))
        if (broken) Txt("This page stopped working. Ask me to build it again.", T.body, Soft) else androidx.compose.runtime.key(b.html, light) { AndroidView({ ctx -> WebView(ctx).apply {
            setBackgroundColor(Color.Transparent.toArgb()); isVerticalScrollBarEnabled = false; settings.apply { javaScriptEnabled = true; blockNetworkLoads = true; allowFileAccess = false; allowContentAccess = false; setGeolocationEnabled(false); domStorageEnabled = false; setSupportZoom(false) }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? = if (r.url.scheme == "data" || r.url.scheme == "blob") null else WebResourceResponse("text/plain", "utf-8", null)
                override fun onPageFinished(v: WebView, url: String?) { v.evaluateJavascript("Math.ceil(document.body.getBoundingClientRect().height)+12") { s -> s?.toFloatOrNull()?.toInt()?.let { if (it > 60) h = it.coerceIn(80, 640) } } }
                override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { broken = true; return true }
            }
            loadDataWithBaseURL(null, "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1,user-scalable=no'><meta http-equiv=Content-Security-Policy content=\"default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src data: blob:; media-src data: blob:; font-src data:\"><style>$css</style></head><body>${b.html}</body></html>", "text/html", "utf-8", null)
        } }, Modifier.fillMaxWidth().height(h.dp), onRelease = { it.destroy() }) } }
}
@Suppress("unused") private val keepImports = Progress::class to Poser::class
