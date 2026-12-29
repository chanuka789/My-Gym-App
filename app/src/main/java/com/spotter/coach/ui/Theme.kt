package com.spotter.coach.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.spotter.coach.R

val Ink = Color.White; val Soft = Color(0xFFB9B9C0); val Faint = Color(0xFF86868E); val Red = Color(0xFFFF4B52); val Night = Color.Black
val Archivo = FontFamily(Font(R.font.archivo_regular, FontWeight.Normal), Font(R.font.archivo_medium, FontWeight.Medium), Font(R.font.archivo_semibold, FontWeight.SemiBold), Font(R.font.archivo_bold, FontWeight.Bold))
private fun st(size: Int, line: Int, w: FontWeight = FontWeight.Normal, sp: Double = 0.0) = TextStyle(fontFamily = Archivo, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = sp.em, color = Ink)
object T { val hero = st(34, 38, FontWeight.Bold, -.015); val title = st(27, 32, FontWeight.Bold, -.01); val h = st(19, 24, FontWeight.SemiBold); val body = st(16, 23); val strong = st(16, 22, FontWeight.SemiBold); val small = st(14, 20); val tiny = st(13, 17, FontWeight.Medium); val num = st(28, 32, FontWeight.Bold, -.02) }

@Composable fun SpotterTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Ink, onPrimary = Night, background = Night, surface = Color(0xFF111113), onSurface = Ink, onBackground = Ink, secondary = Soft, error = Red, surfaceContainerHigh = Color(0xFF19191C), surfaceContainerHighest = Color(0xFF222226), outline = Color(0xFF55555C)),
    typography = Typography(bodyLarge = T.body, bodyMedium = T.small, labelLarge = T.strong, titleMedium = T.h, headlineSmall = T.title), content = content,
)

/** The picture behind glass parts. Null in tests and previews, where a plain see-through surface is used. */
val LocalGlass = staticCompositionLocalOf<Backdrop?> { null }

/** Real liquid glass: blurs and bends what is behind it. Used for floating controls. */
@Composable fun Modifier.liquid(shape: Shape, tint: Color = Color(0x2EFFFFFF), strong: Boolean = false): Modifier {
    val b = LocalGlass.current ?: return clip(shape).background(Color(0xD92A2A2E)).border(1.dp, Color(0x40FFFFFF), shape)
    val d = androidx.compose.ui.platform.LocalDensity.current
    return drawBackdrop(b, { shape }, { vibrancy(); blur(with(d) { (if (strong) 10.dp else 5.dp).toPx() }); lens(with(d) { 14.dp.toPx() }, with(d) { 26.dp.toPx() }, chromaticAberration = strong) }, onDrawSurface = { drawRect(tint) })
}

/** Glass card for content. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp), lift: Float = 1f): Modifier = clip(shape)
    .background(Brush.verticalGradient(listOf(Color.White.copy(.135f * lift), Color.White.copy(.065f * lift))))
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.30f), Color.White.copy(.05f))), shape)

/** Black with soft studio light, so glass has something to catch. */
fun Modifier.studio(): Modifier = drawBehind {
    drawRect(Night)
    drawRect(Brush.radialGradient(listOf(Color(0x40FFFFFF), Color.Transparent), Offset(size.width * .92f, -size.height * .02f), size.width * .95f))
    drawRect(Brush.radialGradient(listOf(Color(0x24FFFFFF), Color.Transparent), Offset(-size.width * .1f, size.height * .62f), size.width * .9f))
}

