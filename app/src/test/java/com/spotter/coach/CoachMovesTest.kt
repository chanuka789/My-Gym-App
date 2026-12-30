package com.spotter.coach

import com.spotter.coach.three.Clip
import com.spotter.coach.three.Poser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Typical movements that the coach makes himself. They are written to build/coach in the format of the app, so the preview tool can draw them (SPOTTER_WORK/kitout/clips). */
class CoachMovesTest {
    private val moves = mapOf(
        "hip_opener" to """{"position":"stand","seconds":4,"keys":[{"at":0,"arms":{"raise":20,"side":30,"elbow":95},"left_leg":{"raise":0,"side":0,"knee":0}},{"at":0.3,"left_leg":{"raise":80,"side":5,"knee":90}},{"at":0.6,"left_leg":{"raise":70,"side":45,"knee":90}},{"at":0.85,"left_leg":{"raise":5,"side":8,"knee":10}}]}""",
        "squat_reach" to """{"position":"stand","seconds":4,"keys":[{"at":0},{"at":0.5,"body":{"lean":30},"legs":{"front":95,"knee":100},"arms":{"front":150,"elbow":5}}]}""",
        "side_bend" to """{"position":"stand","seconds":4,"keys":[{"at":0,"body":{"side":25},"left_arm":{"out":160,"elbow":20}},{"at":0.5,"body":{"side":-25},"right_arm":{"out":160,"elbow":20}}]}""",
        "toe_touch" to """{"position":"stand","seconds":4,"keys":[{"at":0},{"at":0.5,"body":{"lean":75,"bend":30},"arms":{"front":90,"elbow":5}}]}""",
        "knee_to_chest" to """{"position":"lie_back","seconds":4,"keys":[{"at":0},{"at":0.5,"left_leg":{"front":110,"knee":110},"arms":{"front":60,"elbow":60}}]}""",
        "seated_twist" to """{"position":"sit","seat":0.45,"seconds":4,"keys":[{"at":0,"body":{"twist":35},"arms":{"front":40,"elbow":90}},{"at":0.5,"body":{"twist":-35},"arms":{"front":40,"elbow":90}}]}""")

    @Test fun `movements of the coach can be made and drawn`() {
        val rig = File("src/main/assets/rig.json").readText(); val poser = Poser.read(rig); val dir = File("../build/coach").apply { mkdirs() }; val cur = FloatArray(5); val q = FloatArray(4); val v = FloatArray(3)
        for ((name, text) in moves) {
            val m = poser.make(Json.parseToJsonElement(text).jsonObject) { null }; val c = m.clip; val n = c.keys; val b = ByteBuffer.allocate(4_000_000).order(ByteOrder.LITTLE_ENDIAN); b.putShort(n.toShort()).putFloat(c.seconds)
            repeat(n) { b.put((c.phase[it] * 255).toInt().toByte()) }; repeat(n) { b.put(c.breath[it]) }; b.put(c.jointCount.toByte())
            for (j in 0 until c.jointCount) { b.put(1); for (k in 0 until n) { c.cursor((k + .001f) * c.seconds / n, cur); c.joint(j, cur, q); assertTrue(name, q.all(Float::isFinite)); q.forEach { b.putShort((it * 32767).toInt().toShort()) } } }
            for (k in 0 until n) { c.cursor((k + .001f) * c.seconds / n, cur); c.hipAt(cur, v); assertTrue(name, v.all(Float::isFinite)); v.forEach { b.putFloat(it) } }; b.put(0); val bytes = b.array().copyOf(b.position()); File(dir, "coach_$name.bin").writeBytes(bytes); assertTrue(name, Clip.read(ByteBuffer.wrap(bytes)).keys == n)
        }
    }
}
