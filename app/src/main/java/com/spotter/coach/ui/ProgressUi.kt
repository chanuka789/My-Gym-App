package com.spotter.coach.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.spotter.coach.SpotterApp
import com.spotter.coach.coach.Coach
import com.spotter.coach.data.*
import com.spotter.coach.domain.Progress
import com.spotter.coach.tab
import kotlinx.coroutines.launch
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

private val PARTS = listOf("Training", "Health", "Body")
@Composable fun ProgressScreen(app: SpotterApp, p: Prefs, nav: NavHostController) {
    val scope = rememberCoroutineScope(); val c = app.catalog; val sessions by remember { app.dao.finishedSessions() }.collectAsStateWithLifecycle(emptyList()); val sets by remember { app.dao.allDoneSets() }.collectAsStateWithLifecycle(emptyList()); val weights by remember { app.dao.bodyWeights() }.collectAsStateWithLifecycle(emptyList()); val photos by remember { app.dao.progressPhotos() }.collectAsStateWithLifecycle(emptyList())
    var part by rememberSaveable { mutableIntStateOf(0) }; var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }; var calendar by remember { mutableStateOf(false) }; val day = if (part == 1) rememberDay(app, LocalDate.parse(date), p) else null
    var addWeight by remember { mutableStateOf(false) }; var big by remember { mutableStateOf<ProgressPhoto?>(null) }; val photo = rememberPhoto(app) { path -> scope.launch { app.dao.insert(ProgressPhoto(at = System.currentTimeMillis(), path = path)) } }
    val today = LocalDate.now(); val mon = today.with(DayOfWeek.MONDAY); val days = sessions.map { Fmt.date(it.startedAt) }; val weeks = (7 downTo 0).map { mon.minusWeeks(it.toLong()) }; val ids = sessions.map { it.id }.toSet(); val done = sets.filter { it.sessionId in ids }; val lb = if (p.useLb) 2.20462f else 1f
    Page("Progress", action = { if (part == 1) RoundGlass(Ic.today, "Choose a date") { calendar = true } }) {
        item(key = "parts") { Segments(PARTS, part) { part = it } }
        if (part == 0) {
            item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Tile(Ic.guide, "${sessions.size}", "workouts", Modifier.weight(1f)); Tile(Ic.flame, "${Progress.weekStreak(days, today)}", "week streak", Modifier.weight(1f)); Tile(Ic.scale, short(Progress.volume(done) * lb), if (p.useLb) "lb lifted" else "kg lifted", Modifier.weight(1f)) } }
            if (sessions.isEmpty()) item { Card { Txt("Your progress starts here", T.h); Txt("Finish your first workout to see charts and personal bests.", T.body, Soft) } }
            else {
                val lab = weeks.map { "${it.dayOfMonth}/${it.monthValue}" }; fun inWeek(w: LocalDate) = sessions.filterIndexed { i, _ -> !days[i].isBefore(w) && days[i].isBefore(w.plusWeeks(1)) }.map { it.id }.toSet()
                item { Card { Txt("Workouts each week", T.h); BarsChart(lab, listOf("Workouts" to weeks.map { inWeek(it).size.toFloat() }), highlight = 7, height = 130.dp, goal = "your plan" to p.days.size.toFloat()) } }
                item { Card { Txt("Weight lifted each week", T.h); BarsChart(lab, listOf("Lifted" to weeks.map { w -> val x = inWeek(w); Progress.volume(done.filter { it.sessionId in x }) * lb }), unit = if (p.useLb) "lb" else "kg", highlight = 7, height = 130.dp) } }
            }
            val best = done.filter { it.weightKg > 0 }.groupBy { it.exerciseId }.mapNotNull { (id, l) -> c.ex(id)?.let { e -> Triple(e, l.maxBy { it.weightKg * 1000 + it.reps }, l) } }.sortedByDescending { it.second.at }
            if (best.isNotEmpty()) { item { SectionTitle("Personal bests") }
                best.take(8).forEach { (e, b, l) -> item(key = "b" + e.id) { val perDay = l.groupBy { Fmt.date(it.at) }.toSortedMap().values.map { d -> d.maxOf { it.weightKg } * lb }; Card(onClick = { nav.navigate("exercise/${e.id}") }, pad = 14.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Thumb(thumb("ex_${e.id}"), 56); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Txt(c.title(e), T.strong, max = 2); Txt(Fmt.set(b, e, p.useLb) + "  ·  " + Fmt.day(b.at), T.small, Soft) }; if (perDay.size >= 2) Spark(perDay.takeLast(16), Modifier.size(74.dp, 40.dp)) } } } } }
            if (sessions.isNotEmpty()) { item { SectionTitle("History") }; sessions.take(60).forEach { s -> item(key = "s" + s.id) { val l = done.filter { it.sessionId == s.id }; Card(onClick = { nav.navigate("history/${s.id}") }, pad = 16.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(s.title, T.strong); Txt(Fmt.day(s.startedAt), T.small, Soft) }; Column(horizontalAlignment = Alignment.End) { Txt("${((s.endedAt ?: s.startedAt) - s.startedAt) / 60000} min", T.strong); Txt("${l.size} sets", T.small, Soft) } } } } } }
        }
        if (part == 1 && day != null) healthDay(app, p, nav, day) { date = it.toString() }
        if (part == 2) {
            item { SectionTitle("Body weight", action = "Add") { addWeight = true } }
            item { Card { val l = weights.lastOrNull(); if (l == null) Txt("Add your weight once a week, always at the same time of day.", T.body, Soft) else { Txt(Fmt.kg(l.kg, p.useLb), T.num); val f = weights.first(); if (weights.size > 1) Txt((if (l.kg - f.kg >= 0) "+" else "") + Fmt.kg(l.kg - f.kg, p.useLb) + " since ${Fmt.day(f.at)}", T.small, Soft); val bmi = l.kg / ((p.heightCm / 100f) * (p.heightCm / 100f)); Txt("BMI ${Coach.trim(bmi)}. It does not see muscles, so use it only as a rough number.", T.small, Soft); if (weights.size > 1) { Spacer(Modifier.height(10.dp)); val w = weights.takeLast(40); LinesChart(w.map { "${Fmt.date(it.at).dayOfMonth}/${Fmt.date(it.at).monthValue}" }, listOf("Weight" to w.map { it.kg * lb }), unit = if (p.useLb) "lb" else "kg") } } } }
            weights.takeLast(6).reversed().forEach { w -> item(key = "w" + w.id) { Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { Txt(Fmt.day(w.at), T.body, Soft, Modifier.weight(1f)); Txt(Fmt.kg(w.kg, p.useLb), T.strong); Box(Modifier.size(44.dp).tap(androidx.compose.foundation.shape.CircleShape, squish = .85f) { scope.launch { app.dao.deleteWeight(w.id) } }, Alignment.Center) { Glyph(Ic.trash, "Delete this weight", size = 17.dp, tint = Faint) } } } }
            item { SectionTitle("Progress photos", action = "Add") { photo.camera() } }
            item { if (photos.isEmpty()) Card { Txt("Take one photo a month in the same place and light. The photos stay only in this app.", T.body, Soft); Spacer(Modifier.height(12.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { SoftButton("Take photo", icon = Ic.camera) { photo.camera() }; SoftButton("Gallery", icon = Ic.photo) { photo.gallery() } } } else Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { photos.forEach { f -> Column(Modifier.clickable { big = f }) { Pic(f.path, "Progress photo", Modifier.size(132.dp, 176.dp).clip(RoundedCornerShape(22.dp))); Txt(Fmt.day(f.at), T.tiny, Soft, Modifier.padding(6.dp)) } } } }
        }
    }
    if (calendar) ChooseDate(LocalDate.parse(date), { calendar = false }) { date = it.toString(); calendar = false }
    if (addWeight) { var v by remember { mutableStateOf("") }; AlertDialog({ addWeight = false }, title = { Txt("Your weight today", T.h) }, text = { Field(v, { v = it.take(6) }, if (p.useLb) "Weight in lb" else "Weight in kg", number = true) }, confirmButton = { BigButton("Save") { v.replace(',', '.').toFloatOrNull()?.let { x -> val kg = x / lb; if (kg in 25f..350f) { scope.launch { app.dao.insert(BodyWeight(at = System.currentTimeMillis(), kg = kg)) }; addWeight = false } } } }, dismissButton = { SoftButton("Cancel") { addWeight = false } }) }
    big?.let { f -> AlertDialog({ big = null }, text = { Pic(f.path, "Progress photo", Modifier.fillMaxWidth().aspectRatio(.75f).clip(RoundedCornerShape(20.dp)), androidx.compose.ui.layout.ContentScale.Fit) }, confirmButton = { BigButton("Close") { big = null } }, dismissButton = { SoftButton("Delete", color = Red) { scope.launch { app.dao.delete(f); File(f.path).delete() }; big = null } }) }
}

