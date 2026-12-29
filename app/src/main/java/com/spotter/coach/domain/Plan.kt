package com.spotter.coach.domain

import com.spotter.coach.data.Catalog
import com.spotter.coach.data.Exercise
import com.spotter.coach.data.Prefs
import com.spotter.coach.data.SetEntry
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** [seconds] replaces the normal time, for example 5 minutes for a warm-up. */
data class PlanItem(val exercise: Exercise, val sets: Int, val why: String = "", val seconds: Int? = null)
data class PlanDay(val key: String, val title: String, val items: List<PlanItem>) {
    val minutes: Int get() = items.sumOf { i ->
        val e = i.exercise
        if (e.isCardio) (i.seconds ?: e.targetSeconds) / 60
        else ((if (e.isTimed) i.seconds ?: e.targetSeconds else 45) + e.rest) * i.sets / 60 + 1
    }
}

/** Beginner programme: full-body days that alternate, two sets for two weeks, then three. */
object Plan {
    const val WEEKS = 8
    private val dayA = listOf("treadmill_walk", "seated_leg_press", "chest_press_wide", "row_close", "shoulder_press_machine", "seated_leg_curl", "plank", "hamstring_stretch", "chest_stretch")
    private val dayB = listOf("elliptical_forward", "leg_extension_machine", "pulldown_wide", "pec_deck_fly", "hip_abduction", "cable_curl", "rope_pushdown", "machine_crunch", "thigh_stretch")
    private val dayC = listOf("upright_bike_steady", "goblet_squat", "incline_press_machine", "row_wide", "lateral_raise_machine", "glute_bridge", "standing_calf_raise", "dead_bug", "childs_pose")

    /** Exercises to replace when the user reported a sensitive area. */
    private val swaps = mapOf(
        "shoulder" to mapOf("shoulder_press_machine" to "reverse_fly_machine", "lateral_raise_machine" to "band_pull_apart", "incline_press_machine" to "chest_press_neutral", "chest_press_wide" to "chest_press_neutral"),
        "back" to mapOf("row_close" to "plate_row_two", "row_wide" to "plate_row_two", "goblet_squat" to "seated_leg_press", "machine_crunch" to "dead_bug", "upright_bike_steady" to "recumbent_steady"),
        "knee" to mapOf("leg_extension_machine" to "hip_thrust_machine", "goblet_squat" to "glute_bridge", "seated_leg_press" to "seated_leg_curl", "thigh_stretch" to "hamstring_stretch"),
        "wrist" to mapOf("cable_curl" to "db_hammer_curl"),
        "heart" to emptyMap(),
    )

    /** The original day before any change, or an empty list for a day the user or the coach added. */
    private fun original(k: String) = when (k) { "A" -> dayA; "B" -> dayB; "C" -> dayC; else -> emptyList() }
    fun keys(p: Prefs): List<String> = (listOf("A", "B", "C") + p.customDays.keys.filter { it !in listOf("A", "B", "C") }.sorted()).filter { it !in p.hiddenDays }.ifEmpty { listOf("A") }
    fun days(c: Catalog, p: Prefs, week: Int = week(p, LocalDate.now())): List<PlanDay> = keys(p).map { k ->
        val ids = p.customDays[k] ?: withCardio(k, original(k), p).map { id -> p.injuries.fold(id) { a, inj -> swaps[inj]?.get(a) ?: a } }.distinct()
        PlanDay(k, p.customNames[k] ?: "Full body $k", ids.mapNotNull(c::ex).mapIndexed { i, e ->
            val own = p.customSets["$k/${e.id}"]; val sec = p.customSeconds["$k/${e.id}"]
            when { !e.isCardio -> PlanItem(e, own ?: setsFor(e, week), "", sec); i == 0 -> PlanItem(e, 1, "Warm-up", sec ?: 300); else -> PlanItem(e, own ?: 1, "Cardio", sec ?: (finishMinutes(p) * 60)) }
        })
    }.filter { it.items.isNotEmpty() || it.key in listOf("A", "B", "C") }
    /** Goals "health" and "fat" end with easy cardio before stretching. */
    private fun withCardio(day: String, ids: List<String>, p: Prefs): List<String> {
        if (p.goal != "health" && p.goal != "fat") return ids
        val finish = when (day) { "A" -> "upright_bike_steady"; "B" -> "treadmill_incline"; else -> "elliptical_forward" }; val at = ids.indexOfFirst { it in stretches }.let { if (it < 0) ids.size else it }
        return ids.toMutableList().apply { add(at, finish) }
    }
    private val stretches = setOf("hamstring_stretch", "chest_stretch", "thigh_stretch", "childs_pose", "calf_stretch")
    private fun finishMinutes(p: Prefs) = if (p.goal == "fat") 15 else 10
    private fun setsFor(e: Exercise, week: Int) = when { e.isCardio || e.sets == 1 -> 1; e.unit == "time" -> 2; week <= 2 -> 2; else -> 3 }

