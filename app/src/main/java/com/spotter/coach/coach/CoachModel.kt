package com.spotter.coach.coach

import android.util.Base64
import com.spotter.coach.SpotterApp
import com.spotter.coach.data.ChatMessage
import com.spotter.coach.data.MachineNote
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/** Keeps an answer running when the user leaves the coach screen. */
class CoachModel(private val app: SpotterApp) {
    /** The answer that is being written, or null. */
    val writing = MutableStateFlow<String?>(null)
    private var job: Job? = null

    fun send(text: String, image: String?) {
        if (job?.isActive == true || (text.isBlank() && image == null)) return
        job = app.scope.launch {
            val dao = app.dao; dao.insert(ChatMessage(at = System.currentTimeMillis(), fromUser = true, text = text.trim(), imagePath = image)); writing.value = ""
            val out = StringBuilder()
            try {
                val key = app.settings.readApiKey() ?: throw CoachException("Add your DeepSeek key in Settings first.")
                val p = app.settings.prefs.first(); val sessions = dao.finishedSessions().first(); val sets = dao.allDoneSets().first(); val w = dao.bodyWeights().first().lastOrNull()?.kg
                val health = if (p.shareHealth) runCatching { app.health.today() }.getOrNull() else null
                val history = dao.recentChat(12).filter { !it.failed }.let { l -> l.dropWhile { !it.fromUser } }; val lastImage = history.lastOrNull { it.imagePath != null }?.id
                val turns = history.map { m -> DeepSeek.Turn(m.fromUser, m.text.ifBlank { if (m.imagePath != null) "What is this and how do I use it?" else " " }, if (m.id == lastImage && history.indexOf(m) >= history.size - 4) encode(m.imagePath) else null) }
                app.deepSeek.ask(key, Coach.system(app.catalog, p, sessions, sets, w ?: health?.weightKg, health), turns).collect { out.append(it); writing.value = out.toString() }
                dao.insert(ChatMessage(at = System.currentTimeMillis(), fromUser = false, text = out.toString()))
                // One clear match: keep the photo with that machine.
                if (image != null) Coach.parse(out.toString(), app.catalog).machines.singleOrNull()?.let { id -> val n = dao.machineNote(id) ?: MachineNote(id); dao.upsert(n.copy(photoPath = n.photoPath ?: image, inMyGym = true)) }
            } catch (e: CoachException) { dao.insert(ChatMessage(at = System.currentTimeMillis(), fromUser = false, text = (if (out.isNotEmpty()) "$out\n\n" else "") + e.message, failed = true)) } finally { writing.value = null }
        }
    }
    fun stop() { job?.cancel(); writing.value = null }
    private fun encode(path: String?): String? = path?.let { p -> runCatching { Base64.encodeToString(File(p).readBytes(), Base64.NO_WRAP) }.getOrNull() }
}
