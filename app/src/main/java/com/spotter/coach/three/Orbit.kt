package com.spotter.coach.three

import kotlin.math.*

/** Which places in the gym room are filled (walls, racks, other machines). The camera never goes into them. */
class Rooms(private val nx: Int, private val ny: Int, private val nz: Int, private val x0: Float, private val y0: Float, private val z0: Float, private val step: Float, private val bits: ByteArray) {
    private fun full(x: Float, y: Float, z: Float): Boolean {
        val i = floor((x - x0) / step).toInt(); val j = floor((y - y0) / step).toInt(); val k = floor((z - z0) / step).toInt(); if (i !in 0 until nx || j !in 0 until ny || k !in 0 until nz) return true
        val n = (i * ny + j) * nz + k; return bits[n shr 3].toInt() shr (n and 7) and 1 == 1
    }
    /** Free distance from a point in a direction, up to [far]. The first 1.2 m always count as free, because the machine stands there. */
    fun free(cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, dz: Float, far: Float): Float { var d = 1.2f; while (d < far) { if (full(cx + dx * d, cy + dy * d, cz + dz * d)) return max(1.2f, d - .12f); d += .08f }; return far }
    companion object {
        fun read(b: java.nio.ByteBuffer): Rooms { b.order(java.nio.ByteOrder.LITTLE_ENDIAN); val n = IntArray(3) { b.short.toInt() }; val f = FloatArray(4) { b.float }; return Rooms(n[0], n[1], n[2], f[0], f[1], f[2], f[3], ByteArray(b.remaining()).also { b.get(it) }) }
    }
}

/** Camera that circles the exercise. Also used to place number labels on machine parts. */
class Orbit {
    @Volatile var cx = 0f; @Volatile var cy = .9f; @Volatile var cz = 0f; @Volatile var yaw = -35f; @Volatile var pitch = 11f; @Volatile var dist = 4.5f
    private var ty = yaw; private var tp = pitch; private var td = dist; private var baseDist = dist; private var gx = 0f; private var gy = .9f; private var gz = 0f; private var vy = 0f; private var held = false
    @Volatile var rooms: Rooms? = null
    /** Real distance and lens after the walls are respected. Closer to a wall the lens gets wider, so the exercise still fits. */
    @Volatile private var real = dist; @Volatile var fov = FOV.toFloat(); private set

    fun frame(lo: List<Float>, hi: List<Float>, aspect: Float, zoom: Float, yaw: Float, instant: Boolean) {
        gx = (lo[0] + hi[0]) / 2; gy = (lo[1] + hi[1]) / 2; gz = (lo[2] + hi[2]) / 2
        val h = max(hi[1] - lo[1], hypot(hi[0] - lo[0], hi[2] - lo[2]) * .86f / aspect)
        baseDist = (h * .5f / tan(Math.toRadians(FOV / 2).toFloat()) + .55f) / zoom; td = baseDist; ty = near(yaw); tp = 11f; vy = 0f
        if (instant) { this.yaw = ty; pitch = tp; dist = td; cx = gx; cy = gy; cz = gz; walls(1f) }
    }
    private fun near(a: Float): Float { var b = a; while (b - yaw > 180) b -= 360; while (b - yaw < -180) b += 360; return b }
    fun look(angle: Float) { ty = near(angle); tp = 8f; td = baseDist; vy = 0f }
    /** Look closely at one point, for example the hands. */
    fun close(p: List<Float>, size: Float) { gx = p[0]; gy = p[1]; gz = p[2]; td = size / tan(Math.toRadians(FOV / 2).toFloat()); vy = 0f }
    fun drag(dx: Float, dy: Float) { held = true; vy = vy * .6f - dx * .35f * 24f; ty -= dx * .35f; tp = (tp + dy * .25f).coerceIn(-4f, 70f) }
    /** After the finger leaves the glass, the turn runs out softly. */
    fun release() { held = false }
    fun pinch(f: Float) { td = (td / f).coerceIn(baseDist * .22f, baseDist * 1.25f) }
    fun step(dt: Float) {
        if (!held) { ty += vy * dt; vy *= exp(-dt * 4.5f); if (abs(vy) < .5f) vy = 0f } else vy *= exp(-dt * 14f)
        val k = 1 - exp(-dt * if (held) 22f else 9f); val s = 1 - exp(-dt * 7f); yaw += (ty - yaw) * k; pitch += (tp - pitch) * k; dist += (td - dist) * s; cx += (gx - cx) * s; cy += (gy - cy) * s; cz += (gz - cz) * s; walls(dt)
    }
    private fun walls(dt: Float) {
        val a = Math.toRadians(yaw.toDouble()); val b = Math.toRadians(pitch.toDouble()); val free = rooms?.free(cx, cy, cz, (sin(a) * cos(b)).toFloat(), sin(b).toFloat(), (cos(a) * cos(b)).toFloat(), dist) ?: dist
        real = if (free < real) free + (real - free) * exp(-dt * 16f) else real + (min(free, dist) - real) * (1 - exp(-dt * 4f)); if (real > dist) real = dist
        fov = Math.toDegrees(2 * atan(tan(Math.toRadians(FOV / 2)) * (dist / real).toDouble().pow(.85))).toFloat().coerceIn(FOV.toFloat(), 62f)
    }