@Composable fun HistoryScreen(app: SpotterApp, p: Prefs, id: Long, nav: NavHostController) {
    val scope = rememberCoroutineScope(); val s by produceState<Session?>(null, id) { value = app.dao.session(id) }; val sets by remember(id) { app.dao.setsFlow(id) }.collectAsStateWithLifecycle(emptyList()); val sess = s ?: return; val end = sess.endedAt ?: sess.startedAt; val weights by remember { app.dao.bodyWeights() }.collectAsStateWithLifecycle(emptyList()); var del by remember { mutableStateOf(false) }
    // heart rate from the live sensor, or else from the watch
    val beats by produceState(emptyList<Pair<Long, Int>>(), id, end) { val own = app.dao.heart(sess.startedAt, end).map { it.at to it.bpm }; value = own.ifEmpty { runCatching { app.health.heartLine(Instant.ofEpochMilli(sess.startedAt), Instant.ofEpochMilli(end)).map { it.first.toEpochMilli() to it.second } }.getOrDefault(emptyList()) } }
    val hr = beats.takeIf { it.size > 2 }?.let { l -> l.map { it.second }.average().toInt() to l.maxOf { it.second } }; val sec = ((end - sess.startedAt) / 1000).toInt(); val kg = weights.lastOrNull()?.kg; val watchKcal by produceState<Int?>(null, id, end) { value = runCatching { app.health.kcal(Instant.ofEpochMilli(sess.startedAt), Instant.ofEpochMilli(end)) }.getOrNull() }
    Page(sess.title, back = { nav.popBackStack() }, bottom = 40, action = { RoundGlass(Ic.trash, "Delete this workout") { del = true } }) {
        item { Txt(Fmt.day(sess.startedAt), T.body, Soft) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Stat("${sec / 60}", "minutes", Modifier.weight(1f)); Stat("${sets.count { it.done }}", "sets", Modifier.weight(1f)); Stat(Fmt.total(Progress.volume(sets), p.useLb), "lifted", Modifier.weight(1.3f)) } }
        item { val own = kg?.let { if (hr != null) (Progress.kcalPerMinute(hr.first, it, p.age) * sec / 60).toInt() else Progress.kcal(sets, app.catalog, it, sec) }; Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Tile(Ic.flame, (watchKcal ?: own)?.toString() ?: "–", if (watchKcal != null) "kcal, watch" else "kcal, estimate", Modifier.weight(1f)); Tile(Ic.heart, hr?.first?.toString() ?: "–", "average bpm", Modifier.weight(1f)); Tile(Ic.bolt, hr?.second?.toString() ?: "–", "highest bpm", Modifier.weight(1f)) } }
        if (hr != null) item { Card { Txt("Heart rate", T.h); val n = 60; val step = ((end - sess.startedAt) / n).coerceAtLeast(1); val v = (0 until n).map { i -> beats.filter { (it.first - sess.startedAt) / step == i.toLong() }.map { it.second }.takeIf { it.isNotEmpty() }?.average()?.toFloat() }; LinesChart((0 until n).map { "${it * step / 60000} min" }, listOf("Heart rate" to v), unit = "bpm", color = Red, height = 140.dp) { "${it.toInt()}" } } }
        if (kg == null) item { Txt("Add your body weight in Progress, Body to see burned calories.", T.small, Soft) }
        if (hr == null && System.currentTimeMillis() - end < 3_600_000) item { Txt("Heart rate from your watch can take 15 minutes or more to arrive.", T.small, Soft) }
        sets.groupBy { it.exerciseId }.forEach { (x, l) -> val e = app.catalog.ex(x); item(key = x) { Card(onClick = { if (e != null) nav.navigate("exercise/$x") }, pad = 14.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Thumb(thumb("ex_$x"), 60); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Txt(e?.let(app.catalog::title) ?: x, T.strong, max = 2); Txt(l.joinToString("   ") { Fmt.set(it, e, p.useLb) }, T.small, Soft) } } } } }
        item { SoftButton("Ask the coach about this workout", Modifier.fillMaxWidth(), Ic.coach) { app.coach.send("How was my workout from ${Fmt.day(sess.startedAt)}, and what should I change next time?", fresh = true); nav.tab("coach") } }
    }
    if (del) AlertDialog({ del = false }, title = { Txt("Delete this workout?", T.h) }, text = { Txt("The sets and records of this workout will be removed.", T.body, Soft) }, confirmButton = { BigButton("Delete", danger = true) { del = false; scope.launch { app.dao.deleteSession(id); nav.popBackStack() } } }, dismissButton = { SoftButton("Keep") { del = false } })
}
