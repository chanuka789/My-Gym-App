package com.spotter.coach.ui

import android.content.ClipData
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.spotter.coach.SpotterApp
import com.spotter.coach.coach.*
import com.spotter.coach.data.ChatMessage
import com.spotter.coach.data.ChatThread
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val IDEAS = listOf(Ic.today to "What should I do today?", Ic.body to "Show me how to do a chest press", Ic.flame to "How many calories did I burn this week?", Ic.edit to "Make my plan easier for my knees", Ic.moon to "Did I sleep enough to train today?", Ic.timer to "Give me a 5 minute warm-up with a timer")

/** Full-height panels hide the floating tab bar. */
object Chrome { var bar by mutableStateOf(true) }

/** Which 3D card in the chat is alive. Only one can use the graphics chip at a time. */
val LocalLive3D = compositionLocalOf<MutableState<String?>> { mutableStateOf(null) }

@OptIn(ExperimentalLayoutApi::class)
@Composable fun CoachScreen(app: SpotterApp, nav: NavHostController) {
    val model = app.coach; val scope = rememberCoroutineScope(); LaunchedEffect(Unit) { model.open() }
    val id by model.thread.collectAsStateWithLifecycle(); val threads by remember { app.dao.threads() }.collectAsStateWithLifecycle(emptyList()); val read by remember(id) { if (id > 0) app.dao.chat(id) else flowOf(emptyList()) }.collectAsStateWithLifecycle(null as List<ChatMessage>?); val msgs = read.orEmpty(); val all by model.live.collectAsStateWithLifecycle(); val live = all?.takeIf { it.thread == id }; val key by app.settings.hasApiKey.collectAsStateWithLifecycle(null as Boolean?); val hasKey = key != false
    val field = androidx.compose.foundation.text.input.rememberTextFieldState(); val text = field.text.toString(); var image by rememberSaveable { mutableStateOf<String?>(null) }; var drawer by rememberSaveable { mutableStateOf(false) }; val list = rememberLazyListState(); val photo = rememberPhoto(app) { image = it }; val here = threads.firstOrNull { it.id == id }; val busy = all != null
    val alive = remember(id) { mutableStateOf<String?>(null) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    fun send(t: String, pic: String? = image) { if (busy || t.isBlank() && pic == null) return; model.send(t.trim(), pic); field.clearText(); image = null; focus.clearFocus() }
    // A new question moves to the top and the answer grows below it. The list never moves by itself while the user reads.
    val atEnd by remember { derivedStateOf { !list.canScrollForward } }; var room by remember { mutableIntStateOf(0) }; var asked by remember(id) { mutableIntStateOf(0) }; val ask = msgs.indexOfLast { it.fromUser }; val density = LocalDensity.current; val rest = with(density) { (room - asked).toDp() } - 38.dp; var shown by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id, msgs.getOrNull(ask)?.id) { if (ask >= 0) { delay(60); val at = ask + if (hasKey) 0 else 1; if (shown) list.animateScrollToItem(at) else list.scrollToItem(at); shown = true } }
    // when a 3D picture arrives, the answer moves up so that all of it can be seen, but only if the user has not touched the list
    val finger by list.interactionSource.collectIsDraggedAsState(); var touched by remember(id, msgs.getOrNull(ask)?.id) { mutableStateOf(false) }; if (finger) touched = true; val has3D = live?.blocks?.any { it.is3D() } == true
    LaunchedEffect(has3D) { if (has3D && ask >= 0 && !touched) { delay(350); if (!touched) list.animateScrollToItem(ask + (if (hasKey) 0 else 1) + 1) } }
    val speak = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { field.setTextAndPlaceCursorAtEnd((field.text.toString().trim() + " " + it).trim()) } }
    BackHandler(drawer) { drawer = false }; DisposableEffect(drawer) { Chrome.bar = !drawer; onDispose { Chrome.bar = true } }
    val newest = remember(msgs, live?.blocks) { live?.blocks?.indexOfLast { it.is3D() }?.takeIf { it >= 0 }?.let { "live/$it" } ?: msgs.asReversed().take(12).firstNotNullOfOrNull { m -> if (m.fromUser || m.blocks.isEmpty()) null else Blocks.read(m.blocks).indexOfLast { it.is3D() }.takeIf { it >= 0 }?.let { "${m.id}/$it" } } }
    CompositionLocalProvider(LocalLive3D provides alive, LocalNewest3D provides newest) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoundGlass(Ic.menu, "All chats") { drawer = true }
                    Column(Modifier.weight(1f)) { Txt(here?.title ?: "Coach", T.h, max = 1); Txt(if (busy) (if (live != null) live.busy + "…" else "Answering in another chat…") else if (!hasKey) "Not connected yet" else "Connected to DeepSeek", T.micro, Soft, if (live != null) Modifier.shimmer() else Modifier, max = 1) }
                    RoundGlass(Ic.newChat, "New chat") { model.newChat(); field.clearText(); image = null }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().onSizeChanged { room = it.height }, list, contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (!hasKey) item(key = "key") { Card { Txt("Connect DeepSeek", T.h); Spacer(Modifier.height(4.dp)); Txt("The coach needs your own DeepSeek key. It is stored encrypted on this phone. Everything else in the app works without it.", T.body, Soft); Spacer(Modifier.height(14.dp)); BigButton("Add my key", Modifier.fillMaxWidth()) { nav.navigate("settings") } } }
                    if (id >= 0 && read?.isEmpty() == true && live == null && key != null) item(key = "hello") { Hello { send(it) } }
                    items(msgs, key = { it.id }) { m -> val last = m.id == msgs.last().id && live == null
                        if (m.fromUser) Box(if (m.id == msgs.getOrNull(ask)?.id) Modifier.onSizeChanged { asked = it.height } else Modifier) { Asked(m) } else Box(if (last) Modifier.heightIn(min = rest.coerceAtLeast(0.dp)) else Modifier) { Answer(app, nav, m, last, { send(it, null) }) { model.again() } } }
                    if (live != null) item(key = "live") { Column(Modifier.heightIn(min = rest.coerceAtLeast(0.dp)), verticalArrangement = Arrangement.spacedBy(12.dp)) { WorkPanel(live.blocks, live); live.blocks.forEachIndexed { i, b -> key(i) { Part(app, nav, b, "live/$i", -1L, i, true) {} } } } }
                }
                Column(Modifier.padding(horizontal = 12.dp).padding(bottom = if (WindowInsets.ime.getBottom(LocalDensity.current) > 0) 8.dp else 92.dp)) {
                    AnimatedVisibility(image != null, enter = DropIn, exit = DropOut) { image?.let { Box(Modifier.padding(bottom = 8.dp)) { Pic(it, "Photo to send", Modifier.size(92.dp).clip(RoundedCornerShape(20.dp))); Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(30.dp).clip(CircleShape).background(Color(0xCC000000)).clickable { image = null }, Alignment.Center) { Glyph(Ic.close, "Remove photo", size = 14.dp, tint = Color.White) } } } }
                    Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), 1.3f).padding(5.dp), verticalAlignment = Alignment.Bottom) {
                        var menu by remember { mutableStateOf(false) }
                        Box { Key(Ic.plus, "Add a photo") { menu = true }; DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(22.dp), containerColor = Panel) { DropdownMenuItem({ Txt("Take a photo", T.strong) }, { menu = false; photo.camera() }, leadingIcon = { Glyph(Ic.camera, null, size = 22.dp) }); DropdownMenuItem({ Txt("Choose a photo", T.strong) }, { menu = false; photo.gallery() }, leadingIcon = { Glyph(Ic.photo, null, size = 22.dp) }) } }
                        Box(Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 13.dp)) { BasicTextField(field, Modifier.fillMaxWidth().semantics { contentDescription = "Message" }, textStyle = T.body.copy(color = Ink), lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.MultiLine(1, 6), cursorBrush = SolidColor(Ink), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences)); if (text.isEmpty()) Txt(if (image != null) "What is this machine?" else "Ask your coach", T.body, Faint, max = 1) }
                        if (text.isBlank() && image == null && !busy) Key(Ic.mic, "Speak") { runCatching { speak.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask your coach")) } }
                        val on = busy || text.isNotBlank() || image != null
                        Box(Modifier.size(48.dp).tap(CircleShape, on, squish = .85f) { if (busy) model.stop() else send(text) }.background(if (on) Ink else veil(.16f)), Alignment.Center) { Glyph(if (busy) Ic.close else Ic.send, if (busy) "Stop" else "Send", size = 21.dp, tint = if (on) Night else Soft) }
                    }
                }
            }
            AnimatedVisibility(!atEnd && msgs.isNotEmpty(), Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = if (WindowInsets.ime.getBottom(LocalDensity.current) > 0) 76.dp else 160.dp), enter = DropIn, exit = DropOut) { Box(Modifier.size(42.dp).tap(CircleShape) { scope.launch { list.animateScrollToItem((list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0), 100_000) } }.background(Panel).glass(CircleShape), Alignment.Center) { Glyph(Ic.down, "To the newest message", size = 20.dp) } }
            Chats(app, threads, id, drawer, { drawer = false }) { model.show(it); drawer = false }
        }
    }
}
@Composable private fun Key(i: androidx.compose.ui.graphics.vector.ImageVector, l: String, onClick: () -> Unit) = Box(Modifier.size(46.dp, 48.dp).tap(CircleShape, squish = .85f, onClick = onClick), Alignment.Center) { Glyph(i, l, size = 22.dp) }

