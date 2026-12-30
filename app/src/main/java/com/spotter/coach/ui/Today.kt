package com.spotter.coach.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.spotter.coach.SpotterApp
import com.spotter.coach.coach.Coach
import com.spotter.coach.data.*
import com.spotter.coach.domain.Plan
import com.spotter.coach.domain.Progress
import com.spotter.coach.health.HealthDay
import com.spotter.coach.notify.Notify
import com.spotter.coach.tab
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

private val DAY = listOf("M", "T", "W", "T", "F", "S", "S")

/** Watch data. It is read again each time the user comes back to the app. */
@Composable fun rememberHealth(app: SpotterApp): HealthDay? {
    var visit by remember { mutableIntStateOf(0) }; LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { visit++ }
    val h by produceState<HealthDay?>(null, visit) { runCatching { app.health.today() }.onSuccess { value = it } }; return h
}

@Composable fun TodayScreen(app: SpotterApp, p: Prefs, nav: NavHostController) {
    val scope = rememberCoroutineScope(); val c = app.catalog; val today = LocalDate.now(); val active by remember { app.dao.activeSession() }.collectAsStateWithLifecycle(null); val finished by remember { app.dao.finishedSessions() }.collectAsStateWithLifecycle(emptyList()); val health = rememberHealth(app)
    val days = remember(p) { Plan.days(c, p) }; val next = Plan.next(days, finished.firstOrNull { it.day.isNotEmpty() }?.day); val doneDays = finished.map { Fmt.date(it.startedAt) }; val trainedToday = today in doneDays; val isDay = Plan.isTrainingDay(p, today); val week = Plan.week(p, today)
    val hour = LocalTime.now().hour
    Page(if (hour < 12) "Good morning" else if (hour < 18) "Good afternoon" else "Good evening", action = { RoundGlass(Ic.gear, "Settings") { nav.navigate("settings") } }) {
        item { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { val mon = today.with(DayOfWeek.MONDAY); (0..6).forEach { i -> val d = mon.plusDays(i.toLong()); val done = d in doneDays; val plan = Plan.isTrainingDay(p, d)
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Txt(DAY[i], T.tiny, if (d == today) Ink else Faint); Spacer(Modifier.height(6.dp)); Box(Modifier.size(38.dp).then(if (done) Modifier.clip(CircleShape).background(Ink) else if (plan) Modifier.glass(CircleShape) else Modifier), Alignment.Center) { if (done) Glyph(Ic.check, "Done", size = 17.dp, tint = Night) else Txt("${d.dayOfMonth}", T.tiny, if (d == today) Ink else if (plan) Soft else Faint) } } } } }
        val a = active
        if (a != null) item { Card(onClick = { nav.navigate("session") }) { Txt("Workout running", T.small, Soft); Txt(a.title, T.title); Spacer(Modifier.height(14.dp)); BigButton("Continue", Modifier.fillMaxWidth(), Ic.play) { nav.navigate("session") } } }
        else item {
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(30.dp), 1.15f)) {
                Row(Modifier.fillMaxWidth().height(132.dp)) { next.items.drop(1).take(3).forEach { Pic(thumb("ex_${it.exercise.id}"), null, Modifier.weight(1f).fillMaxHeight()) } }
                Column(Modifier.padding(20.dp)) {
                    Txt(if (trainedToday) "Done for today. Next workout" else if (isDay) "Today’s workout" else "Rest day. Your next workout", T.small, Soft); Txt(next.title, T.title); Txt("${next.items.size} exercises, about ${next.minutes} minutes" + if (week <= Plan.WEEKS) ". Week $week of ${Plan.WEEKS}" else "", T.small, Soft); Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { BigButton("Start", Modifier.weight(1f), Ic.play) { scope.launch { app.workouts.start(next); nav.navigate("session") } }; SoftButton("View", Modifier.height(54.dp)) { nav.navigate("day/${next.key}") } }
                }
            }
        }
        health?.recovery?.let { r -> item { Card { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.heart, null); Spacer(Modifier.width(14.dp)); Txt(r, T.body) } } } }
        if (health != null && (health.steps > 0 || health.restingHr != null || health.sleepMin > 0)) item { Column(Modifier.fillMaxWidth().tap(RoundedCornerShape(24.dp), label = "Open your health day") { nav.navigate("health/$today") }.glass().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Txt("My day", T.h, modifier = Modifier.weight(1f)); Txt("All details", T.small, Soft); Glyph(Ic.more, null, size = 16.dp, tint = Faint) }; Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Fact(Ic.flame, if (health.kcal > 0) "%,d".format(health.kcal) else if (health.activeKcal > 0) "%,d".format(health.activeKcal) else "–", "kcal burned", Modifier.weight(1.1f)); Fact(Ic.shoe, "%,d".format(health.steps), "steps", Modifier.weight(1f)); Fact(Ic.heart, health.restingHr?.toString() ?: "–", "resting", Modifier.weight(.8f)); Fact(Ic.moon, if (health.sleepMin > 0) Fmt.hm(health.sleepMin) else "–", "sleep", Modifier.weight(1f)) } } }
        else if (health != null) item { Card(onClick = { nav.navigate("health/$today") }, pad = 16.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.watch, null, size = 24.dp); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Txt("Calories, heart and sleep", T.strong); Txt("Connect your watch data to see every day here.", T.small, Soft) }; Glyph(Ic.more, null, size = 18.dp, tint = Faint) } } }
        item { SectionTitle("Quick start") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { listOf("treadmill_walk", "arm_circles", "childs_pose").mapNotNull(c::ex).zip(listOf("Walk", "Warm up", "Stretch")).forEach { (e, t) -> Column(Modifier.weight(1f).tap(RoundedCornerShape(22.dp)) { nav.navigate(if (t == "Walk") "exercise/${e.id}" else "equipment/warmup") }.glass(RoundedCornerShape(22.dp))) { Pic(thumb("ex_${e.id}"), null, Modifier.fillMaxWidth().aspectRatio(1.1f)); Txt(t, T.strong, modifier = Modifier.padding(12.dp), max = 1) } } } }
        item { SectionTitle("All plan days") }
        days.forEach { d -> item(key = "d" + d.key) { Card(onClick = { nav.navigate("day/${d.key}") }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(d.title, T.strong); Txt(d.items.drop(1).take(4).joinToString { it.exercise.name }, T.small, Soft, max = 2) }; Glyph(Ic.more, null, size = 20.dp, tint = Faint) } } } }
    }
}

