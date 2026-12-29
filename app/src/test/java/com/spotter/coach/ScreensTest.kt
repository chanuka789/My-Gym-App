package com.spotter.coach

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import com.github.takahirom.roborazzi.captureRoboImage
import com.spotter.coach.coach.CoachModel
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
    private fun show(content: @Composable () -> Unit) = rule.setContent { SpotterTheme { Box(Modifier.fillMaxSize().studio()) { content() } } }
    private fun fill(weeks: Int = 6) = runBlocking {
        app.settings.update { Prefs(onboarded = true, planStart = java.time.LocalDate.now().toEpochDay() - 20) }; val now = System.currentTimeMillis()
        for (w in weeks downTo 0) for (k in 0..(if (w % 3 == 0) 1 else 2)) { val at = now - w * 7 * day - k * 2 * day - 3_600_000; val id = app.dao.insert(Session(startedAt = at, endedAt = at + 47 * 60_000, title = "Full body ${"ABC"[k]}", day = "${"ABC"[k]}"))
            listOf("chest_press_wide" to 20f, "row_close" to 25f, "seated_leg_press" to 50f).forEachIndexed { o, (e, kg) -> repeat(3) { i -> app.dao.insert(SetEntry(sessionId = id, exerciseId = e, exerciseOrder = o, setIndex = i, weightKg = kg + (weeks - w) * 2.5f, reps = 12, done = true, at = at + i * 1000)) } } }
        (0..5).forEach { app.dao.insert(BodyWeight(at = now - it * 7 * day, kg = 82f + it * .4f)) }
    }

    @Test fun onboarding() {
        runBlocking { app.settings.update { Prefs() } }; show { Onboarding(app) }; shot("01_welcome"); rule.onNodeWithText("Let’s start").performClick(); rule.onNodeWithText("Build muscle").performClick(); shot("02_goal"); rule.onNodeWithText("Next").performClick(); shot("03_about")
        rule.onNodeWithText("Next").performClick(); shot("04_days"); rule.onNodeWithText("Next").performClick(); rule.onNodeWithText("Shoulder").performClick(); shot("05_sensitive"); rule.onNodeWithText("Next").performClick(); rule.onNodeWithText("Not now").performClick(); shot("06_watch"); rule.onNodeWithText("Not now").performClick(); shot("07_safety"); rule.onNodeWithText("I understand").performClick()
        rule.waitUntil(5000) { runBlocking { app.settings.prefs.first().goal == "muscle" } }; val p = runBlocking { app.settings.prefs.first() }; assertEquals("muscle", p.goal); assertEquals(listOf("shoulder"), p.injuries)
    }
    @Test fun `tabs with the floating bar`() {
        fill(); rule.setContent { SpotterTheme { Root(app, MutableStateFlow(null)) } }; rule.waitUntil(8000) { rule.onAllNodesWithText("Quick start").fetchSemanticsNodes().isNotEmpty() }; shot("10_today")
        rule.onNodeWithText("Guide").performClick(); shot("11_guide"); rule.onNodeWithText("Progress").performClick(); shot("12_progress"); rule.onNodeWithText("Coach").performClick(); shot("13_coach_empty")
    }
    @Test fun `detail screens close when a tab or notification is opened`() {
        fill(1); val route = MutableStateFlow<String?>("exercise/plank"); rule.setContent { SpotterTheme { Root(app, route) } }
        fun see(t: String) = try { rule.waitUntil(8000) { rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() } } catch (e: ComposeTimeoutException) { shot("99_nav"); throw AssertionError("not on screen: $t") }
        see("Start this exercise"); route.value = "no_such_screen"; rule.waitUntil(8000) { route.value == null }; see("Start this exercise"); route.value = "today"; see("Quick start"); runBlocking { app.workouts.startWith(app.catalog.ex("plank")!!) }; route.value = "session"; see("Finish"); rule.onNodeWithContentDescription("Back").performClick(); see("Workout running")
        rule.onNodeWithText("Continue").performClick(); see("Finish"); rule.onNodeWithText("Guide").assertDoesNotExist(); route.value = "progress"; see("Personal bests"); rule.onNodeWithText("Guide").performClick(); see("Cardio"); rule.onNodeWithText("Today").performClick(); see("Workout running")
        listOf("Coach" to "Connect DeepSeek", "Guide" to "Cardio", "Progress" to "Personal bests", "Today" to "Workout running", "Guide" to "Cardio", "Today" to "Workout running").forEach { (tab, text) -> rule.onNodeWithText(tab).performClick(); see(text) }
    }
    @Test fun guide() {
        show { GuideScreen(app, rememberNavController()) }; rule.onNodeWithText("Chest").performClick(); shot("20_guide_chest"); rule.onNodeWithText("Pec deck").assertExists()
    }
    @Test fun equipment() { show { EquipmentScreen(app, "leg_press_45", rememberNavController()) }; shot("21_equipment"); rule.onNodeWithText("High-foot press").assertExists() }
    @Test fun `exercise with all four parts`() {
        fill(1); show { ExerciseScreen(app, "chest_press_wide", rememberNavController()) }; shot("22_move"); rule.onNodeWithText("Set up").performClick(); shot("23_setup"); rule.onNodeWithText("Mistakes").performClick(); shot("24_mistakes"); rule.onNodeWithText("Muscles").performClick(); shot("25_muscles")
    }
    @Test fun `every exercise screen opens`() { val id = androidx.compose.runtime.mutableStateOf(app.catalog.exercises.first().id); show { val nav = rememberNavController(); androidx.compose.runtime.key(id.value) { ExerciseScreen(app, id.value, nav) } }; app.catalog.exercises.forEach { e -> id.value = e.id; rule.waitForIdle(); rule.onAllNodesWithText(e.name).onFirst().assertExists() } }
    @Test fun `a full workout is saved with rest, record and history`() {
        fill(2); val p = runBlocking { app.settings.prefs.first() }; val dayA = Plan.days(app.catalog, p).first { it.key == "A" }; val id = runBlocking { app.workouts.start(dayA) }
        show { SessionScreen(app, p, rememberNavController()) }; rule.waitUntil(5000) { rule.onAllNodesWithContentDescription("Mark set as finished").fetchSemanticsNodes().isNotEmpty() }; shot("30_session")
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
        st.switchMethod(); assertEquals(1, m.getInt("failures", 0)); st.switchMethod(); assertEquals(0, m.getInt("failures", 0)); m.edit().putInt("failures", 2).commit(); st.switchMethod(); assertEquals(0, m.getInt("failures", 0))
    }
    @Test fun `an empty workout is not saved`() = runBlocking { val id = app.workouts.startWith(app.catalog.ex("plank")!!); assertFalse(app.workouts.finish(id)); assertNull(app.dao.session(id)) }
    @Test fun `history and plan day`() { fill(1); val s = runBlocking { app.dao.finishedSessions().first().first() }; val p = runBlocking { app.settings.prefs.first() }; val page = androidx.compose.runtime.mutableIntStateOf(0); show { val nav = rememberNavController(); if (page.intValue == 0) HistoryScreen(app, p, s.id, nav) else DayScreen(app, p, "B", nav) }; shot("40_history"); page.intValue = 1; shot("41_day") }
    @Test fun `coach chat with links`() {
        runBlocking { app.dao.insert(ChatMessage(at = 1, fromUser = true, text = "What trains my chest without a barbell?")); app.dao.insert(ChatMessage(at = 2, fromUser = false, text = "Start with the pec deck. It guides your arms, so you don’t need balance. Do 3 sets of 12 with a light weight, and rest 75 seconds.\n[[machine:pec_deck]] [[exercise:knee_push_up]]")); app.dao.insert(ChatMessage(at = 3, fromUser = false, text = "No connection. The guide and your workouts still work offline.", failed = true)) }
        show { CoachScreen(app, rememberNavController()) }; rule.waitUntil(5000) { rule.onAllNodesWithText("Open the 3D guide").fetchSemanticsNodes().isNotEmpty() }; shot("50_coach")
    }
    @Test fun settings() { runBlocking { app.settings.update { Prefs(onboarded = true) } }; show { SettingsScreen(app, Prefs(onboarded = true), rememberNavController()) }; shot("60_settings") }
    @Test fun `without a key the coach explains what to do`() { val m = CoachModel(app); m.send("Hi", null); val end = System.currentTimeMillis() + 5000; while (runBlocking { app.dao.chat().first().size } < 2 && System.currentTimeMillis() < end) Thread.sleep(50); val l = runBlocking { app.dao.chat().first() }; assertTrue(l.last().failed && l.last().text.contains("key")) }
}
