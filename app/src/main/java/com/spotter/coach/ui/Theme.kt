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
import androidx.compose.ui.graphics.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.spotter.coach.R

/** Colours of both themes. [t] goes from 0 (dark) to 1 (light), so a change of theme is a soft fade. */
object Pal { var t by mutableFloatStateOf(0f); val light get() = t > .5f }
private fun two(dark: Color, light: Color) = lerp(dark, light, Pal.t)
private fun two(dark: Float, light: Float) = dark + (light - dark) * Pal.t
val Ink: Color get() = two(Color.White, Color(0xFF0C0C0E)); val Soft: Color get() = two(Color(0xFFB9B9C0), Color(0xFF55555D)); val Faint: Color get() = two(Color(0xFF8A8A92), Color(0xFF6E6E76))
val Red: Color get() = two(Color(0xFFFF4B52), Color(0xFFD01F29)); val Night: Color get() = two(Color.Black, Color(0xFFF2F2F4)); val Panel: Color get() = two(Color(0xFF17171A), Color(0xFFFBFBFC)); val Good: Color get() = two(Color(0xFF4ADE80), Color(0xFF15803D))
/** A see-through layer of the text colour: lines, empty bars, quiet surfaces. */
fun veil(a: Float) = Ink.copy(a)
/** Colours that lie on top of the 3D picture stay dark in both themes. */
val OnStage = Color(0xB3101012)

val Archivo = FontFamily(Font(R.font.archivo_regular, FontWeight.Normal), Font(R.font.archivo_medium, FontWeight.Medium), Font(R.font.archivo_semibold, FontWeight.SemiBold), Font(R.font.archivo_bold, FontWeight.Bold))
private fun st(size: Int, line: Int, w: FontWeight = FontWeight.Normal, sp: Double = 0.0) = TextStyle(fontFamily = Archivo, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = sp.em)
object T { val hero = st(34, 38, FontWeight.Bold, -.015); val title = st(27, 32, FontWeight.Bold, -.01); val h = st(19, 24, FontWeight.SemiBold); val body = st(16, 23); val strong = st(16, 22, FontWeight.SemiBold); val small = st(14, 20); val tiny = st(13, 17, FontWeight.Medium); val micro = st(12, 15, FontWeight.Medium); val num = st(28, 32, FontWeight.Bold, -.02); val huge = st(56, 58, FontWeight.Bold, -.03); val code = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp) }

/** [choice]: "system", "light" or "dark". */
@Composable fun isDark(choice: String) = when (choice) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }

@Composable fun SpotterTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    remember { Pal.t = if (dark) 0f else 1f; 0 }
    LaunchedEffect(dark) { val goal = if (dark) 0f else 1f; if (Pal.t != goal) androidx.compose.animation.core.animate(Pal.t, goal, animationSpec = androidx.compose.animation.core.tween(420)) { v, _ -> Pal.t = v } }
    val s = if (Pal.light) lightColorScheme(primary = Ink, onPrimary = Night, background = Night, surface = Panel, onSurface = Ink, onBackground = Ink, secondary = Soft, error = Red, surfaceContainerLow = Panel, surfaceContainer = Panel, surfaceContainerHigh = Panel, surfaceContainerHighest = Color(0xFFE6E6EA), outline = Color(0xFF8A8A92), onSurfaceVariant = Soft)
    else darkColorScheme(primary = Ink, onPrimary = Night, background = Night, surface = Panel, onSurface = Ink, onBackground = Ink, secondary = Soft, error = Red, surfaceContainerLow = Panel, surfaceContainer = Panel, surfaceContainerHigh = Panel, surfaceContainerHighest = Color(0xFF27272B), outline = Color(0xFF55555C), onSurfaceVariant = Soft)
    MaterialTheme(colorScheme = s, typography = Typography(bodyLarge = T.body, bodyMedium = T.small, labelLarge = T.strong, titleMedium = T.h, headlineSmall = T.title), content = content)
}

/** The picture behind glass parts. Null in tests and previews, where a plain see-through surface is used. */
val LocalGlass = staticCompositionLocalOf<Backdrop?> { null }

