package com.spotter.coach.coach

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

class CoachException(message: String) : Exception(message)

/** Talks to DeepSeek directly from the phone. */
class DeepSeek(private val base: String = "https://api.deepseek.com", client: OkHttpClient? = null) {
    private val http = client ?: OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    data class Turn(val fromUser: Boolean, val text: String, val imageBase64: String? = null)

    fun body(system: String, turns: List<Turn>, stream: Boolean = true, model: String = MODEL): JsonObject = buildJsonObject {
        put("model", model); put("stream", stream); put("max_tokens", 900)
        if (model == MODEL) putJsonObject("thinking") { put("type", "disabled") }
        putJsonArray("messages") {
            addJsonObject { put("role", "system"); put("content", system) }
            turns.forEach { t ->
                addJsonObject {
                    put("role", if (t.fromUser) "user" else "assistant")
                    if (t.imageBase64 == null) put("content", t.text)
                    else putJsonArray("content") {
                        addJsonObject { put("type", "text"); put("text", t.text.ifBlank { "What is this and how do I use it?" }) }
                        addJsonObject { put("type", "image_url"); putJsonObject("image_url") { put("url", "data:image/jpeg;base64,${t.imageBase64}") } }
                    }
                }
            }
        }
    }

    @Volatile private var model = MODEL
    private fun other(key: String): String? = runCatching {
        http.newCall(Request.Builder().url("$base/models").header("Authorization", "Bearer $key").build()).execute().use { r ->
            val all = json.parseToJsonElement(r.body.string()).jsonObject["data"]!!.jsonArray.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
            if (model in all) null else all.firstOrNull { "flash" in it } ?: all.firstOrNull { "chat" in it } ?: all.firstOrNull()
        }
    }.getOrNull()

    /** Emits the answer piece by piece. */
    fun ask(key: String, system: String, turns: List<Turn>): Flow<String> = flow {
        fun send(model: String): Response {
            val req = Request.Builder().url("$base/chat/completions").header("Authorization", "Bearer $key").header("Accept", "text/event-stream")
                .post(body(system, turns, model = model).toString().toRequestBody("application/json".toMediaType())).build()
            return try { http.newCall(req).execute() } catch (e: IOException) { throw CoachException("No connection. The guide and your workouts still work offline.") }
        }
        var res = send(model)
        // DeepSeek renames its models from time to time. Then ask for the list and use the closest one.
        if (res.code == 400 || res.code == 404) other(key)?.let { res.close(); res = send(it); if (res.isSuccessful) model = it }
        res.use { r ->
            if (!r.isSuccessful) throw CoachException(explain(r.code))
            val src = r.body.source(); var any = false
            while (true) {
                val line = try { src.readUtf8Line() } catch (e: IOException) { throw CoachException("The connection was lost. Try again.") } ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim(); if (data == "[DONE]") break
                val piece = runCatching { json.parseToJsonElement(data).jsonObject["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("delta")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull }.getOrNull()
                if (!piece.isNullOrEmpty()) { any = true; emit(piece) }
            }
            if (!any) throw CoachException("DeepSeek sent an empty answer. Try again.")
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        const val MODEL = "deepseek-flash"
        fun explain(code: Int) = when (code) {
            401 -> "DeepSeek did not accept your key. Check it in Settings."
            402 -> "Your DeepSeek balance is empty. Add funds on the DeepSeek website."
            413 -> "The photo is too large."
            429 -> "Too many questions at once. Wait a moment and try again."
            in 500..599 -> "DeepSeek has a problem right now. Try again in a minute."
            else -> "DeepSeek could not answer (error $code)."
        }
    }
}