@Composable private fun Hello(send: (String) -> Unit) = Column(Modifier.padding(top = 18.dp), Arrangement.spacedBy(10.dp)) {
    Orb(58, true); Spacer(Modifier.height(4.dp)); Txt("How can I help?", T.hero); Txt("I know your workouts, your plan and your watch data. I can show every machine in 3D, change your plan and answer questions about training and health. Send me a photo of a machine and I will show you how to use it.", T.body, Soft); Spacer(Modifier.height(4.dp))
    IDEAS.forEach { (i, t) -> Card(onClick = { send(t) }, pad = 15.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(i, null, size = 21.dp, tint = Soft); Spacer(Modifier.width(13.dp)); Txt(t, T.strong) } } }
}

/** A drop of liquid that moves while the coach thinks. */
@Composable fun Orb(size: Int, active: Boolean) {
    val t by if (active) rememberInfiniteTransition(label = "orb").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "t") else remember { mutableFloatStateOf(1f) }; val path = remember { Path() }
    androidx.compose.foundation.Canvas(Modifier.size(size.dp)) {
        val r = this.size.minDimension / 2 * .80f; val c = Offset(this.size.width / 2, this.size.height / 2); path.reset(); val n = 72; for (i in 0..n) { val a = (2 * PI * i / n).toFloat(); val k = r * (1 + .075f * sin(3 * a + t * 2) + .055f * sin(5 * a - t * 3) + .035f * cos(2 * a + t)); val x = c.x + k * cos(a); val y = c.y + k * sin(a); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }; path.close()
        drawPath(path, Brush.radialGradient(if (Pal.light) listOf(Color(0xFF4A4A52), Color(0xFF0E0E10)) else listOf(Color.White, Color(0xFFA9A9B2)), Offset(c.x - r * .35f, c.y - r * .4f), r * 1.7f)); drawCircle(Color.White.copy(if (Pal.light) .42f else .9f), r * .13f, Offset(c.x - r * .36f, c.y - r * .42f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun Asked(m: ChatMessage) { val clip = LocalClipboard.current; val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) { m.imagePath?.let { Pic(it, "Your photo", Modifier.fillMaxWidth(.46f).aspectRatio(1f).clip(RoundedCornerShape(24.dp))); Spacer(Modifier.height(6.dp)) }; if (m.text.isNotBlank()) Box(Modifier.widthIn(max = 310.dp).clip(RoundedCornerShape(24.dp, 24.dp, 8.dp, 24.dp)).background(Ink).combinedClickable(remember { MutableInteractionSource() }, null, onLongClickLabel = "Copy", onLongClick = { scope.launch { clip.setClipEntry(ClipEntry(ClipData.newPlainText("message", m.text))) } }) { }.padding(horizontal = 17.dp, vertical = 12.dp)) { Txt(m.text, T.body, Night) } }
}

@Composable private fun Answer(app: SpotterApp, nav: NavHostController, m: ChatMessage, last: Boolean, send: (String) -> Unit, again: () -> Unit) {
    val blocks = remember(m.blocks, m.text) { Blocks.read(m.blocks).ifEmpty { listOf(Say(Coach.split(m.text).first)) } }; val clip = LocalClipboard.current; val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        WorkPanel(blocks, null); blocks.forEachIndexed { i, b -> key(i) { if (b !is AskCard || last) Part(app, nav, b, "${m.id}/$i", m.id, i, false, m.failed, send) } }
        if (last) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { Small(Ic.copy, "Copy") { scope.launch { clip.setClipEntry(ClipEntry(ClipData.newPlainText("answer", m.text))) } }; Small(Ic.again, "Answer again", again) }
    }
}
@Composable private fun Small(i: androidx.compose.ui.graphics.vector.ImageVector, l: String, onClick: () -> Unit) = Box(Modifier.size(42.dp).tap(CircleShape, squish = .85f, onClick = onClick), Alignment.Center) { Glyph(i, l, size = 18.dp, tint = Soft) }

/** What the coach thinks and does. It is open and moving while the answer is made, and folds up into one line afterwards. */
@Composable fun WorkPanel(blocks: List<Block>, live: CoachModel.Live?) {
    val work = blocks.filter { it is Think && it.text.isNotBlank() || it is Step }; if (work.isEmpty() && live == null) return; var open by remember(live == null) { mutableStateOf(live != null) }; val steps = work.count { it is Step }; val ms = work.sumOf { (it as? Think)?.ms ?: 0L }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; if (live != null) LaunchedEffect(live.since) { while (true) { now = System.currentTimeMillis(); delay(200) } }
    Column(Modifier.fillMaxWidth().then(if (live != null) Modifier.glass(RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 11.dp) else Modifier).animateContentSize(spring(.86f, 420f))) {
        Row(Modifier.clip(CircleShape).clickable(remember { MutableInteractionSource() }, null) { open = !open }.padding(vertical = 3.dp).semantics { contentDescription = if (open) "Hide the thinking" else "Show the thinking" }, verticalAlignment = Alignment.CenterVertically) {
            if (live != null) Orb(26, true) else Glyph(Ic.spark, null, size = 17.dp, tint = Soft); Spacer(Modifier.width(10.dp))
            if (live != null) Txt(live.busy, T.strong, modifier = Modifier.weight(1f).shimmer(), max = 1) else Txt((if (ms > 900) "Thought for ${(ms / 1000f).let { if (it < 10) "%.1f".format(it) else it.toInt().toString() }} s" else if (steps > 0) "Worked" else "Answered") + (if (steps > 0) "  ·  $steps ${if (steps == 1) "step" else "steps"}" else ""), T.small, Soft, max = 1)
            if (live != null) Txt("${((now - live.since) / 1000).coerceAtLeast(0)} s", T.tiny, Faint) else { Spacer(Modifier.width(6.dp)); Glyph(Ic.down, null, Modifier.rotate(animateFloatAsState(if (open) 180f else 0f, label = "turn").value), size = 14.dp, tint = Faint) }
        }
        if (open && work.isNotEmpty()) Column(Modifier.padding(top = 8.dp, start = 3.dp), Arrangement.spacedBy(9.dp)) { work.forEachIndexed { i, b -> key(i) { when (b) { is Think -> Thought(b, live != null); is Step -> Did(b); else -> Unit } } } }
    }
}
/** The thoughts run like a film: while they are written only the last lines are visible. */
@Composable private fun Thought(b: Think, live: Boolean) = Row(Modifier.height(IntrinsicSize.Min)) {
    Column(Modifier.width(18.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.padding(top = 6.dp).size(7.dp).clip(CircleShape).background(veil(if (b.open) .9f else .4f))); Box(Modifier.padding(top = 4.dp).width(1.5.dp).weight(1f).background(veil(.14f))) }; Spacer(Modifier.width(9.dp)); val scroll = rememberScrollState(); LaunchedEffect(b.text, scroll.maxValue) { if (b.open) scroll.scrollTo(scroll.maxValue) }
    if (live) Box(Modifier.weight(1f).heightIn(max = if (b.open) 108.dp else 42.dp).filmEdge(b.open).verticalScroll(scroll, enabled = false)) { Txt(b.text.trim(), T.small, Soft, max = if (b.open) Int.MAX_VALUE else 2) } else Txt(b.text.trim(), T.small, Soft, Modifier.weight(1f))
}
/** The upper edge of the running thoughts fades out. */
private fun Modifier.filmEdge(on: Boolean) = if (!on) this else graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0f to Color.Black.copy(.15f), .45f to Color.Black), blendMode = BlendMode.DstIn) }

