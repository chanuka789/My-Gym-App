package com.spotter.coach.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.spotter.coach.SpotterApp
import com.spotter.coach.data.*
import com.spotter.coach.domain.Plan
import com.spotter.coach.domain.Progress
import com.spotter.coach.tab
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable fun GuideScreen(app: SpotterApp, nav: NavHostController) {
    val c = app.catalog; var q by rememberSaveable { mutableStateOf("") }; var group by rememberSaveable { mutableStateOf<String?>(null) }; var mine by rememberSaveable { mutableStateOf(false) }
    val notes by remember { app.dao.machineNotes() }.collectAsStateWithLifecycle(emptyList()); val gym = notes.filter { it.inMyGym }.map { it.equipmentId }.toSet()
    val list = remember(q, group, mine, gym) { c.search(q, group).filter { !mine || it.id in gym } }
    Page("Guide") {
        item { Row(Modifier.fillMaxWidth().glass(CircleShape).padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(Ic.search, null, size = 20.dp, tint = Soft); Box(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 15.dp)) { androidx.compose.foundation.text.BasicTextField(q, { q = it }, Modifier.fillMaxWidth(), textStyle = T.body.copy(color = Ink), singleLine = true, cursorBrush = androidx.compose.ui.graphics.SolidColor(Ink)); if (q.isEmpty()) Txt("Machine, exercise or muscle", T.body, Faint, max = 1) }; if (q.isNotEmpty()) Box(Modifier.size(48.dp).clip(CircleShape).clickable { q = "" }, Alignment.Center) { Glyph(Ic.close, "Clear", size = 18.dp) } } }
        item { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { Chip("All", group == null && !mine) { group = null; mine = false }; if (gym.isNotEmpty()) Chip("My gym", mine) { mine = !mine }; c.groups.forEach { g -> Chip(g, group == g) { group = if (group == g) null else g } } } }
        if (list.isEmpty()) item { Card { Txt("Nothing found", T.h); Spacer(Modifier.height(4.dp)); Txt("Try another word, or send a photo of the machine to the coach.", T.body, Soft); Spacer(Modifier.height(14.dp)); SoftButton("Ask the coach", icon = Ic.camera) { nav.navigate("coach") } } }
        (if (group == null && q.isBlank()) c.groups.map { g -> g to list.filter { it.group == g } } else listOf("" to list)).filter { it.second.isNotEmpty() }.forEach { (g, eqs) ->
            if (g.isNotEmpty()) item(key = g) { SectionTitle(g) }
            eqs.chunked(2).forEach { row -> item(key = row.first().id) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { row.forEach { e -> EqTile(e, c.exercisesFor(e.id), e.id in gym, Modifier.weight(1f)) { val x = c.exercisesFor(e.id); nav.navigate(if (x.size == 1) "exercise/${x[0].id}" else "equipment/${e.id}") } }; if (row.size == 1) Spacer(Modifier.weight(1f)) } } }
        }
    }
}

@Composable private fun EqTile(e: Equipment, x: List<Exercise>, mine: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.tap(RoundedCornerShape(24.dp), onClick = onClick).glass()) {
        Box { Pic(thumb("eq_${e.id}"), null, Modifier.fillMaxWidth().aspectRatio(1.08f)); if (mine) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(28.dp).clip(CircleShape).background(Color(0xCC000000)), Alignment.Center) { Glyph(Ic.starOn, "In my gym", size = 14.dp, tint = Color.White) } }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) { Txt(e.name, T.strong, max = 2); Txt(if (x.size == 1) muscleName(x[0].muscles.first()) else "${x.size} exercises", T.small, Soft, max = 1) }
    }

