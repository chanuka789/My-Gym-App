package com.spotter.coach.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotter.coach.coach.Coach.trim
import kotlin.math.*

/** Colours for charts with more than one line, checked for colour-blind readers on both themes. One line alone is drawn in the text colour. */
private val SERIES get() = if (Pal.light) listOf(Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF00B894), Color(0xFFF2A600)) else listOf(Color(0xFF338CED), Color(0xFFE76624), Color(0xFF00A888), Color(0xFFD28E05))

fun short(v: Float): String = when { abs(v) >= 1_000_000 -> "%.1fM".format(v / 1_000_000); abs(v) >= 10_000 -> "${(v / 1000).roundToInt()}K"; abs(v) >= 1000 -> "%,d".format(v.roundToInt()); else -> trim((v * 10).roundToInt() / 10f) }
/** Clean numbers for the axis, for example 0, 50, 100. */
private fun ticks(lo: Float, hi: Float, n: Int = 3): List<Float> { val raw = ((hi - lo) / n).coerceAtLeast(1e-6f); val p = 10f.pow(floor(log10(raw))); val s = listOf(1f, 2f, 2.5f, 5f, 10f).first { it * p >= raw * .999f } * p; var t = floor(lo / s) * s; val l = ArrayList<Float>(); while (t < hi + s * .999f) { l += t; t += s }; return l }

/** Touch and slide to read a value. Vertical movement still scrolls the page. */
private fun Modifier.inspect(count: Int, left: Float, onPick: (Int?) -> Unit) = pointerInput(count, left) {
    awaitEachGesture {
        fun at(x: Float) = (((x - left) / (size.width - left)) * count - .5f).roundToInt().coerceIn(0, count - 1)
        val d = awaitFirstDown(false); val s = awaitHorizontalTouchSlopOrCancellation(d.id) { c, _ -> c.consume() }
        if (s != null) { onPick(at(s.position.x)); horizontalDrag(s.id) { onPick(at(it.position.x)); it.consume() }; onPick(null) } else if (currentEvent.changes.all { !it.pressed && !it.isConsumed }) onPick(at(d.position.x))
    }
}

