package com.spotter.coach.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.spotter.coach.coach.Coach.trim
import com.spotter.coach.data.Catalog
import com.spotter.coach.data.Exercise
import com.spotter.coach.data.SetEntry
import com.spotter.coach.data.muscleName
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Fmt {
    fun kg(v: Float, lb: Boolean) = if (lb) "${trim(Math.round(v * 2.20462f * 2) / 2f)} lb" else "${trim(v)} kg"
    fun time(sec: Int) = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)
    fun hm(min: Int) = "${min / 60}h ${"%02d".format(min % 60)}"
    fun date(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    private val d = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    fun day(x: LocalDate) = x.format(d); fun day(ms: Long) = day(date(ms))
    fun set(s: SetEntry, e: Exercise?, lb: Boolean) = when { s.seconds > 0 -> time(s.seconds); e?.usesWeight == false && s.weightKg <= 0f -> "${s.reps} reps"; else -> "${kg(s.weightKg, lb)} × ${s.reps}" }
    fun total(kg: Float, lb: Boolean) = "%,d ".format(Locale.UK, Math.round(if (lb) kg * 2.20462f else kg)) + if (lb) "lb" else "kg"
    fun plan(i: com.spotter.coach.domain.PlanItem) = i.seconds?.let { "${it / 60} min" } ?: plan(i.exercise, i.sets)
    fun plan(e: Exercise, sets: Int) = if (e.isCardio && e.sets == 1) e.reps else "$sets × ${e.reps}"
}

/** Screen with a large title and room for the floating bar. */
@Composable fun Page(title: String, modifier: Modifier = Modifier, back: (() -> Unit)? = null, action: @Composable RowScope.() -> Unit = {}, bottom: Int = 116, content: LazyListScope.() -> Unit) =
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 10.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + bottom.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { if (back != null) { RoundGlass(Ic.back, "Back", onClick = back); Spacer(Modifier.width(14.dp)) }; Txt(title, if (back == null) T.hero else T.title, modifier = Modifier.weight(1f), max = 2); action() } }
        content()
    }

/** Fades the list out behind a floating button. */
fun Modifier.fadeUp() = this.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000), Color.Black)))

@Composable fun Thumb(path: String, size: Int = 72) = Pic(path, null, Modifier.size(size.dp).clip(RoundedCornerShape((size / 4).dp)))

@Composable fun ExerciseRow(c: Catalog, e: Exercise, sub: String, modifier: Modifier = Modifier, end: @Composable () -> Unit = { Glyph(Ic.more, null, size = 20.dp, tint = Faint) }, onClick: () -> Unit) =
    Card(modifier, onClick, 10.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Thumb("thumbs/ex_${e.id}.webp"); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Txt(c.title(e), T.strong, max = 2); Txt(sub, T.small, Soft, max = 2) }; end() } }

/** Front and back figure with the working muscles in red. */
@Composable fun BodyMap(main: List<String>, second: List<String>, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current; val have = remember { ctx.assets.list("muscles")?.toSet().orEmpty() }
    Row(modifier, Arrangement.SpaceEvenly) {
        listOf("front", "back").forEach { side ->
            Box(Modifier.weight(1f).aspectRatio(640f / 980f)) {
                Pic("muscles/${side}_base.webp", "$side of the body", Modifier.fillMaxSize(), ContentScale.Fit)
                second.filter { "${side}_$it.webp" in have }.forEach { Pic("muscles/${side}_$it.webp", null, Modifier.fillMaxSize(), ContentScale.Fit, Color(0xFFFF8A8E), .60f) }
                main.filter { "${side}_$it.webp" in have }.forEach { Pic("muscles/${side}_$it.webp", muscleName(it), Modifier.fillMaxSize(), ContentScale.Fit, Color(0xFFE9222B), .92f) }
            }
        }
    }
}

/** Simple bars with a label under each. The last one is highlighted. */
@Composable fun Bars(values: List<Float>, labels: List<String>, modifier: Modifier = Modifier, text: (Float) -> String = { trim(it) }, highlight: Int = values.lastIndex) {
    val top = (values.maxOrNull() ?: 0f).coerceAtLeast(.001f); val many = values.size > 7; val label = if (many) T.tiny.copy(fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp), letterSpacing = androidx.compose.ui.unit.TextUnit(0f, androidx.compose.ui.unit.TextUnitType.Sp)) else T.tiny
    Row(modifier.fillMaxWidth().height(148.dp), Arrangement.spacedBy(if (many) 4.dp else 8.dp), Alignment.Bottom) {
        values.forEachIndexed { i, v ->
            Column(Modifier.weight(1f), Arrangement.Bottom, Alignment.CenterHorizontally) {
                Txt(if (v > 0) text(v) else "", T.tiny, Soft, max = 1); Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height((94 * v / top).coerceAtLeast(3f).dp).clip(RoundedCornerShape(8.dp, 8.dp, 3.dp, 3.dp)).background(if (v <= 0) Color(0x33FFFFFF) else if (i == highlight) Ink else Color(0x80FFFFFF)))
                Spacer(Modifier.height(6.dp)); Txt(labels.getOrElse(i) { "" }, label, if (i == highlight) Ink else Faint, max = 1)
            }
        }
    }
}

@Composable fun LineChart(values: List<Float>, modifier: Modifier = Modifier) = Canvas(modifier.fillMaxWidth().height(120.dp)) {
    if (values.size < 2) return@Canvas
    val lo = values.min(); val hi = values.max(); val r = (hi - lo).coerceAtLeast(.5f); fun p(i: Int) = Offset(8f + (size.width - 16f) * i / (values.size - 1), size.height - 14f - (size.height - 28f) * (values[i] - lo) / r)
    val path = Path().apply { values.indices.forEach { i -> val o = p(i); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
    drawLine(Color(0x33FFFFFF), Offset(0f, size.height - 1), Offset(size.width, size.height - 1), 2f); drawPath(path, Color.White, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)); drawCircle(Color.White, 5.dp.toPx(), p(values.lastIndex))
}

@Composable fun Ring(part: Float, modifier: Modifier = Modifier, color: Color = Ink) = Canvas(modifier) { val w = 4.dp.toPx(); drawArc(Color(0x40FFFFFF), 0f, 360f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w)); drawArc(color, -90f, 360f * part.coerceIn(0f, 1f), false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round)) }

@Composable fun Stat(value: String, label: String, modifier: Modifier = Modifier) = Column(modifier.glass(RoundedCornerShape(20.dp)).padding(14.dp)) { Txt(value, T.num.copy(fontSize = androidx.compose.ui.unit.TextUnit(22f, androidx.compose.ui.unit.TextUnitType.Sp)), max = 1); Txt(label, T.tiny, Soft, max = 1) }

@Composable fun Steps(items: List<String>, numbered: Boolean = true, color: Color = Ink) = Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
    items.forEachIndexed { i, s -> Row { Box(Modifier.padding(top = 1.dp).size(26.dp).glass(androidx.compose.foundation.shape.CircleShape), Alignment.Center) { if (numbered) Txt("${i + 1}", T.tiny, color) else Glyph(Ic.close, null, size = 13.dp, tint = color) }; Spacer(Modifier.width(13.dp)); Txt(s, T.body, modifier = Modifier.weight(1f)) } }
}
