package com.spotter.coach

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.spotter.coach.data.Prefs
import com.spotter.coach.ui.SpotterTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import java.io.File

/** Records page changes picture by picture, so their movement can be looked at. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class FilmTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = rule.activity.application as SpotterApp
    private fun pic(name: String) { val f = File(System.getProperty("shots")!!, "film_$name.png"); f.parentFile!!.mkdirs(); rule.onRoot().captureRoboImage(f) }
    private fun open(page: String, light: Boolean = false): MutableStateFlow<String?> {
        ShadowLog.stream = null; runBlocking { app.settings.update { Prefs(onboarded = true, theme = if (light) "light" else "dark") } }; val route = MutableStateFlow<String?>(null)
        rule.setContent { SpotterTheme(!light) { val p by app.settings.prefs.collectAsState(runBlocking { app.settings.prefs.first() }); Root(app, p, route) } }
        rule.waitUntil(8000) { rule.onAllNodesWithText("Quick start").fetchSemanticsNodes().isNotEmpty() }; Thread.sleep(500); rule.waitForIdle(); route.value = page; rule.waitForIdle(); Thread.sleep(700); rule.waitForIdle(); rule.mainClock.autoAdvance = false; return route
    }
    private fun back(e: BackEventCompat?, start: Boolean = false) = rule.runOnUiThread { val d = rule.activity.onBackPressedDispatcher; if (e == null) d.onBackPressed() else if (start) d.dispatchOnBackStarted(e) else d.dispatchOnBackProgressed(e) }
    private fun at(p: Float, edge: Int = BackEventCompat.EDGE_LEFT) = BackEventCompat(if (edge == BackEventCompat.EDGE_LEFT) 10f + p * 400f else 400f - p * 400f, 500f, p, edge)
    private fun step(ms: Long, name: String) { rule.mainClock.advanceTimeBy(ms); pic(name) }
    /** The finger pulls, and then lets go or goes back. */
    private fun pull(film: String, edge: Int, stop: Float, end: () -> Unit) {
        back(at(0f, edge), true); rule.mainClock.advanceTimeBy(32); for (i in 1..4) { back(at(stop * i / 4, edge)); step(32, "$film%02d".format(i)) }; end(); for (i in 5..12) step(if (i < 10) 40 else 90, "$film%02d".format(i))
    }

    @Test fun `button`() { open("equipment/chest_press"); back(null); for (i in 1..12) step(if (i == 1) 32 else 40, "a%02d".format(i)); rule.mainClock.autoAdvance = true; rule.waitForIdle(); rule.onNodeWithText("Quick start").assertExists() }
    @Test fun `finger from the left`() { open("equipment/chest_press", true); pull("b", BackEventCompat.EDGE_LEFT, .5f) { back(null) }; rule.mainClock.autoAdvance = true; rule.waitForIdle(); rule.onNodeWithText("Quick start").assertExists() }
    @Test fun `finger from the right in the dark`() { open("exercise/leg_press_standard"); pull("c", BackEventCompat.EDGE_RIGHT, .35f) { back(null) } }
    @Test fun `finger changes its mind`() { open("settings"); pull("d", BackEventCompat.EDGE_LEFT, .5f) { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.dispatchOnBackCancelled() } }; rule.mainClock.autoAdvance = true; rule.waitForIdle(); rule.onNodeWithText("3D pictures").assertDoesNotExist(); rule.onNodeWithText("Settings").assertIsDisplayed(); pic("d13")
        // the menu bar waits below this page and must not be touched by accident
        rule.onNodeWithText("Guide").assertIsNotDisplayed(); rule.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .38f, height - 45.dp.toPx())) }; rule.waitForIdle(); rule.onNodeWithText("Settings").assertIsDisplayed() }
    @Test fun `open a page`() { open("today"); rule.onNodeWithText("Stretch").performClick(); for (i in 1..12) step(if (i == 1) 32 else 40, "e%02d".format(i)) }
    @Test fun `a menu page opens above a detail page`() { val route = open("settings"); route.value = "coach"; for (i in 1..12) step(if (i == 1) 48 else 40, "h%02d".format(i)); rule.mainClock.autoAdvance = true; rule.waitForIdle(); rule.onNodeWithText("Guide").assertIsDisplayed() }
    @Test fun `from a tab with the finger`() { open("guide", true); pull("f", BackEventCompat.EDGE_LEFT, .45f) { back(null) } }
}
