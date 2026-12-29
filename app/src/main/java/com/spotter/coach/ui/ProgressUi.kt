package com.spotter.coach.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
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
import kotlinx.coroutines.launch
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable fun ProgressScreen(app: SpotterApp, p: Prefs, nav: NavHostController) {
    val scope = rememberCoroutineScope(); val c = app.catalog; val sessions by app.dao.finishedSessions().collectAsStateWithLifecycle(emptyList()); val sets by app.dao.allDoneSets().collectAsStateWithLifecycle(emptyList()); val weights by app.dao.bodyWeights().collectAsStateWithLifecycle(emptyList()); val photos by app.dao.progressPhotos().collectAsStateWithLifecycle(emptyList()); val health = rememberHealth(app)
    var addWeight by remember { mutableStateOf(false) }; var big by remember { mutableStateOf<ProgressPhoto?>(null) }; val photo = rememberPhoto(app) { path -> scope.launch { app.dao.insert(ProgressPhoto(at = System.currentTimeMillis(), path = path)) } }
    val today = LocalDate.now(); val mon = today.with(DayOfWeek.MONDAY); val days = sessions.map { Fmt.date(it.startedAt) }; val weeks = (7 downTo 0).map { mon.minusWeeks(it.toLong()) }; val ids = sessions.map { it.id }.toSet(); val done = sets.filter { it.sessionId in ids }
    Page("Progress") {
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Stat("${sessions.size}", "workouts", Modifier.weight(1f)); Stat("${Progress.weekStreak(days, today)}", "weeks in a row", Modifier.weight(1f)); Stat(short(Progress.volume(done) * if (p.useLb) 2.20462f else 1f), if (p.useLb) "lb lifted" else "kg lifted", Modifier.weight(1f)) } }
        if (sessions.isEmpty()) item { Card { Txt("Your progress starts here", T.h); Txt("Finish your first workout to see charts and personal bests.", T.body, Soft) } }
        else item { Card { Txt("Workouts each week", T.h); Spacer(Modifier.height(14.dp)); Bars(weeks.map { w -> days.count { !it.isBefore(w) && it.isBefore(w.plusWeeks(1)) }.toFloat() }, weeks.map { "${it.dayOfMonth}/${it.monthValue}" }) } }
        val best = done.filter { it.weightKg > 0 }.groupBy { it.exerciseId }.mapNotNull { (id, l) -> c.ex(id)?.let { e -> Triple(e, l.maxBy { it.weightKg * 1000 + it.reps }, l) } }.sortedByDescending { it.second.at }
        if (best.isNotEmpty()) { item { SectionTitle("Personal bests") }
            best.take(8).forEach { (e, b, l) -> item(key = "b" + e.id) { val perDay = l.groupBy { Fmt.date(it.at) }.toSortedMap().values.map { d -> d.maxOf { it.weightKg } }; Card(onClick = { nav.navigate("exercise/${e.id}") }, pad = 14.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Thumb("thumbs/ex_${e.id}.webp", 56); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Txt(c.title(e), T.strong, max = 2); Txt(Fmt.set(b, e, p.useLb) + "  ·  " + Fmt.day(b.at), T.small, Soft) } }; if (perDay.size >= 3) { Spacer(Modifier.height(8.dp)); LineChart(perDay.takeLast(20), Modifier.height(64.dp)) } } } } }
        item { SectionTitle("Body weight", action = "Add") { addWeight = true } }
        item { Card { val l = weights.lastOrNull(); if (l == null) Txt("Add your weight once a week, always at the same time of day.", T.body, Soft) else { Txt(Fmt.kg(l.kg, p.useLb), T.num); val f = weights.first(); if (weights.size > 1) Txt((if (l.kg - f.kg >= 0) "+" else "") + Fmt.kg(l.kg - f.kg, p.useLb) + " since ${Fmt.day(f.at)}", T.small, Soft); if (weights.size > 1) { Spacer(Modifier.height(10.dp)); LineChart(weights.takeLast(40).map { it.kg }) } } } }
        if (health != null && health.week.any { it.steps > 0 || it.sleepMin > 0 }) { item { SectionTitle("From your watch") }; val lab = health.week.map { it.date.dayOfWeek.name.take(1) + it.date.dayOfWeek.name.drop(1).take(1).lowercase() }
            item { Card { Txt("Steps", T.h); Spacer(Modifier.height(12.dp)); Bars(health.week.map { it.steps.toFloat() }, lab, text = { short(it) }) } }
            if (health.week.any { it.sleepMin > 0 }) item { Card { Txt("Sleep in hours", T.h); Spacer(Modifier.height(12.dp)); Bars(health.week.map { it.sleepMin / 60f }, lab, text = { "%.1f".format(it) }) } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Stat(health.lastHr?.toString() ?: "–", "last bpm", Modifier.weight(1f)); Stat(health.hrvMs?.toString() ?: "–", "HRV in ms", Modifier.weight(1f)); Stat(health.vo2max?.let { Coach.trim(it) } ?: "–", "VO2 max", Modifier.weight(1f)) } }
            health.workouts.take(4).forEach { w -> item { Card(pad = 16.dp) { Row { Column(Modifier.weight(1f)) { Txt(w.title, T.strong); Txt(Fmt.day(w.start.atZone(ZoneId.systemDefault()).toLocalDate()), T.small, Soft) }; Column(horizontalAlignment = Alignment.End) { Txt("${w.minutes} min", T.strong); if (w.avgHr != null) Txt("${w.avgHr} bpm average", T.small, Soft) } } } } } }
        item { SectionTitle("Progress photos", action = "Add") { photo.camera() } }
        item { if (photos.isEmpty()) Card { Txt("Take one photo a month in the same place and light. The photos stay only in this app.", T.body, Soft); Spacer(Modifier.height(12.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { SoftButton("Take photo", icon = Ic.camera) { photo.camera() }; SoftButton("Gallery", icon = Ic.photo) { photo.gallery() } } } else Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { photos.forEach { f -> Column(Modifier.clickable { big = f }) { Pic(f.path, "Progress photo", Modifier.size(132.dp, 176.dp).clip(RoundedCornerShape(22.dp))); Txt(Fmt.day(f.at), T.tiny, Soft, Modifier.padding(6.dp)) } } } }
        if (sessions.isNotEmpty()) { item { SectionTitle("History") }; sessions.take(40).forEach { s -> item(key = "s" + s.id) { val l = done.filter { it.sessionId == s.id }; Card(onClick = { nav.navigate("history/${s.id}") }, pad = 16.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(s.title, T.strong); Txt(Fmt.day(s.startedAt), T.small, Soft) }; Column(horizontalAlignment = Alignment.End) { Txt("${((s.endedAt ?: s.startedAt) - s.startedAt) / 60000} min", T.strong); Txt("${l.size} sets", T.small, Soft) } } } } } }
    }
    if (addWeight) { var v by remember { mutableStateOf("") }; AlertDialog({ addWeight = false }, title = { Txt("Your weight today", T.h) }, text = { Field(v, { v = it.take(6) }, if (p.useLb) "Weight in lb" else "Weight in kg", number = true) }, confirmButton = { BigButton("Save") { v.replace(',', '.').toFloatOrNull()?.let { x -> val kg = if (p.useLb) x / 2.20462f else x; if (kg in 25f..350f) { scope.launch { app.dao.insert(BodyWeight(at = System.currentTimeMillis(), kg = kg)) }; addWeight = false } } } }, dismissButton = { SoftButton("Cancel") { addWeight = false } }) }
    big?.let { f -> AlertDialog({ big = null }, text = { Pic(f.path, "Progress photo", Modifier.fillMaxWidth().aspectRatio(.75f).clip(RoundedCornerShape(20.dp)), androidx.compose.ui.layout.ContentScale.Fit) }, confirmButton = { BigButton("Close") { big = null } }, dismissButton = { SoftButton("Delete", color = Red) { scope.launch { app.dao.delete(f); File(f.path).delete() }; big = null } }) }
}
private fun short(v: Float) = when { v >= 1_000_000 -> "%.1fM".format(v / 1_000_000); v >= 10_000 -> "${(v / 1000).toInt()}k"; v >= 1000 -> "%.1fk".format(v / 1000); else -> "${v.toInt()}" }