@Composable fun DayScreen(app: SpotterApp, p: Prefs, key: String, nav: NavHostController) {
    val scope = rememberCoroutineScope(); val d = Plan.days(app.catalog, p).firstOrNull { it.key == key } ?: return NotFound { nav.popBackStack() }; var edit by remember { mutableStateOf(false) }
    fun save(ids: List<String>?) = scope.launch { app.settings.update { it.copy(customDays = if (ids == null) it.customDays - key else it.customDays + (key to ids)) } }
    Page(d.title, back = { nav.popBackStack() }, bottom = 40, action = { RoundGlass(if (edit) Ic.check else Ic.edit, if (edit) "Finish editing" else "Edit this day") { edit = !edit } }) {
        item { Txt("About ${d.minutes} minutes. Rest between sets is included.", T.body, Soft) }
        d.items.forEachIndexed { i, it -> item(key = it.exercise.id) { val ids = d.items.map { x -> x.exercise.id }
            ExerciseRow(app.catalog, it.exercise, (if (it.why.isNotEmpty()) it.why + ": " else "") + Fmt.plan(it), end = { if (edit) Row { if (i > 0) RoundGlass(Ic.back, "Move up", Modifier.padding(end = 6.dp), 44.dp) { save(ids.toMutableList().apply { add(i - 1, removeAt(i)) }) }; RoundGlass(Ic.trash, "Remove", size = 44.dp, tint = Red) { if (ids.size > 1) save(ids - it.exercise.id) } } else Glyph(Ic.more, null, size = 20.dp, tint = Faint) }) { nav.navigate("exercise/${it.exercise.id}") } } }
        if (edit) item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { SoftButton("Add an exercise from the guide", Modifier.fillMaxWidth(), Ic.plus) { nav.tab("guide") }; if (key in p.customDays) SoftButton("Back to the original plan", Modifier.fillMaxWidth()) { save(null) } } }
        else item { BigButton("Start this workout", Modifier.fillMaxWidth(), Ic.play) { scope.launch { app.workouts.start(d); nav.navigate("session") { popUpTo("today") } } } }
    }
}

