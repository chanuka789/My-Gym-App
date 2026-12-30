package com.spotter.coach.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.spotter.coach.SpotterApp
import com.spotter.coach.coach.Coach
import com.spotter.coach.data.*
import com.spotter.coach.domain.Progress
import com.spotter.coach.health.DayHealth
import com.spotter.coach.health.DayPoint
import com.spotter.coach.health.Pulse
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.*

val ZONES = listOf("Resting", "Warm-up", "Fat burning", "Endurance", "Hard", "Maximum")

/** Heart rate of one day, one value for every 10 minutes. */
@Composable fun HeartLine(d: DayHealth, height: Int = 150) { val slots = remember(d) { val m = d.beats.associateBy { it.minute / 10 }; (0 until 144).map { m[it]?.avg?.toFloat() } }; val lab = remember { (0 until 144).map { "%02d:%02d".format(it / 6, it % 6 * 10) } }; LinesChart(lab, listOf("Heart rate" to slots), unit = "bpm", height = height.dp, color = Red) { "${it.toInt()}" } }

/** The heart rate of this moment. It beats in the real rhythm. */
@Composable fun HeartNow(app: SpotterApp, nav: NavHostController?) {
    val s by app.pulse.state.collectAsStateWithLifecycle(); val p by app.settings.prefs.collectAsStateWithLifecycle(Prefs()); var last by remember { mutableStateOf<Pair<Instant, Int>?>(null) }; val live = s.phase == Pulse.Phase.Live && s.bpm > 0
    LaunchedEffect(live) { while (!live) { last = runCatching { app.health.lastBeat(Duration.ofHours(6)) }.getOrNull(); delay(30_000) } }; val bpm = if (live) s.bpm else last?.second
    Row(verticalAlignment = Alignment.CenterVertically) { Beating(if (live) s.bpm else 0, 30); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.Bottom) { Txt(bpm?.toString() ?: "–", T.num.copy(fontSize = androidx.compose.ui.unit.TextUnit(38f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit(40f, androidx.compose.ui.unit.TextUnitType.Sp))); Spacer(Modifier.width(6.dp)); Txt("bpm", T.small, Soft, Modifier.padding(bottom = 5.dp)) }
        Txt(when { live -> "Live from ${s.name}  ·  ${ZONES[Progress.heartZone(p.age, s.bpm)]}"; s.phase == Pulse.Phase.Connecting -> "Waiting for ${s.name}…"; s.phase == Pulse.Phase.Lost -> "Connection lost. Trying again…"; last != null -> "From your watch, ${Duration.between(last!!.first, Instant.now()).toMinutes().let { if (it < 1) "just now" else if (it < 60) "$it min ago" else "${it / 60} h ago" }}"; else -> "No heart rate yet" }, T.small, Soft, max = 2) }
        if (!live && nav != null && s.phase != Pulse.Phase.Connecting) SoftButton("Go live") { nav.navigate("heart") } }
    if (live && s.line.size > 3) { Spacer(Modifier.height(10.dp)); Spark(s.line.map { it.toFloat() }, Modifier.fillMaxWidth().height(54.dp), Red); Spacer(Modifier.height(8.dp)); ZoneBar(Progress.heartZone(p.age, s.bpm)) }
}
@Composable fun ZoneBar(zone: Int) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp)) { for (z in 1..5) Box(Modifier.weight(1f).height(7.dp).clip(CircleShape).background(if (z <= zone) (if (zone == 5) Red else Ink.copy(.35f + .13f * z)) else veil(.12f))) }
@Composable fun Beating(bpm: Int, size: Int, tint: Color = Red) { val k = if (bpm > 0) { val period = (60_000 / bpm.coerceIn(30, 220)); val t by key(period / 40) { rememberInfiniteTransition(label = "beat").animateFloat(0f, 1f, infiniteRepeatable(tween(period, easing = LinearEasing)), label = "t") }; if (t < .12f) 1 + .20f * (t / .12f) else if (t < .30f) 1.20f - .20f * ((t - .12f) / .18f) else if (t < .40f) 1 + .08f * ((t - .30f) / .10f) else if (t < .55f) 1.08f - .08f * ((t - .40f) / .15f) else 1f } else 1f; Glyph(Ic.heartOn, null, Modifier.scale(k), size.dp, if (bpm > 0) tint else Faint) }