/** Lines over time. Every chart has one axis, thin lines, a quiet grid and a legend when there is more than one line. */
@Composable fun LinesChart(labels: List<String>, lines: List<Pair<String, List<Float?>>>, modifier: Modifier = Modifier, unit: String = "", height: Dp = 168.dp, color: Color? = null, fill: Boolean = lines.size == 1, zero: Boolean = false, say: (Float) -> String = ::short) {
    val pen = rememberTextMeasurer(); var pick by remember(labels, lines) { mutableStateOf<Int?>(null) }; val n = max(labels.size, lines.maxOfOrNull { it.second.size } ?: 0); val all = lines.flatMap { it.second }.filterNotNull(); if (all.isEmpty() || n == 0) return
    val lo0 = if (zero) 0f else all.min(); val hi0 = all.max(); val pad = ((hi0 - lo0) * .08f).coerceAtLeast(if (hi0 == lo0) max(1f, hi0 * .1f) else 0f); val t = ticks(if (zero || lo0 >= 0 && lo0 - pad < 0) max(0f, lo0 - pad) else lo0 - pad, hi0 + pad); val lo = t.first(); val hi = t.last(); val colors = if (lines.size == 1) listOf(color ?: Ink) else SERIES
    val small = T.micro.copy(color = Faint); val density = androidx.compose.ui.platform.LocalDensity.current; val left = remember(t, small) { t.maxOf { pen.measure(say(it), small).size.width } + with(density) { 8.dp.toPx() } }
    val read = pick?.let { i -> labels.getOrElse(i) { "" } + ": " + lines.mapNotNull { (k, v) -> v.getOrNull(i)?.let { (if (lines.size > 1) "$k " else "") + say(it) + if (unit.isEmpty()) "" else " $unit" } }.joinToString(", ").ifEmpty { "no value" } }
    Column(modifier.fillMaxWidth().semantics { contentDescription = lines.joinToString { (k, v) -> "$k: ${v.filterNotNull().joinToString { say(it) }} $unit" } }) {
        Box(Modifier.height(22.dp), Alignment.CenterStart) { if (read != null) Txt(read, T.tiny, Ink, max = 1) else if (lines.size > 1) Legend(lines.map { it.first }, colors) else Txt("Last: ${say(lines[0].second.last { it != null }!!)}" + if (unit.isEmpty()) "" else " $unit", T.tiny, Soft, max = 1) }
        val grid = veil(.10f); val bg = Panel
        Canvas(Modifier.fillMaxWidth().height(height).inspect(n, left) { pick = it }) {
            val bottom = size.height - 20.dp.toPx(); val top = 6.dp.toPx(); fun x(i: Int) = left + (size.width - left) * (i + .5f) / n
            fun y(v: Float) = bottom - (bottom - top) * (v - lo) / (hi - lo).coerceAtLeast(1e-6f)
            t.forEach { v -> drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx()); drawText(pen, say(v), Offset(0f, (y(v) - 8.dp.toPx()).coerceIn(0f, size.height - 16.dp.toPx())), small) }
            val step = labelStep(labels, n, size.width - left, pen, small, 8.dp.toPx()).let { k -> if (n == 144) listOf(18, 24, 36, 48, 72).firstOrNull { it >= k } ?: 72 else k }; val from = if (n == 144) 0 else (n - 1) % step; var end = -1f
            labels.forEachIndexed { i, s -> if (i % step == from) { val m = pen.measure(s, small); val a = (x(i) - m.size.width / 2).coerceIn(left, size.width - m.size.width); if (a > end) { drawText(m, topLeft = Offset(a, size.height - m.size.height)); end = a + m.size.width + 6.dp.toPx() } } }
            lines.forEachIndexed { k, (_, v) ->
                val c = colors[k % colors.size]; val path = Path(); var on = false; val pts = v.mapIndexedNotNull { i, q -> q?.let { Offset(x(i), y(it)) } }; v.forEachIndexed { i, q -> if (q == null) on = on && lines.size == 1 && v.size > 20 else { if (on) path.lineTo(x(i), y(q)) else path.moveTo(x(i), y(q)); on = true } }
                if (fill && pts.size > 1) { val a = Path().apply { addPath(path); lineTo(pts.last().x, bottom); lineTo(pts.first().x, bottom); close() }; if (v.none { it == null }) drawPath(a, Brush.verticalGradient(listOf(c.copy(.16f), c.copy(0f)), top, bottom)) }
                drawPath(path, c, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)); if (pts.size <= 12) pts.forEach { drawCircle(c, 2.5.dp.toPx(), it) }; pts.lastOrNull()?.let { drawCircle(bg, 6.dp.toPx(), it); drawCircle(c, 4.dp.toPx(), it) }
            }
            pick?.let { i -> drawLine(veil(.45f), Offset(x(i), top), Offset(x(i), bottom), 1.dp.toPx()); lines.forEachIndexed { k, (_, v) -> v.getOrNull(i)?.let { drawCircle(bg, 7.dp.toPx(), Offset(x(i), y(it))); drawCircle(colors[k % colors.size], 5.dp.toPx(), Offset(x(i), y(it))) } } }
        }
    }
}
private fun labelStep(l: List<String>, n: Int, width: Float, pen: TextMeasurer, s: androidx.compose.ui.text.TextStyle, gap: Float): Int { val w = l.maxOfOrNull { pen.measure(it, s).size.width } ?: 0; return ceil((w + gap) * n / width.coerceAtLeast(1f)).toInt().coerceAtLeast(1) }
@Composable private fun Legend(names: List<String>, colors: List<Color>) = Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { names.forEachIndexed { i, s -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).clip(CircleShape).background(colors[i % colors.size])); Spacer(Modifier.width(6.dp)); Txt(s, T.micro, Soft, max = 1) } } }

