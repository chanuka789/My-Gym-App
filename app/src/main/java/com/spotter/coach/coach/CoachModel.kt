package com.spotter.coach.coach

import android.util.Base64
import com.spotter.coach.SpotterApp
import com.spotter.coach.data.ChatMessage
import com.spotter.coach.data.ChatThread
import com.spotter.coach.data.Prefs
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import java.io.File

/** Runs the coach: sends the question, shows the thinking, uses the tools and writes the answer. It keeps working when the user leaves the screen. */
class CoachModel(private val app: SpotterApp) {
    /** The answer that is being written right now. */
    data class Live(val thread: Long, val blocks: List<Block>, val since: Long, val busy: String)
    val live = MutableStateFlow<Live?>(null)
    /** The open conversation. 0 = a new one that has no messages yet. */
    val thread = MutableStateFlow(-1L)
    val tools by lazy { Tools(app) }
    private var job: Job? = null; private val dao get() = app.dao

    /** Opens the newest conversation when the app starts, or an empty one. */
    suspend fun open() { if (thread.value < 0) thread.value = dao.threads().first().maxByOrNull { it.updatedAt }?.takeIf { System.currentTimeMillis() - it.updatedAt < 12 * 3600_000L }?.id ?: 0 }
    fun newChat() { thread.value = 0 }
    fun show(id: Long) { thread.value = id }
    fun rename(id: Long, title: String) = app.scope.launch { dao.thread(id)?.let { dao.update(it.copy(title = title.trim().ifEmpty { it.title }.take(60))) } }
    fun pin(id: Long) = app.scope.launch { dao.thread(id)?.let { dao.update(it.copy(pinned = !it.pinned)) } }
    fun delete(id: Long) = app.scope.launch { if (live.value?.thread == id) stop(); pictures(id).forEach { File(it).delete() }; dao.deleteThread(id); if (thread.value == id) thread.value = 0 }
    fun deleteAll() = app.scope.launch { stop(); dao.threads().first().forEach { t -> pictures(t.id).forEach { File(it).delete() } }; dao.clearChat(); dao.wipeThreads(); thread.value = 0 }
    /** Photos of a chat, except those that are also saved with a machine or as a progress photo. */
    private suspend fun pictures(id: Long): List<String> { val keep = dao.machineNotes().first().mapNotNull { it.photoPath }.toSet() + dao.progressPhotos().first().map { it.path }; return dao.recentChat(id, 10_000).mapNotNull { it.imagePath }.filter { it !in keep } }

    fun send(text: String, image: String? = null, fresh: Boolean = false) {
        if (job?.isActive == true || (text.isBlank() && image == null)) return
        job = app.scope.launch {
            val now = System.currentTimeMillis(); var id = if (fresh) 0L else thread.value.coerceAtLeast(0); if (id == 0L || dao.thread(id) == null) { id = dao.insert(ChatThread(title = text.trim().lineSequence().first().take(44).ifEmpty { "Photo" }, createdAt = now, updatedAt = now)); thread.value = id } else dao.thread(id)?.let { dao.update(it.copy(updatedAt = now)) }
            dao.insert(ChatMessage(at = now, fromUser = true, text = text.trim(), imagePath = image, threadId = id)); answer(id)
        }
    }
    /** Asks the last question again. */
    fun again() { if (job?.isActive == true) return; job = app.scope.launch { val id = thread.value; val last = dao.recentChat(id, 200).lastOrNull { it.fromUser } ?: return@launch; dao.deleteFrom(id, last.id + 1); answer(id) } }
    fun stop() { job?.cancel() }
    /** A card in an old answer was used: a tick in a list, or Undo. */
    fun change(message: Long, index: Int, block: Block) = app.scope.launch { val m = dao.message(message) ?: return@launch; val l = Blocks.read(m.blocks).toMutableList(); if (index in l.indices) { l[index] = block; dao.update(m.copy(blocks = Blocks.write(l))) } }

    private class Part { var id = ""; var name = ""; val args = StringBuilder() }

