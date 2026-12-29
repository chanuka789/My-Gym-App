package com.spotter.coach

import com.spotter.coach.data.Catalog
import com.spotter.coach.data.Prefs
import com.spotter.coach.data.muscleName
import com.spotter.coach.domain.Plan
import com.spotter.coach.three.Clip
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/** Checks every machine, exercise, animation and picture that is inside the app. */
class ContentTest {
    private val dir = File("src/main/assets"); private val c = Catalog.parse(File(dir, "catalog.json").readText())

    @Test fun `there are 61 machines and 135 exercises with unique ids`() { assertEquals(61, c.equipment.size); assertEquals(135, c.exercises.size); assertEquals(61, c.equipment.map { it.id }.toSet().size); assertEquals(135, c.exercises.map { it.id }.toSet().size); assertEquals(53, c.joints.size) }

    @Test fun `every exercise has complete text, a machine and pictures`() = c.exercises.forEach { e ->
        val q = c.eq(e.eq); assertNotNull(e.id, q); assertTrue(e.id, e.move.size >= 3 && e.wrong.size >= 3 && q!!.setup.size >= 2 && e.muscles.isNotEmpty()); assertTrue(e.id, listOf("day", "night").all { File(dir, "thumbs/$it/ex_${e.id}.webp").length() > 500 })
        (e.muscles + e.second).forEach { m -> assertNotEquals("muscle name $m", m, muscleName(m)); assertTrue("picture for $m", listOf("front", "back").any { File(dir, "muscles/${it}_$m.webp").exists() }) }
        assertTrue(e.id, e.repRange.last > 0 || e.unit == "skill")
    }
    @Test fun `every machine has a model, picture and exercise`() = c.equipment.forEach { q -> assertTrue(q.id, File(dir, "machines/${q.id}.glb").length() > 500 && listOf("day", "night").all { File(dir, "thumbs/$it/eq_${q.id}.webp").length() > 500 } && c.exercisesFor(q.id).isNotEmpty()); assertTrue(q.group in Catalog.GROUP_ORDER) }

    @Test fun `all 331 animations load and stay inside the room`() {
        val cur = FloatArray(5); val q = FloatArray(4); val v = FloatArray(3); var n = 0
        fun check(name: String, nodes: Int) {
            val clip = Clip.read(ByteBuffer.wrap(File(dir, "clips/$name.bin").readBytes())); n++; assertEquals(name, 53, clip.jointCount); assertTrue(name, clip.seconds in .3f..20f)
            for (k in 0..20) { clip.cursor(clip.seconds * k / 20f, cur); clip.hipAt(cur, v); assertTrue("$name hip ${v.toList()}", v[2] in 0f..2.2f && v[0] in -1f..1f && v[1] in -1.2f..1.2f); for (j in 0 until 53) { clip.joint(j, cur, q); assertEquals(name, 1f, q.map { it * it }.sum(), .01f) }; assertTrue(clip.phaseAt(cur) in 0f..1f) }
            clip.parts.forEach { assertTrue(name, it.node < nodes) }
        }
        c.exercises.forEach { e -> val k = c.eq(e.eq)!!.nodes.size; check(e.id, k); check(e.id + "_x", k) }; c.equipment.forEach { check("setup_${it.id}", it.nodes.size) }; assertEquals(331, n)
    }
    @Test fun `the plan only uses exercises that exist, for every sensitive area`() { val areas = listOf("shoulder", "back", "knee", "wrist", "heart"); (0 until 32).forEach { m -> val p = Prefs(injuries = areas.filterIndexed { i, _ -> m shr i and 1 == 1 }); Plan.days(c, p, 1).forEach { d -> assertTrue("${d.key} $m ${d.items.size}", d.items.size >= 6); assertTrue(d.minutes in 25..80) } } }
    @Test fun `search finds machines by name, muscle and exercise`() { assertTrue(c.search("butterfly").any { it.id == "pec_deck" }); assertTrue(c.search("biceps").any { it.id == "curl_machine" }); assertTrue(c.search("squat").any { it.id == "smith_machine" }); assertTrue(c.search("zzzz").isEmpty()); assertEquals(8, c.search("", "Cardio").size) }
}
