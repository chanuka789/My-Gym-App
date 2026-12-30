package com.spotter.coach.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.pow

/**
 * Pages lie on top of each other like cards. Going back moves the upper card away and shows the page below it.
 * With the back gesture the card stays under the finger, and when the finger lets go it glides on from there.
 */
object Way {
    /** Place of the upper card: 0 = it covers the screen, 1 = it is gone. Null while nothing moves. */
    internal var card by mutableStateOf<State<Float>?>(null); internal var owner: Any? = null
    /** The upper card leaves (true) or arrives (false). */
    internal var back = false
    /** The finger moves the card. */
    internal var finger = false
    /** 1 = the card goes to the right, -1 = to the left, because the finger came from the right edge. */
    internal var side = 1
    /** Both pages belong to the menu bar, so the bar stays where it is. */
    internal var flat = false
    /** A page with the menu bar arrives on top of a page without it, for example after "Ask the coach". Then the bar arrives together with that page. */
    internal var rides = false
    /** A tap on the menu bar: a short fade instead of a card. */
    internal var fade = false
    /** Pages with the menu bar that can be seen right now. */
    var tabs by mutableIntStateOf(0); internal set

    /** Called when a page change starts. [a] and [b] are the numbers of the tabs, or -1 for other pages. [edge]: 0 = left, 1 = right, -1 = no finger. */
    fun start(back: Boolean, edge: Int, a: Int, b: Int) { this.back = back; finger = edge >= 0; side = if (edge == 1) -1 else 1; flat = a >= 0 && b >= 0; fade = flat && !finger; rides = !back && a < 0 && b >= 0 }
    fun reset() { card = null; owner = null; tabs = 0 }

    /** How far the lower page is moved to the side, for a card at [p]. */
    internal fun shift(p: Float, width: Float) = -side * (1f - p) * .24f * width
    internal fun dim(p: Float) = (1f - p) * if (Pal.light) .16f else .46f
    internal const val ROUND = 38
}

/** Quick start, soft landing: the same feeling as pushing a card over a table. */
private val Glide = CubicBezierEasing(.32f, .72f, 0f, 1f)

/** Frame of every page. [now] gives the id of the page that is open at this moment. [bar]: the menu bar belongs to this page. [shade]: keep the clock readable. */
@Composable fun AnimatedContentScope.Sheet(id: String, now: () -> String?, bar: Boolean, shade: Boolean, content: @Composable () -> Unit) {
    val moving = transition.currentState != transition.targetState; val leaves = transition.targetState == EnterExitState.PostExit
    val away = transition.animateFloat({ if (Way.fade) snap() else if (Way.finger) tween(620, easing = LinearEasing) else tween(if (Way.back) 420 else 480, easing = Glide) }, label = "away") { if (it == EnterExitState.Visible) 0f else 1f }
    val upper = moving && !Way.fade && Way.back == leaves; val lower = moving && !Way.fade && Way.back != leaves
    // The finger has let go and this page is closed: from here the card glides out with a soft landing.
    val free = upper && leaves && Way.finger && now() != id; val from = remember(free) { if (free) Snapshot.withoutReadObservation { away.value } else 1f }
    val place = remember(free) { derivedStateOf { val a = away.value; if (!free || from > .99f) a else from + (1f - from) * (1f - (1f - ((a - from) / (1f - from)).coerceIn(0f, 1f)).pow(2.6f)) } }
    val me = remember { Any() }; if (upper) SideEffect { Way.owner = me; Way.card = place }
    DisposableEffect(upper) { onDispose { if (upper && Way.owner === me) { Way.card = null; Way.owner = null } } }
    if (bar) DisposableEffect(Unit) { Way.tabs++; onDispose { Way.tabs = maxOf(0, Way.tabs - 1) } }
    Box(Modifier.fillMaxSize().graphicsLayer {
        if (upper) { val p = place.value; translationX = Way.side * p * size.width; if (p > 0f) { shape = RoundedCornerShape((Way.ROUND * min(1f, p * 14f)).dp); clip = true } }
        else if (lower) translationX = Way.shift(Way.card?.value ?: 1f, size.width)
    }.drawWithContent {
        drawContent()
        if (upper) { val k = min(1f, place.value * 14f); val r = Way.ROUND * k * density; val w = 1.2f * density; if (k > 0f) drawRoundRect(if (Pal.light) Color.White.copy(.9f * k) else Color.White.copy(.20f * k), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(r, r), Stroke(w)) }
        else if (lower) {
            val p = Way.card?.value ?: 1f; drawRect(Color.Black, alpha = Way.dim(p).coerceIn(0f, 1f))
            // soft shadow of the upper card
            val x = (if (Way.side > 0) p * size.width else size.width - p * size.width) - Way.shift(p, size.width); val far = 44.dp.toPx() * Way.side; val c = Color.Black.copy((if (Pal.light) .20f else .55f) * min(1f, (1f - p) * 5f))
            drawRect(Brush.horizontalGradient(0f to Color.Transparent, .6f to c.copy(c.alpha * .35f), 1f to c, startX = x - far, endX = x), Offset(min(x - far, x), 0f), Size(44.dp.toPx(), size.height)); drawRect(c, Offset(if (Way.side > 0) x else x - 44.dp.toPx(), 0f), Size(44.dp.toPx(), size.height))
        }
    }.studio()) {
        content()
        if (shade) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Brush.verticalGradient(0f to Night.copy(.82f), .55f to Night.copy(.55f), 1f to Night.copy(0f))))
    }
}

/**
 * The menu bar lies on the lower page: it moves with that page, and the upper card covers it. [stay]: a page with the menu bar is open.
 * While a page lies on top, the bar is ready but has no place on the screen, so it cannot be touched and is there from the first moment of a back gesture.
 */
@Composable fun OnLowerPage(stay: Boolean, content: @Composable BoxScope.() -> Unit) {
    val here by rememberUpdatedState(stay); val path = remember { Path() }
    Box(Modifier.fillMaxSize().layout { m, c -> val it = m.measure(c); layout(it.width, it.height) { if (here || Way.tabs > 0) it.place(0, 0) } }.drawWithContent {
        val p = Way.card?.value
        if (p == null || Way.flat || Way.rides) { if (here || Way.flat) drawContent() }
        else if (p > 0f) {
            val r = Way.ROUND * min(1f, p * 14f) * density; val x = Way.side * p * size.width; path.rewind(); path.addRoundRect(RoundRect(Rect(x, 0f, x + size.width, size.height), CornerRadius(r, r)))
            clipPath(path, ClipOp.Difference) { this@drawWithContent.drawContent() }
        }
    }.graphicsLayer { val p = Way.card?.value; if (p != null && Way.rides) translationX = Way.side * p * size.width else if (p != null && !Way.flat) { translationX = Way.shift(p, size.width); alpha = 1f - Way.dim(p) } }, content = content)
}