    private suspend fun answer(id: Long) {
        val blocks = ArrayList<Block>(); val wire = ArrayList<JsonObject>(); val t0 = System.currentTimeMillis(); var shown = 0L; var busy = "Thinking"
        fun show(force: Boolean = true) { val n = System.nanoTime() / 1_000_000; if (force || n - shown > 45) { shown = n; live.value = Live(id, blocks.toList(), t0, busy) } }
        fun closeThought(at: Int, since: Long) { (blocks.getOrNull(at) as? Think)?.takeIf { it.open }?.let { blocks[at] = it.copy(ms = System.currentTimeMillis() - since, open = false) } }
        var error: String? = null; var photo: String? = null; show()
        try {
            val key = app.apiKey() ?: throw CoachException("Add your DeepSeek key in Settings first."); val p = app.settings.prefs.first(); val past = dao.recentChat(id, 60); photo = past.lastOrNull { it.fromUser }?.imagePath
            val schema = JsonArray(tools.schema.filter { t -> val n = t.jsonObject.getValue("function").jsonObject.getValue("name").jsonPrimitive.content; (p.shareHealth || n !in HEALTH) && (p.shareWorkouts || n !in WORK) })
            var start = system(p) + history(past, true); var plain = false; var round = 0
            while (round++ < MAX_ROUNDS) {
                val think = StringBuilder(); val text = StringBuilder(); val calls = sortedMapOf<Int, Part>(); var thinkAt = -1; var textAt = -1; val since = System.currentTimeMillis(); var reason = "stop"; busy = "Thinking"; show()
                try {
                    app.deepSeek.stream(key, start + wire, schema, p.thinking, 12_000).collect { x ->
                        when (x) {
                            is DeepSeek.Thought -> { think.append(x.text); if (thinkAt < 0) { blocks += Think("", open = true); thinkAt = blocks.lastIndex }; blocks[thinkAt] = Think(think.toString(), System.currentTimeMillis() - since, true); show(false) }
                            is DeepSeek.Text -> { closeThought(thinkAt, since); busy = "Writing"; text.append(x.text); if (textAt < 0) { blocks += Say(""); textAt = blocks.lastIndex }; blocks[textAt] = Say(Coach.split(text.toString()).first); show(false) }
                            is DeepSeek.Call -> { closeThought(thinkAt, since); val c = calls.getOrPut(x.index) { Part() }; x.id?.let { c.id = it }; x.name?.let { c.name = it }; c.args.append(x.args); busy = if (c.name == "create_app") "Writing the page, ${c.args.length} letters" else if (c.name == "create_animation") "Planning the movement" else "Choosing a tool"; show(false) }
                            is DeepSeek.End -> reason = x.reason
                            is DeepSeek.Source -> Unit
                        }
                    }
                } catch (e: CoachException) {
                    // DeepSeek did not accept the saved history. Send it once more as simple text.
                    if (e.code == 400 && !plain && wire.isEmpty()) { plain = true; round--; start = system(p) + history(past, false); continue }; throw e
                }
                closeThought(thinkAt, since); val (clean, ask) = Coach.split(text.toString()); if (textAt >= 0) { if (clean.isBlank()) blocks.removeAt(textAt) else blocks[textAt] = Say(clean) }; if (ask.isNotEmpty()) { blocks.removeAll { it is AskCard }; blocks += AskCard(ask) }
                calls.values.forEachIndexed { i, c -> if (c.id.isEmpty()) c.id = "call_${round}_$i" }
                wire += buildJsonObject { put("role", "assistant"); put("content", text.toString()); if (p.thinking || think.isNotEmpty()) put("reasoning_content", think.toString()); if (calls.isNotEmpty()) putJsonArray("tool_calls") { calls.values.forEach { c -> addJsonObject { put("id", c.id); put("type", "function"); putJsonObject("function") { put("name", c.name); put("arguments", c.args.toString().ifBlank { "{}" }) } } } } }
                if (calls.isEmpty()) { if (reason == "length") blocks += Say("_The answer was too long and was cut. Ask me to go on._"); show(); break }
                for (c in calls.values) {
                    val args = runCatching { Json.parseToJsonElement(c.args.toString().ifBlank { "{}" }).jsonObject }.getOrNull(); val title = tools.title(c.name, args ?: JsonObject(emptyMap())); blocks += Step(c.name, title); val at = blocks.lastIndex; busy = title; show(); val began = System.currentTimeMillis()
                    val r = if (args == null) Tools.Result(buildJsonObject { put("error", "The arguments were not valid JSON. Send them again.") }, detail = "The coach made a writing mistake and tries again", ok = false) else try { tools.run(c.name, args, photo) } catch (e: CancellationException) { throw e } catch (e: Exception) { Tools.Result(buildJsonObject { put("error", e.message ?: "It did not work.") }, detail = "It did not work", ok = false) }
                    val left = 260 - (System.currentTimeMillis() - began); if (left > 0) delay(left) // long enough to see what happens
                    blocks[at] = Step(c.name, title, r.detail, if (r.ok) 1 else 2); val i = blocks.indexOfFirst { it is AskCard }; if (i >= 0) blocks.addAll(i, r.blocks) else blocks += r.blocks; show()
                    wire += buildJsonObject { put("role", "tool"); put("tool_call_id", c.id); put("content", r.answer.toString().take(60_000)) }
                }
                if (round == MAX_ROUNDS) blocks += Say("I stopped here, because this needed too many steps. Ask me to continue.")
            }
        } catch (e: CancellationException) { error = "" } catch (e: CoachException) { error = e.message } catch (e: Exception) { android.util.Log.e("SpotterCoach", "answer", e); error = "Something went wrong in the app. Try again." }
        withContext(NonCancellable) {
            blocks.indices.forEach { i -> (blocks[i] as? Think)?.takeIf { it.open }?.let { blocks[i] = it.copy(open = false) }; (blocks[i] as? Step)?.takeIf { it.state == 0 }?.let { blocks[i] = it.copy(state = 2, detail = "Stopped") } }
            val said = blocks.filterIsInstance<Say>().joinToString("\n\n") { it.text }; val whole = error == null && wire.isNotEmpty()
            if (dao.thread(id) != null && (blocks.isNotEmpty() || !error.isNullOrEmpty())) dao.insert(ChatMessage(at = System.currentTimeMillis(), fromUser = false, text = said.ifEmpty { error.orEmpty() }, failed = !error.isNullOrEmpty(), threadId = id, blocks = Blocks.write(if (error.isNullOrEmpty()) blocks else blocks + Say(error)), wire = if (whole) JsonArray(wire).toString() else ""))
            live.value = null
        }
        if (error == null) name(id)
    }

