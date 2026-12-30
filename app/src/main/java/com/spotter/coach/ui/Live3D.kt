package com.spotter.coach.ui

import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.spotter.coach.SpotterApp
import com.spotter.coach.data.Adjust
import com.spotter.coach.data.Equipment
import com.spotter.coach.data.Exercise
import com.spotter.coach.three.Scene3D
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Small pictures exist for both themes: the gym at night and by day. */
fun thumb(name: String) = "thumbs/" + (if (Pal.light) "day" else "night") + "/$name.webp"

/** The part of the room that should fill the picture. */
fun frameOf(e: Exercise, q: Equipment): Pair<List<Float>, List<Float>> { val lo = e.lo.mapIndexed { i, v -> maxOf(minOf(v, q.lo[i]), v - if (i == 1) .1f else .42f) }; val hi = e.hi.mapIndexed { i, v -> minOf(maxOf(v, q.hi[i]), v + if (i == 1) .25f else .42f) }; return lo to hi }
/** [mode]: move, mistake or setup. */
fun sceneOf(e: Exercise, q: Equipment, mode: String): Scene3D { val alone = mode == "setup" && q.solo; val (lo, hi) = if (alone) q.lo to q.hi else frameOf(e, q); return Scene3D(q, if (alone) "setup_${q.id}" else if (mode == "mistake") "${e.id}_x" else e.id, !alone, lo, hi, e.view, if (alone) 1f else e.zoom, sound = if (alone) null else e.snd) }

/**
 * The live 3D picture with its controls. Drag to turn, pinch to come closer, tap twice to go back.
 * [compact] is for the chat: there a vertical movement of the finger scrolls the chat and does not turn the camera.
 */