/** Real liquid glass: blurs and bends what is behind it. Used for floating controls. */
@Composable fun Modifier.liquid(shape: Shape, tint: Color = if (Pal.light) Color(0x8CFFFFFF) else Color(0x2EFFFFFF), strong: Boolean = false): Modifier {
    val b = LocalGlass.current ?: return clip(shape).background(two(Color(0xD92A2A2E), Color(0xE6FFFFFF))).border(1.dp, veil(.16f), shape)
    val d = androidx.compose.ui.platform.LocalDensity.current
    return drawBackdrop(b, { shape }, { vibrancy(); blur(with(d) { (if (strong) 10.dp else 5.dp).toPx() }); lens(with(d) { 14.dp.toPx() }, with(d) { 26.dp.toPx() }, chromaticAberration = strong) }, onDrawSurface = { drawRect(tint) })
}

/** Glass card for content. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp), lift: Float = 1f): Modifier = clip(shape)
    .background(Brush.verticalGradient(listOf(Color.White.copy(two(.135f * lift, (.88f * lift).coerceAtMost(.96f))), Color.White.copy(two(.065f * lift, (.64f * lift).coerceAtMost(.90f))))))
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(two(.30f, 1f)), two(Color.White.copy(.05f), Color.Black.copy(.09f)))), shape)

/** Black (or pearl white) with soft studio light, so glass has something to catch. */
fun Modifier.studio(): Modifier = drawBehind {
    val t = Pal.t; drawRect(lerp(Color.Black, Color(0xFFE9E9ED), t)); val a = lerp(Color(0x40FFFFFF), Color(0xF2FFFFFF), t); val b = lerp(Color(0x24FFFFFF), Color(0xB3FFFFFF), t); val z = Color.White.copy(0f)
    drawRect(Brush.radialGradient(listOf(a, z), Offset(size.width * .92f, -size.height * .02f), size.width * .95f)); drawRect(Brush.radialGradient(listOf(b, z), Offset(-size.width * .1f, size.height * .62f), size.width * .9f))
    if (t > 0) drawRect(Brush.radialGradient(listOf(Color(0xFFC9CBD3).copy(.55f * t), Color(0x00C9CBD3)), Offset(size.width * 1.05f, size.height * .86f), size.width * .8f))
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
    val heart = v("M12,20 c-5,-3.6 -8.5,-6.8 -8.5,-10.6 a4.6,4.6 0 0 1 8.5,-2.4 a4.6,4.6 0 0 1 8.5,2.4 c0,3.8 -3.5,7 -8.5,10.6 z"); val heartOn = v("M12,20 c-5,-3.6 -8.5,-6.8 -8.5,-10.6 a4.6,4.6 0 0 1 8.5,-2.4 a4.6,4.6 0 0 1 8.5,2.4 c0,3.8 -3.5,7 -8.5,10.6 z", true); val timer = v("M12,6.5 a7,7 0 1 0 .01,0 M12,10 v3.8 M9.5,3 h5"); val trash = v("M5,7 h14 M9.5,7 v-2.5 h5 v2.5 M7,7 l.8,12.5 h8.4 l.8,-12.5"); val more = v("M9.5,5 l7,7 l-7,7"); val edit = v("M4.5,19.5 h4 l11,-11 l-4,-4 l-11,11 z")
    val soundOn = v("M4,9.5 h3.2 l4.8,-4 v13 l-4.8,-4 h-3.2 z M15.5,9 a4.2,4.2 0 0 1 0,6 M18,6.6 a7.6,7.6 0 0 1 0,10.8"); val soundOff = v("M4,9.5 h3.2 l4.8,-4 v13 l-4.8,-4 h-3.2 z M16,9.8 l4.6,4.6 M20.6,9.8 l-4.6,4.6")
    val history = v("M3.8,12 a8.2,8.2 0 1 0 2.6,-6 M3.6,4.2 v4 h4 M12,7.8 v4.6 l3,1.8"); val newChat = v("M20,11.5 v6 a2,2 0 0 1 -2,2 h-12 a2,2 0 0 1 -2,-2 v-11 a2,2 0 0 1 2,-2 h6.5 M10,14 l1,-3.4 l7.6,-7.6 l2.4,2.4 l-7.6,7.6 z"); val menu = v("M4,7.5 h16 M4,12 h11 M4,16.5 h16")
    val mic = v("M12,3.5 a2.8,2.8 0 0 1 2.8,2.8 v5 a2.8,2.8 0 0 1 -5.6,0 v-5 a2.8,2.8 0 0 1 2.8,-2.8 M5.8,11 a6.2,6.2 0 0 0 12.4,0 M12,17.2 v3.3 M9,20.5 h6"); val copy = v("M9,8.5 h9 a1.5,1.5 0 0 1 1.5,1.5 v9 a1.5,1.5 0 0 1 -1.5,1.5 h-9 a1.5,1.5 0 0 1 -1.5,-1.5 v-9 a1.5,1.5 0 0 1 1.5,-1.5 M4.8,15.5 h-.3 a1,1 0 0 1 -1,-1 v-9.5 a1.5,1.5 0 0 1 1.5,-1.5 h9.5 a1,1 0 0 1 1,1 v.3"); val again = v("M19.5,12 a7.5,7.5 0 1 1 -2.3,-5.4 M19.8,3.6 v4 h-4")
    val spark = v("M12,3.5 c.6,5 3.5,7.9 8.5,8.5 c-5,.6 -7.9,3.5 -8.5,8.5 c-.6,-5 -3.5,-7.9 -8.5,-8.5 c5,-.6 7.9,-3.5 8.5,-8.5 z"); val flame = v("M12,3 c.6,3.4 5.8,5.6 5.8,10.8 a5.8,5.8 0 0 1 -11.6,0 c0,-2.2 1,-3.6 2,-4.6 c.2,1.6 .9,2.4 1.8,2.8 c-.4,-3.6 .4,-6.8 2,-9 z"); val shoe = v("M3.5,16.8 v-6.3 c1.6,1 3.2,.8 4.5,-.9 l2,-2.4 l7,6 c1.8,.6 3.8,1 3.8,3 v.6 a1,1 0 0 1 -1,1 h-15.3 a1,1 0 0 1 -1,-1 M11.4,10.6 l1.5,-1.4 M13.4,12.3 l1.5,-1.4"); val moon = v("M19.8,14.2 a8,8 0 1 1 -10,-10 a6.4,6.4 0 0 0 10,10 z"); val sun = v("M12,8 a4,4 0 1 0 .01,0 M12,2.8 v2 M12,19.2 v2 M2.8,12 h2 M19.2,12 h2 M5.5,5.5 l1.4,1.4 M17.1,17.1 l1.4,1.4 M5.5,18.5 l1.4,-1.4 M17.1,6.9 l1.4,-1.4")
    val drop = v("M12,3.5 c3.6,4.3 5.8,7.2 5.8,10.4 a5.8,5.8 0 0 1 -11.6,0 c0,-3.2 2.2,-6.1 5.8,-10.4 z"); val lungs = v("M12,4 v8 M12,12 l-3,2.4 M12,12 l3,2.4 M9,7.5 c-2.8,1 -5,6 -5,10 c0,2 1.4,2.6 3,2 c1.6,-.6 2.2,-1.4 2.2,-3 v-7 c0,-1.2 0,-1.6 -.2,-2 M15,7.5 c2.8,1 5,6 5,10 c0,2 -1.4,2.6 -3,2 c-1.6,-.6 -2.2,-1.4 -2.2,-3 v-7 c0,-1.2 0,-1.6 .2,-2"); val route = v("M6,20 a2,2 0 1 0 -.01,0 M18,8 a2,2 0 1 0 -.01,0 M8,18 h7.5 a3.2,3.2 0 0 0 0,-6.4 h-7 a3.2,3.2 0 0 1 0,-6.4 h7.4"); val stairs = v("M3.5,19.5 h4.2 v-4 h4.2 v-4 h4.2 v-4 h4.4"); val bolt = v("M13,3 l-7.5,10.5 h5.5 l-1,7.5 l7.5,-10.5 h-5.5 z")
    val undo = v("M8.5,5 l-4.5,4.5 l4.5,4.5 M4.4,9.5 h9.6 a5.5,5.5 0 0 1 0,11 h-3"); val expand = v("M9.5,4.5 h-5 v5 M4.5,4.5 l6,6 M14.5,19.5 h5 v-5 M19.5,19.5 l-6,-6"); val down = v("M5.5,9 l6.5,6.5 l6.5,-6.5"); val auto = v("M12,4 a8,8 0 1 0 .01,0 M12,4 v16"); val pin = v("M9,4 h6 l-.8,5.6 l3.3,3.2 h-11 l3.3,-3.2 z M12,12.8 v7.4"); val globe = v("M12,3.8 a8.2,8.2 0 1 0 .01,0 M3.9,12 h16.2 M12,3.8 c-5,5 -5,11.4 0,16.4 M12,3.8 c5,5 5,11.4 0,16.4"); val app = v("M4.5,5 h15 a1.5,1.5 0 0 1 1.5,1.5 v11 a1.5,1.5 0 0 1 -1.5,1.5 h-15 a1.5,1.5 0 0 1 -1.5,-1.5 v-11 a1.5,1.5 0 0 1 1.5,-1.5 M9.5,10 l-2.5,2.2 l2.5,2.2 M14.5,10 l2.5,2.2 l-2.5,2.2"); val watch = v("M8.2,6.6 l.8,-3.6 h6 l.8,3.6 M8.2,17.4 l.8,3.6 h6 l.8,-3.6 M12,6 a6,6 0 1 0 .01,0 M12,9.2 v3 l2,1.2"); val scale = v("M5,4.5 h14 a1.5,1.5 0 0 1 1.5,1.5 v12 a1.5,1.5 0 0 1 -1.5,1.5 h-14 a1.5,1.5 0 0 1 -1.5,-1.5 v-12 a1.5,1.5 0 0 1 1.5,-1.5 M8,11.5 a4.2,4.2 0 0 1 8,0 M12,11 l1.6,-2.6"); val dots = v("M6,12 v.02 M12,12 v.02 M18,12 v.02"); val body = v("M12,3.6 a2.3,2.3 0 1 0 .01,0 M5,9.8 c4.6,1.4 9.4,1.4 14,0 M12,10.8 v4 M12,14.8 l-3,6 M12,14.8 l3,6")
}