// ------------------------------------------------------------------ running workout
@Composable fun SessionScreen(app: SpotterApp, p: Prefs, nav: NavHostController) {
    val scope = rememberCoroutineScope(); val c = app.catalog; val running by remember { app.dao.activeSession().map { listOf(it) } }.collectAsStateWithLifecycle(null as List<com.spotter.coach.data.Session?>?); val sess = (running ?: return Box(Modifier.fillMaxSize())).first() // nothing is drawn until the workout is read
    if (sess == null) { Box(Modifier.fillMaxSize(), Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Txt("No workout is running", T.h); Spacer(Modifier.height(14.dp)); BigButton("Go to Today") { nav.tab("today") } } }; return }
    val read by remember(sess.id) { app.dao.setsFlow(sess.id) }.collectAsStateWithLifecycle(null as List<SetEntry>?); val sets = read ?: return Box(Modifier.fillMaxSize()); var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; LaunchedEffect(Unit) { while (isActive) { now = System.currentTimeMillis(); delay(500) } }
    val rest by app.rest.state.collectAsStateWithLifecycle(); var ask by remember { mutableStateOf(false) }; var best by remember { mutableStateOf<String?>(null) }; val done = sets.count { it.done }; val haptic = LocalHapticFeedback.current
    LaunchedEffect(rest, now) { rest?.let { if (now >= it.endAt) { app.rest.stop(); if (p.restSound) app.sounds.bell(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) } } }
    val pulse by app.pulse.state.collectAsStateWithLifecycle(); val weight by produceState<Float?>(null) { value = app.dao.bodyWeights().first().lastOrNull()?.kg }; val spent = ((now - sess.startedAt) / 1000).toInt().coerceAtLeast(0)
    LaunchedEffect(sess.id, p.heartDevice) { if (p.heartDevice.isNotEmpty() && app.pulse.allowed && pulse.phase == com.spotter.coach.health.Pulse.Phase.Off) app.pulse.connect(p.heartDevice, p.heartName) }
    Box(Modifier.fillMaxSize()) {
        Page(sess.title, back = { nav.tab("today") }, bottom = 130, action = { HeartPill(app, p.age) { nav.navigate("heart") } }) {
            item { Card(pad = 16.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1.1f)) { Txt(Fmt.time(spent), T.num, max = 1); Txt("time", T.micro, Soft) }; Column(Modifier.weight(1f)) { Txt("${Progress.kcal(sets, c, weight ?: 75f, spent)}", T.num, max = 1); Txt("kcal, estimate", T.micro, Soft) }; Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.CenterVertically) { val live = pulse.phase == com.spotter.coach.health.Pulse.Phase.Live && pulse.bpm > 0; Beating(if (live) pulse.bpm else 0, 20); Spacer(Modifier.width(6.dp)); Txt(if (live) "${pulse.bpm}" else "–", T.num, max = 1) }; Txt(if (pulse.bpm > 0) ZONES[Progress.heartZone(p.age, pulse.bpm)] else "heart rate", T.micro, Soft, max = 1) } }
                if (pulse.line.size > 3) { Spacer(Modifier.height(10.dp)); Spark(pulse.line.map { it.toFloat() }, Modifier.fillMaxWidth().height(44.dp), Red); Spacer(Modifier.height(8.dp)); ZoneBar(Progress.heartZone(p.age, pulse.bpm)) } } }
            item { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(veil(.18f))) { Box(Modifier.fillMaxWidth(if (sets.isEmpty()) 0f else done / sets.size.toFloat()).fillMaxHeight().clip(CircleShape).background(Ink)) }; Spacer(Modifier.width(12.dp)); Txt("$done of ${sets.size} sets", T.small, Soft) } }
            best?.let { b -> item { Card { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.starOn, null); Spacer(Modifier.width(12.dp)); Column { Txt("New personal best", T.h); Txt(b, T.body, Soft) } } } } }
            sets.groupBy { it.exerciseId }.entries.sortedBy { it.value.first().exerciseOrder }.forEach { (id, l) -> val e = c.ex(id) ?: return@forEach
                item(key = id) { SessionExercise(app, p, e, l, open = { nav.navigate("exercise/$id") }, onDone = { set, d -> scope.launch { if (d) haptic.performHapticFeedback(HapticFeedbackType.LongPress); app.workouts.setDone(set, d)?.let { b -> best = b; if (p.records) Notify.record(app, b) } } }) } }
            item { SoftButton("Add an exercise", Modifier.fillMaxWidth(), Ic.plus) { nav.tab("guide") } }
        }
        Column(Modifier.align(Alignment.BottomCenter).fadeUp().navigationBarsPadding().padding(horizontal = 18.dp).padding(top = 30.dp, bottom = 12.dp)) {
            val r = rest
            if (r != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Panel).glass(RoundedCornerShape(30.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                val left = ((r.endAt - now) / 1000f).coerceAtLeast(0f); Box(Modifier.size(58.dp), Alignment.Center) { Ring(left / r.total, Modifier.fillMaxSize()); Txt("${kotlin.math.ceil(left).toInt()}", T.h) }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Txt("Rest", T.strong); Txt("Next: ${r.next}", T.small, Soft, max = 2) }; SoftButton("Skip") { app.rest.stop(); Notify.cancelRest(app) }
            } else BigButton(if (done == sets.size && done > 0) "Finish workout" else "Finish", Modifier.fillMaxWidth(), Ic.check) { if (done < sets.size) { ask = true } else scope.launch { val id = sess.id; if (app.workouts.finish(id)) nav.navigate("history/$id") { popUpTo("today") } else nav.tab("today") } }
        }
    }
    if (ask) AlertDialog({ ask = false }, title = { Txt(if (done == 0) "Stop this workout?" else "Finish now?", T.h) }, text = { Txt(if (done == 0) "You have not finished a set yet, so nothing will be saved." else "$done finished sets will be saved. The other sets will be removed.", T.body, Soft) },
        confirmButton = { BigButton(if (done == 0) "Stop" else "Finish") { ask = false; scope.launch { val id = sess.id; if (app.workouts.finish(id)) nav.navigate("history/$id") { popUpTo("today") } else nav.tab("today") } } }, dismissButton = { SoftButton("Keep going") { ask = false } })
}

