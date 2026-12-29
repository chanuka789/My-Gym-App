package com.spotter.coach.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.spotter.coach.SpotterApp
import com.spotter.coach.coach.Coach
import com.spotter.coach.data.ChatMessage
import com.spotter.coach.data.muscleName
import kotlinx.coroutines.launch

private val IDEAS = listOf("What should I do today?", "How much weight should I start with?", "My legs are sore. Can I train?", "How do I use the treadmill?")

@Composable fun CoachScreen(app: SpotterApp, nav: NavHostController) {
    val model = app.coach; val scope = rememberCoroutineScope(); val msgs by app.dao.chat().collectAsStateWithLifecycle(emptyList()); val writing by model.writing.collectAsStateWithLifecycle(); val hasKey by app.settings.hasApiKey.collectAsStateWithLifecycle(true)
    var text by rememberSaveable { mutableStateOf("") }; var image by rememberSaveable { mutableStateOf<String?>(null) }; var clear by remember { mutableStateOf(false) }; val list = rememberLazyListState(); val photo = rememberPhoto(app) { image = it }
    val count = msgs.size + (if (writing != null) 1 else 0); LaunchedEffect(count, writing?.length?.div(60)) { if (count > 0) list.animateScrollToItem(count) }
    val bar = if (WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0) 8.dp else 92.dp
    fun send(t: String) { if (t.isBlank() && image == null) return; model.send(t, image); text = ""; image = null }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, contentPadding = PaddingValues(18.dp, 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Row(verticalAlignment = Alignment.CenterVertically) { Txt("Coach", T.hero, modifier = Modifier.weight(1f)); if (msgs.isNotEmpty()) RoundGlass(Ic.trash, "Delete the chat") { clear = true } } }
            if (!hasKey) item { Card { Txt("Connect DeepSeek", T.h); Spacer(Modifier.height(4.dp)); Txt("The coach needs your own DeepSeek key. It is stored encrypted on this phone. Everything else in the app works without it.", T.body, Soft); Spacer(Modifier.height(14.dp)); BigButton("Add my key", Modifier.fillMaxWidth()) { nav.navigate("settings") } } }
            if (msgs.isEmpty() && hasKey) item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Txt("Ask anything about your training, or send a photo of a machine.", T.body, Soft); IDEAS.forEach { i -> Card(onClick = { send(i) }, pad = 16.dp) { Txt(i, T.strong) } } } }
            items(msgs, key = { it.id }) { Bubble(app, it, nav) }
            writing?.let { w -> item { Box(Modifier.fillMaxWidth(.9f).glass(RoundedCornerShape(24.dp, 24.dp, 24.dp, 8.dp)).padding(16.dp)) { Txt(if (w.isEmpty()) "Thinking…" else Coach.parse(w, app.catalog).text, T.body, if (w.isEmpty()) Soft else Ink) } } }
        }
        Column(Modifier.padding(horizontal = 14.dp).padding(bottom = bar)) {
            image?.let { Box(Modifier.padding(bottom = 8.dp)) { Pic(it, "Photo to send", Modifier.size(92.dp).clip(RoundedCornerShape(20.dp))); Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(30.dp).clip(CircleShape).background(Color(0xCC000000)).clickable { image = null }, Alignment.Center) { Glyph(Ic.close, "Remove photo", size = 14.dp) } } }
            Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), 1.3f).padding(5.dp), verticalAlignment = Alignment.Bottom) {
                Key(Ic.camera, "Take a photo") { photo.camera() }; Key(Ic.photo, "Choose a photo") { photo.gallery() }
                Box(Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 13.dp)) { BasicTextField(text, { text = it }, Modifier.fillMaxWidth().semantics { contentDescription = "Message" }, textStyle = T.body, maxLines = 5, cursorBrush = SolidColor(Ink)); if (text.isEmpty()) Txt(if (image != null) "What is this machine?" else "Ask your coach", T.body, Faint, max = 1) }
                val on = writing != null || text.isNotBlank() || image != null
                Box(Modifier.size(48.dp).clip(CircleShape).background(if (on) Ink else Color(0x33FFFFFF)).clickable(on) { if (writing != null) model.stop() else send(text) }, Alignment.Center) { Glyph(if (writing != null) Ic.close else Ic.send, if (writing != null) "Stop" else "Send", size = 21.dp, tint = if (on) Night else Soft) }
            }
        }
    }
    if (clear) AlertDialog({ clear = false }, title = { Txt("Delete the chat?", T.h) }, text = { Txt("All messages will be removed from this phone.", T.body, Soft) }, confirmButton = { BigButton("Delete") { clear = false; scope.launch { app.dao.clearChat() } } }, dismissButton = { SoftButton("Keep") { clear = false } })
}
@Composable private fun Key(i: androidx.compose.ui.graphics.vector.ImageVector, l: String, onClick: () -> Unit) = Box(Modifier.size(46.dp, 48.dp).clip(CircleShape).clickable(onClick = onClick), Alignment.Center) { Glyph(i, l, size = 22.dp) }

@Composable private fun Bubble(app: SpotterApp, m: ChatMessage, nav: NavHostController) {
    if (m.fromUser) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) { m.imagePath?.let { Pic(it, "Your photo", Modifier.fillMaxWidth(.62f).aspectRatio(1f).clip(RoundedCornerShape(24.dp))); Spacer(Modifier.height(6.dp)) }; if (m.text.isNotBlank()) Box(Modifier.widthIn(max = 310.dp).clip(RoundedCornerShape(24.dp, 24.dp, 8.dp, 24.dp)).background(Ink).padding(horizontal = 17.dp, vertical = 12.dp)) { Txt(m.text, T.body, Night) } }
    else { val a = remember(m.id, m.text) { Coach.parse(m.text, app.catalog) }; Column(Modifier.fillMaxWidth(.94f), Arrangement.spacedBy(8.dp)) {
        Box(Modifier.glass(RoundedCornerShape(24.dp, 24.dp, 24.dp, 8.dp)).padding(16.dp)) { Txt(a.text, T.body, if (m.failed) Red else Ink) }
        a.machines.mapNotNull(app.catalog::eq).forEach { q -> val x = app.catalog.exercisesFor(q.id); Card(onClick = { nav.navigate(if (x.size == 1) "exercise/${x[0].id}" else "equipment/${q.id}") }, pad = 10.dp) { Row(verticalAlignment = Alignment.CenterVertically) { Thumb("thumbs/eq_${q.id}.webp", 60); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Txt(q.name, T.strong); Txt("Open the 3D guide", T.small, Soft) }; Glyph(Ic.more, null, size = 20.dp, tint = Faint) } } }
        a.exercises.mapNotNull(app.catalog::ex).forEach { e -> ExerciseRow(app.catalog, e, e.muscles.joinToString { muscleName(it) }) { nav.navigate("exercise/${e.id}") } }
    } }
}