/** Bars from one line on the ground. The highlighted one is strong, the others are quiet. */
@Composable fun BarsChart(labels: List<String>, lines: List<Pair<String, List<Float?>>>, modifier: Modifier = Modifier, unit: String = "", height: Dp = 150.dp, highlight: Int = -1, color: Color? = null, goal: Pair<String, Float>? = null, say: (Float) -> String = ::short, onPick: ((Int) -> Unit)? = null) {
    val pen = rememberTextMeasurer(); var pick by remember(labels, lines) { mutableStateOf<Int?>(null) }; val n = labels.size; if (n == 0) return; val top = max(lines.flatMap { it.second }.filterNotNull().maxOrNull() ?: 0f, goal?.second ?: 0f); val t = ticks(0f, if (top <= 0) 1f else top, 2); val hi = t.last(); val colors = if (lines.size == 1) listOf(color ?: Ink) else SERIES
    val small = T.micro.copy(color = Faint); val density = androidx.compose.ui.platform.LocalDensity.current; val left = remember(t, small) { t.maxOf { pen.measure(say(it), small).size.width } + with(density) { 8.dp.toPx() } }; val mark = pick ?: highlight
    val read = pick?.let { i -> labels.getOrElse(i) { "" } + ": " + lines.mapNotNull { (k, v) -> v.getOrNull(i)?.let { (if (lines.size > 1) "$k " else "") + say(it) + if (unit.isEmpty()) "" else " $unit" } }.joinToString(", ").ifEmpty { "no value" } }
    Column(modifier.fillMaxWidth().semantics { contentDescription = labels.mapIndexed { i, s -> s + " " + lines.joinToString { it.second.getOrNull(i)?.let(say) ?: "no value" } }.joinToString(", ") + " $unit" }) {
        if (lines.size > 1 || read != null) Box(Modifier.height(22.dp), Alignment.CenterStart) { if (read != null) Txt(read, T.tiny, Ink, max = 1) else Legend(lines.map { it.first }, colors) } else Spacer(Modifier.height(22.dp))
        val grid = veil(.10f); val soft = Soft
        Canvas(Modifier.fillMaxWidth().height(height).inspect(n, left) { pick = it; if (it != null) onPick?.invoke(it) }) {
            val bottom = size.height - 20.dp.toPx(); val up = 14.dp.toPx(); fun y(v: Float) = bottom - (bottom - up) * v / hi
            val slot = (size.width - left) / n; val m = lines.size; val gap = 2.dp.toPx(); val w = min(24.dp.toPx(), (slot * .72f - gap * (m - 1)) / m).coerceAtLeast(2f); val r = CornerRadius(min(4.dp.toPx(), w / 2))
            t.forEach { v -> drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx()); drawText(pen, say(v), Offset(0f, (y(v) - 8.dp.toPx()).coerceAtLeast(0f)), small) }
            goal?.let { (_, g) -> drawLine(soft, Offset(left, y(g)), Offset(size.width, y(g)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))) }
            for (i in 0 until n) for (k in 0 until m) { val v = lines[k].second.getOrNull(i) ?: continue; if (v <= 0) continue; val x = left + slot * (i + .5f) - (w * m + gap * (m - 1)) / 2 + k * (w + gap); val c = colors[k % colors.size]; drawPath(Path().apply { addRoundRect(RoundRect(Rect(x, y(v), x + w, bottom), r, r, CornerRadius.Zero, CornerRadius.Zero)) }, if (m == 1 && mark >= 0 && i != mark) c.copy(.42f) else c)
                if (m == 1 && i == mark && pick == null) { val q = pen.measure(say(v), T.micro.copy(color = soft)); drawText(q, topLeft = Offset((x + w / 2 - q.size.width / 2).coerceIn(left, size.width - q.size.width), y(v) - q.size.height - 1.dp.toPx())) } }
            val step = labelStep(labels, n, size.width - left, pen, small, 5.dp.toPx()); labels.forEachIndexed { i, s -> if (i % step == (if (mark >= 0) mark else n - 1) % step) { val q = pen.measure(s, small.copy(color = if (i == mark) Ink else Faint)); drawText(q, topLeft = Offset((left + slot * (i + .5f) - q.size.width / 2).coerceIn(left, size.width - q.size.width), size.height - q.size.height)) } }
        }
        goal?.let { (name, g) -> Txt("Dashed line: $name ${say(g)} $unit".trim(), T.micro, Faint, Modifier.padding(top = 6.dp)) }
    }
}