@Composable private fun SessionExercise(app: SpotterApp, p: Prefs, e: Exercise, sets: List<SetEntry>, open: () -> Unit, onDone: (SetEntry, Boolean) -> Unit) {
    val scope = rememberCoroutineScope(); val allDone = sets.all { it.done }; val hint by produceState<String?>(null, e.id) { val r = app.dao.recentSets(e.id); value = Progress.suggest(e, r)?.text ?: r.groupBy { it.sessionId }.values.firstOrNull()?.let { l -> "Last time: " + l.joinToString { Fmt.set(it, e, p.useLb) } } }
    val note by produceState<String?>(null, e.eq) { value = app.dao.machineNote(e.eq)?.note?.takeIf { it.isNotBlank() } }
    Card(pad = 14.dp) {
        Row(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = open), verticalAlignment = Alignment.CenterVertically) { Thumb(thumb("ex_${e.id}"), 64); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Txt(app.catalog.title(e), T.strong, max = 2); Txt("Target " + if (e.isCardio) Fmt.time(sets[0].seconds) else if (e.isTimed) e.reps else "${e.reps} reps", T.small, Soft) }; if (allDone) Glyph(Ic.check, "Done") else Txt("How to", T.small, Soft) }
        if (hint != null) Txt(hint!!, T.small, Soft, Modifier.padding(top = 10.dp)); if (note != null) Txt("My settings: $note", T.small, Ink, Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        sets.forEach { s -> if (e.isTimed) TimedSet(app, s, e, onDone) else RepSet(app, p, s, e, onDone) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt("Add set", T.small, Soft, Modifier.clip(CircleShape).clickable { scope.launch { app.workouts.addSet(sets.last()) } }.padding(12.dp)); Txt(if (sets.size > 1 && !sets.last().done) "Remove last" else "Remove exercise", T.small, Soft, Modifier.clip(CircleShape).clickable { scope.launch { if (sets.size > 1 && !sets.last().done) app.dao.delete(sets.last()) else app.dao.deleteExercise(sets[0].sessionId, e.id) } }.padding(12.dp)) }
    }
}
@Composable private fun DoneKey(on: Boolean, onClick: () -> Unit) = Box(Modifier.size(48.dp).tap(CircleShape, squish = .82f, onClick = onClick).then(if (on) Modifier.background(Ink) else Modifier.glass(CircleShape)), Alignment.Center) { Glyph(Ic.check, if (on) "Set finished" else "Mark set as finished", size = 20.dp, tint = if (on) Night else Ink) }

