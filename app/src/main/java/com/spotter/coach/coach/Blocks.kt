package com.spotter.coach.coach

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** One part of an answer. An answer is a list of parts: thoughts, steps, text and live cards. */
@Serializable sealed interface Block
@Serializable @SerialName("think") data class Think(val text: String, val ms: Long = 0, val open: Boolean = false) : Block
/** Something the coach does. [state]: 0 = running, 1 = done, 2 = did not work. */
@Serializable @SerialName("step") data class Step(val tool: String, val title: String, val detail: String = "", val state: Int = 0) : Block
@Serializable @SerialName("say") data class Say(val text: String) : Block
/** A live 3D exercise. [mode]: move, setup, mistake, muscles. */
@Serializable @SerialName("move") data class MoveCard(val exercise: String, val mode: String = "move", val note: String = "") : Block
@Serializable @SerialName("machine") data class MachineCard(val machine: String, val note: String = "", val sure: String = "high", val others: List<String> = emptyList(), val photo: String? = null) : Block
/** A movement that the coach made itself, see three/Poser.kt. */
@Serializable @SerialName("made") data class MadeCard(val title: String, val motion: JsonObject, val steps: List<String> = emptyList(), val note: String = "") : Block
@Serializable data class Line(val name: String, val values: List<Float?>)
@Serializable @SerialName("chart") data class ChartCard(val title: String, val kind: String, val labels: List<String>, val lines: List<Line>, val unit: String = "", val note: String = "") : Block
@Serializable @SerialName("table") data class TableCard(val title: String, val columns: List<String>, val rows: List<List<String>>) : Block
@Serializable @SerialName("list") data class ListCard(val title: String, val items: List<String>, val ticks: List<Boolean> = emptyList()) : Block
@Serializable @SerialName("timer") data class TimerCard(val title: String, val seconds: Int, val rounds: Int = 1, val rest: Int = 0) : Block
@Serializable @SerialName("plan") data class PlanCard(val day: String, val before: List<String>, val note: String = "") : Block
@Serializable @SerialName("workout") data class WorkoutCard(val session: Long, val note: String = "") : Block
@Serializable @SerialName("day") data class DayCard(val date: String) : Block
@Serializable @SerialName("heart") data class HeartCard(val note: String = "") : Block
@Serializable @SerialName("muscles") data class MuscleCard(val title: String, val main: List<String>, val second: List<String> = emptyList()) : Block
/** Something in the app was changed. [undo] holds what is needed to put it back. */
@Serializable @SerialName("change") data class ChangeCard(val title: String, val detail: String = "", val undo: JsonObject? = null, val undone: Boolean = false) : Block
/** A small working page that the coach wrote itself. It runs in a closed box without internet. */
@Serializable @SerialName("app") data class AppCard(val title: String, val html: String, val height: Int = 360) : Block
@Serializable data class Link(val title: String, val url: String)
@Serializable @SerialName("links") data class LinkCard(val links: List<Link>) : Block
@Serializable @SerialName("ask") data class AskCard(val questions: List<String>) : Block

object Blocks {
    val json = Json { ignoreUnknownKeys = true; classDiscriminator = "part"; encodeDefaults = false }
    private val list = ListSerializer(Block.serializer())
    fun write(l: List<Block>): String = json.encodeToString(list, l)
    fun read(s: String): List<Block> = if (s.isBlank()) emptyList() else runCatching { json.decodeFromString(list, s) }.getOrDefault(emptyList())
}
