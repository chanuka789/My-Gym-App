package com.spotter.coach.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A ring of water that runs over the glass from the place of the finger and bends what is under it. */
private const val WATER = """
uniform shader content; uniform float2 size; uniform float2 at; uniform float t; uniform float w;
half4 main(float2 p) {
  float d = distance(p, at); float x = (d - t * length(size) * 1.05) / w; float ring = exp(-x * x * 1.6) * (1.0 - t) * (1.0 - t); float2 dir = (p - at) / max(d, 1.0);
  half4 c = content.eval(clamp(p - dir * ring * w * 0.55 * cos(x * 2.2), float2(0.0), size)); float shine = ring * smoothstep(-1.2, 0.2, x) * 0.16; return half4(c.rgb + half3(half(shine)) * c.a, c.a);
}"""

/** Touch that feels like liquid: the part gives way a little, springs back, and a drop runs over it. */
fun Modifier.tap(shape: Shape, enabled: Boolean = true, role: Role? = Role.Button, selected: Boolean? = null, squish: Float = .965f, label: String? = null, water: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }; val pressed by src.collectIsPressedAsState(); val size by animateFloatAsState(if (pressed) squish else 1f, spring(if (pressed) .8f else .42f, if (pressed) 900f else 380f), label = "squish")
    val run = remember { Animatable(1f) }; var at by remember { mutableStateOf(Offset.Zero) }; val scope = rememberCoroutineScope(); val still = LocalInspectionMode.current; val shader = remember { if (still || !water) null else runCatching { RuntimeShader(WATER) }.getOrNull() }
    graphicsLayer {
        scaleX = size; scaleY = size; this.shape = shape; clip = true; val t = run.value
        renderEffect = if (shader != null && t < 1f) { shader.setFloatUniform("size", this.size.width, this.size.height); shader.setFloatUniform("at", at.x, at.y); shader.setFloatUniform("t", t); shader.setFloatUniform("w", 34.dp.toPx()); RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect() } else null
    }.pointerInput(enabled) { if (enabled) awaitEachGesture { val d = awaitFirstDown(false, PointerEventPass.Initial); at = d.position } }
        .clickable(src, null, enabled, role = role) { if (shader != null) scope.launch { run.snapTo(0f); run.animateTo(1f, tween(560, easing = LinearOutSlowInEasing)) }; onClick() }
        .then(if (selected != null || label != null) Modifier.semantics { if (selected != null) this.selected = selected; if (label != null) contentDescription = label } else Modifier)
}

/** The outline of a drop that is pulled from one place to another: round ends and a thinner middle. */
private fun Path.drop(x0: Float, w0: Float, x1: Float, w1: Float, h: Float, squash: Float) {
    reset(); val left = min(x0, x1); val right = max(x0 + w0, x1 + w1); val gap = abs(x1 - x0); val pull = (gap / max(w0, 1f)).coerceIn(0f, 1.6f); val a = h / 2 * (1 - squash); val lead = a; val tail = a * (1 - .30f * min(1f, pull)); val (l, r) = if (x1 >= x0) tail to lead else lead to tail
    val c = h / 2; val mid = (left + l + right - r) / 2; val thin = min(l, r) * (1 - .42f * min(1f, pull)); val k = .5523f
    moveTo(left + l, c - l); val span = (right - r) - (left + l)
    if (span > 1f) { cubicTo(left + l + span * .22f, c - l, mid - span * .20f, c - thin, mid, c - thin); cubicTo(mid + span * .20f, c - thin, right - r - span * .22f, c - r, right - r, c - r) } else lineTo(right - r, c - r)
    cubicTo(right - r + r * k, c - r, right, c - r * k, right, c); cubicTo(right, c + r * k, right - r + r * k, c + r, right - r, c + r)
    if (span > 1f) { cubicTo(right - r - span * .22f, c + r, mid + span * .20f, c + thin, mid, c + thin); cubicTo(mid - span * .20f, c + thin, left + l + span * .22f, c + l, left + l, c + l) } else lineTo(left + l, c + l)
    cubicTo(left + l - l * k, c + l, left, c + l * k, left, c); cubicTo(left, c - l * k, left + l - l * k, c - l, left + l, c - l); close()
}

/**
 * A row of equal places with a liquid bubble. The front of the bubble runs ahead, the back follows later, so it stretches like a drop of water.
 * [item] is drawn twice: once in the normal colour and once in the opposite colour inside the bubble.
 */