@Composable private fun RepSet(app: SpotterApp, p: Prefs, s: SetEntry, e: Exercise, onDone: (SetEntry, Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    fun up(n: SetEntry) { scope.launch { app.dao.update(n) } }
    val step = if (p.useLb) 2.268f else if (e.eq == "dumbbells") 1f else 2.5f
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (e.usesWeight) Stepper(if (p.useLb) "${Coach.trim(Math.round(s.weightKg * 2.20462f).toFloat())}" else Coach.trim(s.weightKg), if (p.useLb) "lb" else "kg", Modifier.weight(1.15f), !s.done, { up(s.copy(weightKg = (s.weightKg - step).coerceAtLeast(0f))) }) { up(s.copy(weightKg = s.weightKg + step)) }
        Stepper("${s.reps}", "reps", Modifier.weight(1f), !s.done, { up(s.copy(reps = (s.reps - 1).coerceAtLeast(0))) }) { up(s.copy(reps = s.reps + 1)) }
        DoneKey(s.done) { onDone(s, !s.done) }
    }
}
@Composable private fun Stepper(v: String, unit: String, modifier: Modifier, on: Boolean, minus: () -> Unit, plus: () -> Unit) = Row(modifier.height(52.dp).glass(CircleShape, if (on) 1f else .5f), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Box(Modifier.size(42.dp, 52.dp).clickable(on, onClick = minus), Alignment.Center) { Glyph(Ic.minus, "Less $unit", size = 17.dp, tint = if (on) Ink else Faint) }; Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Txt(v, T.strong, max = 1); Txt(unit, T.tiny.copy(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp)), Soft, max = 1) }; Box(Modifier.size(42.dp, 52.dp).clickable(on, onClick = plus), Alignment.Center) { Glyph(Ic.plus, "More $unit", size = 17.dp, tint = if (on) Ink else Faint) }
}