    private suspend fun system(p: Prefs): List<JsonObject> {
        val s = dao.finishedSessions().first(); val h = if (p.shareHealth) withTimeoutOrNull(2500) { runCatching { app.health.today() }.getOrNull() } else null; val now = Coach.today(app.catalog, p, s, dao.activeSession().first(), dao.bodyWeights().first().lastOrNull()?.kg ?: h?.weightKg, h, dao.coachNotes().first())
        return listOf(buildJsonObject { put("role", "system"); put("content", Coach.rules(app.catalog)) }, buildJsonObject { put("role", "system"); put("content", now) })
    }
    /** Earlier messages. With [exact] they are sent back exactly as DeepSeek wrote them, which it needs when tools are used. */
    private fun history(l: List<ChatMessage>, exact: Boolean): List<JsonObject> {
        val out = ArrayList<JsonObject>(); val photos = l.filter { it.fromUser && it.imagePath != null }.takeLast(3).map { it.id }.toSet(); var from = 0; if (exact) { var size = 0; for (i in l.indices.reversed()) { size += l[i].wire.length + l[i].text.length; if (size > 500_000 && l[i].fromUser) { from = i + 1; break } } }
        for (m in l.drop(from).dropWhile { !it.fromUser }) {
            if (m.fromUser) { val pic = if (m.id in photos) encode(m.imagePath) else null; val t = m.text.ifBlank { if (m.imagePath != null) "What is this and how do I use it? Show me." else "…" }; out += buildJsonObject { put("role", "user"); if (pic == null) put("content", t) else putJsonArray("content") { addJsonObject { put("type", "text"); put("text", t) }; addJsonObject { put("type", "image_url"); putJsonObject("image_url") { put("url", "data:image/jpeg;base64,$pic") } } } } }
            else if (exact && m.wire.isNotEmpty()) runCatching { Json.parseToJsonElement(m.wire).jsonArray.mapTo(out) { it.jsonObject } }
            else if (!m.failed && m.text.isNotBlank()) out += buildJsonObject { put("role", "user"); put("content", "(For your memory, your earlier answer was: ${m.text.take(3000)})") }
        }
        return out
    }
    /** A short name for the conversation, made by DeepSeek after the first answer. */
    private suspend fun name(id: Long) {
        val l = dao.recentChat(id, 4); if (l.count { it.fromUser } != 1) return; val key = app.apiKey() ?: return; val q = l.first { it.fromUser }
        val t = withTimeoutOrNull(15_000) { runCatching { app.deepSeek.short(key, "Write a title of 2 to 5 words for this chat between a user and a gym coach. Only the title, without quotes.\nUser: ${q.text.ifBlank { "(photo)" }.take(400)}\nCoach: ${l.last().text.take(400)}", 24) }.getOrNull() }?.lineSequence()?.firstOrNull()?.trim()?.trim('"', '.', '“', '”', '*', '#')?.trim() ?: return
        if (t.length in 3..60) dao.thread(id)?.let { dao.update(it.copy(title = t)) }
    }
    private fun encode(path: String?): String? = path?.let { p -> runCatching { Base64.encodeToString(File(p).readBytes(), Base64.NO_WRAP) }.getOrNull() }
    private companion object { const val MAX_ROUNDS = 14; val HEALTH = setOf("get_health", "show_health_day", "show_heart_rate"); val WORK = setOf("get_workouts", "get_progress", "edit_workout", "log_workout", "delete_workout") }
}