@Composable fun Glyph(i: ImageVector, label: String?, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = Ink) =
    Image(rememberVectorPainter(i), label, modifier.size(size), colorFilter = ColorFilter.tint(tint))

@Composable fun Txt(text: String, style: TextStyle = T.body, color: Color = Ink, modifier: Modifier = Modifier, max: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    Text(text, modifier, color, style = style, maxLines = max, overflow = TextOverflow.Ellipsis, textAlign = align)

/** Main action: the strongest contrast on the screen. */
@Composable fun BigButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) =
    Row(modifier.heightIn(min = 54.dp).tap(CircleShape, enabled, onClick = onClick).background(if (!enabled) veil(.2f) else if (danger) Red else Ink).padding(horizontal = 24.dp, vertical = 14.dp), Arrangement.Center, Alignment.CenterVertically) {
        val c = if (!enabled) Soft else if (danger) Color.White else Night; if (icon != null) { Glyph(icon, null, size = 20.dp, tint = c); Spacer(Modifier.width(9.dp)) }; Txt(text, T.strong, c, max = 1)
    }
@Composable fun SoftButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color = Ink, onClick: () -> Unit) =
    Row(modifier.heightIn(min = 48.dp).tap(CircleShape, onClick = onClick).glass(CircleShape).padding(horizontal = 18.dp, vertical = 11.dp), Arrangement.Center, Alignment.CenterVertically) { if (icon != null) { Glyph(icon, null, size = 19.dp, tint = color); Spacer(Modifier.width(8.dp)) }; Txt(text, T.strong, color, max = 1) }