@Composable fun EquipmentScreen(app: SpotterApp, id: String, nav: NavHostController) {
    val c = app.catalog; val e = c.eq(id) ?: return NotFound { nav.popBackStack() }; val scope = rememberCoroutineScope(); val notes by remember { app.dao.machineNotes() }.collectAsStateWithLifecycle(emptyList()); val n = notes.firstOrNull { it.equipmentId == id } ?: MachineNote(id)
    Page(e.name, back = { nav.popBackStack() }, bottom = 30, action = { RoundGlass(if (n.inMyGym) Ic.starOn else Ic.star, if (n.inMyGym) "Remove from my gym" else "Add to my gym") { scope.launch { app.dao.upsert(n.copy(inMyGym = !n.inMyGym)) } } }) {
        item { Pic(thumb("eq_${e.id}"), null, Modifier.fillMaxWidth().aspectRatio(1.35f).clip(RoundedCornerShape(28.dp))) }
        item { Txt(e.about, T.body, Soft) }
        item { SectionTitle("Choose an exercise") }
        c.exercisesFor(id).forEach { x -> item(key = x.id) { Card(onClick = { nav.navigate("exercise/${x.id}") }, pad = 10.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Thumb(thumb("ex_${x.id}"), 84); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Txt(x.name, T.strong); Txt(x.muscles.joinToString { muscleName(it) }, T.small, Soft); Txt(level(x.level) + "  ·  " + Fmt.plan(x, x.sets), T.tiny, Faint) }; Glyph(Ic.more, null, size = 20.dp, tint = Faint) } } } }
        item { SectionTitle("How to set it up") }
        item { Card { Steps(e.setup) } }
        item { MachineNotes(app, n) }
    }
}
fun level(l: Int) = when (l) { 1 -> "Beginner"; 2 -> "Some practice"; else -> "Advanced" }