@Composable fun StageBox(app: SpotterApp, scene: Scene3D, spots: List<Adjust>, showBreath: Boolean, still: String, badge: String?, compact: Boolean = false, onExpand: (() -> Unit)? = null) {
    val stage = app.stage; val scope = rememberCoroutineScope(); var breath by remember { mutableIntStateOf(2) }; var tick by remember { mutableIntStateOf(0) }; var play by remember { mutableStateOf(true) }; var slow by remember { mutableStateOf(false) }; var view by remember(scene.equipment.id) { mutableIntStateOf(0) }; val sound by app.sounds.on.collectAsStateWithLifecycle()
    // The live picture starts when the page has come to rest. While a page moves, and on the page below a back gesture, there is only the still picture.
    // So the movement stays smooth, and the page on top keeps its live picture when the finger goes back.
    var mine by remember { mutableStateOf<TextureView?>(null) }; var rest by remember { mutableStateOf(false) }; val state by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState(); LaunchedEffect(state) { if (state == Lifecycle.State.RESUMED) rest = true }
    val shown by stage.ready.collectAsStateWithLifecycle(); val ready = mine != null && shown === mine; val failed by stage.failed.collectAsStateWithLifecycle(); val spotsNow by rememberUpdatedState(spots); val compactNow by rememberUpdatedState(compact)
    LaunchedEffect(scene, rest) { if (rest) stage.show(scene) }
    LaunchedEffect(play, slow) { stage.playing = play; stage.speed = if (slow) .4f else 1f }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { stage.pause() }; LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { stage.resume() }
    Box(Modifier.fillMaxSize().background(if (Pal.light) Color(0xFFD9DADD) else Color(0xFF101012))) {
        if (!failed && rest) AndroidView({ TextureView(it).also { tv -> mine = tv; stage.show(scene); stage.onFrame = { _, b -> if (b != breath) breath = b; if (spotsNow.isNotEmpty()) tick++ }; stage.attach(tv) } }, Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onDoubleTap = { stage.reframe(); view = 0 }) }.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(false); var sum = Offset.Zero; var mine = false
                while (true) {
                    val e = awaitPointerEvent(); if (e.changes.none { it.pressed }) break; val pan = e.calculatePan(); val zoom = e.calculateZoom(); val many = e.changes.count { it.pressed } > 1; sum += pan
                    if (!mine) { if (many) mine = true else if (sum.getDistance() > viewConfiguration.touchSlop) { if (compactNow && abs(sum.y) > abs(sum.x)) break; if (e.changes.any { it.isConsumed }) break; mine = true } }
                    if (mine) { stage.orbit.drag(pan.x / density, if (compactNow && !many) 0f else pan.y / density); if (zoom != 1f) stage.orbit.pinch(zoom); view = -1; e.changes.forEach { if (it.positionChanged()) it.consume() } }
                }
                stage.orbit.release()
            }
        }, onRelease = { stage.detach(it); mine = null })
        AnimatedVisibility(failed || !ready, enter = androidx.compose.animation.EnterTransition.None, exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(380))) { if (still.isNotEmpty()) Pic(still, null, Modifier.fillMaxSize(), ContentScale.Crop) else if (!failed) Box(Modifier.fillMaxSize(), Alignment.Center) { Txt("Opening the gym…", T.small, Soft, Modifier.shimmer()) } } // until the first 3D pictures are drawn
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = constraints.maxWidth; val h = constraints.maxHeight
            if (ready) spots.forEachIndexed { i, s -> Box(Modifier.offset { tick; val p = stage.orbit.project(s.pos, w.toFloat() / h); if (p == null) IntOffset(-500, 0) else IntOffset((p.first * w).roundToInt() - 15.dp.roundToPx(), (p.second * h).roundToInt() - 15.dp.roundToPx()) }.size(30.dp).clip(CircleShape).background(Color(0xE6000000)).border(2.dp, Color.White, CircleShape), Alignment.Center) { Txt("${i + 1}", T.tiny, Color.White) } }
        }
        if (failed) Row(Modifier.align(Alignment.Center).padding(24.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xE6101012)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val again = stage.needsRestart; val ctx = androidx.compose.ui.platform.LocalContext.current
            Txt(if (again) "The live 3D picture was not right on this phone. Spotter can start again and draw it in another way." else "3D could not start on this phone. This is a still picture.", T.small, Color.White, Modifier.weight(1f)); Spacer(Modifier.width(12.dp))
            Box(Modifier.tap(CircleShape) { if (again) restart(ctx) else stage.tryAgain() }.background(Color.White).padding(horizontal = 16.dp, vertical = 11.dp)) { Txt(if (again) "Start again" else "Try again", T.strong, Color.Black) }
        }
        val chip = badge ?: if (showBreath && breath < 2) (if (breath == 0) "Breathe out" else "Breathe in") else null; var lastChip by remember { mutableStateOf("") }; if (chip != null) lastChip = chip
        AnimatedVisibility(chip != null, Modifier.align(Alignment.TopCenter).then(if (compact) Modifier.padding(top = 10.dp) else Modifier.statusBarsPadding().padding(top = 14.dp)), enter = DropIn, exit = DropOut) { Box(Modifier.clip(CircleShape).background(if (badge == "Wrong") Color(0xFFC91F28) else OnStage).padding(horizontal = 16.dp, vertical = 9.dp)) { Txt(lastChip, if (compact) T.tiny else T.strong, Color.White) } }
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (compact) 64.dp else 72.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onExpand != null) RoundGlass(Ic.expand, "Open in the guide", size = 40.dp, dark = true, onClick = onExpand)
            RoundGlass(if (sound) Ic.soundOn else Ic.soundOff, if (sound) "Turn sound off" else "Turn sound on", size = 40.dp, dark = true) { val v = !sound; app.sounds.on.value = v; scope.launch { app.settings.update { it.copy(sounds = v) } } }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).height(if (compact) 44.dp else 52.dp).clip(CircleShape).background(OnStage).border(1.dp, Color(0x40FFFFFF), CircleShape).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("Angle" to scene.yaw, "Front" to 0f, "Side" to (if (scene.yaw < 0) -90f else 90f)).forEachIndexed { i, (t, a) -> StageKey(t, view == i, compact) { view = i; stage.orbit.look(a) } }
            StageKey("Slow", slow, compact) { slow = !slow }; Box(Modifier.fillMaxHeight().aspectRatio(1f).tap(CircleShape, squish = .85f) { play = !play }, Alignment.Center) { Glyph(if (play) Ic.pause else Ic.play, if (play) "Pause" else "Play", size = 19.dp, tint = Color.White) }
        }
    }
}
@Composable private fun StageKey(t: String, on: Boolean, small: Boolean, onClick: () -> Unit) { val k by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.spring(.7f, 420f), label = "key"); Box(Modifier.fillMaxHeight().clip(CircleShape).background(Color.White.copy(.95f * k.coerceIn(0f, 1f))).clickable(onClick = onClick).padding(horizontal = if (small) 11.dp else 14.dp), Alignment.Center) { Txt(t, if (small) T.tiny else T.tiny.copy(fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)), androidx.compose.ui.graphics.lerp(Color.White, Color.Black, k.coerceIn(0f, 1f)), max = 1) } }
