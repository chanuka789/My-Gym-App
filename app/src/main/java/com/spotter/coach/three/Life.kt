package com.spotter.coach.three

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * How the clothes fold in every body position. tools/person/drape.py simulated the clothes in hundreds of exercise positions.
 * This rule blends the closest ones, so the shirt and the shorts fold correctly in every moment of every movement.
 */
class Cloth(private val nj: Int, private val joints: IntArray, private val frames: FloatArray, private val parts: List<Part>) {
    class Part(val n: Int, val f: Int, val k: Int, val width: Float, val scale: FloatArray, val centers: FloatArray, val rule: FloatArray) { val out = FloatArray(k) }
    private val x = FloatArray(nj * 3 + 6); private val q = FloatArray(4); private val r = FloatArray(4); private val y = FloatArray(x.size)
    val tee get() = parts[0].k; val shorts get() = parts[1].k
    private fun mul(a: FloatArray, ao: Int, b: FloatArray, bo: Int, out: FloatArray) { val (ax, ay, az, aw) = listOf(a[ao], a[ao + 1], a[ao + 2], a[ao + 3]); val bx = b[bo]; val by = b[bo + 1]; val bz = b[bo + 2]; val bw = b[bo + 3]; out[0] = aw * bx + ax * bw + ay * bz - az * by; out[1] = aw * by - ax * bz + ay * bw + az * bx; out[2] = aw * bz + ax * by - ay * bx + az * bw; out[3] = aw * bw - ax * bx - ay * by - az * bz }
    /** [joint] gives the turn of a joint as in the clip. The first joints describe the position, the last ones tell which way is down for the hips and for the chest. */
    fun update(joint: (Int, FloatArray) -> Unit, tee: FloatArray, shorts: FloatArray) {
        var dx = 0f; var dy = -1f; var dz = 0f; var k = 0
        for (i in joints.indices) {
            joint(joints[i], q); mul(frames, i * 8, q, 0, r); mul(r, 0, frames, i * 8 + 4, q)
            if (i < nj) { val s = if (q[3] < 0) -1f else 1f; val w = min(1f, q[3] * s); val a = 2 * acos(w) / sqrt(max(1e-12f, 1 - w * w)) * s; x[k++] = q[0] * a; x[k++] = q[1] * a; x[k++] = q[2] * a }
            else { val ax = -q[0]; val ay = -q[1]; val az = -q[2]; val w = q[3]; val tx = 2 * (ay * dz - az * dy); val ty = 2 * (az * dx - ax * dz); val tz = 2 * (ax * dy - ay * dx); val nx = dx + w * tx + ay * tz - az * ty; val ny = dy + w * ty + az * tx - ax * tz; val nz = dz + w * tz + ax * ty - ay * tx; dx = nx; dy = ny; dz = nz; if (i == nj || i == joints.size - 1) { x[k++] = dx; x[k++] = dy; x[k++] = dz } }
        }
        for ((c, p) in parts.withIndex()) {
            for (i in 0 until p.f) y[i] = x[i] * p.scale[i]; p.out.fill(0f)
            for (i in 0 until p.n) { var d = 0f; val o = i * p.f; for (j in 0 until p.f) { val e = y[j] - p.centers[o + j]; d += e * e }; val w = exp(-d * p.width); if (w > 1e-5f) for (j in 0 until p.k) p.out[j] += w * p.rule[i * p.k + j] }
            for (j in p.out.indices) p.out[j] = calm(p.out[j]); p.out.copyInto(if (c == 0) tee else shorts)
        }
    }
    companion object {
        /** Unusual positions must not pull the fabric too far: large values are softly limited to 3.7. */
        fun calm(v: Float): Float { val a = kotlin.math.abs(v); return if (a <= 2.5f) v else (2.5f + 1.2f * kotlin.math.tanh((a - 2.5f) / 1.2f)) * kotlin.math.sign(v) }
        fun read(b: ByteBuffer): Cloth {
            b.order(ByteOrder.LITTLE_ENDIAN); val nj = b.int; val nc = b.int; val ng = b.int; val idx = IntArray(nj + nc) { b.int }; val fr = FloatArray((nj + nc) * 8) { b.float }
            return Cloth(nj, idx, fr, List(ng) { val n = b.int; val f = b.int; val k = b.int; val w = b.float; Part(n, f, k, w, FloatArray(f) { b.float }, FloatArray(n * f) { b.float }, FloatArray(n * k) { b.float }) })
        }
    }
}

/** The small things that make a person look alive: blinking, eyes that move, breathing and effort in the face. */
class Life(seed: Int = 7) {
    private val random = Random(seed); private var next = 1.6f; private var blinkAt = -1f; private var glance = .5f; private var tx = 0f; private var ty = 0f; private var clock = 0f
    /** 0 = wide open, 1 = closed. Relaxed lids are never completely open. */
    var blink = LID; private set
    /** Air in the chest, 0..1. */
    var air = .4f; private set
    var mouth = 0f; private set
    var effort = 0f; private set
    /** Turn of the eyes in radians: right/left and up/down. */
    var eyeX = 0f; private set
    var eyeY = 0f; private set
    /** Tiny movements of the head that nobody can stop. */
    var headX = 0f; private set
    var headY = 0f; private set

    /** [breath] 0 = out, 1 = in, 2 = steady. [work] 0..1 = how hard this moment is. */
    fun step(dt: Float, breath: Int, work: Float) {
        clock += dt; next -= dt; glance -= dt
        if (next <= 0 && blinkAt < 0) { blinkAt = 0f; next = 1.8f + random.nextFloat() * 4.2f }
        if (blinkAt >= 0) { blinkAt += dt; val u = blinkAt / .19f; blink = LID + (1 - LID) * if (u >= 1) 0f else if (u < .35f) smooth(u / .35f) else 1 - smooth((u - .35f) / .65f); if (u >= 1) blinkAt = -1f }
        if (glance <= 0) { glance = .5f + random.nextFloat() * 2.4f; tx = (random.nextFloat() - .5f) * .20f; ty = .055f + (random.nextFloat() - .5f) * .09f }
        val e = 1 - exp(-dt * 38f); eyeX += (tx - eyeX) * e; eyeY += (ty - eyeY) * e // eyes jump, they do not glide
        val goal = when (breath) { 0 -> 0f; 1 -> 1f; else -> .5f + .5f * sin(clock * 2.1f) }; air += (goal - air) * (1 - exp(-dt * if (breath == 0) 2.6f else 1.9f))
        mouth += ((if (breath == 0) .18f + .34f * work else .05f) - mouth) * (1 - exp(-dt * 6f)); effort += (work - effort) * (1 - exp(-dt * 3.2f))
        headX = .006f * sin(clock * .83f) + .004f * sin(clock * 1.9f + 1f); headY = .008f * sin(clock * .61f + 2f) + .004f * sin(clock * 1.37f)
    }
    private fun smooth(u: Float) = u * u * (3 - 2 * u)
    private companion object { const val LID = .15f }
}