/** Small version for the running workout. */
@Composable fun HeartPill(app: SpotterApp, age: Int, onClick: () -> Unit) { val s by app.pulse.state.collectAsStateWithLifecycle(); val live = s.phase == Pulse.Phase.Live && s.bpm > 0
    Row(Modifier.heightIn(min = 44.dp).tap(CircleShape, onClick = onClick).glass(CircleShape).padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) { Beating(if (live) s.bpm else 0, 18); Spacer(Modifier.width(7.dp)); Txt(if (live) "${s.bpm}" else if (s.phase == Pulse.Phase.Connecting || s.phase == Pulse.Phase.Lost) "…" else "Heart", T.strong, if (live && Progress.heartZone(age, s.bpm) >= 5) Red else Ink, max = 1) } }

// ------------------------------------------------------------------ one day
class HealthState(val date: LocalDate, val day: DayHealth?, val points: List<DayPoint>, val granted: Set<String>?, val mine: List<Pair<Session, Int?>>)
@Composable fun rememberDay(app: SpotterApp, date: LocalDate, p: Prefs): HealthState {
    var visit by remember { mutableIntStateOf(0) }; LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { visit++ }; val granted by produceState<Set<String>?>(null, visit) { value = app.health.granted() }; val day by produceState<DayHealth?>(null, date, visit, granted) { if (value?.date != date) value = null; if (granted != null) value = runCatching { app.health.day(date) }.getOrDefault(DayHealth(date)) }
    val end = remember(date) { minOf(LocalDate.now(), maxOf(date, date.plusDays(3))) }; val points by produceState(emptyList<DayPoint>(), end, visit, granted) { if (granted != null) value = runCatching { app.health.days(end, 30) }.getOrDefault(emptyList()) }
    val all by remember { app.dao.finishedSessions() }.collectAsStateWithLifecycle(emptyList()); val mine by produceState(emptyList<Pair<Session, Int?>>(), date, all) { val w = app.dao.bodyWeights().first().lastOrNull()?.kg; value = all.filter { Fmt.date(it.startedAt) == date }.map { s -> s to w?.let { Progress.kcal(app.dao.sets(s.id), app.catalog, it, (((s.endedAt ?: s.startedAt) - s.startedAt) / 1000).toInt()) } } }
    return HealthState(date, day, points, granted, mine)
}
@Composable fun HealthScreen(app: SpotterApp, p: Prefs, start: String, nav: NavHostController) { var date by rememberSaveable { mutableStateOf(start) }; val d = runCatching { LocalDate.parse(date) }.getOrDefault(LocalDate.now()); val s = rememberDay(app, d, p); var pick by remember { mutableStateOf(false) }
    Page("Health", back = { nav.popBackStack() }, bottom = 40, action = { RoundGlass(Ic.today, "Choose a date") { pick = true } }) { healthDay(app, p, nav, s) { date = it.toString() } }; if (pick) ChooseDate(d, { pick = false }) { date = it.toString(); pick = false } }

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ChooseDate(now: LocalDate, close: () -> Unit, pick: (LocalDate) -> Unit) { val st = rememberDatePickerState(now.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), selectableDates = object : androidx.compose.material3.SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis() + 86_400_000 }); DatePickerDialog(close, { BigButton("Show") { st.selectedDateMillis?.let { pick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().coerceAtMost(LocalDate.now())) } } }, dismissButton = { SoftButton("Cancel", onClick = close) }, colors = DatePickerDefaults.colors(containerColor = Panel)) { DatePicker(st, showModeToggle = false, colors = DatePickerDefaults.colors(containerColor = Panel)) } }

