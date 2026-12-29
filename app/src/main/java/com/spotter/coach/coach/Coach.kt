package com.spotter.coach.coach

import com.spotter.coach.data.*
import com.spotter.coach.domain.Plan
import com.spotter.coach.domain.Progress
import com.spotter.coach.health.HealthDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Builds what the coach knows, and turns its answers into links to the guide. */
object Coach {
    data class Parsed(val text: String, val exercises: List<String>, val machines: List<String>)
    private val tag = Regex("\\[\\[(exercise|machine):([a-z0-9_]+)]]")

    /** Removes the hidden link marks and keeps only links that exist in the guide. */
    fun parse(raw: String, c: Catalog): Parsed {
        val ex = LinkedHashSet<String>(); val eq = LinkedHashSet<String>()
        tag.findAll(raw).forEach { m -> if (m.groupValues[1] == "exercise") c.ex(m.groupValues[2])?.let { ex += it.id } else c.eq(m.groupValues[2])?.let { eq += it.id } }
        val open = raw.lastIndexOf("[["); val clean = if (open >= 0 && raw.indexOf("]]", open) < 0) raw.substring(0, open) else raw
        return Parsed(clean.replace(tag, "").replace("**", "").replace(Regex("(?m)^#+\\s*"), "").replace(Regex("[ \\t]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim(), ex.take(4).toList(), eq.take(3).toList())
    }

    fun system(c: Catalog, p: Prefs, sessions: List<Session>, sets: List<SetEntry>, weightKg: Float?, health: HealthDay?, today: LocalDate = LocalDate.now()): String = buildString {
        appendLine("You are Spotter, a calm and friendly gym coach inside a private phone app. The user is a gym beginner.")
        appendLine("Rules:")
        appendLine("- Write simple, clear English (B2 level). Short sentences. Start with the direct answer. Use at most 130 words unless the user asks for more. No tables, no headings, no bold.")
        appendLine("- The app has its own checked guide with 3D animations. When you mention an exercise or machine from the lists below, add its link mark at the end of your answer: [[exercise:ID]] or [[machine:ID]]. Use only IDs from the lists. Use at most 3.")
        appendLine("- When the user sends a photo of gym equipment: name it, say what it trains, and add [[machine:ID]]. If you are not sure, say so and add up to 3 possible machines. If it is not in the list, say that and describe how to use it safely.")
        appendLine("- Suggest light weights first. Never recommend drugs, extreme diets or training through sharp pain.")
        appendLine("- For chest pain, fainting, strong breathlessness or a serious injury: tell the user to stop and get medical help now. You are not a doctor.")
        appendLine("- If you don't know something, say so.")
        appendLine("Today is $today.")
        if (p.shareProfile) {
            appendLine("User: goal ${goalName(p.goal)}, age ${p.age}, height ${p.heightCm} cm" + (weightKg?.let { ", weight ${"%.1f".format(it)} kg" } ?: "") + ", trains on ${p.days.size} days a week, week ${Plan.week(p, today)} of the beginner plan." + if (p.injuries.isNotEmpty()) " Sensitive areas: ${p.injuries.joinToString()}." else "")
        }
        if (p.shareWorkouts) {
            Plan.days(c, p).forEach { d -> appendLine("Plan ${d.key}: " + d.items.joinToString { it.exercise.id }) }
            val zone = ZoneId.systemDefault()
            if (sessions.isEmpty()) appendLine("No finished workouts yet.")
            sessions.take(6).forEach { s ->
                val mine = sets.filter { it.sessionId == s.id }.groupBy { it.exerciseId }
                appendLine("Workout ${Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate()} (${s.title}): " + mine.entries.joinToString("; ") { (id, l) -> "$id " + l.joinToString(",") { e -> if (e.seconds > 0) "${e.seconds}s" else "${trim(e.weightKg)}kg x${e.reps}" } })
            }
        }
        if (p.shareHealth && health != null) {
            appendLine("Watch data: steps today ${health.steps}, resting heart rate ${health.restingHr ?: "unknown"}, HRV ${health.hrvMs ?: "unknown"} ms, sleep last night ${health.sleepMin / 60}h ${health.sleepMin % 60}m, blood oxygen ${health.spo2 ?: "unknown"}%, VO2max ${health.vo2max ?: "unknown"}. Sleep last 7 days in minutes: ${health.week.joinToString { it.sleepMin.toString() }}. Estimated maximum heart rate ${Progress.maxHeartRate(p.age)}.")
            health.workouts.take(5).forEach { appendLine("Watch workout ${it.start.atZone(ZoneId.systemDefault()).toLocalDate()}: ${it.title}, ${it.minutes} min, average heart rate ${it.avgHr ?: "unknown"}, maximum ${it.maxHr ?: "unknown"}.") }
        }
        appendLine("Machines (ID = name):"); appendLine(c.equipment.joinToString("; ") { "${it.id} = ${it.name}" })
        appendLine("Exercises (ID = name, machine ID):"); append(c.exercises.joinToString("; ") { "${it.id} = ${it.name}, ${it.eq}" })
    }
    fun goalName(g: String) = when (g) { "muscle" -> "build muscle"; "strength" -> "get stronger"; "fat" -> "lose fat"; else -> "be healthier" }
    fun trim(f: Float) = if (f % 1f == 0f) f.toInt().toString() else "%.1f".format(java.util.Locale.US, f)
}