/** Round glass button. [dark] is for buttons that float over the 3D picture. */
@Composable fun RoundGlass(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 48.dp, tint: Color? = null, dark: Boolean = false, onClick: () -> Unit) =
    Box(modifier.size(size).tap(CircleShape, squish = .88f, onClick = onClick).then(if (dark) Modifier.background(OnStage).border(1.dp, Color(0x55FFFFFF), CircleShape) else Modifier.glass(CircleShape)), Alignment.Center) { Glyph(icon, label, size = size * .46f, tint = tint ?: if (dark) Color.White else Ink) }

@Composable fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val k by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.spring(.7f, 420f), label = "chip")
    Box(modifier.heightIn(min = 44.dp).tap(CircleShape, role = Role.Tab, selected = on, onClick = onClick).glass(CircleShape).drawBehind { if (k > .01f) drawCircle(Ink, size.maxDimension * .72f * k, Offset(size.width / 2, size.height / 2)) }.padding(horizontal = 16.dp, vertical = 10.dp), Alignment.Center) { Txt(text, T.tiny.copy(fontSize = 14.sp), lerp(Ink, Night, k.coerceIn(0f, 1f)), max = 1) }
}

/** A row of choices with a liquid bubble that flows to the chosen one. */
@Composable fun Segments(items: List<String>, index: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) =
    LiquidRow(items.size, index, onPick, modifier.fillMaxWidth().height(50.dp).glass(CircleShape).padding(4.dp), { items[it] }) { i, c -> Txt(items[i], T.tiny.copy(fontSize = 14.sp), c, max = 1) }