/** Countdown for planks, stretches and cardio. It keeps the right time when the screen is off. */
@Composable private fun TimedSet(app: SpotterApp, s: SetEntry, e: Exercise, onDone: (SetEntry, Boolean) -> Unit) {
    var endAt by rememberSaveable(s.id) { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val target = s.seconds.coerceAtLeast(5)
    val scope = rememberCoroutineScope()
    val left = if (endAt == 0L) target else ((endAt - now + 999) / 1000).toInt().coerceAtLeast(0)
    LaunchedEffect(endAt) { while (endAt > 0) { now = System.currentTimeMillis(); if (now >= endAt) { endAt = 0; onDone(s, true) }; delay(200) } }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        val step = if (target >= 180) 60 else 5
        if (endAt == 0L) Stepper(Fmt.time(target), if (target >= 60) "min" else "sec", Modifier.weight(1f), !s.done, { scope.launch { app.dao.update(s.copy(seconds = (target - step).coerceAtLeast(5))) } }) { scope.launch { app.dao.update(s.copy(seconds = target + step)) } }
        else Row(Modifier.weight(1f).height(52.dp).glass(CircleShape).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) { Txt(Fmt.time(left), T.h, modifier = Modifier.weight(1f)); Box(Modifier.width(90.dp).height(6.dp).clip(CircleShape).background(veil(.18f))) { Box(Modifier.fillMaxWidth(1f - left / target.toFloat()).fillMaxHeight().background(Ink)) } }
        if (!s.done) RoundGlass(if (endAt == 0L) Ic.play else Ic.pause, if (endAt == 0L) "Start timer" else "Stop timer") { if (endAt == 0L) { endAt = System.currentTimeMillis() + target * 1000L } else { val spent = target - left; endAt = 0; if (spent >= 5) scope.launch { app.dao.update(s.copy(seconds = target - spent)) } } }
        DoneKey(s.done) { endAt = 0; onDone(s, !s.done) }
    }
}

