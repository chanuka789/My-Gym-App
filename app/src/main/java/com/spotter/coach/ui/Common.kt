package com.spotter.coach.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
    LazyColumn(modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 10.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + bottom.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { if (back != null) { RoundGlass(Ic.back, "Back", onClick = back); Spacer(Modifier.width(14.dp)) }; Txt(title, if (back == null) T.hero else T.title, modifier = Modifier.weight(1f), max = 2); action() } }
        content()
    }

/** Shown when a page asks for something that the app does not have, for example an old link. */
@Composable fun NotFound(back: () -> Unit) = Page("Not found", back = back) { item { Card { Txt("This page is not in the app any more. Go back and choose another one.", T.body, Soft) } } }

/** Fades the list out behind a floating button. */
fun Modifier.fadeUp() = this.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Night.copy(0f), Night.copy(.86f), Night)))

@Composable fun Thumb(path: String, size: Int = 72) = Pic(path, null, Modifier.size(size.dp).clip(RoundedCornerShape((size / 4).dp)))

@Composable fun ExerciseRow(c: Catalog, e: Exercise, sub: String, modifier: Modifier = Modifier, end: @Composable () -> Unit = { Glyph(Ic.more, null, size = 20.dp, tint = Faint) }, onClick: () -> Unit) =
    Card(modifier, onClick, 10.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Thumb(thumb("ex_${e.id}")); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Txt(c.title(e), T.strong, max = 2); Txt(sub, T.small, Soft, max = 2) }; end() } }

/** Real muscles from the front and from the back. The working ones turn red, and their fibres stay visible. */
@Composable fun BodyMap(main: List<String>, second: List<String>, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current; val have = remember { ctx.assets.list("muscles")?.toSet().orEmpty() }; val still = androidx.compose.ui.platform.LocalInspectionMode.current; val show = remember { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }; LaunchedEffect(main, second) { show.snapTo(0f); show.animateTo(1f, androidx.compose.animation.core.tween(750)) }
    Row(modifier, Arrangement.SpaceEvenly) {
        listOf("front", "back").forEach { side ->
            val parts = (second.filter { it !in main }.map { it to Color(0xFFFFA4A6) } + main.map { it to Color(0xFFFF3238) }).filter { "${side}_${it.first}.webp" in have }.map { (m, c) -> androidx.compose.runtime.key(m) { picture("muscles/${side}_$m.webp") } to c }; val base = picture("muscles/${side}_base.webp"); val label = "Body from the $side. " + main.joinToString { muscleName(it) }
            androidx.compose.foundation.Canvas(Modifier.weight(1f).aspectRatio(.5f).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.semantics { contentDescription = label }) {
                val from = IntOffset(75, 0); val cut = IntSize(490, 980); val to = IntSize(size.width.toInt(), size.height.toInt()); val fine = androidx.compose.ui.graphics.FilterQuality.High
                base?.let { drawImage(it, from, cut, dstSize = to, filterQuality = fine) }
                for ((b, c) in parts) b?.let { drawImage(it, from, cut, dstSize = to, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(androidx.compose.ui.graphics.lerp(Color.White, c, show.value)), blendMode = androidx.compose.ui.graphics.BlendMode.Multiply, filterQuality = fine) }
            }
        }
    }
}

@Composable fun Stat(value: String, label: String, modifier: Modifier = Modifier) = Column(modifier.glass(RoundedCornerShape(20.dp)).padding(14.dp)) { Txt(value, T.num.copy(fontSize = androidx.compose.ui.unit.TextUnit(22f, androidx.compose.ui.unit.TextUnitType.Sp)), max = 1); Txt(label, T.tiny, Soft, max = 1) }

@Composable fun Steps(items: List<String>, numbered: Boolean = true, color: Color = Ink) = Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
    items.forEachIndexed { i, s -> Row { Box(Modifier.padding(top = 1.dp).size(26.dp).glass(androidx.compose.foundation.shape.CircleShape), Alignment.Center) { if (numbered) Txt("${i + 1}", T.tiny, color) else Glyph(Ic.close, null, size = 13.dp, tint = color) }; Spacer(Modifier.width(13.dp)); Txt(s, T.body, modifier = Modifier.weight(1f)) } }
}
