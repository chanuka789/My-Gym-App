package com.spotter.coach

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.Brush
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.spotter.coach.data.Prefs
import com.spotter.coach.ui.*
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val route = MutableStateFlow<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0)); window.isNavigationBarContrastEnforced = false
        route.value = target(intent); setContent { SpotterTheme { Root(application as SpotterApp, route) } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); route.value = target(intent) }
    private fun target(i: Intent) = i.getStringExtra("route") ?: if (i.action == "android.intent.action.VIEW_PERMISSION_USAGE") "settings" else null
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val TABS = listOf(Tab("today", "Today", Ic.today), Tab("guide", "Guide", Ic.guide), Tab("coach", "Coach", Ic.coach), Tab("progress", "Progress", Ic.progress))

/** Opens a tab. Tabs remember their scroll position, but detail screens above a tab are closed and never come back by themselves. */
fun NavHostController.tab(route: String) {
    val between = TABS.any { it.route == currentDestination?.route }
    // Today is always at the bottom, so closing everything above it is enough.
    if (route == "today") { if (!popBackStack("today", inclusive = false, saveState = between)) navigate(route) { launchSingleTop = true } }
    else navigate(route) { popUpTo("today") { saveState = between }; launchSingleTop = true; restoreState = between }
}

@Composable fun Root(app: SpotterApp, route: MutableStateFlow<String?>) {
    val prefs by app.settings.prefs.collectAsStateWithLifecycle(null as Prefs?)
    val p = prefs ?: return Box(Modifier.fillMaxSize().background(Night))
    if (!p.onboarded) return Onboarding(app)
    val nav = rememberNavController(); val entry by nav.currentBackStackEntryAsState(); val here = entry?.destination?.route ?: "today"; val onTab = TABS.any { it.route == here }
    val wanted by route.collectAsStateWithLifecycle()
    LaunchedEffect(wanted, entry != null) { val w = wanted; if (w != null && entry != null) { if (TABS.any { it.route == w }) nav.tab(w) else if (nav.graph.any { it.route == w || it.route?.contains("{") == true && it.route?.substringBefore("/{") == w.substringBefore("/") && w.count { c -> c == '/' } == 1 }) nav.navigate(w) { launchSingleTop = true }; route.value = null } }
    val glass = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize().background(Night)) {
        Box(Modifier.fillMaxSize().then(if (onTab) Modifier.layerBackdrop(glass) else Modifier).studio()) {
            val quick = tween<Float>(200)
            NavHost(nav, "today", Modifier.fillMaxSize(), enterTransition = { fadeIn(quick) }, exitTransition = { fadeOut(quick) }, popEnterTransition = { fadeIn(quick) }, popExitTransition = { fadeOut(quick) }) {
                composable("today") { TodayScreen(app, p, nav) }
                composable("guide") { GuideScreen(app, nav) }
                composable("coach") { CoachScreen(app, nav) }
                composable("progress") { ProgressScreen(app, p, nav) }
                composable("equipment/{id}") { EquipmentScreen(app, it.arguments?.getString("id").orEmpty(), nav) }
                composable("exercise/{id}") { ExerciseScreen(app, it.arguments?.getString("id").orEmpty(), nav) }
                composable("session") { SessionScreen(app, p, nav) }
                composable("day/{key}") { DayScreen(app, p, it.arguments?.getString("key").orEmpty(), nav) }
                composable("history/{id}") { HistoryScreen(app, p, it.arguments?.getString("id")?.toLongOrNull() ?: 0, nav) }
                composable("settings") { SettingsScreen(app, p, nav) }
            }
        }
        // keeps the clock and battery readable above moving content
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Brush.verticalGradient(0f to Color.Black.copy(.7f), .55f to Color.Black.copy(.45f), 1f to Color.Transparent)))
        CompositionLocalProvider(LocalGlass provides glass) {
            AnimatedVisibility(onTab && !imeOpen(), Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) { BottomBar(here) { nav.tab(it) } }
        }
    }
}

@Composable private fun imeOpen() = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

@Composable fun BottomBar(here: String, go: (String) -> Unit) =
    Row(Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp).widthIn(max = 460.dp).fillMaxWidth().height(68.dp).liquid(CircleShape).padding(6.dp)) {
        TABS.forEach { t ->
            val on = t.route == here
            Column(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(if (on) Color.White.copy(.92f) else Color.Transparent).clickable(role = Role.Tab) { if (!on) go(t.route) }.semantics { selected = on }, Arrangement.Center, Alignment.CenterHorizontally) {
                Glyph(t.icon, null, size = 23.dp, tint = if (on) Night else Ink); Txt(t.label, com.spotter.coach.ui.T.tiny.copy(fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp)), if (on) Night else Ink, max = 1)
            }
        }
    }
