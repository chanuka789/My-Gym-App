package com.spotter.coach

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.navigation.NavBackStackEntry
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

@Composable fun Root(app: SpotterApp, p: Prefs, route: MutableStateFlow<String?>) {
    if (!p.onboarded) return Onboarding(app)
    val nav = rememberNavController(); val entry by nav.currentBackStackEntryAsState(); val here = entry?.destination?.route ?: "today"; val onTab = TABS.any { it.route == here }
    val wanted by route.collectAsStateWithLifecycle()
    LaunchedEffect(wanted, entry != null) { val w = wanted; if (w != null && entry != null) { if (TABS.any { it.route == w }) nav.tab(w) else if (nav.graph.any { it.route == w || it.route?.contains("{") == true && it.route?.substringBefore("/{") == w.substringBefore("/") && w.count { c -> c == '/' } == 1 }) nav.navigate(w) { launchSingleTop = true }; route.value = null } }
    val glass = rememberLayerBackdrop(); DisposableEffect(Unit) { Way.reset(); onDispose { Way.reset() } }
    Box(Modifier.fillMaxSize().background(Night)) {
        val below = tabOf(nav, here)
        Box(Modifier.fillMaxSize().then(if (onTab || Way.tabs > 0) Modifier.layerBackdrop(glass) else Modifier).studio()) {
            fun tab(e: NavBackStackEntry) = TABS.indexOfFirst { it.route == e.destination.route }
            // Cards are moved by the pages themselves (ui/Pages.kt). Only a tap on the menu bar uses a short fade.
            fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(back: Boolean, edge: Int = -1): EnterTransition {
                val a = tab(initialState); val b = tab(targetState); Way.start(back, edge, a, b)
                return if (Way.fade) fadeIn(tween(240, 40)) + slideInHorizontally(tween(320, easing = LinearOutSlowInEasing)) { (if (b > a) 1 else -1) * it / 9 } else EnterTransition.None
            }
            fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(back: Boolean, edge: Int = -1): ExitTransition { Way.start(back, edge, tab(initialState), tab(targetState)); return if (Way.fade) fadeOut(tween(130)) else ExitTransition.None }
            NavHost(nav, "today", Modifier.fillMaxSize(), enterTransition = { enter(false) }, exitTransition = { exit(false) }, popEnterTransition = { enter(true) }, popExitTransition = { exit(true) }, predictivePopEnterTransition = { enter(true, it) }, predictivePopExitTransition = { exit(true, it) }) {
                fun page(route: String, content: @Composable (NavBackStackEntry) -> Unit) = composable(route) { e -> Sheet(e.id, { entry?.id }, TABS.any { it.route == route }, route != "exercise/{id}") { content(e) } }
                fun NavBackStackEntry.text(key: String) = arguments?.getString(key).orEmpty()
                page("today") { TodayScreen(app, p, nav) }
                page("guide") { GuideScreen(app, nav) }
                page("coach") { CoachScreen(app, nav) }
                page("progress") { ProgressScreen(app, p, nav) }
                page("equipment/{id}") { EquipmentScreen(app, it.text("id"), nav) }
                page("exercise/{id}") { ExerciseScreen(app, it.text("id"), nav) }
                page("session") { SessionScreen(app, p, nav) }
                page("day/{key}") { DayScreen(app, p, it.text("key"), nav) }
                page("history/{id}") { HistoryScreen(app, p, it.text("id").toLongOrNull() ?: 0, nav) }
                page("health/{date}") { HealthScreen(app, p, it.text("date"), nav) }
                page("heart") { HeartScreen(app, p, nav) }
                page("settings") { SettingsScreen(app, p, nav) }
            }
        }
        if (below != null) OnLowerPage(onTab) { CompositionLocalProvider(LocalGlass provides glass) {
            AnimatedVisibility(Chrome.bar && !imeOpen(), Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) { BottomBar(below) { nav.tab(it) } }
        } }
    }
}

/** The tab that the menu bar shows. While a page lies on top, it is the tab directly below that page, or null. */
private fun tabOf(nav: NavHostController, here: String): String? = (if (TABS.any { it.route == here }) here else nav.previousBackStackEntry?.destination?.route)?.takeIf { r -> TABS.any { it.route == r } }

@Composable private fun imeOpen() = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

@Composable fun BottomBar(here: String, go: (String) -> Unit) =
    Box(Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp).widthIn(max = 460.dp).fillMaxWidth().height(70.dp).liquid(CircleShape).padding(6.dp)) {
        LiquidRow(TABS.size, TABS.indexOfFirst { it.route == here }, { i -> if (TABS[i].route != here) go(TABS[i].route) }, Modifier.fillMaxSize(), { TABS[it].label }) { i, c -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Glyph(TABS[i].icon, null, size = 23.dp, tint = c); Txt(TABS[i].label, com.spotter.coach.ui.T.micro, c, max = 1) } }
    }