@Composable private fun Did(b: Step) = Row(verticalAlignment = Alignment.Top) {
    Box(Modifier.size(18.dp), Alignment.Center) { when (b.state) { 0 -> { val a by rememberInfiniteTransition(label = "run").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a"); val ink = Ink; val line = veil(.2f); androidx.compose.foundation.Canvas(Modifier.size(15.dp)) { val s = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(), cap = StrokeCap.Round); drawCircle(line, style = s); drawArc(ink, a, 90f, false, style = s) } }; 1 -> Glyph(Ic.check, "Done", size = 15.dp, tint = Good); else -> Glyph(Ic.close, "Did not work", size = 13.dp, tint = Red) } }; Spacer(Modifier.width(9.dp))
    Column { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(iconOf(b.tool), null, size = 15.dp, tint = if (b.state == 0) Ink else Soft); Spacer(Modifier.width(7.dp)); Txt(b.title, T.small, if (b.state == 0) Ink else Soft, if (b.state == 0) Modifier.shimmer() else Modifier, max = 2) }; if (b.detail.isNotBlank()) Txt(b.detail, T.micro, Faint, Modifier.padding(start = 22.dp), max = 2) }
}
private fun iconOf(tool: String) = when (tool) { "show_exercise", "show_machine", "create_animation" -> Ic.body; "show_chart", "get_progress" -> Ic.progress; "show_table", "show_checklist" -> Ic.menu; "show_timer" -> Ic.timer; "show_heart_rate", "get_health", "show_health_day" -> Ic.heart; "create_app" -> Ic.app; "search_guide" -> Ic.search; "get_exercise" -> Ic.guide; "get_workouts", "start_workout", "edit_workout", "log_workout" -> Ic.guide; "get_plan", "change_plan" -> Ic.today; "change_settings" -> Ic.gear; "delete_workout", "forget" -> Ic.trash; "save_body_weight" -> Ic.scale; "remember", "save_machine_note" -> Ic.pin; "web_search" -> Ic.globe; "show_muscles" -> Ic.body; else -> Ic.spark }

// ------------------------------------------------------------------ all chats
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun BoxScope.Chats(app: SpotterApp, all: List<ChatThread>, here: Long, open: Boolean, close: () -> Unit, show: (Long) -> Unit) {
    val model = app.coach; var q by rememberSaveable { mutableStateOf("") }; var rename by remember { mutableStateOf<ChatThread?>(null) }; var remove by remember { mutableStateOf<ChatThread?>(null) }; var wipe by remember { mutableStateOf(false) }; val hits by produceState<Set<Long>?>(null, q) { value = if (q.isBlank()) null else { delay(150); app.dao.findThreads(q.trim()).toSet() } }
    val list = all.filter { t -> q.isBlank() || t.title.contains(q.trim(), true) || hits?.contains(t.id) == true }
    AnimatedVisibility(open, enter = fadeIn(tween(220)), exit = fadeOut(tween(200))) { Box(Modifier.fillMaxSize().background(Color.Black.copy(.5f)).clickable(remember { MutableInteractionSource() }, null, onClick = close)) }
    AnimatedVisibility(open, Modifier.align(Alignment.CenterStart), enter = slideInHorizontally(spring(.86f, 380f)) { -it }, exit = slideOutHorizontally(tween(240)) { -it }) {
        Column(Modifier.fillMaxHeight().widthIn(max = 380.dp).fillMaxWidth(.86f).clip(RoundedCornerShape(topEnd = 34.dp, bottomEnd = 34.dp)).background(Panel).clickable(remember { MutableInteractionSource() }, null) { }.statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 14.dp)) {
            Row(Modifier.padding(start = 6.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) { Txt("Chats", T.title, modifier = Modifier.weight(1f)); if (all.isNotEmpty()) RoundGlass(Ic.trash, "Delete all chats", size = 44.dp) { wipe = true }; Spacer(Modifier.width(8.dp)); RoundGlass(Ic.close, "Close", size = 44.dp, onClick = close) }
            BigButton("New chat", Modifier.fillMaxWidth(), Ic.newChat) { model.newChat(); close() }; Spacer(Modifier.height(10.dp)); if (all.size > 4) { Field(q, { q = it }, "Search in all chats"); Spacer(Modifier.height(10.dp)) }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 92.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (list.isEmpty()) item { Txt(if (all.isEmpty()) "Your chats will appear here." else "Nothing found.", T.body, Soft, Modifier.padding(10.dp)) }
                var group = ""; list.forEach { t -> val g = if (t.pinned) "Pinned" else ago(t.updatedAt); if (g != group) { group = g; item(key = "g$g") { Txt(g, T.tiny, Faint, Modifier.padding(start = 10.dp, top = 12.dp, bottom = 2.dp)) } }
                    item(key = t.id) { var menu by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth().animateItem().clip(RoundedCornerShape(18.dp)).background(if (t.id == here) veil(.12f) else Color.Transparent).combinedClickable(onLongClick = { menu = true }) { show(t.id) }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical = 11.dp)) { Txt(t.title, T.strong, max = 1); Txt(java.time.Instant.ofEpochMilli(t.updatedAt).atZone(java.time.ZoneId.systemDefault()).let { if (it.toLocalDate() == java.time.LocalDate.now()) "%02d:%02d".format(it.hour, it.minute) else Fmt.day(it.toLocalDate()) }, T.micro, Faint) }; if (t.pinned) Glyph(Ic.pin, "Pinned", size = 15.dp, tint = Soft)
                            Box { Box(Modifier.size(44.dp).clip(CircleShape).clickable { menu = true }, Alignment.Center) { Glyph(Ic.dots, "More", size = 19.dp, tint = Soft) }; DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(22.dp), containerColor = Panel) { DropdownMenuItem({ Txt(if (t.pinned) "Remove pin" else "Pin", T.strong) }, { menu = false; model.pin(t.id) }, leadingIcon = { Glyph(Ic.pin, null, size = 20.dp) }); DropdownMenuItem({ Txt("Rename", T.strong) }, { menu = false; rename = t }, leadingIcon = { Glyph(Ic.edit, null, size = 20.dp) }); DropdownMenuItem({ Txt("Delete", T.strong, Red) }, { menu = false; remove = t }, leadingIcon = { Glyph(Ic.trash, null, size = 20.dp, tint = Red) }) } }
                        } } }
            }
        }
    }
    rename?.let { t -> var s by remember(t.id) { mutableStateOf(t.title) }; AlertDialog({ rename = null }, title = { Txt("Rename this chat", T.h) }, text = { Field(s, { s = it }, "Name") }, confirmButton = { BigButton("Save") { model.rename(t.id, s); rename = null } }, dismissButton = { SoftButton("Cancel") { rename = null } }) }
    remove?.let { t -> AlertDialog({ remove = null }, title = { Txt("Delete this chat?", T.h) }, text = { Txt("“${t.title}” and its photos will be removed from this phone.", T.body, Soft) }, confirmButton = { BigButton("Delete", danger = true) { model.delete(t.id); remove = null } }, dismissButton = { SoftButton("Keep") { remove = null } }) }
    if (wipe) AlertDialog({ wipe = false }, title = { Txt("Delete all chats?", T.h) }, text = { Txt("All ${all.size} chats will be removed from this phone. Your workouts stay.", T.body, Soft) }, confirmButton = { BigButton("Delete all", danger = true) { model.deleteAll(); wipe = false; close() } }, dismissButton = { SoftButton("Keep") { wipe = false } })
}
private fun ago(ms: Long): String { val d = java.time.temporal.ChronoUnit.DAYS.between(Fmt.date(ms), java.time.LocalDate.now()); return when { d <= 0 -> "Today"; d == 1L -> "Yesterday"; d < 7 -> "This week"; d < 31 -> "This month"; else -> "Earlier" } }
