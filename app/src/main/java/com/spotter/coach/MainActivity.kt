package com.spotter.coach

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
        enableEdgeToEdge(); window.isNavigationBarContrastEnforced = false; val app = application as SpotterApp
        route.value = target(intent); setContent {
            val prefs by app.settings.prefs.collectAsStateWithLifecycle(null as Prefs?); val p = prefs ?: return@setContent Box(Modifier.fillMaxSize().background(if (isSystemInDarkTheme()) Color.Black else Color(0xFFE9E9ED)))
            val dark = isDark(p.theme); LaunchedEffect(dark) { val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView); bars.isAppearanceLightStatusBars = !dark; bars.isAppearanceLightNavigationBars = !dark; app.stage.theme(dark) }
            // Android then also uses this theme for the first picture while the app starts
            LaunchedEffect(p.theme) { getSystemService(android.app.UiModeManager::class.java)?.setApplicationNightMode(when (p.theme) { "light" -> android.app.UiModeManager.MODE_NIGHT_NO; "dark" -> android.app.UiModeManager.MODE_NIGHT_YES; else -> android.app.UiModeManager.MODE_NIGHT_AUTO }) }
            LaunchedEffect(p.quality) { app.stage.quality(runCatching { com.spotter.coach.three.Quality.valueOf(p.quality) }.getOrDefault(com.spotter.coach.three.Quality.Auto)) }; LaunchedEffect(p.sounds, p.soundVolume) { app.sounds.on.value = p.sounds; app.sounds.volume = p.soundVolume }
            LaunchedEffect(p.onboarded) { if (p.onboarded) { kotlinx.coroutines.delay(700); app.stage.prepare(); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.sounds.prepare() } } } // ready before the first 3D page is opened
            SpotterTheme(dark) { Root(app, p, route) }
        }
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

/** Screens lie on top of each other like cards. Going back moves the upper card away, and the back gesture moves it together with the finger. */
/** The direction of the last page change. It is set when a change starts and read while it is drawn. */
private object Way { var back = false }

@Composable private fun AnimatedContentScope.Sheet(content: @Composable () -> Unit) {
    val leaves = transition.targetState == EnterExitState.PostExit; val away by transition.animateFloat({ tween(340, easing = FastOutSlowInEasing) }, label = "away") { if (it == EnterExitState.Visible) 0f else 1f }
    Box(Modifier.fillMaxSize().graphicsLayer { if (away > 0f && Way.back == leaves) { shape = RoundedCornerShape((36 * minOf(1f, away * 6)).dp); clip = true; shadowElevation = 18.dp.toPx() } }.studio()) { content(); if (away > .001f) Box(Modifier.fillMaxSize().drawBehind { if (Way.back != leaves) drawRect(Color.Black.copy(.20f * away)) }) }
}

@Composable fun Root(app: SpotterApp, p: Prefs, route: MutableStateFlow<String?>) {
    if (!p.onboarded) return Onboarding(app)
    val nav = rememberNavController(); val entry by nav.currentBackStackEntryAsState(); val here = entry?.destination?.route ?: "today"; val onTab = TABS.any { it.route == here }
    val wanted by route.collectAsStateWithLifecycle()
    LaunchedEffect(wanted, entry != null) { val w = wanted; if (w != null && entry != null) { if (TABS.any { it.route == w }) nav.tab(w) else if (nav.graph.any { it.route == w || it.route?.contains("{") == true && it.route?.substringBefore("/{") == w.substringBefore("/") && w.count { c -> c == '/' } == 1 }) nav.navigate(w) { launchSingleTop = true }; route.value = null } }
    val glass = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize().background(Night)) {
        Box(Modifier.fillMaxSize().then(if (onTab) Modifier.layerBackdrop(glass) else Modifier).studio()) {
            fun tab(e: androidx.navigation.NavBackStackEntry) = TABS.indexOfFirst { it.route == e.destination.route }
            val go = tween<IntOffset>(380, easing = CubicBezierEasing(.22f, .9f, .24f, 1f)); val back = tween<IntOffset>(340, easing = FastOutSlowInEasing)
            NavHost(nav, "today", Modifier.fillMaxSize(),
                enterTransition = { Way.back = false; val a = tab(initialState); val b = tab(targetState); if (a >= 0 && b >= 0) fadeIn(tween(240, 40)) + slideInHorizontally(tween(320, easing = LinearOutSlowInEasing)) { (if (b > a) 1 else -1) * it / 9 } else slideInHorizontally(go) { it } },
                exitTransition = { if (tab(initialState) >= 0 && tab(targetState) >= 0) fadeOut(tween(130)) else slideOutHorizontally(go) { -it / 4 } },
                popEnterTransition = { Way.back = true; val a = tab(initialState); val b = tab(targetState); if (a >= 0 && b >= 0) fadeIn(tween(240, 40)) + slideInHorizontally(tween(320, easing = LinearOutSlowInEasing)) { (if (b > a) 1 else -1) * it / 9 } else slideInHorizontally(back) { -it / 4 } },
                popExitTransition = { if (tab(initialState) >= 0 && tab(targetState) >= 0) fadeOut(tween(130)) else slideOutHorizontally(back) { it } }) {
                composable("today") { Sheet { TodayScreen(app, p, nav) } }
                composable("guide") { Sheet { GuideScreen(app, nav) } }
                composable("coach") { Sheet { CoachScreen(app, nav) } }
                composable("progress") { Sheet { ProgressScreen(app, p, nav) } }
                composable("equipment/{id}") { Sheet { EquipmentScreen(app, it.arguments?.getString("id").orEmpty(), nav) } }
                composable("exercise/{id}") { Sheet { ExerciseScreen(app, it.arguments?.getString("id").orEmpty(), nav) } }
                composable("session") { Sheet { SessionScreen(app, p, nav) } }
                composable("day/{key}") { Sheet { DayScreen(app, p, it.arguments?.getString("key").orEmpty(), nav) } }
                composable("history/{id}") { Sheet { HistoryScreen(app, p, it.arguments?.getString("id")?.toLongOrNull() ?: 0, nav) } }
                composable("health/{date}") { Sheet { HealthScreen(app, p, it.arguments?.getString("date").orEmpty(), nav) } }
                composable("heart") { Sheet { HeartScreen(app, p, nav) } }
                composable("settings") { Sheet { SettingsScreen(app, p, nav) } }
            }
        }
        // keeps the clock and battery readable above moving content
        if (here != "exercise/{id}") Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Brush.verticalGradient(0f to Night.copy(.82f), .55f to Night.copy(.55f), 1f to Night.copy(0f))))
        CompositionLocalProvider(LocalGlass provides glass) {
            AnimatedVisibility(onTab && Chrome.bar && !imeOpen(), Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) { BottomBar(here) { nav.tab(it) } }
        }
    }
}

@Composable private fun imeOpen() = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

@Composable fun BottomBar(here: String, go: (String) -> Unit) =
    Box(Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp).widthIn(max = 460.dp).fillMaxWidth().height(70.dp).liquid(CircleShape).padding(6.dp)) {
        LiquidRow(TABS.size, TABS.indexOfFirst { it.route == here }, { i -> if (TABS[i].route != here) go(TABS[i].route) }, Modifier.fillMaxSize(), { TABS[it].label }) { i, c -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Glyph(TABS[i].icon, null, size = 23.dp, tint = c); Txt(TABS[i].label, com.spotter.coach.ui.T.micro, c, max = 1) } }
    }