/** A small line without axis, for lists. */
@Composable fun Spark(values: List<Float>, modifier: Modifier = Modifier, color: Color = Ink) { if (values.size < 2) return; val bg = Panel; Canvas(modifier) { val lo = values.min(); val r = (values.max() - lo).coerceAtLeast(.5f); val p = 5.dp.toPx(); fun at(i: Int) = Offset(p + (size.width - 2 * p) * i / (values.size - 1), size.height - p - (size.height - 2 * p) * (values[i] - lo) / r)
val path = Path(); values.indices.forEach { i -> val o = at(i); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }; drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)); drawCircle(bg, p, at(values.lastIndex)); drawCircle(color, 4.dp.toPx(), at(values.lastIndex)) } }

/** The night as steps: awake on top, deep sleep at the bottom. */
@Composable fun SleepChart(s: com.spotter.coach.health.Sleep, modifier: Modifier = Modifier) {
    val pen = rememberTextMeasurer(); val small = T.micro.copy(color = Faint); val rows = listOf(3 to "Awake", 2 to "REM", 1 to "Light", 0 to "Deep"); val ink = Ink; val grid = veil(.10f); val zone = java.time.ZoneId.systemDefault()
    Canvas(modifier.fillMaxWidth().height(132.dp).semantics { contentDescription = "Deep ${s.deep} minutes, light ${s.light}, REM ${s.rem}, awake ${s.awake}" }) {
        val left = 48.dp.toPx(); val h = (size.height - 20.dp.toPx()) / 4; val t0 = s.from.epochSecond.toFloat(); val len = (s.to.epochSecond - s.from.epochSecond).coerceAtLeast(1).toFloat(); fun x(i: java.time.Instant) = left + (size.width - left) * ((i.epochSecond - s.from.epochSecond) / len)
        var before: Pair<Float, Float>? = null
        rows.forEachIndexed { i, (_, n) -> drawText(pen, n, Offset(0f, h * i + h / 2 - 8.dp.toPx()), small); drawLine(grid, Offset(left, h * (i + 1)), Offset(size.width, h * (i + 1)), 1.dp.toPx()) }
        for (p in s.parts) { val row = rows.indexOfFirst { it.first == p.kind }; val y = h * row + h * .24f; val a = x(p.from); val b = x(p.to); before?.let { (px, py) -> if (abs(px - a) < 6.dp.toPx()) drawLine(ink.copy(.35f), Offset(a, min(py, y) + h * .26f), Offset(a, max(py, y) + h * .26f), 1.5.dp.toPx()) }; drawRoundRect(ink.copy(when (p.kind) { 0 -> 1f; 1 -> .55f; 2 -> .78f; else -> .32f }), Offset(a, y), Size((b - a - 1.dp.toPx()).coerceAtLeast(1.5.dp.toPx()), h * .52f), CornerRadius(3.dp.toPx())); before = b to y }
        val f = java.time.format.DateTimeFormatter.ofPattern("HH:mm"); drawText(pen, s.from.atZone(zone).format(f), Offset(left, size.height - 16.dp.toPx()), small); val q = pen.measure(s.to.atZone(zone).format(f), small); drawText(q, topLeft = Offset(size.width - q.size.width, size.height - 16.dp.toPx())); if (t0 < 0) return@Canvas
    }
}

/** A ring that fills, with a soft end. */
@Composable fun Ring(part: Float, modifier: Modifier = Modifier, color: Color = Ink, width: Dp = 4.dp) { val back = veil(.16f); val p by androidx.compose.animation.core.animateFloatAsState(part.coerceIn(0f, 1f), androidx.compose.animation.core.spring(.9f, 120f), label = "ring"); Canvas(modifier) { val w = width.toPx(); val o = Offset(w / 2, w / 2); val s = Size(size.width - w, size.height - w); drawArc(back, 0f, 360f, false, o, s, style = Stroke(w)); if (p > .001f) drawArc(color, -90f, 360f * p, false, o, s, style = Stroke(w, cap = StrokeCap.Round)) } }
@Suppress("unused") private val unusedShape = RoundedCornerShape(1.dp)