private val TRENDS = listOf("Calories", "Steps", "Sleep", "Resting")
/** All health data of one day. The same parts are used in Progress and on the page that the coach opens. */
fun LazyListScope.healthDay(app: SpotterApp, p: Prefs, nav: NavHostController, s: HealthState, onDate: (LocalDate) -> Unit) {
    val today = LocalDate.now(); val d = s.day
    item(key = "strip") { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { RoundGlass(Ic.back, "Day before", size = 44.dp) { onDate(s.date.minusDays(1)) }; Column(horizontalAlignment = Alignment.CenterHorizontally) { Txt(when (s.date) { today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> Fmt.day(s.date) }, T.h); if (s.date != today && s.date != today.minusDays(1) && s.date.year != today.year) Txt("${s.date.year}", T.micro, Faint) }; if (s.date < today) RoundGlass(Ic.more, "Day after", size = 44.dp) { onDate(s.date.plusDays(1)) } else Spacer(Modifier.size(44.dp)) } }
    item(key = "week") { val mon = s.date.with(DayOfWeek.MONDAY); val top = s.points.maxOfOrNull { it.steps }?.coerceAtLeast(8000) ?: 8000; Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { (0..6).map { mon.plusDays(it.toLong()) }.forEach { x -> val v = s.points.firstOrNull { it.date == x }?.steps ?: 0; val on = x == s.date; Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(enabled = x <= today) { onDate(x) }.padding(horizontal = 3.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) { Txt(x.dayOfWeek.name.take(1), T.micro, if (on) Ink else Faint); Spacer(Modifier.height(5.dp)); Box(Modifier.size(38.dp), Alignment.Center) { if (x <= today) Ring(v / top.toFloat(), Modifier.fillMaxSize(), if (on) Ink else Soft, 3.dp); if (on) Box(Modifier.size(28.dp).clip(CircleShape).background(Ink)); Txt("${x.dayOfMonth}", T.tiny, if (on) Night else if (x > today) Faint else Ink) } } } } }
    if (s.granted != null && s.granted.none { it in app.health.readPermissions }) { item(key = "connect") { ConnectCard(app) }; if (s.mine.isNotEmpty()) ownWorkouts(app, nav, s); return }
    if (s.granted != null && !s.granted.containsAll(app.health.permissions)) item(key = "more") { ConnectCard(app, true) }
    if (d == null) { item(key = "wait") { Card { Txt("Reading your watch data…", T.body, Soft, Modifier.shimmer()) } }; return }
    if (d.isEmpty && s.mine.isEmpty()) { item(key = "none") { Card { Txt("No data for this day", T.h); Spacer(Modifier.height(4.dp)); Txt(if (s.date == today) "The watch sends its data through OHealth. Open OHealth once and come back." else "The watch was not worn, or it did not send this day to Health Connect.", T.body, Soft) } } }
    if (!d.isEmpty) {
        item(key = "kcal") { val own = s.mine.sumOf { it.second ?: 0 }; val total = d.totalKcal ?: d.activeKcal; Card(pad = 20.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.flame, null, size = 21.dp); Spacer(Modifier.width(8.dp)); Txt("Burned calories", T.h) }; Row(verticalAlignment = Alignment.Bottom) { Txt(total?.let { "%,d".format(it) } ?: "–", T.huge); Spacer(Modifier.width(8.dp)); Txt("kcal", T.h, Soft, Modifier.padding(bottom = 9.dp)) }
            if (d.totalKcal != null && d.activeKcal != null && d.totalKcal > 0) { Spacer(Modifier.height(8.dp)); Row(Modifier.fillMaxWidth().height(10.dp), Arrangement.spacedBy(2.dp)) { val a = (d.activeKcal / d.totalKcal.toFloat()).coerceIn(.02f, .98f); Box(Modifier.weight(a).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(Ink)); Box(Modifier.weight(1 - a).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(veil(.20f))) }; Spacer(Modifier.height(8.dp)); Txt("${"%,d".format(d.activeKcal)} from movement, ${"%,d".format((d.totalKcal - d.activeKcal).coerceAtLeast(0))} at rest", T.small, Soft) } else if (total == null) Txt("The watch did not send calories for this day.", T.small, Soft)
            if (own > 0) Txt("Gym workouts in Spotter: about $own kcal", T.small, Soft) } }
        item(key = "move") { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Tile(Ic.shoe, d.steps?.let { "%,d".format(it) } ?: "–", "steps", Modifier.weight(1f)); Tile(Ic.route, d.distanceKm?.let { "%.1f".format(it) } ?: "–", "km", Modifier.weight(1f)); if (d.exerciseMin != null) Tile(Ic.timer, "${d.exerciseMin}", "min sport", Modifier.weight(1f)) else Tile(Ic.stairs, d.floors?.toString() ?: "–", "floors", Modifier.weight(1f)) } }
        if (d.stepsByHour.any { it > 0 }) item(key = "hours") { Card { Txt("Steps through the day", T.h); BarsChart((0..23).map { "%02d".format(it) }, listOf("Steps" to d.stepsByHour.map { it.toFloat() }), unit = "steps", height = 118.dp) } }
        if (d.beats.isNotEmpty() || d.restingHr != null) item(key = "heart") { Card { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.heartOn, null, size = 19.dp, tint = Red); Spacer(Modifier.width(9.dp)); Txt("Heart", T.h, modifier = Modifier.weight(1f)); if (d.lowHr != null) Txt("${d.lowHr} to ${d.highHr} bpm", T.small, Soft) }; if (d.beats.size > 2) { Spacer(Modifier.height(6.dp)); HeartLine(d) }; Spacer(Modifier.height(12.dp)); Row { Pair3("Resting", d.restingHr?.let { "$it bpm" }, Modifier.weight(1f)); Pair3("Average", d.avgHr?.let { "$it bpm" }, Modifier.weight(1f)); Pair3("HRV", d.hrvMs?.let { "$it ms" }, Modifier.weight(1f)) } } }
        d.sleep?.let { z -> item(key = "sleep") { Card { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.moon, null, size = 19.dp); Spacer(Modifier.width(9.dp)); Txt("Sleep", T.h, modifier = Modifier.weight(1f)); Txt(Fmt.hm(z.asleepMin), T.h) }; if (z.parts.isNotEmpty()) { Spacer(Modifier.height(12.dp)); SleepChart(z); Spacer(Modifier.height(12.dp)); Row { Pair3("Deep", Fmt.hm(z.deep), Modifier.weight(1f)); Pair3("Light", Fmt.hm(z.light), Modifier.weight(1f)); Pair3("REM", Fmt.hm(z.rem), Modifier.weight(1f)); Pair3("Awake", Fmt.hm(z.awake), Modifier.weight(1f)) } } else Txt("${z.from.atZone(ZoneId.systemDefault()).toLocalTime().toString().take(5)} to ${z.to.atZone(ZoneId.systemDefault()).toLocalTime().toString().take(5)}", T.small, Soft) } } }
        if (d.spo2 != null || d.breathing != null || d.vo2max != null) item(key = "body") { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Tile(Ic.drop, d.spo2?.let { "$it%" } ?: "–", "blood oxygen", Modifier.weight(1f)); Tile(Ic.lungs, d.breathing?.let { Coach.trim(it) } ?: "–", "breaths a min", Modifier.weight(1f)); Tile(Ic.bolt, d.vo2max?.let { Coach.trim(it) } ?: "–", "VO₂ max", Modifier.weight(1f)) } }
    }
    ownWorkouts(app, nav, s)
    if (d.workouts.isNotEmpty()) { item(key = "wt") { SectionTitle("From your watch") }; d.workouts.forEachIndexed { i, w -> item(key = "w$i") { Card(pad = 16.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(w.title, T.strong); Txt("${w.start.atZone(ZoneId.systemDefault()).toLocalTime().toString().take(5)}  ·  ${w.minutes} min" + (w.km?.let { "  ·  %.1f km".format(it) } ?: ""), T.small, Soft) }; Column(horizontalAlignment = Alignment.End) { w.kcal?.let { Txt("$it kcal", T.strong) }; w.avgHr?.let { Txt("$it bpm average", T.small, Soft) } } } } } } }
    if (s.points.any { it.steps > 0 || it.totalKcal > 0 || it.sleepMin > 0 }) item(key = "trend") { Trend(s, onDate) }
}
private fun LazyListScope.ownWorkouts(app: SpotterApp, nav: NavHostController, s: HealthState) { if (s.mine.isEmpty()) return; item(key = "mt") { SectionTitle("Gym workouts") }; s.mine.forEach { (x, k) -> item(key = "m${x.id}") { Card(onClick = { nav.navigate("history/${x.id}") }, pad = 16.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(x.title, T.strong); Txt("${((x.endedAt ?: x.startedAt) - x.startedAt) / 60000} min", T.small, Soft) }; if (k != null) Txt("about $k kcal", T.strong); Spacer(Modifier.width(8.dp)); Glyph(Ic.more, null, size = 18.dp, tint = Faint) } } } } }

