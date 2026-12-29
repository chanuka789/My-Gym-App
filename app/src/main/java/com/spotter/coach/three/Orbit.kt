package com.spotter.coach.three

import kotlin.math.*

/** Camera that circles the exercise. Also used to place number labels on machine parts. */
class Orbit {
    var cx = 0f; var cy = .9f; var cz = 0f; var yaw = -35f; var pitch = 11f; var dist = 4.5f
    private var ty = yaw; private var tp = pitch; private var td = dist; private var baseDist = dist; private var gx = 0f; private var gy = .9f; private var gz = 0f

    fun frame(lo: List<Float>, hi: List<Float>, aspect: Float, zoom: Float, yaw: Float, instant: Boolean) {
        gx = (lo[0] + hi[0]) / 2; gy = (lo[1] + hi[1]) / 2; gz = (lo[2] + hi[2]) / 2
        val h = max(hi[1] - lo[1], hypot(hi[0] - lo[0], hi[2] - lo[2]) * .86f / aspect)
        baseDist = (h * .5f / tan(Math.toRadians(FOV / 2).toFloat()) + .55f) / zoom; td = baseDist; ty = near(yaw); tp = 11f
        if (instant) { this.yaw = ty; pitch = tp; dist = td; cx = gx; cy = gy; cz = gz }
    }
    private fun near(a: Float): Float { var b = a; while (b - yaw > 180) b -= 360; while (b - yaw < -180) b += 360; return b }
    fun look(angle: Float) { ty = near(angle); tp = 8f; td = baseDist }
    fun drag(dx: Float, dy: Float) { ty -= dx * .35f; tp = (tp + dy * .25f).coerceIn(-2f, 75f); yaw = ty; pitch = tp }
    fun pinch(f: Float) { td = (td / f).coerceIn(baseDist * .38f, baseDist * 1.5f); dist = td }
    fun step(dt: Float) { val k = 1 - exp(-dt * 7f); yaw += (ty - yaw) * k; pitch += (tp - pitch) * k; dist += (td - dist) * k; cx += (gx - cx) * k; cy += (gy - cy) * k; cz += (gz - cz) * k }

    val eye: FloatArray get() { val a = Math.toRadians(yaw.toDouble()); val b = Math.toRadians(pitch.toDouble()); return floatArrayOf((cx + dist * sin(a) * cos(b)).toFloat(), max(.06f, (cy + dist * sin(b)).toFloat()), (cz + dist * cos(a) * cos(b)).toFloat()) }

    /** World point to screen (0..1), or null when it is behind the camera. */
    fun project(p: List<Float>, aspect: Float): Pair<Float, Float>? {
        val e = eye; var fx = cx - e[0]; var fy = cy - e[1]; var fz = cz - e[2]; var l = sqrt(fx * fx + fy * fy + fz * fz); fx /= l; fy /= l; fz /= l
        var rx = -fz; var rz = fx; l = hypot(rx, rz); rx /= l; rz /= l
        val ux = -rz * fy; val uy = rz * fx - rx * fz; val uz = rx * fy
        val dx = p[0] - e[0]; val dy = p[1] - e[1]; val dz = p[2] - e[2]; val d = dx * fx + dy * fy + dz * fz; if (d < .1f) return null
        val t = tan(Math.toRadians(FOV / 2)).toFloat(); return (.5f + (dx * rx + dz * rz) / (d * t * aspect) / 2) to (.5f - (dx * ux + dy * uy + dz * uz) / (d * t) / 2)
    }
    companion object { const val FOV = 28.0 }
}