@Composable fun HistoryScreen(app: SpotterApp, p: Prefs, id: Long, nav: NavHostController) {
    val scope = rememberCoroutineScope(); val s by produceState<Session?>(null, id) { value = app.dao.session(id) }; val sets by app.dao.setsFlow(id).collectAsStateWithLifecycle(emptyList()); val sess = s ?: return; val end = sess.endedAt ?: sess.startedAt; val weights by app.dao.bodyWeights().collectAsStateWithLifecycle(emptyList()); var del by remember { mutableStateOf(false) }
    val hr by produceState<Pair<Int, Int>?>(null, id, end) { value = runCatching { app.health.heartRate(Instant.ofEpochMilli(sess.startedAt), Instant.ofEpochMilli(end)) }.getOrNull() }; val sec = ((end - sess.startedAt) / 1000).toInt(); val kg = weights.lastOrNull()?.kg
    Page(sess.title, back = { nav.popBackStack() }, bottom = 40, action = { RoundGlass(Ic.trash, "Delete this workout") { del = true } }) {
        item { Txt(Fmt.day(sess.startedAt), T.body, Soft) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Stat("${sec / 60} min", "time", Modifier.weight(1f)); Stat("${sets.count { it.done }}", "sets", Modifier.weight(1f)); Stat(Fmt.total(Progress.volume(sets), p.useLb), "lifted", Modifier.weight(1.3f)) } }
        if (hr != null || kg != null) item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { hr?.let { Stat("${it.first}", "average bpm", Modifier.weight(1f)); Stat("${it.second}", "highest bpm", Modifier.weight(1f)) }; if (kg != null) Stat("${Progress.kcal(4f, kg, sec)}", "kcal, estimate", Modifier.weight(1f)) } }
        if (hr == null && System.currentTimeMillis() - end < 3_600_000) item { Txt("Heart rate from your watch can take 15 minutes or more to arrive.", T.small, Soft) }
        sets.groupBy { it.exerciseId }.forEach { (x, l) -> val e = app.catalog.ex(x); item(key = x) { Card(onClick = { if (e != null) nav.navigate("exercise/$x") }, pad = 14.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Thumb("thumbs/ex_$x.webp", 60); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Txt(e?.let(app.catalog::title) ?: x, T.strong, max = 2); Txt(l.joinToString("   ") { Fmt.set(it, e, p.useLb) }, T.small, Soft) } } } } }
        item { SoftButton("Ask the coach about this workout", Modifier.fillMaxWidth(), Ic.coach) { app.coach.send("How was my last workout, and what should I change next time?", null); nav.navigate("coach") } }
    }
    if (del) AlertDialog({ del = false }, title = { Txt("Delete this workout?", T.h) }, text = { Txt("The sets and records of this workout will be removed.", T.body, Soft) }, confirmButton = { BigButton("Delete") { del = false; scope.launch { app.dao.deleteSession(id); nav.popBackStack() } } }, dismissButton = { SoftButton("Keep") { del = false } })
}