// ------------------------------------------------------------------ first start
@Composable fun Onboarding(app: SpotterApp) {
    var step by rememberSaveable { mutableIntStateOf(0) }; var goal by rememberSaveable { mutableStateOf("health") }; var age by rememberSaveable { mutableStateOf("25") }; var height by rememberSaveable { mutableStateOf("170") }; var weight by rememberSaveable { mutableStateOf("") }
    var days by remember { mutableStateOf(setOf(1, 3, 5)) }; var hurt by remember { mutableStateOf(setOf<String>()) }; var heart by rememberSaveable { mutableStateOf(false) }; val scope = rememberCoroutineScope(); val c = app.catalog
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { step++ }
    val health = rememberLauncherForActivityResult(androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()) { step++ }
    fun finish() = scope.launch {
        weight.replace(',', '.').toFloatOrNull()?.takeIf { it in 25f..350f }?.let { app.dao.insert(BodyWeight(at = System.currentTimeMillis(), kg = it)) }
        app.settings.update { it.copy(onboarded = true, goal = goal, age = age.toIntOrNull()?.coerceIn(12, 100) ?: 25, heightCm = height.toIntOrNull()?.coerceIn(100, 230) ?: 170, days = days.sorted(), injuries = hurt.toList() + if (heart) listOf("heart") else emptyList(), planStart = LocalDate.now().toEpochDay()) }
        Notify.schedule(app, app.settings.prefs.first())
    }
    BackHandler(step > 0) { step-- }
    Box(Modifier.fillMaxSize().studio()) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 22.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 34.dp), Arrangement.spacedBy(14.dp)) {
                when (step) {
                    0 -> { Pic(thumb("ex_pec_deck_fly"), null, Modifier.fillMaxWidth().aspectRatio(1.05f).clip(RoundedCornerShape(34.dp))); Spacer(Modifier.height(6.dp)); Txt("Welcome to Spotter", T.hero); Txt("Your gym coach on your phone. You will see yourself doing ${c.exercises.size} exercises on ${c.equipment.size} machines and tools, step by step.", T.body, Soft); Txt("Everything stays on this phone. Only the AI coach uses the internet, and only when you ask it something.", T.body, Soft) }
                    1 -> { Txt("What is your goal?", T.hero); listOf("health" to "Be healthier and fitter", "muscle" to "Build muscle", "strength" to "Get stronger", "fat" to "Lose fat").forEach { (k, t) -> Pick(t, goal == k) { goal = k } } }
                    2 -> { Txt("About you", T.hero); Txt("Used for heart-rate targets and energy estimates.", T.body, Soft); Label("Age"); Field(age, { age = it.filter(Char::isDigit).take(3) }, "Age", number = true); Label("Height in cm"); Field(height, { height = it.filter(Char::isDigit).take(3) }, "Height in cm", number = true); Label("Weight in kg (optional)"); Field(weight, { weight = it.take(6) }, "Weight in kg", number = true) }
                    3 -> { Txt("Which days can you train?", T.hero); Txt("Three days a week is a good start. Leave a rest day between them if you can.", T.body, Soft); listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday").forEachIndexed { i, d -> Pick(d, (i + 1) in days) { days = if ((i + 1) in days) days - (i + 1) else days + (i + 1) } } }
                    4 -> { Txt("Is anything sensitive?", T.hero); Txt("The plan will avoid exercises that often disturb these areas.", T.body, Soft); listOf("shoulder" to "Shoulder", "back" to "Back", "knee" to "Knee", "wrist" to "Wrist or elbow").forEach { (k, t) -> Pick(t, k in hurt) { hurt = if (k in hurt) hurt - k else hurt + k } }; Pick("I have a heart condition, chest pain or often feel dizzy", heart) { heart = !heart }; if (heart) Card { Txt("Please speak to a doctor before you start training.", T.strong, Red); Txt("Until then, use the app only to learn how the machines work.", T.small, Soft) } }
                    5 -> { Txt("Reminders", T.hero); Txt("Spotter can remind you on training days and tell you when your rest is over, also on the lock screen.", T.body, Soft); Card { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.timer, null, size = 30.dp); Spacer(Modifier.width(14.dp)); Txt("Rest is over. Next: Chest press", T.strong) } } }
                    6 -> { Txt("Watch data", T.hero); Txt("Your OnePlus Watch saves steps, heart rate, sleep and workouts through OHealth into Health Connect. Spotter can read them on this phone.", T.body, Soft); if (!app.health.available) Txt("Health Connect is not ready on this phone. You can connect it later in Settings.", T.body, Red) }
                    7 -> { Txt("Before you train", T.hero); Card { Steps(listOf("Warm up for 5 minutes.", "Start with the lightest weight and learn the movement.", "Breathe during every rep. Don’t hold your breath.", "Stop at once if you feel chest pain, dizziness or sharp joint pain, and get help.")) }; Txt("Spotter is a guide, not a doctor.", T.small, Soft) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.spacedBy(10.dp)) {
                if (step in 5..6) SoftButton("Not now", Modifier.height(54.dp)) { step++ }
                BigButton(when (step) { 0 -> "Let’s start"; 5 -> "Allow reminders"; 6 -> if (app.health.available) "Connect" else "Continue"; 7 -> "I understand"; else -> "Next" }, Modifier.weight(1f), enabled = step != 3 || days.isNotEmpty()) {
                    when (step) { 5 -> ask.launch(Manifest.permission.POST_NOTIFICATIONS); 6 -> if (app.health.available) runCatching { health.launch(app.health.permissions) }.onFailure { step++ } else step++; 7 -> finish(); else -> step++ }
                }
            }
        }
    }
}
@Composable private fun Label(t: String) = Txt(t, T.small, Soft)
@Composable fun Pick(text: String, on: Boolean, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(24.dp), onClick = onClick).then(if (on) Modifier.background(Ink) else Modifier.glass()).padding(horizontal = 20.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) { Txt(text, T.strong, if (on) Night else Ink, Modifier.weight(1f)); if (on) Glyph(Ic.check, "Selected", size = 20.dp, tint = Night) }