@Composable private fun Trend(s: HealthState, onDate: (LocalDate) -> Unit) { var kind by rememberSaveable { mutableIntStateOf(0) }; var long by rememberSaveable { mutableStateOf(false) }; val l = if (long) s.points else s.points.takeLast(7); fun v(x: DayPoint): Float? = when (kind) { 0 -> x.totalKcal.takeIf { it > 0 } ?: x.activeKcal.takeIf { it > 0 }; 1 -> x.steps.takeIf { it > 0 }; 2 -> x.sleepMin.takeIf { it > 0 }?.let { it / 60f }; else -> x.restingHr }?.toFloat()
val vals = l.map(::v); val avg = vals.filterNotNull().takeIf { it.isNotEmpty() }?.average()?.toFloat(); val unit = listOf("kcal", "steps", "hours", "bpm")[kind]; val lab = l.map { if (long) "${it.date.dayOfMonth}/${it.date.monthValue}" else it.date.dayOfWeek.name.take(1) + it.date.dayOfWeek.name.substring(1, 2).lowercase() }
    Card { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(TRENDS[kind], T.h); Txt(if (avg == null) "No data" else "Average ${short(avg)} $unit", T.small, Soft) }; Chip(if (long) "30 days" else "7 days", false) { long = !long } }; Spacer(Modifier.height(10.dp)); Segments(TRENDS, kind) { kind = it }; Spacer(Modifier.height(10.dp)); if (kind == 3) LinesChart(lab, listOf("Resting heart rate" to vals), unit = unit, color = Red, height = 140.dp) else BarsChart(lab, listOf(TRENDS[kind] to vals), unit = unit, highlight = l.indexOfFirst { it.date == s.date }, height = 140.dp) } }