object Ic {
    private fun v(d: String, fill: Boolean = false): ImageVector = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        addPath(PathParser().parsePathString(d).toNodes(), fill = if (fill) SolidColor(Color.White) else null, stroke = if (fill) null else SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }.build()
    val today = v("M5,6 h14 a2,2 0 0 1 2,2 v10 a2,2 0 0 1 -2,2 h-14 a2,2 0 0 1 -2,-2 v-10 a2,2 0 0 1 2,-2 M8,3.5 v4 M16,3.5 v4 M8.5,13.5 l2.5,2.5 l4.5,-4.5")
    val guide = v("M7,12 h10 M7,6.5 v11 M17,6.5 v11 M3.5,9 v6 M20.5,9 v6"); val coach = v("M5,4.5 h14 a2,2 0 0 1 2,2 v8.5 a2,2 0 0 1 -2,2 h-7.5 l-4.5,3.5 v-3.5 h-2 a2,2 0 0 1 -2,-2 v-8.5 a2,2 0 0 1 2,-2 M8,9 h8 M8,12.5 h5")
    val progress = v("M4,20 h16 M6.5,16 v-4 M12,16 v-9 M17.5,16 v-6.5"); val back = v("M14.5,5 l-7,7 l7,7"); val close = v("M6,6 l12,12 M18,6 l-12,12"); val plus = v("M12,5 v14 M5,12 h14"); val minus = v("M5,12 h14"); val check = v("M5,12.5 l4.5,4.5 l9.5,-10")
    val play = v("M8,5.2 v13.6 a.6,.6 0 0 0 .9,.5 l10.6,-6.8 a.6,.6 0 0 0 0,-1 l-10.6,-6.8 a.6,.6 0 0 0 -.9,.5 z", true); val pause = v("M7,5 h3 v14 h-3 z M14,5 h3 v14 h-3 z", true); val send = v("M12,19.5 v-15 M5.5,11 l6.5,-6.5 l6.5,6.5"); val search = v("M10.5,4 a6.5,6.5 0 1 0 .01,0 M15.4,15.4 l4.6,4.6")
    val camera = v("M4.5,7.5 h3 l1.5,-2.5 h6 l1.5,2.5 h3 a1.5,1.5 0 0 1 1.5,1.5 v9 a1.5,1.5 0 0 1 -1.5,1.5 h-15 a1.5,1.5 0 0 1 -1.5,-1.5 v-9 a1.5,1.5 0 0 1 1.5,-1.5 M12,9.8 a3.6,3.6 0 1 0 .01,0"); val photo = v("M5,4.5 h14 a1.8,1.8 0 0 1 1.8,1.8 v11.4 a1.8,1.8 0 0 1 -1.8,1.8 h-14 a1.8,1.8 0 0 1 -1.8,-1.8 v-11.4 a1.8,1.8 0 0 1 1.8,-1.8 M3.5,16 l4.8,-4.8 l4.2,4.2 l2.6,-2.6 l5.4,5.4 M15.5,8.6 v.02")
    val gear = v("M12,8.7 a3.3,3.3 0 1 0 .01,0 M12,2.8 v2.6 M12,18.6 v2.6 M2.8,12 h2.6 M18.6,12 h2.6 M5.5,5.5 l1.8,1.8 M16.7,16.7 l1.8,1.8 M5.5,18.5 l1.8,-1.8 M16.7,7.3 l1.8,-1.8"); val star = v("M12,3.8 l2.5,5.2 l5.7,.7 l-4.2,3.9 l1.1,5.6 l-5.1,-2.8 l-5.1,2.8 l1.1,-5.6 l-4.2,-3.9 l5.7,-.7 z"); val starOn = v("M12,3.8 l2.5,5.2 l5.7,.7 l-4.2,3.9 l1.1,5.6 l-5.1,-2.8 l-5.1,2.8 l1.1,-5.6 l-4.2,-3.9 l5.7,-.7 z", true)
    val heart = v("M12,20 c-5,-3.6 -8.5,-6.8 -8.5,-10.6 a4.6,4.6 0 0 1 8.5,-2.4 a4.6,4.6 0 0 1 8.5,2.4 c0,3.8 -3.5,7 -8.5,10.6 z"); val timer = v("M12,6.5 a7,7 0 1 0 .01,0 M12,10 v3.8 M9.5,3 h5"); val trash = v("M5,7 h14 M9.5,7 v-2.5 h5 v2.5 M7,7 l.8,12.5 h8.4 l.8,-12.5"); val more = v("M9.5,5 l7,7 l-7,7"); val edit = v("M4.5,19.5 h4 l11,-11 l-4,-4 l-11,11 z")
}

@Composable fun Glyph(i: ImageVector, label: String?, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = Ink) =
    Image(rememberVectorPainter(i), label, modifier.size(size), colorFilter = ColorFilter.tint(tint))

@Composable fun Txt(text: String, style: TextStyle = T.body, color: Color = Ink, modifier: Modifier = Modifier, max: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    Text(text, modifier, color, style = style, maxLines = max, overflow = TextOverflow.Ellipsis, textAlign = align)

/** Main action: white on black. */
@Composable fun BigButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) =
    Row(modifier.heightIn(min = 54.dp).clip(CircleShape).background(if (!enabled) Color(0xFF3A3A3F) else if (danger) Red else Ink).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp), Arrangement.Center, Alignment.CenterVertically) {
        val c = if (!enabled) Soft else Night; if (icon != null) { Glyph(icon, null, size = 20.dp, tint = c); Spacer(Modifier.width(9.dp)) }; Txt(text, T.strong, c, max = 1)
    }
@Composable fun SoftButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color = Ink, onClick: () -> Unit) =
    Row(modifier.heightIn(min = 48.dp).glass(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 11.dp), Arrangement.Center, Alignment.CenterVertically) { if (icon != null) { Glyph(icon, null, size = 19.dp, tint = color); Spacer(Modifier.width(8.dp)) }; Txt(text, T.strong, color, max = 1) }