    val eye: FloatArray get() { val a = Math.toRadians(yaw.toDouble()); val b = Math.toRadians(pitch.toDouble()); return floatArrayOf((cx + real * sin(a) * cos(b)).toFloat(), max(.08f, (cy + real * sin(b)).toFloat()), (cz + real * cos(a) * cos(b)).toFloat()) }

    /** World point to screen (0..1), or null when it is behind the camera. */
    fun project(p: List<Float>, aspect: Float): Pair<Float, Float>? {
        val e = eye; var fx = cx - e[0]; var fy = cy - e[1]; var fz = cz - e[2]; var l = sqrt(fx * fx + fy * fy + fz * fz); fx /= l; fy /= l; fz /= l
        var rx = -fz; var rz = fx; l = hypot(rx, rz); rx /= l; rz /= l
        val ux = -rz * fy; val uy = rz * fx - rx * fz; val uz = rx * fy
        val dx = p[0] - e[0]; val dy = p[1] - e[1]; val dz = p[2] - e[2]; val d = dx * fx + dy * fy + dz * fz; if (d < .1f) return null
        val t = tan(Math.toRadians(fov / 2.0)).toFloat(); return (.5f + (dx * rx + dz * rz) / (d * t * aspect) / 2) to (.5f - (dx * ux + dy * uy + dz * uz) / (d * t) / 2)
    }
    /** True when some part of a flat rectangle can be on the screen. Used for the mirror. */
    fun sees(corners: Array<List<Float>>, aspect: Float): Boolean {
        val e = eye; var fx = cx - e[0]; var fy = cy - e[1]; var fz = cz - e[2]; var l = sqrt(fx * fx + fy * fy + fz * fz); fx /= l; fy /= l; fz /= l; var rx = -fz; var rz = fx; l = hypot(rx, rz); rx /= l; rz /= l; val ux = -rz * fy; val uy = rz * fx - rx * fz; val uz = rx * fy
        val t = tan(Math.toRadians(fov / 2.0)).toFloat(); val out = IntArray(5)
        for (p in corners) { val dx = p[0] - e[0]; val dy = p[1] - e[1]; val dz = p[2] - e[2]; val d = dx * fx + dy * fy + dz * fz; val x = dx * rx + dz * rz; val y = dx * ux + dy * uy + dz * uz; if (d < .1f) out[0]++; if (x > d * t * aspect) out[1]++; if (x < -d * t * aspect) out[2]++; if (y > d * t) out[3]++; if (y < -d * t) out[4]++ }
        return out.none { it == corners.size }
    }
    companion object { const val FOV = 28.0 }
}