/** The user's own photo and settings, for example the seat number. */
@Composable fun MachineNotes(app: SpotterApp, n: MachineNote) {
    val scope = rememberCoroutineScope(); var text by remember(n.equipmentId) { mutableStateOf(n.note) }; var saved by remember { mutableStateOf(true) }
    val photo = rememberPhoto(app) { path -> scope.launch { app.dao.upsert((app.dao.machineNote(n.equipmentId) ?: n).copy(photoPath = path, inMyGym = true)) } }
    Card {
        Txt("My settings on this machine", T.h); Spacer(Modifier.height(4.dp)); Txt("Write the seat number, pad position or anything you want to remember.", T.small, Soft); Spacer(Modifier.height(12.dp))
        Field(text, { text = it; saved = false }, "Seat 4, back pad 2", single = false); if (!saved) { Spacer(Modifier.height(10.dp)); SoftButton("Save note", icon = Ic.check) { scope.launch { app.dao.upsert((app.dao.machineNote(n.equipmentId) ?: n).copy(note = text.trim(), inMyGym = true)); saved = true } } }
        n.photoPath?.let { Spacer(Modifier.height(12.dp)); Pic(it, "My photo of this machine", Modifier.fillMaxWidth().aspectRatio(1.4f).clip(RoundedCornerShape(20.dp))) }
        Spacer(Modifier.height(12.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { SoftButton("Take photo", icon = Ic.camera) { photo.camera() }; SoftButton("Gallery", icon = Ic.photo) { photo.gallery() } }
    }
}

private val TABS = listOf("Set up", "Move", "Mistakes", "Muscles")

@Composable fun ExerciseScreen(app: SpotterApp, id: String, nav: NavHostController) {
    val c = app.catalog; val e = c.ex(id) ?: return NotFound { nav.popBackStack() }; val q = c.eq(e.eq) ?: return; val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(1) }; var wrong by rememberSaveable { mutableStateOf(true) }
    val session by remember { app.dao.activeSession() }.collectAsStateWithLifecycle(null); val notes by remember { app.dao.machineNotes() }.collectAsStateWithLifecycle(emptyList()); val n = notes.firstOrNull { it.equipmentId == q.id } ?: MachineNote(q.id)
    val recent by produceState(emptyList<SetEntry>(), id) { value = app.dao.recentSets(id) }; val prefs by app.settings.prefs.collectAsStateWithLifecycle(Prefs())
    val showSetup = tab == 0 && q.solo; val bad = tab == 2 && wrong
    val scene = remember(e, showSetup, bad) { sceneOf(e, q, if (showSetup) "setup" else if (bad) "mistake" else "move") }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(.50f)) {
            StageBox(app, scene, if (showSetup) q.adjusts else emptyList(), showBreath = tab == 1 && e.kind == "rep", still = thumb("ex_${e.id}"), badge = if (tab == 2) (if (wrong) "Wrong" else "Right") else null)
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.SpaceBetween) { RoundGlass(Ic.back, "Back", dark = true) { nav.popBackStack() }; RoundGlass(if (n.inMyGym) Ic.starOn else Ic.star, if (n.inMyGym) "Remove from my gym" else "Add to my gym", dark = true) { scope.launch { app.dao.upsert(n.copy(inMyGym = !n.inMyGym)) } } }
        }
        Box(Modifier.weight(1f)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(top = 16.dp, bottom = 110.dp).navigationBarsPadding(), Arrangement.spacedBy(14.dp)) {
                Column { Txt(e.name, T.title, max = 2); Txt("${q.name}  ·  ${level(e.level)}  ·  ${Fmt.plan(e, e.sets)}", T.small, Soft, max = 2) }
                Segments(TABS, tab) { tab = it }
                when (tab) {
                    0 -> { if (showSetup && q.adjusts.isNotEmpty()) Card { Txt("Find these parts", T.h); Spacer(Modifier.height(12.dp)); Steps(q.adjusts.map { it.label }) }; Card { Txt("Before you start", T.h); Spacer(Modifier.height(12.dp)); Steps(q.setup + e.setup) }; MachineNotes(app, n) }
                    1 -> {
                        Card { Steps(e.move) }
                        if (e.kind == "rep" && e.unit != "skill") Txt("Speed: ${secs(e.tempo[0])} for the effort, ${secs(e.tempo[1])} hold, ${secs(e.tempo[2])} back.", T.small, Soft)
                        if (e.isCardio) CardioInfo(e, prefs)
                        Progress.suggest(e, recent)?.let { s -> Card { Txt("Next time: ${Fmt.kg(s.weightKg, prefs.useLb)}", T.h); Txt(s.text, T.small, Soft) } }
                        if (e.usesWeight && recent.isEmpty()) Card { Txt("First time?", T.h); Txt("Choose the lightest weight. After the set you should feel that you could do 2 or 3 more reps.", T.small, Soft) }
                    }
                    2 -> { Segments(listOf("Wrong", "Right"), if (wrong) 0 else 1) { wrong = it == 0 }; Txt("The picture shows: ${badText(e.bad)}", T.body, if (wrong) Red else Soft); Card { Txt("Avoid these", T.h); Spacer(Modifier.height(12.dp)); Steps(e.wrong, false, Red) } }
                    3 -> { BodyMap(e.muscles, e.second); Card { Txt("Works most", T.small, Soft); Txt(e.muscles.joinToString { muscleName(it) }, T.h); if (e.second.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Txt("Helps", T.small, Soft); Txt(e.second.joinToString { muscleName(it) }, T.body) } } }
                }
                SoftButton("Ask the coach about this", Modifier.fillMaxWidth(), Ic.coach) { app.coach.send("Explain “${c.title(e)}” for me: what to feel, and which weight should I start with?", fresh = true); nav.tab("coach") }
                SectionTitle("Add to my plan"); Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { Plan.days(c, prefs).forEach { d -> val on = d.items.any { it.exercise.id == e.id }; Chip(d.title, on) { scope.launch { val ids = d.items.map { it.exercise.id }; app.settings.update { p -> p.copy(customDays = p.customDays + (d.key to if (on) ids - e.id else ids + e.id)) } } } } }
            }
            BigButton(if (session != null) "Add to this workout" else "Start this exercise", Modifier.align(Alignment.BottomCenter).fadeUp().navigationBarsPadding().padding(horizontal = 18.dp).padding(top = 30.dp, bottom = 14.dp).fillMaxWidth(), Ic.play) { scope.launch { app.workouts.startWith(e); nav.navigate("session") { launchSingleTop = true } } }
        }
    }
}
private fun secs(f: Float) = if (f < .75f) "a short moment" else "${f.roundToInt()} s"
private fun badText(b: String) = when (b) {
    "half" -> "stopping halfway instead of using the full movement."; "over" -> "going too far and stretching the joint."; "swing" -> "swinging the body to move the weight."; "round" -> "a round back."; "arch" -> "a strongly arched lower back."
    "shrug" -> "shoulders lifted to the ears."; "neck" -> "the head pushed forward."; "lean" -> "leaning the body forward."; "hips" -> "hips lifting off the pad."; "sag" -> "hips dropping."; "pike" -> "hips too high."; "twist" -> "the body turning."
    "flare" -> "elbows opening too wide."; "knees" -> "knees falling inwards."; "heels" -> "heels lifting."; "drop" -> "moving much too fast."; else -> "a common mistake."
}

@Composable private fun CardioInfo(e: Exercise, p: Prefs) = Card {
    val hard = (e.met ?: 5f) >= 8f; val z = if (hard) Progress.zone(p.age, 77, 90) else Progress.zone(p.age, 60, 75)
    Txt("Heart rate target", T.small, Soft); Txt("${z.first} to ${z.last} bpm", T.num); Txt((if (hard) "Hard effort: you can say only a few words." else "Moderate effort: you can still talk.") + " This is an estimate for age ${p.age}.", T.small, Soft)
}