@Composable fun LiquidRow(count: Int, index: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier, name: (Int) -> String, item: @Composable (Int, Color) -> Unit) {
    val lead = remember { Animatable(index.coerceAtLeast(0).toFloat()) }; val tail = remember { Animatable(index.coerceAtLeast(0).toFloat()) }; val scope = rememberCoroutineScope(); val path = remember { Path() }; val haptic = LocalHapticFeedback.current; val pick by rememberUpdatedState(onPick); val now by rememberUpdatedState(index); var held by remember { mutableStateOf(false) }
    LaunchedEffect(index, held) { if (index >= 0 && !held) { launch { lead.animateTo(index.toFloat(), spring(.66f, 480f)) }; launch { tail.animateTo(index.toFloat(), spring(.78f, 190f)) } } }
    Box(modifier.pointerInput(count) {
        var x = 0f
        detectHorizontalDragGestures(onDragStart = { held = true; x = it.x }, onDragEnd = { held = false; val i = lead.value.roundToInt().coerceIn(0, count - 1); if (i != now) { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); pick(i) } }, onDragCancel = { held = false }) { c, d -> c.consume(); x += d; val p = (x / (size.width / count.toFloat()) - .5f).coerceIn(-.1f, count - .9f); scope.launch { lead.animateTo(p, spring(.8f, 1400f)) }; scope.launch { tail.animateTo(p, spring(.8f, 320f)) } }
    }) {
        Row(Modifier.fillMaxSize()) { for (i in 0 until count) { val on = i == index; Box(Modifier.weight(1f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { if (!on) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); onPick(i) }.semantics(mergeDescendants = true) { selected = on; contentDescription = name(i) }.clearText(), Alignment.Center) { item(i, Ink) } } }
        Box(Modifier.matchParentSize().clearAndSetSemantics { }.drawWithContent {
            if (index < 0) return@drawWithContent; val w = size.width / count; val v = abs(lead.velocity) + abs(tail.velocity) * .5f; path.drop(tail.value * w, w, lead.value * w, w, size.height, (v * .006f).coerceAtMost(.10f))
            clipPath(path) { drawRect(Ink); drawRect(Brush.verticalGradient(listOf(Color.White.copy(if (Pal.light) .20f else 0f), Color.Transparent, Color.Black.copy(if (Pal.light) 0f else .08f)))); this@drawWithContent.drawContent() }
        }) { Row(Modifier.fillMaxSize()) { for (i in 0 until count) Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { item(i, Night) } } }
    }
}
/** The name of the place is read once, not together with the text inside it. */
private fun Modifier.clearText() = this

@Composable fun LiquidSwitch(on: Boolean, enabled: Boolean = true) {
    val goal = if (on) 1f else 0f; val lead by animateFloatAsState(goal, spring(.62f, 460f), label = "lead"); val tail by animateFloatAsState(goal, spring(.80f, 210f), label = "tail"); val path = remember { Path() }
    Box(Modifier.size(56.dp, 34.dp).drawBehind {
        val a = if (enabled) 1f else .5f; val k = lead.coerceIn(0f, 1f); drawRoundRect(lerp(veil(.16f), Ink, k).copy(alpha = lerp(veil(.16f), Ink, k).alpha * a), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)); val p = 4.dp.toPx(); val h = size.height - 2 * p; val run = size.width - 2 * p - h
        path.drop(tail * run, h, lead * run, h, h, 0f); path.translate(Offset(p, p)); drawPath(path, lerp(if (Pal.light) Color.White else Soft, Night, k).copy(alpha = a))
    })
}

/** Opens like a drop that grows, closes quickly. For small notes that appear on the screen. */
val DropIn: EnterTransition2 get() = androidx.compose.animation.fadeIn(tween(160)) + androidx.compose.animation.scaleIn(spring(.62f, 420f), .72f)
val DropOut: ExitTransition2 get() = androidx.compose.animation.fadeOut(tween(140)) + androidx.compose.animation.scaleOut(tween(160), .82f)
typealias EnterTransition2 = androidx.compose.animation.EnterTransition
typealias ExitTransition2 = androidx.compose.animation.ExitTransition

/** Light that runs over a text while something is being prepared. */
fun Modifier.shimmer(active: Boolean = true): Modifier = if (!active) this else composed {
    val t by rememberInfiniteTransition(label = "shimmer").animateFloat(-1f, 2f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "x")
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.linearGradient(listOf(Color.Black.copy(.42f), Color.Black, Color.Black.copy(.42f)), Offset(size.width * (t - .5f), 0f), Offset(size.width * (t + .5f), size.height)), blendMode = BlendMode.DstIn) }
}
@Suppress("unused") private val sizeOne = Size(1f, 1f)