/** Round glass button that floats over the picture. */
@Composable fun RoundGlass(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 48.dp, tint: Color = Ink, dark: Boolean = false, onClick: () -> Unit) =
    Box(modifier.size(size).then(if (dark) Modifier.clip(CircleShape).background(Color(0xB3101012)).border(1.dp, Color(0x55FFFFFF), CircleShape) else Modifier.glass(CircleShape)).clickable(role = Role.Button, onClick = onClick), Alignment.Center) { Glyph(icon, label, size = size * .46f, tint = tint) }

@Composable fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.heightIn(min = 44.dp).then(if (on) Modifier.clip(CircleShape).background(Ink) else Modifier.glass(CircleShape)).selectableRow(on, onClick).padding(horizontal = 16.dp, vertical = 10.dp), Alignment.Center) { Txt(text, T.tiny.copy(fontSize = 14.sp), if (on) Night else Ink, max = 1) }
@Composable private fun Modifier.selectableRow(on: Boolean, onClick: () -> Unit) = selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab, onClick = onClick)
@Composable private fun Modifier.selectable(on: Boolean, s: MutableInteractionSource, i: Indication?, role: Role, onClick: () -> Unit) = this.then(Modifier.clickable(s, i, role = role, onClick = onClick).semantics { this[androidx.compose.ui.semantics.SemanticsProperties.Selected] = on })

@Composable fun Segments(items: List<String>, index: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) =
    Row(modifier.fillMaxWidth().glass(CircleShape).padding(4.dp)) { items.forEachIndexed { i, t -> Box(Modifier.weight(1f).heightIn(min = 42.dp).clip(CircleShape).background(if (i == index) Ink else Color.Transparent).selectableRow(i == index) { onPick(i) }, Alignment.Center) { Txt(t, T.tiny.copy(fontSize = 14.sp), if (i == index) Night else Ink, max = 1) } } }

@Composable fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pad: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().glass().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(pad), content = content)

@Composable fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(text, T.h); if (action != null) Txt(action, T.small, Soft, Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 10.dp, vertical = 10.dp)) }

@Composable fun Toggle(title: String, text: String?, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Switch) { onChange(!on) }.padding(vertical = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) { Txt(title, T.strong); if (text != null) Txt(text, T.small, Soft) }
        Switch(on, null, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Night, uncheckedTrackColor = Color(0xFF2A2A2E), uncheckedThumbColor = Soft, uncheckedBorderColor = Color(0xFF55555C)))
    }

@Composable fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, single: Boolean = true, secret: Boolean = false, number: Boolean = false, onDone: (() -> Unit)? = null) =
    androidx.compose.foundation.text.BasicTextField(value, onChange, modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 15.dp).semantics { contentDescription = hint }, textStyle = T.body, singleLine = single, maxLines = if (single) 1 else 5, cursorBrush = SolidColor(Ink),
        visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = if (secret) androidx.compose.ui.text.input.KeyboardType.Password else if (number) androidx.compose.ui.text.input.KeyboardType.Decimal else androidx.compose.ui.text.input.KeyboardType.Text, imeAction = if (onDone != null) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Default),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone?.invoke() }), decorationBox = { inner -> Box { if (value.isEmpty()) Txt(hint, T.body, Faint, max = 1); inner() } })

/** Bitmap from app assets or from a file, loaded off the main thread. */
@Composable fun Pic(path: String, label: String?, modifier: Modifier = Modifier, scale: androidx.compose.ui.layout.ContentScale = androidx.compose.ui.layout.ContentScale.Crop, tint: Color? = null, alpha: Float = 1f) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val img by produceState<ImageBitmap?>(PicCache[path], path) { if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PicCache.load(ctx, path) } }
    val b = img; if (b != null) Image(b, label, modifier, contentScale = scale, alpha = alpha, colorFilter = tint?.let { ColorFilter.tint(it) }) else Box(modifier)
}
object PicCache {
    private val cache = android.util.LruCache<String, ImageBitmap>(160)
    operator fun get(p: String): ImageBitmap? = cache.get(p)
    fun load(c: android.content.Context, p: String): ImageBitmap? = runCatching {
        val bmp = if (p.startsWith("/")) { val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(p, o); android.graphics.BitmapFactory.decodeFile(p, android.graphics.BitmapFactory.Options().apply { inSampleSize = (maxOf(o.outWidth, o.outHeight) / 1100).coerceAtLeast(1) }) } else c.assets.open(p).use { android.graphics.BitmapFactory.decodeStream(it) }
        bmp?.asImageBitmap()?.also { cache.put(p, it) }
    }.getOrNull()
}
