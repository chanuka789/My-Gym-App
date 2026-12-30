package com.spotter.coach

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import com.github.takahirom.roborazzi.captureRoboImage
import com.spotter.coach.coach.*
import com.spotter.coach.data.*
import com.spotter.coach.domain.Plan
import com.spotter.coach.ui.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import java.io.File

/** Opens every screen, uses it like a person would, and saves a picture of it. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = rule.activity.application as SpotterApp
    private val day = 86_400_000L

    @Before fun quiet() { ShadowLog.stream = null }
    private fun shot(name: String) { rule.waitForIdle(); Thread.sleep(350); rule.waitForIdle(); val f = File(System.getProperty("shots")!!, "$name.png"); f.parentFile!!.mkdirs(); rule.onRoot().captureRoboImage(f) }
    private val dark = androidx.compose.runtime.mutableStateOf(true)
    private fun show(content: @Composable () -> Unit) = rule.setContent { SpotterTheme(dark.value) { Box(Modifier.fillMaxSize().studio()) { content() } } }
    /** The same screen in both themes. */
    private fun both(name: String) { shot(name); dark.value = false; shot(name + "_light"); dark.value = true; rule.waitForIdle() }
    private fun root(route: MutableStateFlow<String?> = MutableStateFlow(null)) = rule.setContent { SpotterTheme(dark.value) { val p by app.settings.prefs.collectAsState(runBlocking { app.settings.prefs.first() }); Root(app, p, route) } }
    private fun fill(weeks: Int = 6) = runBlocking {
        app.settings.update { Prefs(onboarded = true, planStart = java.time.LocalDate.now().toEpochDay() - 20) }; val now = System.currentTimeMillis()
        for (w in weeks downTo 0) for (k in 0..(if (w % 3 == 0) 1 else 2)) { val at = now - w * 7 * day - k * 2 * day - 3_600_000; val id = app.dao.insert(Session(startedAt = at, endedAt = at + 47 * 60_000, title = "Full body ${"ABC"[k]}", day = "${"ABC"[k]}"))
            listOf("chest_press_wide" to 20f, "row_close" to 25f, "seated_leg_press" to 50f).forEachIndexed { o, (e, kg) -> repeat(3) { i -> app.dao.insert(SetEntry(sessionId = id, exerciseId = e, exerciseOrder = o, setIndex = i, weightKg = kg + (weeks - w) * 2.5f, reps = 12, done = true, at = at + i * 1000)) } } }
        (0..5).forEach { app.dao.insert(BodyWeight(at = now - it * 7 * day, kg = 82f + it * .4f)) }
    }

    @Test fun onboarding() {
        runBlocking { app.settings.update { Prefs() } }; show { Onboarding(app) }; both("01_welcome"); rule.onNodeWithText("Let’s start").performClick(); rule.onNodeWithText("Build muscle").performClick(); shot("02_goal"); rule.onNodeWithText("Next").performClick(); shot("03_about")
        rule.onNodeWithText("Next").performClick(); shot("04_days"); rule.onNodeWithText("Next").performClick(); rule.onNodeWithText("Shoulder").performClick(); shot("05_sensitive"); rule.onNodeWithText("Next").performClick(); rule.onNodeWithText("Not now").performClick(); shot("06_watch"); rule.onNodeWithText("Not now").performClick(); shot("07_safety"); rule.onNodeWithText("I understand").performClick()
        rule.waitUntil(5000) { runBlocking { app.settings.prefs.first().goal == "muscle" } }; val p = runBlocking { app.settings.prefs.first() }; assertEquals("muscle", p.goal); assertEquals(listOf("shoulder"), p.injuries)
    }
    @Test fun `tabs with the floating bar`() {
        fill(); root(); rule.waitUntil(8000) { rule.onAllNodesWithText("Quick start").fetchSemanticsNodes().isNotEmpty() }; both("10_today")
        rule.onNodeWithText("Guide").performClick(); both("11_guide"); rule.onNodeWithText("Progress").performClick(); both("12_progress"); rule.onNodeWithText("Coach").performClick(); both("13_coach_empty")
    }
    @Test fun `detail screens close when a tab or notification is opened`() {
        fill(1); val route = MutableStateFlow<String?>("exercise/plank"); root(route)
        fun see(t: String) = try { rule.waitUntil(8000) { rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() } } catch (e: ComposeTimeoutException) { shot("99_nav"); throw AssertionError("not on screen: $t") }
        see("Start this exercise"); route.value = "no_such_screen"; rule.waitUntil(8000) { route.value == null }; see("Start this exercise"); route.value = "today"; see("Quick start"); runBlocking { app.workouts.startWith(app.catalog.ex("plank")!!) }; route.value = "session"; see("Finish"); rule.onNodeWithContentDescription("Back").performClick(); see("Workout running")
        rule.onNodeWithText("Continue").performClick(); see("Finish"); rule.onNodeWithText("Guide").assertIsNotDisplayed(); route.value = "progress"; see("Personal bests"); rule.onNodeWithText("Guide").performClick(); see("Cardio"); rule.onNodeWithText("Today").performClick(); see("Workout running")
        listOf("Coach" to "Connect DeepSeek", "Guide" to "Cardio", "Progress" to "Personal bests", "Today" to "Workout running", "Guide" to "Cardio", "Today" to "Workout running").forEach { (tab, text) -> rule.onNodeWithText(tab).performClick(); see(text) }
    }
    @Test fun guide() {
        show { GuideScreen(app, rememberNavController()) }; rule.onNodeWithText("Chest").performClick(); shot("20_guide_chest"); rule.onNodeWithText("Pec deck").assertExists()
    }
    @Test fun equipment() { show { EquipmentScreen(app, "leg_press_45", rememberNavController()) }; shot("21_equipment"); rule.onNodeWithText("High-foot press").assertExists() }
    @Test fun `exercise with all four parts`() {
        fill(1); show { ExerciseScreen(app, "chest_press_wide", rememberNavController()) }; both("22_move"); rule.onNodeWithText("Set up").performClick(); shot("23_setup"); rule.onNodeWithText("Mistakes").performClick(); shot("24_mistakes"); rule.onNodeWithText("Muscles").performClick(); shot("25_muscles")
    }
    @Test fun `every exercise screen opens`() { val id = androidx.compose.runtime.mutableStateOf(app.catalog.exercises.first().id); show { val nav = rememberNavController(); androidx.compose.runtime.key(id.value) { ExerciseScreen(app, id.value, nav) } }; app.catalog.exercises.forEach { e -> id.value = e.id; rule.waitForIdle(); rule.onAllNodesWithText(e.name).onFirst().assertExists() } }
    @Test fun `a full workout is saved with rest, record and history`() {
        fill(2); val p = runBlocking { app.settings.prefs.first() }; val dayA = Plan.days(app.catalog, p).first { it.key == "A" }; val id = runBlocking { app.workouts.start(dayA) }
        show { SessionScreen(app, p, rememberNavController()) }; rule.waitUntil(5000) { rule.onAllNodesWithContentDescription("Mark set as finished").fetchSemanticsNodes().isNotEmpty() }; both("30_session")
        val set = runBlocking { app.dao.sets(id).first { it.exerciseId == "chest_press_wide" } }; assertEquals("weight goes up after two full workouts", 27.5f, set.weightKg)
        val best = runBlocking { app.workouts.setDone(set, true) }; assertTrue("$best", best!!.contains("27.5 kg")); assertNotNull(app.rest.state.value); shot("31_rest"); assertNull(runBlocking { app.workouts.setDone(app.dao.sets(id).last { it.exerciseId == "chest_press_wide" }, true) })
        assertTrue(runBlocking { app.workouts.finish(id) }); assertNull(app.rest.state.value); runBlocking { assertEquals(2, app.dao.sets(id).size); assertNotNull(app.dao.session(id)!!.endedAt) }
    }
    @Test fun `rest shows the set that comes next, then the skipped one`() = runBlocking {
        val id = app.workouts.start(Plan.days(app.catalog, app.settings.prefs.first()).first()); val sets = app.dao.sets(id); val second = sets.filter { it.exerciseId == sets.first { s -> s.exerciseId != sets[0].exerciseId }.exerciseId }
        app.workouts.setDone(second[0], true); assertEquals(app.catalog.title(app.catalog.ex(second[0].exerciseId)!!), app.rest.state.value!!.next)
        app.dao.sets(id).drop(1).dropLast(1).forEach { app.dao.update(it.copy(done = true)) }; val last = app.dao.sets(id).last(); app.workouts.setDone(last, true)
        if (app.catalog.ex(last.exerciseId)!!.rest > 0) assertEquals(app.catalog.title(app.catalog.ex(sets[0].exerciseId)!!), app.rest.state.value!!.next)
    }
    @Test fun `the graphics method can be switched and switched back`() {
        val m = app.getSharedPreferences("stage", android.content.Context.MODE_PRIVATE); m.edit().clear().commit(); val st = com.spotter.coach.three.Stage(app, emptyList())
        st.switchMethod(); assertEquals(1, m.getInt("method", 0)); st.switchMethod(); assertEquals(0, m.getInt("method", 0)); m.edit().putInt("method", 2).commit(); st.switchMethod(); assertEquals(0, m.getInt("method", 0))
    }
    @Test fun `only two crashes in a row change the graphics method`() {
        val m = app.getSharedPreferences("stage", android.content.Context.MODE_PRIVATE); m.edit().clear().commit(); fun start() = com.spotter.coach.three.Stage.method(m)
        fun crash() { m.edit().putBoolean("starting", true).commit() }
        repeat(5) { assertEquals(0, start()) }; crash(); assertEquals(0, start()); assertEquals(0, start()); crash(); assertEquals(1, start()); assertEquals(1, start()); crash(); assertEquals(1, start()); crash(); assertEquals(2, start())
    }
    /** Version 2.0.0 counted a normal closing of the app as a crash and then used the other graphics method. A new version starts from the beginning. */
    @Test fun `a new version forgets old graphics problems`() {
        val m = app.getSharedPreferences("stage", android.content.Context.MODE_PRIVATE); m.edit().clear().putInt("failures", 1).putBoolean("starting", true).commit()
        assertTrue(com.spotter.coach.three.Stage(app, emptyList()).about().startsWith("OpenGL")); assertFalse(m.contains("failures")); assertFalse(m.getBoolean("starting", false)); assertEquals(BuildConfig.VERSION_CODE, m.getInt("version", 0))
    }
    @Test fun `an empty workout is not saved`() = runBlocking { val id = app.workouts.startWith(app.catalog.ex("plank")!!); assertFalse(app.workouts.finish(id)); assertNull(app.dao.session(id)) }
    @Test fun `history and plan day`() { fill(1); val s = runBlocking { app.dao.finishedSessions().first().first() }; val p = runBlocking { app.settings.prefs.first() }; val page = androidx.compose.runtime.mutableIntStateOf(0); show { val nav = rememberNavController(); if (page.intValue == 0) HistoryScreen(app, p, s.id, nav) else DayScreen(app, p, "B", nav) }; both("40_history"); page.intValue = 1; shot("41_day") }
    private fun chat(vararg b: Block, ask: String = "Show me", image: String? = null): Long = runBlocking { val t = app.dao.insert(ChatThread(title = "Chest day", createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())); app.dao.insert(ChatMessage(at = 1, fromUser = true, text = ask, imagePath = image, threadId = t)); app.dao.insert(ChatMessage(at = 2, fromUser = false, text = b.filterIsInstance<Say>().joinToString { it.text }, threadId = t, blocks = Blocks.write(b.toList()))); app.coach.show(t); t }
    @Test fun `chat with live cards`() {
        fill(3); chat(Think("The user wants to know how to press. I should show the machine and look at the last weights.", 6200), Step("get_workouts", "Reading your workouts", "9 workouts", 1), Step("show_exercise", "Showing Chest press in 3D", "", 1), Say("Use the **chest press**. Last time you did 25 kg, so start with **25 kg** today.\n\n- Keep your shoulders on the pad\n- Breathe out when you push"), MoveCard("chest_press_wide", "move", "Push with your chest, not with your shoulders."), AskCard(listOf("Show me the mistakes", "Add it to my plan")), ask = "How do I use the chest press?")
        show { CoachScreen(app, rememberNavController()) }; rule.waitUntil(8000) { rule.onAllNodesWithText("Full guide").fetchSemanticsNodes().isNotEmpty() }; both("50_chat"); rule.onNodeWithContentDescription("Show the thinking").performScrollTo().performClick(); shot("51_chat_thinking")
    }
    @Test fun `chat with a photo, charts, lists and changes`() {
        fill(3); val page = androidx.compose.runtime.mutableIntStateOf(0); val ids = listOf(
            chat(MachineCard("pec_deck", "Two arms with pads and a back rest: this is a pec deck.", "medium", listOf("rear_delt", "chest_press")), ask = "What is this?"),
            chat(ChartCard("Chest press", "line", listOf("1 Dec", "8 Dec", "15 Dec", "22 Dec"), listOf(Line("Weight", listOf(20f, 22.5f, 22.5f, 25f)), Line("Best", listOf(20f, 22.5f, 25f, 27.5f))), "kg", "You got stronger every two weeks."), ChartCard("Burned", "bar", listOf("Mon", "Tue", "Wed"), listOf(Line("kcal", listOf(2100f, 2450f, 1980f))), "kcal"), TableCard("Warm-up sets", listOf("Set", "Weight", "Reps"), listOf(listOf("1", "10 kg", "12"), listOf("2", "15 kg", "10")))),
            chat(ListCard("Gym bag", listOf("Water", "Towel", "Headphones"), listOf(true, false, false)), TimerCard("Plank rounds", 30, 4, 20), PlanCard("A", listOf("treadmill_walk", "plank"), ""), ChangeCard("Plan day A changed", "No knee load", kotlinx.serialization.json.buildJsonObject { }), LinkCard(listOf(Link("World Health Organization", "https://www.who.int"))), MuscleCard("Chest press", listOf("chest", "triceps"), listOf("front_delts"))))
        show { val nav = rememberNavController(); androidx.compose.runtime.key(page.intValue) { CoachScreen(app, nav) } }; ids.forEachIndexed { i, t -> app.coach.show(t); page.intValue = i; rule.waitForIdle(); both("5${2 + i}_chat") }
        rule.onNodeWithContentDescription("All chats").performClick(); both("56_all_chats"); rule.onAllNodesWithContentDescription("More").onFirst().performClick(); rule.onNodeWithText("Delete").performClick(); rule.onNodeWithText("Delete this chat?").assertExists(); rule.onNodeWithText("Delete").performClick(); rule.waitUntil(5000) { runBlocking { app.dao.threads().first().size == 2 } }
    }
    @Test fun `health without a watch, and live heart rate`() { fill(1); val p = runBlocking { app.settings.prefs.first() }; val page = androidx.compose.runtime.mutableIntStateOf(0); show { val nav = rememberNavController(); if (page.intValue == 0) HealthScreen(app, p, java.time.LocalDate.now().toString(), nav) else HeartScreen(app, p, nav) }; both("70_health"); app.pulse.state.value = com.spotter.coach.health.Pulse.State(com.spotter.coach.health.Pulse.Phase.Live, "Polar H10", 142, System.currentTimeMillis(), true, (0..60).map { 120 + it % 23 }); page.intValue = 1; both("71_heart"); app.pulse.state.value = com.spotter.coach.health.Pulse.State() }
    @Test fun `one health day with everything`() { val d = demoDay(); show { val nav = rememberNavController(); Page("Health") { healthDay(app, Prefs(onboarded = true), nav, HealthState(d.date, d, demoPoints(d.date), app.health.permissions, emptyList())) {} } }; both("72_day"); rule.onNode(hasScrollToIndexAction()).performScrollToIndex(6); both("73_day_heart"); rule.onNode(hasScrollToIndexAction()).performScrollToIndex(10); both("74_day_more") }
    private fun demoPoints(t: java.time.LocalDate) = (29 downTo 0).map { com.spotter.coach.health.DayPoint(t.minusDays(it.toLong()), 5000L + it * 311 % 7000, 58 + it % 7, 380 + it * 17 % 110, 2000 + it * 71 % 700, 400 + it * 31 % 400, 4f) }
    private fun demoDay(): com.spotter.coach.health.DayHealth { val t = java.time.LocalDate.now(); val z = java.time.ZoneId.systemDefault(); val s = t.atTime(6, 40).atZone(z).toInstant(); val from = s.minusSeconds(7 * 3600 + 900); val parts = (0 until 24).map { i -> com.spotter.coach.health.Sleep.Part(listOf(1, 0, 1, 2, 1, 3, 1, 0)[i % 8], from.plusSeconds(i * 1087L), from.plusSeconds((i + 1) * 1087L)) }
        return com.spotter.coach.health.DayHealth(t, 8421, 6.3f, 612, 2380, 9, 52, (0 until 120).map { val b = (62 + 14 * kotlin.math.sin(it / 9.0) + if (it in 100..108) 70 else 0).toInt(); com.spotter.coach.health.Beat(it * 10, b - 5, b, b + 9) }, 52, 76, 151, 58, 46, 97, 94, 14.6f, 41.2f, null, com.spotter.coach.health.Sleep(from, s, 412, 84, 214, 96, 18, parts), (0..23).map { if (it in 7..21) 200 + it * 53 % 900 else 0 }, listOf(com.spotter.coach.health.WatchWorkout("Strength training", t.atTime(17, 5).atZone(z).toInstant(), 52, 118, 151, 364, null))) }
    @Test fun settings() { runBlocking { app.settings.update { Prefs(onboarded = true) } }; show { SettingsScreen(app, Prefs(onboarded = true), rememberNavController()) }; both("60_settings") }
    @Test fun `without a key the coach explains what to do`() { val m = CoachModel(app); m.newChat(); m.send("Hi", null); val end = System.currentTimeMillis() + 5000; while (runBlocking { app.dao.recentChat(m.thread.value, 9).size } < 2 && System.currentTimeMillis() < end) Thread.sleep(50); val l = runBlocking { app.dao.recentChat(m.thread.value, 9) }; assertTrue(l.last().failed && l.last().text.contains("key")) }
}
