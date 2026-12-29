package com.spotter.coach.coach

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

class CoachException(message: String, val code: Int = 0) : Exception(message)

/** Talks to DeepSeek directly from the phone. */
class DeepSeek(private val base: String = "https://api.deepseek.com", client: OkHttpClient? = null) {
    private val http = client ?: OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    /** A piece of the answer, in the order in which DeepSeek writes it. */
    sealed interface Piece
    data class Thought(val text: String) : Piece
    data class Text(val text: String) : Piece
    /** A tool call grows piece by piece; [args] is only the new part. */
    data class Call(val index: Int, val id: String?, val name: String?, val args: String) : Piece
    data class Source(val title: String, val url: String) : Piece
    data class End(val reason: String, val tokens: Int) : Piece

    fun body(messages: List<JsonObject>, tools: JsonArray? = null, thinking: Boolean = true, max: Int = 8000, model: String = MODEL): JsonObject = buildJsonObject {
        put("model", model); put("stream", true); put("max_tokens", max); putJsonObject("stream_options") { put("include_usage", true) }
        putJsonObject("thinking") { put("type", if (thinking) "enabled" else "disabled") }
        put("messages", JsonArray(messages)); if (!tools.isNullOrEmpty()) put("tools", tools)
    }

    @Volatile private var model = MODEL
    /** DeepSeek renames its models from time to time. Then ask for the list and use the closest one. */
    private fun other(key: String): String? = runCatching {
        http.newCall(Request.Builder().url("$base/models").header("Authorization", "Bearer $key").build()).execute().use { r ->
            val all = json.parseToJsonElement(r.body.string()).jsonObject["data"]!!.jsonArray.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
            if (model in all) null else all.firstOrNull { "flash" in it } ?: all.firstOrNull { "chat" in it } ?: all.firstOrNull()
        }
    }.getOrNull()

    fun stream(key: String, messages: List<JsonObject>, tools: JsonArray? = null, thinking: Boolean = true, max: Int = 8000): Flow<Piece> = flow {
        var open: okhttp3.Call? = null; currentCoroutineContext().job.invokeOnCompletion { open?.cancel() } // "Stop" also stops the connection
        fun send(model: String): Response {
            val c = http.newCall(Request.Builder().url("$base/chat/completions").header("Authorization", "Bearer $key").header("Accept", "text/event-stream").post(body(messages, tools, thinking, max, model).toString().toRequestBody("application/json".toMediaType())).build()); open = c
            return try { c.execute() } catch (e: IOException) { throw CoachException("No connection. The guide and your workouts still work offline.") }
        }
        var res = send(model)
        if (res.code == 400 || res.code == 404) other(key)?.let { res.close(); res = send(it); if (res.isSuccessful) model = it }
        var wait = 1500L; var tries = 0
        while (res.code in listOf(429, 500, 502, 503, 504) && tries++ < 2) { res.close(); kotlinx.coroutines.delay(wait); wait *= 2; res = send(model) }
        res.use { r ->
            if (!r.isSuccessful) { val why = runCatching { json.parseToJsonElement(r.body.string()).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull }.getOrNull(); throw CoachException(explain(r.code, why), r.code) }
            val src = r.body.source(); var any = false; var reason = "stop"; var tokens = 0
            while (true) {
                currentCoroutineContext().ensureActive(); val line = try { src.readUtf8Line() } catch (e: IOException) { currentCoroutineContext().ensureActive(); throw CoachException("The connection was lost. Try again.") } ?: break
                if (!line.startsWith("data:")) continue; val data = line.removePrefix("data:").trim(); if (data == "[DONE]") break
                val o = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue; (o["usage"] as? JsonObject)?.get("total_tokens")?.jsonPrimitive?.intOrNull?.let { tokens = it }
                val c = (o["choices"] as? JsonArray)?.firstOrNull()?.jsonObject ?: continue; c["finish_reason"]?.jsonPrimitive?.contentOrNull?.let { reason = it }; val d = c["delta"] as? JsonObject ?: continue
                (d["reasoning_content"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { any = true; emit(Thought(it)) }
                (d["content"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { any = true; emit(Text(it)) }
                (d["tool_calls"] as? JsonArray)?.forEachIndexed { i, e -> val t = e.jsonObject; val f = t["function"] as? JsonObject; any = true; emit(Call(t["index"]?.jsonPrimitive?.intOrNull ?: i, t["id"]?.jsonPrimitive?.contentOrNull, f?.get("name")?.jsonPrimitive?.contentOrNull, (f?.get("arguments") as? JsonPrimitive)?.contentOrNull.orEmpty())) }
                (d["annotations"] as? JsonArray)?.forEach { a -> (a.jsonObject["url_citation"] as? JsonObject)?.let { u -> val url = u["url"]?.jsonPrimitive?.contentOrNull; if (url != null) emit(Source(u["title"]?.jsonPrimitive?.contentOrNull ?: url, url)) } }
            }
            if (!any) throw CoachException("DeepSeek sent an empty answer. Try again."); emit(End(reason, tokens))
        }
    }.flowOn(Dispatchers.IO)

    /** A short answer without tools and without thinking, for example a title. */
    suspend fun short(key: String, prompt: String, max: Int = 60): String { val b = StringBuilder(); stream(key, listOf(buildJsonObject { put("role", "user"); put("content", prompt) }), null, false, max).collect { if (it is Text) b.append(it.text) }; return b.toString().trim() }

    /** DeepSeek's own web search. It cannot be mixed with our tools, so it is a separate small request. */
    suspend fun web(key: String, question: String): Pair<String, List<Link>> {
        val b = StringBuilder(); val l = LinkedHashMap<String, Link>()
        stream(key, listOf(buildJsonObject { put("role", "system"); put("content", "Search the web and answer in simple English in at most 120 words. Use reliable sources. Say it when sources do not agree.") }, buildJsonObject { put("role", "user"); put("content", question) }), JsonArray(listOf(buildJsonObject { put("type", "deepseek_web_search") })), false, 1500)
            .collect { if (it is Text) b.append(it.text) else if (it is Source) l[it.url] = Link(it.title, it.url) }
        return b.toString().trim() to l.values.take(6)
    }

    companion object {
        const val MODEL = "deepseek-flash"
        fun explain(code: Int, why: String? = null) = when (code) {
            401 -> "DeepSeek did not accept your key. Check it in Settings."
            402 -> "Your DeepSeek balance is empty. Add funds on the DeepSeek website."
            413 -> "The photo is too large."
            429 -> "Too many questions at once. Wait a moment and try again."
            in 500..599 -> "DeepSeek has a problem right now. Try again in a minute."
            else -> "DeepSeek could not answer (error $code)." + if (why.isNullOrBlank()) "" else " It said: ${why.take(160)}"
        }
    }
}
