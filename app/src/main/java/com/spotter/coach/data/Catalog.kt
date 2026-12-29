package com.spotter.coach.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class Adjust(val label: String, val pos: List<Float>)

@Serializable
data class Equipment(
    val id: String, val name: String, val group: String, val about: String, val setup: List<String>,
    val tags: String = "", val solo: Boolean = true, val nodes: List<String>, val adjusts: List<Adjust> = emptyList(),
    val lo: List<Float>, val hi: List<Float>,
)

/** Sounds of a movement: a loop (cable, belt, wind) and single moments such as a plate that lands. */
@Serializable
data class Snd(val loop: String? = null, val by: String = "move", val lvl: Float = .5f, val ev: List<kotlinx.serialization.json.JsonArray> = emptyList()) {
    class Event(val at: Float, val name: String, val gain: Float)
    val events: List<Event> by lazy { ev.map { Event(it[0].jsonPrimitive.float, it[1].jsonPrimitive.content, it[2].jsonPrimitive.float) } }
}

@Serializable
data class Exercise(
    val id: String, val eq: String, val name: String, val muscles: List<String>, val second: List<String> = emptyList(),
    val move: List<String>, val wrong: List<String>, val kind: String, val tempo: List<Float>, val cycle: Float,
    val sets: Int, val reps: String, val rest: Int, val level: Int, val setup: List<String> = emptyList(), val bad: String,
    val view: Float, val unit: String, val met: Float? = null, val zoom: Float = 1f, val lo: List<Float>, val hi: List<Float>, val snd: Snd? = null,
) {
    val isCardio get() = unit == "cardio"
    val isTimed get() = unit == "time" || unit == "cardio"
    val usesWeight get() = unit == "kg"
    /** The lowest and highest target, for example 10 and 12 for "10-12". */
    val repRange: IntRange get() {
        val n = Regex("\\d+").findAll(reps).map { it.value.toInt() }.toList()
        return if (n.isEmpty()) 1..1 else n.first()..(n.getOrNull(1)?.takeIf { it >= n.first() } ?: n.first())
    }
    /** Target time in seconds for timed work. */
    val targetSeconds: Int get() = repRange.last * if (reps.contains("min")) 60 else 1
}

@Serializable
private data class CatalogFile(val joints: List<String> = emptyList(), val equipment: List<Equipment>, val exercises: List<Exercise>)

class Catalog(val equipment: List<Equipment>, val exercises: List<Exercise>, val joints: List<String> = emptyList()) {
    private val eqById = equipment.associateBy { it.id }
    private val exById = exercises.associateBy { it.id }
    val groups: List<String> = GROUP_ORDER.filter { g -> equipment.any { it.group == g } }
    fun eq(id: String): Equipment? = eqById[id]
    fun ex(id: String): Exercise? = exById[id]
    fun exercisesFor(eq: String) = exercises.filter { it.eq == eq }
    /** "Seated press" on the "Seated leg press" becomes just "Seated leg press". */
    fun title(e: Exercise): String {
        val q = eq(e.eq) ?: return e.name; val have = q.name.lowercase().split(' ', ',', '-').toSet(); val own = e.name.lowercase().split(' ', '-')
        return when { exercisesFor(q.id).size == 1 && own.all { w -> have.any { it == w || it.startsWith(w.dropLast(3)) && w.length > 5 } } -> q.name; q.group == "Floor and warm-up" -> e.name; q.group == "Free weights" -> "${e.name}, ${q.name.lowercase()}"; else -> "${e.name}, ${q.name.lowercase()}" }
    }

    fun search(q: String, group: String? = null): List<Equipment> {
        val words = q.lowercase().split(' ').filter { it.isNotBlank() }
        return equipment.filter { e ->
            (group == null || e.group == group) && words.all { w ->
                e.name.lowercase().contains(w) || e.tags.contains(w) || e.group.lowercase().contains(w) ||
                    exercisesFor(e.id).any { x -> x.name.lowercase().contains(w) || (x.muscles + x.second).any { m -> muscleName(m).lowercase().contains(w) } }
            }
        }
    }

    companion object {
        val GROUP_ORDER = listOf("Cardio", "Chest", "Back", "Shoulders", "Arms", "Legs and glutes", "Core", "Racks and guided bars", "Free weights", "Floor and warm-up")
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): Catalog = json.decodeFromString<CatalogFile>(text).let { Catalog(it.equipment, it.exercises, it.joints) }
        fun load(context: Context): Catalog = parse(context.assets.open("catalog.json").bufferedReader().use { it.readText() })
    }
}

private val MUSCLES = mapOf(
    "chest" to "Chest", "front_delts" to "Front shoulders", "side_delts" to "Side shoulders", "rear_delts" to "Rear shoulders", "biceps" to "Biceps",
    "triceps" to "Triceps", "forearms" to "Forearms", "abs" to "Abs", "obliques" to "Side abs", "traps" to "Upper traps", "mid_back" to "Middle back",
    "lats" to "Wide back (lats)", "lower_back" to "Lower back", "glutes" to "Glutes", "hip_abductors" to "Outer hips", "hip_flexors" to "Hip flexors",
    "quads" to "Front thighs", "hamstrings" to "Back thighs", "adductors" to "Inner thighs", "calves" to "Calves", "shins" to "Shins",
)
fun muscleName(id: String): String = MUSCLES[id] ?: id
