package com.spotter.coach.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.spotter.coach.BuildConfig
import com.spotter.coach.SpotterApp
import com.spotter.coach.coach.Coach
import com.spotter.coach.coach.CoachException
import com.spotter.coach.coach.DeepSeek
import com.spotter.coach.data.*
import com.spotter.coach.notify.Notify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun SettingsScreen(app: SpotterApp, p: Prefs, nav: NavHostController) {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val hasKey by app.settings.hasApiKey.collectAsStateWithLifecycle(false); var key by remember { mutableStateOf("") }; var keyMsg by remember { mutableStateOf<String?>(null) }; var msg by remember { mutableStateOf<String?>(null) }; var time by remember { mutableStateOf(false) }; var restore by remember { mutableStateOf<BackupFile?>(null) }
    var granted by remember { mutableStateOf(setOf<String>()) }; LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { granted = app.health.granted() } }
    fun set(f: (Prefs) -> Prefs) = scope.launch { app.settings.update(f); Notify.schedule(app, app.settings.prefs.first()) }
    val healthAsk = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted = it }
    val notifAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u -> if (u != null) scope.launch { msg = runCatching { ctx.contentResolver.openOutputStream(u)!!.use { it.write(Backup.encode(Backup.create(app.dao, p, System.currentTimeMillis())).toByteArray()) } }.fold({ "Backup saved." }, { "The backup could not be saved." }) } }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) runCatching { Backup.decode(ctx.contentResolver.openInputStream(u)!!.use { it.readBytes().decodeToString() }) }.fold({ restore = it }, { msg = "This file is not a Spotter backup." }) }
    Page("Settings", back = { nav.popBackStack() }, bottom = 40) {
        item { SectionTitle("AI coach") }
        item { Card {
            Txt(if (hasKey) "Your DeepSeek key is saved" else "DeepSeek key", T.h); Txt(if (hasKey) "It is stored encrypted on this phone. Press Test to check it." else "Create a key at platform.deepseek.com, then paste it here. It is stored encrypted on this phone and sent only to DeepSeek.", T.small, Soft); Spacer(Modifier.height(12.dp))
            Field(key, { key = it; keyMsg = null }, if (hasKey) "Paste a new key" else "Paste your key", secret = true); Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { SoftButton(if (key.isBlank() && hasKey) "Test" else "Save and test", icon = Ic.check) { focus.clearFocus(); scope.launch { if (key.isNotBlank()) { app.settings.setApiKey(key); key = "" }; keyMsg = "Testing…"; val k = app.settings.readApiKey(); keyMsg = if (k == null) "Paste your key first." else try { app.deepSeek.ask(k, "Answer with one word.", listOf(DeepSeek.Turn(true, "Say OK"))).collect {}; "It works. Your coach is ready." } catch (e: CoachException) { e.message } } }; if (hasKey) SoftButton("Remove", color = Red) { scope.launch { app.settings.setApiKey(null); keyMsg = "Key removed." } } }
            keyMsg?.let { Txt(it, T.small, Ink, Modifier.padding(top = 10.dp)) }
            Spacer(Modifier.height(10.dp)); Txt("What the coach may read", T.strong); Txt("This data is sent to DeepSeek together with your question.", T.small, Soft)
            Toggle("My workouts and plan", null, p.shareWorkouts) { v -> set { it.copy(shareWorkouts = v) } }; Toggle("My goal, age, height and weight", null, p.shareProfile) { v -> set { it.copy(shareProfile = v) } }; Toggle("Heart rate, sleep and other watch data", null, p.shareHealth) { v -> set { it.copy(shareHealth = v) } }
        } }
        item { SectionTitle("Watch and health") }
        item { Card { val n = granted.intersect(app.health.readPermissions).size
            Txt(if (!app.health.available) "Health Connect is not available" else if (n == 0) "Not connected" else "Connected: $n of ${app.health.readPermissions.size} data types", T.h); Txt("Your watch sends data to OHealth, OHealth saves it in Health Connect, and Spotter reads it there.", T.small, Soft); Spacer(Modifier.height(12.dp))
            if (app.health.available) SoftButton(if (n == 0) "Connect" else "Change access", icon = Ic.heart) { runCatching { healthAsk.launch(app.health.permissions) }.onFailure { msg = "Health Connect could not be opened." } }
            Toggle("Save my gym workouts to Health Connect", null, p.saveToHealth) { v -> set { it.copy(saveToHealth = v) } } } }
        item { SectionTitle("Notifications") }
        item { Card {
            if (!Notify.allowed(ctx)) { Txt("Notifications are turned off for Spotter.", T.body, Red); Spacer(Modifier.height(8.dp)); SoftButton("Turn on") { notifAsk.launch(android.Manifest.permission.POST_NOTIFICATIONS); ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) } }
            Toggle("Training reminder", "On your training days", p.remind) { v -> set { it.copy(remind = v) } }
            if (p.remind) Row(Modifier.fillMaxWidth().clickable { time = true }.padding(vertical = 10.dp), Arrangement.SpaceBetween) { Txt("Time", T.strong); Txt("%02d:%02d".format(p.remindHour, p.remindMinute), T.strong, Soft) }
            Toggle("Missed day", "A friendly note the next morning", p.missed) { v -> set { it.copy(missed = v) } }; Toggle("Weekly report", "Every Monday morning", p.weekly) { v -> set { it.copy(weekly = v) } }; Toggle("New personal best", null, p.records) { v -> set { it.copy(records = v) } }
            Txt("If reminders come late, open the phone’s battery settings and allow Spotter to run in the background.", T.small, Soft, Modifier.padding(top = 6.dp))
        } }
        item { SectionTitle("My plan") }
        item { Card {
            Txt("Training days", T.strong); Spacer(Modifier.height(8.dp)); Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEachIndexed { i, d -> Chip(d, (i + 1) in p.days) { val n = if ((i + 1) in p.days) p.days - (i + 1) else (p.days + (i + 1)).sorted(); if (n.isNotEmpty()) set { it.copy(days = n) } } } }
            Spacer(Modifier.height(14.dp)); Txt("Goal", T.strong); Spacer(Modifier.height(8.dp)); Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { listOf("health", "muscle", "strength", "fat").forEach { g -> Chip(Coach.goalName(g).replaceFirstChar(Char::uppercase), p.goal == g) { set { it.copy(goal = g) } } } }
            Spacer(Modifier.height(14.dp)); Txt("Sensitive areas", T.strong); Spacer(Modifier.height(8.dp)); Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { listOf("shoulder", "back", "knee", "wrist").forEach { g -> Chip(g.replaceFirstChar(Char::uppercase), g in p.injuries) { set { it.copy(injuries = if (g in it.injuries) it.injuries - g else it.injuries + g) } } } }
            Spacer(Modifier.height(14.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Num("Age", p.age, 12..100, Modifier.weight(1f)) { v -> set { it.copy(age = v) } }; Num("Height, cm", p.heightCm, 100..230, Modifier.weight(1f)) { v -> set { it.copy(heightCm = v) } } }
            Toggle("Show weights in pounds (lb)", null, p.useLb) { v -> set { it.copy(useLb = v) } }; SoftButton("Start the 8 weeks again") { set { it.copy(planStart = LocalDate.now().toEpochDay()) }; msg = "Week 1 starts today." }
        } }
        item { SectionTitle("3D pictures") }
        item { Card { Txt("Does the 3D look wrong or stay empty? Switch to the other graphics method of your phone. Spotter closes and opens again. Your data stays.", T.small, Soft); Spacer(Modifier.height(12.dp)); SoftButton("Switch graphics") { app.stage.switchMethod(); restart(ctx) } } }
        item { SectionTitle("Backup") }
        item { Card { Txt("Save all workouts, weights and settings in one file, for example before you change your phone. Photos and your DeepSeek key are not included.", T.small, Soft); Spacer(Modifier.height(12.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { SoftButton("Save backup") { save.launch("spotter-backup-${LocalDate.now()}.json") }; SoftButton("Restore") { load.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) } } } }
        item { SectionTitle("About") }
        item { Card { Txt("Spotter ${BuildConfig.VERSION_NAME}", T.h); Txt("${app.catalog.equipment.size} machines and tools, ${app.catalog.exercises.size} exercises. New versions install over this one and keep your data.", T.small, Soft); Spacer(Modifier.height(12.dp)); Txt("Health data", T.strong); Txt("Spotter reads health data only to show your progress and advice on this phone. It is not sent anywhere unless you turn on sharing with the coach.", T.small, Soft); Spacer(Modifier.height(12.dp)); Txt("Safety", T.strong); Txt("Spotter gives general training information, not medical advice. Stop if you feel chest pain, dizziness or sharp pain.", T.small, Soft); Spacer(Modifier.height(12.dp)); Txt("Open source", T.strong); Txt("Filament (Apache 2.0), Backdrop by Kyant (Apache 2.0), OkHttp (Apache 2.0), Jetpack libraries (Apache 2.0), Archivo font (OFL), MakeHuman base body (CC0).", T.small, Soft) } }
    }
    msg?.let { m -> AlertDialog({ msg = null }, text = { Txt(m, T.body) }, confirmButton = { BigButton("OK") { msg = null } }) }
    restore?.let { b -> AlertDialog({ restore = null }, title = { Txt("Restore this backup?", T.h) }, text = { Txt("It has ${b.sessions.size} workouts from ${Fmt.day(b.createdAt)}. It replaces everything that is in the app now.", T.body, Soft) }, confirmButton = { BigButton("Restore") { restore = null; scope.launch { msg = runCatching { Backup.restore(app.dao, app.settings, b); Notify.schedule(app, app.settings.prefs.first()) }.fold({ "Your data is back." }, { "The backup could not be restored. Nothing was changed." }) } } }, dismissButton = { SoftButton("Cancel") { restore = null } }) }
    if (time) { val st = rememberTimePickerState(p.remindHour, p.remindMinute, true); AlertDialog({ time = false }, text = { TimeInput(st) }, confirmButton = { BigButton("Save") { set { it.copy(remindHour = st.hour, remindMinute = st.minute) }; time = false } }, dismissButton = { SoftButton("Cancel") { time = false } }) }
}
private fun restart(c: Context) { val i = c.packageManager.getLaunchIntentForPackage(c.packageName)?.component ?: return; c.startActivity(Intent.makeRestartActivityTask(i).setPackage(c.packageName)); Runtime.getRuntime().exit(0) }

@Composable private fun Num(label: String, v: Int, r: IntRange, modifier: Modifier, on: (Int) -> Unit) { var t by remember(v) { mutableStateOf("$v") }; Column(modifier) { Txt(label, T.small, Soft); Spacer(Modifier.height(6.dp)); Field(t, { s -> t = s.filter(Char::isDigit).take(3); t.toIntOrNull()?.takeIf { it in r }?.let(on) }, label, number = true) } }