@Composable fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pad: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().then(if (onClick != null) Modifier.tap(RoundedCornerShape(24.dp), onClick = onClick) else Modifier).glass().padding(pad), content = content)

@Composable fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(text, T.h); if (action != null) Txt(action, T.small, Soft, Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 10.dp, vertical = 10.dp)) }

@Composable fun Toggle(title: String, text: String?, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Switch) { onChange(!on) }.padding(vertical = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) { Txt(title, T.strong); if (text != null) Txt(text, T.small, Soft) }
        LiquidSwitch(on, enabled)
    }

@Composable fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, single: Boolean = true, secret: Boolean = false, number: Boolean = false, onDone: (() -> Unit)? = null) =
    androidx.compose.foundation.text.BasicTextField(value, onChange, modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 15.dp).semantics { contentDescription = hint }, textStyle = T.body.copy(color = Ink), singleLine = single, maxLines = if (single) 1 else 5, cursorBrush = SolidColor(Ink),
        visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = if (secret) androidx.compose.ui.text.input.KeyboardType.Password else if (number) androidx.compose.ui.text.input.KeyboardType.Decimal else androidx.compose.ui.text.input.KeyboardType.Text, imeAction = if (onDone != null) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Default),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone?.invoke() }), decorationBox = { inner -> Box { if (value.isEmpty()) Txt(hint, T.body, Faint, max = 1); inner() } })

/** Bitmap from app assets or from a file, loaded off the main thread. */
@Composable fun Pic(path: String, label: String?, modifier: Modifier = Modifier, scale: androidx.compose.ui.layout.ContentScale = androidx.compose.ui.layout.ContentScale.Crop, tint: Color? = null, alpha: Float = 1f) {
    val b = picture(path); if (b != null) Image(b, label, modifier, contentScale = scale, alpha = alpha, colorFilter = tint?.let { ColorFilter.tint(it) }) else Box(modifier)
}
/** A picture from the app or from a file. It is null for a moment while it is read. */
@Composable fun picture(path: String): ImageBitmap? {
    val ctx = androidx.compose.ui.platform.LocalContext.current; val img by produceState<ImageBitmap?>(PicCache[path], path) { value = PicCache[path] ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PicCache.load(ctx, path) } }; return img
}
object PicCache {
    private val cache = android.util.LruCache<String, ImageBitmap>(160)
    operator fun get(p: String): ImageBitmap? = cache.get(p)
    fun load(c: android.content.Context, p: String): ImageBitmap? = runCatching {
        val bmp = if (p.startsWith("/")) { val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(p, o); android.graphics.BitmapFactory.decodeFile(p, android.graphics.BitmapFactory.Options().apply { inSampleSize = (maxOf(o.outWidth, o.outHeight) / 1100).coerceAtLeast(1) }) } else c.assets.open(p).use { android.graphics.BitmapFactory.decodeStream(it) }
        bmp?.asImageBitmap()?.also { cache.put(p, it) }
    }.getOrNull()
}
