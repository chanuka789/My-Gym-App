package com.spotter.coach.three

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/** One movement loop: a rotation for every joint, the hip position, and moving machine parts. Made by tools/animation. */
class Clip(val keys: Int, val seconds: Float, val phase: FloatArray, val breath: ByteArray, private val joints: Array<FloatArray>, private val hip: FloatArray, val parts: List<Part>) {
    class Part(val node: Int, val t: FloatArray, val q: FloatArray, val s: FloatArray)
    val jointCount get() = joints.size

    /** Position in the loop: first key, next key, the mix between them, and the keys before and after for a smooth curve. */
    fun cursor(time: Float, out: FloatArray) { val u = ((time / seconds) % 1f + 1f) % 1f * keys; val i = floor(u).toInt().coerceIn(0, keys - 1); out[0] = i.toFloat(); out[1] = ((i + 1) % keys).toFloat(); out[2] = u - i; out[3] = ((i - 1 + keys) % keys).toFloat(); out[4] = ((i + 2) % keys).toFloat() }
    fun phaseAt(c: FloatArray) = phase[c[0].toInt()] * (1 - c[2]) + phase[c[1].toInt()] * c[2]
    fun breathAt(c: FloatArray) = breath[c[0].toInt()].toInt()
    fun joint(i: Int, c: FloatArray, q: FloatArray) = mixQuat(joints[i], c, q)
    fun hipAt(c: FloatArray, v: FloatArray) = mixVec(hip, 3, c, v, false)

    companion object {
        /** A movement that was made on the phone, see Poser. */
        fun of(seconds: Float, phase: FloatArray, breath: ByteArray, joints: Array<FloatArray>, hip: FloatArray, parts: List<Part>) = Clip(phase.size, seconds, phase, breath, joints, hip, parts)
        fun read(b: ByteBuffer): Clip {
            b.order(ByteOrder.LITTLE_ENDIAN); val n = b.short.toInt(); val sec = b.float
            val phase = FloatArray(n) { (b.get().toInt() and 255) / 255f }; val br = ByteArray(n).also { b.get(it) }
            fun q(k: Int) = FloatArray(k * 4) { b.short / 32767f }
            fun v(k: Int) = FloatArray(k * 3) { b.float }
            val joints = Array(b.get().toInt() and 255) { q(if (b.get().toInt() != 0) n else 1) }; val hip = v(n)
            val parts = List(b.get().toInt() and 255) { val node = b.get().toInt() and 255; val f = b.get().toInt(); Part(node, v(if (f and 1 != 0) n else 1), q(if (f and 2 != 0) n else 1), v(if (f and 4 != 0) n else 1)) }
            require(!b.hasRemaining()) { "Clip has unread bytes" }
            return Clip(n, sec, phase, br, joints, hip, parts)
        }
        /** Weights of a curve that passes through all keys without corners (Catmull-Rom). */
        private inline fun curve(f: Float, use: (Float, Float, Float, Float) -> Unit) { val f2 = f * f; val f3 = f2 * f; use(-.5f * f3 + f2 - .5f * f, 1.5f * f3 - 2.5f * f2 + 1f, -1.5f * f3 + 2f * f2 + .5f * f, .5f * f3 - .5f * f2) }
        /** Large jumps, such as a belt line starting again, are not blended. */
        fun mixVec(a: FloatArray, w: Int, c: FloatArray, out: FloatArray, jumps: Boolean = true) {
            if (a.size == w) { for (k in 0 until w) out[k] = a[k]; return }
            val h = c[3].toInt() * w; val i = c[0].toInt() * w; val j = c[1].toInt() * w; val l = c[4].toInt() * w; val f = c[2]
            if (jumps) for (k in 0 until w) { if (abs(a[j + k] - a[i + k]) > .145f) { for (n in 0 until w) out[n] = a[i + n]; return }; if (abs(a[i + k] - a[h + k]) > .145f || abs(a[l + k] - a[j + k]) > .145f) { for (n in 0 until w) out[n] = a[i + n] * (1 - f) + a[j + n] * f; return } }
            curve(f) { x, y, z, t -> for (k in 0 until w) out[k] = a[h + k] * x + a[i + k] * y + a[j + k] * z + a[l + k] * t }
        }
        fun mixQuat(a: FloatArray, c: FloatArray, out: FloatArray) {
            if (a.size == 4) { for (k in 0..3) out[k] = a[k]; return }
            val h = c[3].toInt() * 4; val i = c[0].toInt() * 4; val j = c[1].toInt() * 4; val l = c[4].toInt() * 4; var dh = 0f; var dj = 0f; for (k in 0..3) { dh += a[i + k] * a[h + k]; dj += a[i + k] * a[j + k] }
            val sh = if (dh < 0) -1f else 1f; val sj = if (dj < 0) -1f else 1f; var dl = 0f; for (k in 0..3) dl += a[j + k] * sj * a[l + k]; val sl = if (dl < 0) -1f else 1f; var n = 0f
            curve(c[2]) { x, y, z, t -> for (k in 0..3) { out[k] = a[h + k] * sh * x + a[i + k] * y + a[j + k] * sj * z + a[l + k] * sl * t; n += out[k] * out[k] } }
            n = 1f / sqrt(n); for (k in 0..3) out[k] *= n
        }
        /** Column-major matrix from translation, rotation and scale. */
        fun matrix(t: FloatArray, q: FloatArray, sx: Float, sy: Float, sz: Float, m: FloatArray) {
            val (x, y, z, w) = q
            m[0] = (1 - 2 * (y * y + z * z)) * sx; m[1] = 2 * (x * y + z * w) * sx; m[2] = 2 * (x * z - y * w) * sx; m[3] = 0f
            m[4] = 2 * (x * y - z * w) * sy; m[5] = (1 - 2 * (x * x + z * z)) * sy; m[6] = 2 * (y * z + x * w) * sy; m[7] = 0f
            m[8] = 2 * (x * z + y * w) * sz; m[9] = 2 * (y * z - x * w) * sz; m[10] = (1 - 2 * (x * x + y * y)) * sz; m[11] = 0f
            m[12] = t[0]; m[13] = t[1]; m[14] = t[2]; m[15] = 1f
        }
    }
}