@Composable fun Tile(i: ImageVector, v: String, l: String, modifier: Modifier = Modifier) = Column(modifier.glass(RoundedCornerShape(20.dp)).padding(13.dp)) { Glyph(i, null, size = 18.dp, tint = Soft); Spacer(Modifier.height(8.dp)); Txt(v, T.num.copy(fontSize = androidx.compose.ui.unit.TextUnit(21f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit(25f, androidx.compose.ui.unit.TextUnitType.Sp)), max = 1); Txt(l, T.micro, Soft, max = 1) }
@Composable private fun Pair3(l: String, v: String?, modifier: Modifier) = Column(modifier) { Txt(l, T.micro, Soft, max = 1); Txt(v ?: "–", T.strong, max = 1) }
@Composable fun ConnectCard(app: SpotterApp, more: Boolean = false) { val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { }; Card { Txt(if (more) "More data is possible" else "Connect your watch data", T.h); Spacer(Modifier.height(4.dp)); Txt(if (!app.health.available) "Health Connect is not ready on this phone. Update it in the Play Store." else if (more) "Allow all data types, so you can also see calories from movement and days that are older than a month." else "Your OnePlus Watch sends calories, steps, heart rate and sleep to OHealth. OHealth saves them in Health Connect, and Spotter reads them there. Nothing goes to a server.", T.body, Soft); if (app.health.available) { Spacer(Modifier.height(14.dp)); SoftButton(if (more) "Allow more" else "Connect", icon = Ic.heart) { runCatching { ask.launch(app.health.permissions) } } } } }

// ------------------------------------------------------------------ live heart rate
@Composable fun HeartScreen(app: SpotterApp, p: Prefs, nav: NavHostController) {
    val s by app.pulse.state.collectAsStateWithLifecycle(); val found by app.pulse.found.collectAsStateWithLifecycle(); val scope = rememberCoroutineScope(); val ctx = LocalContext.current; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (app.pulse.allowed) app.pulse.search() }; val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { app.pulse.search() }
    fun go() { if (!app.pulse.allowed) ask.launch(Pulse.PERMISSIONS) else app.pulse.search() }; DisposableEffect(Unit) { onDispose { app.pulse.stopSearch() } }
    Page("Live heart rate", back = { nav.popBackStack() }, bottom = 40) {
        item { Card(pad = 20.dp) { HeartNow(app, null) } }
        if (p.heartDevice.isNotEmpty()) item { Card { Txt(p.heartName, T.h); Txt("This sensor connects by itself when a workout starts.", T.small, Soft); Spacer(Modifier.height(12.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { SoftButton(if (s.phase == Pulse.Phase.Off) "Connect" else "Disconnect") { if (s.phase == Pulse.Phase.Off) { if (!app.pulse.allowed) ask.launch(Pulse.PERMISSIONS) else app.pulse.connect(p.heartDevice, p.heartName) } else app.pulse.close() }; SoftButton("Forget", color = Red) { app.pulse.close(); scope.launch { app.settings.update { it.copy(heartDevice = "", heartName = "") } } } } } }
        item { Card { Txt("Find a sensor", T.h); Spacer(Modifier.height(4.dp)); Txt("Works with every chest strap, arm band and watch that can share its heart rate over Bluetooth. On a watch this is often called “Heart rate broadcast” or “Share heart rate”. Switch it on there first.", T.small, Soft); Spacer(Modifier.height(12.dp))
            when (s.phase) { Pulse.Phase.NoAccess -> SoftButton("Allow Bluetooth", icon = Ic.watch) { ask.launch(Pulse.PERMISSIONS) }; Pulse.Phase.BluetoothOff -> SoftButton("Turn on Bluetooth", icon = Ic.watch) { runCatching { enable.launch(android.content.Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)) }.onFailure { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) } }; Pulse.Phase.Searching -> Txt("Searching…", T.strong, modifier = Modifier.shimmer()); else -> SoftButton("Search", icon = Ic.search) { go() } }
            found.forEach { x -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { app.pulse.connect(x.address, x.name); scope.launch { app.settings.update { it.copy(heartDevice = x.address, heartName = x.name) } } }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.watch, null, size = 21.dp); Spacer(Modifier.width(12.dp)); Txt(x.name, T.strong, modifier = Modifier.weight(1f), max = 1); Txt(if (x.signal > -65) "Very near" else if (x.signal > -80) "Near" else "Far", T.small, Soft) } } } }
        item { Card { Txt("OnePlus Watch and other Wear OS watches", T.h); Spacer(Modifier.height(4.dp)); Txt("Open the quick settings on the watch and look for “Connected fitness” or “Heart rate sharing”. If your watch does not have it, install the small app “Spotter Heart” on the watch. You got it together with this app. Start it, then press Search here.", T.small, Soft) } }
        item { Card { Txt("No sensor?", T.h); Spacer(Modifier.height(4.dp)); Txt("Then Spotter shows the newest value from your watch. The watch sends it through OHealth, so it can be some minutes old.", T.small, Soft) } }
    }
}