    fun week(p: Prefs, today: LocalDate): Int { if (p.planStart <= 0) return 1; val d = ChronoUnit.DAYS.between(LocalDate.ofEpochDay(p.planStart), today).coerceAtLeast(0); return (d / 7 + 1).toInt() }
    fun isTrainingDay(p: Prefs, date: LocalDate) = date.dayOfWeek.value in p.days
    fun nextTrainingDay(p: Prefs, from: LocalDate): LocalDate? = (0L..7L).map { from.plusDays(it) }.firstOrNull { isTrainingDay(p, it) }

    /** The day after the last one that was finished. */
    fun next(days: List<PlanDay>, lastDay: String?): PlanDay { val i = days.indexOfFirst { it.key == lastDay }; return days[(i + 1) % days.size] }
}

data class Suggestion(val weightKg: Float, val text: String, val up: Boolean = false)

/** "Two for two": reach the top of the rep range in every set in two workouts in a row, then add weight. */
object Progress {
    fun step(e: Exercise): Float = if (e.muscles.any { it in setOf("quads", "glutes", "hamstrings", "calves") }) 5f else if (e.eq == "dumbbells") 2f else 2.5f

    /** [recent] holds finished sets, newest workout first. */
    fun suggest(e: Exercise, recent: List<SetEntry>): Suggestion? {
        if (!e.usesWeight || recent.isEmpty()) return null
        val bySession = recent.groupBy { it.sessionId }.values.toList()
        val last = bySession.first(); val w = last.maxOf { it.weightKg }; val range = e.repRange
        fun top(s: List<SetEntry>) = s.isNotEmpty() && s.all { it.reps >= range.last }
        val prev = bySession.getOrNull(1)
        return when {
            w <= 0f -> null
            top(last) && prev != null && top(prev) && prev.maxOf { it.weightKg } >= w -> Suggestion(w + step(e), "You reached ${range.last} reps in every set twice. Try the next weight.", true)
            last.any { it.reps < range.first } && prev != null && prev.any { it.reps < range.first } -> Suggestion((w * .9f / step(e)).toInt().coerceAtLeast(1) * step(e), "The last two workouts were very hard. Go a little lighter.")
            else -> Suggestion(w, if (top(last)) "All reps done. Do it once more, then add weight." else "Same weight. Aim for ${range.last} reps in each set.")
        }
    }
    fun volume(sets: List<SetEntry>) = sets.filter { it.done }.sumOf { (it.weightKg * it.reps).toDouble() }.toFloat()

    /** Weeks in a row with at least one workout, counting back from this week. */
    fun weekStreak(days: List<LocalDate>, today: LocalDate): Int {
        val weeks = days.map { it.with(DayOfWeek.MONDAY) }.toSet(); var w = today.with(DayOfWeek.MONDAY); if (w !in weeks) w = w.minusWeeks(1)
        var n = 0; while (w in weeks) { n++; w = w.minusWeeks(1) }; return n
    }
    /** Energy estimate from the activity's MET value. */
    fun kcal(met: Float, kg: Float, seconds: Int) = (met * 3.5f * kg / 200f * seconds / 60f).toInt()
    /** Energy of a whole workout: every finished set with the value of its exercise, and light activity for the rest of the time. */
    fun kcal(sets: List<SetEntry>, c: Catalog, kg: Float, totalSeconds: Int): Int {
        val work = sets.filter { it.done }.map { s -> val e = c.ex(s.exerciseId); val sec = if (s.seconds > 0) s.seconds else (s.reps * 4).coerceAtLeast(20); sec to (e?.met ?: if (e?.isCardio == true) 6f else if (e?.muscles.orEmpty().any { it in setOf("quads", "glutes", "hamstrings") }) 6f else 5f) }
        val busy = work.sumOf { it.first }; return (work.sumOf { (s, m) -> (m * 3.5 * kg / 200 * s / 60) } + 2.3 * 3.5 * kg / 200 * (totalSeconds - busy).coerceAtLeast(0) / 60).toInt()
    }
    /** Energy from heart rate for one minute (Keytel 2005, average of the formulas for men and women). It is an estimate. */
    fun kcalPerMinute(bpm: Int, kg: Float, age: Int): Float { val m = (-55.0969 + .6309 * bpm + .1988 * kg + .2017 * age) / 4.184; val w = (-20.4022 + .4472 * bpm - .1263 * kg + .074 * age) / 4.184; return ((m + w) / 2).coerceAtLeast(1.0).toFloat() }
    /** 0 = very light, 1 = warm-up, 2 = fat burning, 3 = endurance, 4 = hard, 5 = maximum. */
    fun heartZone(age: Int, bpm: Int): Int { val p = bpm * 100 / maxHeartRate(age); return when { p < 50 -> 0; p < 60 -> 1; p < 70 -> 2; p < 80 -> 3; p < 90 -> 4; else -> 5 } }
    fun maxHeartRate(age: Int) = (208 - .7 * age).toInt()
    fun zone(age: Int, low: Int, high: Int): IntRange { val m = maxHeartRate(age); return m * low / 100..m * high / 100 }
}
