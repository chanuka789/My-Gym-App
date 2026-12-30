package com.spotter.coach.three

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.math.*

/** 3x3 matrices and vectors for the skeleton, row by row. */
private typealias V = DoubleArray
private typealias M = DoubleArray
private fun v(x: Double, y: Double, z: Double): V = doubleArrayOf(x, y, z)
private operator fun V.plus(o: V): V = v(this[0] + o[0], this[1] + o[1], this[2] + o[2])
private operator fun V.minus(o: V): V = v(this[0] - o[0], this[1] - o[1], this[2] - o[2])
private operator fun V.times(k: Double): V = v(this[0] * k, this[1] * k, this[2] * k)
private infix fun V.dot(o: V) = this[0] * o[0] + this[1] * o[1] + this[2] * o[2]
private infix fun V.cross(o: V): V = v(this[1] * o[2] - this[2] * o[1], this[2] * o[0] - this[0] * o[2], this[0] * o[1] - this[1] * o[0])
private fun V.unit(): V { val n = sqrt(this dot this); return if (n > 1e-9) this * (1 / n) else this }
private val EYE: M get() = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
private infix fun M.mm(o: M): M { val r = DoubleArray(9); for (i in 0..2) for (j in 0..2) r[i * 3 + j] = this[i * 3] * o[j] + this[i * 3 + 1] * o[3 + j] + this[i * 3 + 2] * o[6 + j]; return r }
private infix fun M.mv(a: V): V = v(this[0] * a[0] + this[1] * a[1] + this[2] * a[2], this[3] * a[0] + this[4] * a[1] + this[5] * a[2], this[6] * a[0] + this[7] * a[1] + this[8] * a[2])
private fun M.t(): M = doubleArrayOf(this[0], this[3], this[6], this[1], this[4], this[7], this[2], this[5], this[8])
private fun rx(d: Double): M { val c = cos(Math.toRadians(d)); val s = sin(Math.toRadians(d)); return doubleArrayOf(1.0, 0.0, 0.0, 0.0, c, -s, 0.0, s, c) }
private fun ry(d: Double): M { val c = cos(Math.toRadians(d)); val s = sin(Math.toRadians(d)); return doubleArrayOf(c, 0.0, s, 0.0, 1.0, 0.0, -s, 0.0, c) }
private fun rz(d: Double): M { val c = cos(Math.toRadians(d)); val s = sin(Math.toRadians(d)); return doubleArrayOf(c, -s, 0.0, s, c, 0.0, 0.0, 0.0, 1.0) }
private fun turn(axis: V, d: Double): M { val a = axis.unit(); val t = Math.toRadians(d); val s = sin(t); val c = 1 - cos(t); val (x, y, z) = a; return doubleArrayOf(1 - c * (y * y + z * z), c * x * y - s * z, c * x * z + s * y, c * x * y + s * z, 1 - c * (x * x + z * z), c * y * z - s * x, c * x * z - s * y, c * y * z + s * x, 1 - c * (x * x + y * y)) }
private fun columns(a: V, b: V, c: V): M = doubleArrayOf(a[0], b[0], c[0], a[1], b[1], c[1], a[2], b[2], c[2])
private fun frame(u: V, h: V): M { val a = u.unit(); val b = (h - a * (h dot a)).unit(); return columns(a, b, a cross b) }
private fun quat(m: M): FloatArray {
    val t = m[0] + m[4] + m[8]; val q = DoubleArray(4)
    if (t > 0) { val s = sqrt(t + 1) * 2; q[0] = (m[7] - m[5]) / s; q[1] = (m[2] - m[6]) / s; q[2] = (m[3] - m[1]) / s; q[3] = .25 * s }
    else { val i = if (m[0] >= m[4] && m[0] >= m[8]) 0 else if (m[4] >= m[8]) 1 else 2; val j = (i + 1) % 3; val k = (i + 2) % 3; val s = sqrt(max(1e-12, 1 + m[i * 4] - m[j * 4] - m[k * 4])) * 2; q[i] = .25 * s; q[3] = (m[k * 3 + j] - m[j * 3 + k]) / s; q[j] = (m[j * 3 + i] + m[i * 3 + j]) / s; q[k] = (m[k * 3 + i] + m[i * 3 + k]) / s }
    val n = sqrt(q.sumOf { it * it }); return FloatArray(4) { (q[it] / n).toFloat() }
}

/** The skeleton of the person, made by tools/animation. */
@Serializable
class RigFile(val names: List<String>, val parent: List<Int>, val order: List<Int>, val rest: List<List<Double>>, val base: List<Double>, val k0: Map<String, List<Double>>, val n0: Map<String, List<Double>>, val toe0: Map<String, List<Double>>, val hand: Map<String, Hand>, val kd: Double) { @Serializable class Hand(val k: Double, val n: Double, val R: Map<String, List<List<Double>>>) }

/**
 * Turns simple angles into a movement of the 3D person. The coach writes the angles ("left arm 90 degrees to the front, elbow 45"),
 * this class keeps them inside the normal range of the body, puts the feet on the floor and makes smooth human movement between them.
 */
class Poser(private val rig: RigFile) {
    data class Limb(val front: Double = 0.0, val out: Double = 6.0, val turn: Double = 0.0, val bend: Double = 4.0, val palm: String = "in", val foot: String = "")
    data class Pose(val lean: Double = 0.0, val side: Double = 0.0, val turn: Double = 0.0, val bend: Double = 0.0, val twist: Double = 0.0, val nod: Double = 0.0, val look: Double = 0.0, val armL: Limb = Limb(), val armR: Limb = Limb(), val legL: Limb = Limb(0.0, 5.0), val legR: Limb = Limb(0.0, 5.0))
    class Made(val clip: Clip, val equipment: String, val lo: List<Float>, val hi: List<Float>, val fixes: Int)

    private val at = rig.names.withIndex().associate { (i, n) -> n to i }
    private val restR = rig.rest.map { m -> DoubleArray(9) { m[it / 3 * 4 + it % 3] }.let { r -> for (c in 0..2) { val l = sqrt(r[c] * r[c] + r[3 + c] * r[3 + c] + r[6 + c] * r[6 + c]); r[c] /= l; r[3 + c] /= l; r[6 + c] /= l }; r } }
    private val p0 = rig.rest.map { v(it[3], it[7], it[11]) }; private val baseR = DoubleArray(9) { rig.base[it / 3 * 4 + it % 3] }; private val baseT = v(rig.base[3], rig.base[7], rig.base[11])
    private fun p(n: String) = p0[at.getValue(n)]
    private val hips = (p("thigh_l") + p("thigh_r")) * .5; private val sole = .0845; private val ballH = p("ball_l")[1] - (p("foot_l")[1] - sole)
    private val x = v(1.0, 0.0, 0.0); private val y = v(0.0, 1.0, 0.0); private val z = v(0.0, 0.0, 1.0); private val down = v(0.0, -1.0, 0.0)

    private inner class Body { val r = arrayOfNulls<M>(rig.names.size); val t = arrayOfNulls<V>(rig.names.size); val grip = HashMap<String, Pair<V, M>>()
        operator fun get(n: String): M = r[at.getValue(n)]!!; fun pos(n: String): V = t[at.getValue(n)]!!
        fun set(n: String, m: M) { r[at.getValue(n)] = m }
        /** Places a joint at the end of its parent bone. */
        fun put(n: String): V { val i = at.getValue(n); val k = rig.parent[i]; val q = t[k]!! + (r[k]!! mv (p0[i] - p0[k])); t[i] = q; return q } }

    private fun solve(o: Pose, position: String, held: Boolean): Body {
        val b = Body(); val lie = when (position) { "lie_back" -> rx(-90.0); "lie_front" -> rx(90.0); "lie_left" -> rz(90.0); "lie_right" -> rz(-90.0); else -> EYE }
        val rp = ry(o.turn) mm lie mm rx(o.lean) mm rz(o.side); b.set("Root", EYE); b.t[at.getValue("Root")] = p("Root"); b.set("pelvis", rp); b.t[at.getValue("pelvis")] = v(0.0, .93, 0.0) + (rp mv (p("pelvis") - hips))
        listOf("spine_01" to .25, "spine_02" to .6, "spine_03" to 1.0).forEach { (n, w) -> b.put(n); b.set(n, rp mm ry(o.twist * w) mm rx(o.bend * w)) }
        val c = b["spine_03"]; b.put("neck_01"); b.set("neck_01", c mm ry(o.look * .45) mm rx(o.nod * .5)); b.put("head"); b.set("head", c mm ry(o.look) mm rx(o.nod))
        for ((a, sg, arm) in listOf(Triple("l", 1.0, o.armL), Triple("r", -1.0, o.armR))) {
            val m = c mm rx(-arm.front) mm rz(sg * arm.out) mm ry(sg * arm.turn); val u = m mv down; val f = m mm rx(-arm.bend) mv down; val h = (m mv x) * -1.0
            val up = u dot (c mv y); val fw = u dot (c mv z); b.put("clavicle_$a"); b.set("clavicle_$a", c mm rz(sg * 22 * max(0.0, up + .15)) mm ry(-sg * (12 * max(0.0, fw) - 8 * max(0.0, -fw)))); b.put("upperarm_$a")
            val u0 = (p("lowerarm_$a") - p("upperarm_$a")).unit(); val f0 = (p("hand_$a") - p("lowerarm_$a")).unit(); val h0 = u0 cross f0
            val body = c; val n = when (arm.palm) { "up" -> y; "down" -> y * -1.0; "front" -> body mv z; "back" -> (body mv z) * -1.0; "out" -> (body mv x) * sg; else -> (m mv x) * -sg }
            val k = f.unit(); var pn = n - k * (n dot k); if (sqrt(pn dot pn) < .15) { val alt = (m mv x) * -sg; pn = alt - k * (alt dot k) }; pn = pn.unit(); val k0 = rig.k0.getValue(a).toDoubleArray(); val n0 = rig.n0.getValue(a).toDoubleArray()
            val hand = frame(k, pn) mm frame(k0, n0).t(); val rb = frame(f, h) mm frame(f0, h0).t(); val q0 = (n0 - f0 * (n0 dot f0)).unit(); val w1 = rb mv q0; var w2 = hand mv q0; w2 = (w2 - k * (w2 dot k)).unit(); val tau = Math.toDegrees(atan2((w1 cross w2) dot k, w1 dot w2)).coerceIn(-110.0, 110.0)
            b.set("upperarm_$a", turn(u, tau * .12) mm frame(u, h) mm frame(u0, h0).t()); b.set("lowerarm_$a", turn(f, tau * .62) mm rb); b.put("lowerarm_$a"); b.put("hand_$a"); b.set("hand_$a", hand); val g = rig.hand.getValue("fist")
            for (finger in listOf("index", "middle", "ring", "pinky", "thumb")) { var sum = 0.0; val soft = if (finger == "thumb") doubleArrayOf(8.0, 12.0, 14.0) else doubleArrayOf(20.0, 25.0, 15.0); val ax = k cross pn
                for (j in 0..2) { val q = "${finger}_0${j + 1}_$a"; b.put(q); if (held) { var w = g.R.getValue(finger)[j].toDoubleArray(); if (sg < 0) w = DoubleArray(9) { w[it] * if ((it / 3 == 0) != (it % 3 == 0)) -1 else 1 }; b.set(q, hand mm w) } else { sum = if (finger == "thumb") soft[j] else sum + soft[j]; b.set(q, turn(ax, sum) mm hand) } } }
            val th = (pn cross k) * sg; b.grip[a] = (b.pos("hand_$a") + k * (rig.kd * g.k) + pn * g.n) to run { val gx = th * sg; columns(gx, k cross gx, k) }
        }
        for ((a, sg, leg) in listOf(Triple("l", 1.0, o.legL), Triple("r", -1.0, o.legR))) {
            val m = rp mm rx(-leg.front) mm rz(sg * leg.out) mm ry(sg * leg.turn); val t = m mv down; val s = m mm rx(leg.bend); val c1 = s mv down; val h = m mv x; b.put("thigh_$a"); val t0 = (p("calf_$a") - p("thigh_$a")).unit(); val c0 = (p("foot_$a") - p("calf_$a")).unit(); val h0 = z cross t0
            b.set("thigh_$a", frame(t, h) mm frame(t0, h0).t()); b.set("calf_$a", frame(c1, h) mm frame(c0, h0).t()); b.put("calf_$a"); b.put("foot_$a"); val flat = leg.foot == "flat" || leg.foot.isEmpty() && position in listOf("stand", "sit")
            val up = if (flat) y else if (leg.foot == "pointed") s mm rx(45.0) mv y else s mv y; var toe = if (flat) (ry(o.turn + sg * leg.out.coerceIn(0.0, 40.0) * .8) mv z) else if (leg.foot == "pointed") s mm rx(45.0) mv z else s mv z; toe = (toe - up * (toe dot up)).unit()
            val foot = frame(toe, up) mm frame(rig.toe0.getValue(a).toDoubleArray(), y).t(); b.set("foot_$a", foot); b.put("ball_$a"); b.set("ball_$a", foot)
        }
        return b
    }
    /** Moves the whole body up or down until it stands, sits, lies or hangs correctly. */
    private fun ground(b: Body, position: String, seat: Double): Double {
        if (position == "hang") return 2.15 - max(b.grip.getValue("l").first[1], b.grip.getValue("r").first[1]); if (position == "sit") return seat + .115 - b.pos("pelvis")[1]
        var low = 9.0; for (a in listOf("l", "r")) { val up = b["foot_$a"] mv y; low = minOf(low, b.pos("foot_$a")[1] - up[1] * sole, b.pos("ball_$a")[1] - up[1] * ballH); low = minOf(low, b.pos("calf_$a")[1] - .058, b.pos("hand_$a")[1] - .030, b.pos("lowerarm_$a")[1] - .042) }
        low = minOf(low, b.pos("pelvis")[1] - .125, b.pos("spine_03")[1] - .125, (b.pos("head") + (b["head"] mv v(0.0, .09, 0.02)))[1] - .105); return -low
    }

    /** Reads the description that the coach wrote. Unknown words are ignored, wild numbers are limited to what a body can do. */
    fun make(o: JsonObject, extra: (String) -> Clip?): Made {
        var fixes = 0; fun lim(v: Double, a: Double, b: Double): Double { val r = v.coerceIn(a, b); if (abs(r - v) > .5) fixes++; return r }
        fun JsonObject.n(k: String, or: Double) = (this[k] as? JsonPrimitive)?.doubleOrNull ?: or
        fun JsonObject.s(k: String, or: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: or
        fun JsonObject.o(k: String) = this[k] as? JsonObject
        fun arm(l: Limb, j: JsonObject?) = if (j == null) l else Limb(lim(j.n("front", l.front), -60.0, 185.0), lim(j.n("out", l.out), -45.0, 180.0), lim(j.n("turn", l.turn), -90.0, 100.0), lim(j.n("elbow", l.bend), 0.0, 150.0), j.s("palm", l.palm))
        fun leg(l: Limb, j: JsonObject?) = if (j == null) l else Limb(lim(j.n("front", l.front), -30.0, 130.0), lim(j.n("out", l.out), -25.0, 80.0), lim(j.n("turn", l.turn), -40.0, 60.0), lim(j.n("knee", l.bend), 0.0, 150.0), "", j.s("foot", l.foot))
        val position = o.s("position", "stand"); val hold = o.s("hold", "none"); val eq = when (hold) { "dumbbells", "dumbbell" -> "dumbbells"; "barbell" -> "barbell"; "kettlebell" -> "kettlebell"; "plate" -> "weight_plates"; else -> "mat" }; val seat = lim(o.n("seat", .45), .15, 1.1); val sec = lim(o.n("seconds", 3.0), .5, 20.0)
        var now = if (position == "sit") Pose(legL = Limb(88.0, 8.0, 0.0, 88.0), legR = Limb(88.0, 8.0, 0.0, 88.0)) else Pose(); val keys = ArrayList<Pair<Double, Pose>>()
        for (e in (o["keys"] as? JsonArray).orEmpty()) {
            val k = e as? JsonObject ?: continue; val b = k.o("body"); val h = k.o("head"); val arms = k.o("arms"); val legs = k.o("legs")
            now = Pose(lim(b?.n("lean", now.lean) ?: now.lean, -45.0, 115.0), lim(b?.n("side", now.side) ?: now.side, -45.0, 45.0), b?.n("turn", now.turn) ?: now.turn, lim(b?.n("bend", now.bend) ?: now.bend, -35.0, 65.0), lim(b?.n("twist", now.twist) ?: now.twist, -70.0, 70.0), lim(h?.n("nod", now.nod) ?: now.nod, -45.0, 50.0), lim(h?.n("turn", now.look) ?: now.look, -75.0, 75.0),
                arm(arm(now.armL, arms), k.o("left_arm")), arm(arm(now.armR, arms), k.o("right_arm")), leg(leg(now.legL, legs), k.o("left_leg")), leg(leg(now.legR, legs), k.o("right_leg"))); keys += k.n("at", keys.size.toDouble()).coerceIn(0.0, 1.0) to now
        }
        if (keys.isEmpty()) keys += 0.0 to now; keys.sortBy { it.first }; val first = keys.first(); if (first.first > 0) keys.add(0, 0.0 to first.second); if (keys.last().first < 1) keys += 1.0 to keys.first().second
        val n = (sec * 12).roundToInt().coerceIn(24, 120); val nj = rig.names.size; val joints = Array(nj) { FloatArray(n * 4) }; val hip = FloatArray(n * 3); val lo = floatArrayOf(9f, 9f, 9f); val hi = floatArrayOf(-9f, -9f, -9f); val held = eq != "mat" || position == "hang"
        fun mix(a: Double, b: Double, f: Double) = a + (b - a) * f
        fun mix(a: Limb, b: Limb, f: Double) = Limb(mix(a.front, b.front, f), mix(a.out, b.out, f), mix(a.turn, b.turn, f), mix(a.bend, b.bend, f), if (f < .5) a.palm else b.palm, if (f < .5) a.foot else b.foot)
        val left = Track(n); val right = Track(n); val both = Track(n)
        for (i in 0 until n) {
            val u = i / n.toDouble(); val j = keys.indexOfLast { it.first <= u }.coerceIn(0, keys.size - 2); val (t0, a) = keys[j]; val (t1, b) = keys[j + 1]; val w = if (t1 > t0) ((u - t0) / (t1 - t0)).coerceIn(0.0, 1.0) else 0.0; val f = w * w * w * (10 - 15 * w + 6 * w * w)
            val q = Pose(mix(a.lean, b.lean, f), mix(a.side, b.side, f), mix(a.turn, b.turn, f), mix(a.bend, b.bend, f), mix(a.twist, b.twist, f), mix(a.nod, b.nod, f), mix(a.look, b.look, f), mix(a.armL, b.armL, f), mix(a.armR, b.armR, f), mix(a.legL, b.legL, f), mix(a.legR, b.legR, f))
            val s = solve(q, position, held); val dy = v(0.0, ground(s, position, seat), 0.0); val world = arrayOfNulls<M>(nj)
            for (m in rig.order) { val r = s.r[m]!! mm restR[m]; world[m] = r; val pr = rig.parent[m]; val pm = if (pr >= 0) world[pr]!! else baseR; quat(pm.t() mm r).copyInto(joints[m], i * 4); if (rig.names[m] == "pelvis") { val pt = if (pr >= 0) s.t[pr]!! else baseT; val l = pm.t() mv (s.t[m]!! + dy - pt); for (c in 0..2) hip[i * 3 + c] = l[c].toFloat() } }
            for (m in 0 until nj) { if (rig.names[m] == "Root") continue; val g = s.t[m]!! + dy; for (c in 0..2) { lo[c] = min(lo[c], g[c].toFloat() - .08f); hi[c] = max(hi[c], g[c].toFloat() + if (c == 1) .16f else .08f) } }
            val gl = s.grip.getValue("l"); val gr = s.grip.getValue("r"); left.set(i, gl.first + dy, gl.second); right.set(i, gr.first + dy, gr.second)
            val ax = (gl.first - gr.first).unit(); var k = v(gl.second[2] + gr.second[2], gl.second[5] + gr.second[5], gl.second[8] + gr.second[8]); k = (k - ax * (k dot ax)).unit(); both.set(i, (gl.first + gr.first) * .5 + dy, columns(ax, k cross ax, k))
        }
        for (a in joints) smoothSigns(a); val still = extra(eq); val nodes = HashMap<Int, Clip.Part>(); still?.parts?.forEach { nodes[it.node] = Clip.Part(it.node, it.t.copyOf(3), it.q.copyOf(4), it.s.copyOf(3)) }
        fun give(name: Int, t: Track) { nodes[name] = Clip.Part(name, t.t, t.q.also(::smoothSigns), floatArrayOf(1f, 1f, 1f)) }
        when (eq) { "dumbbells" -> { give(1, if (hold == "dumbbell") both else left); if (hold != "dumbbell") give(2, right) }; "barbell", "kettlebell", "weight_plates" -> give(1, both) }
        val calm = ByteArray(n) { 2 }; return Made(Clip.of(sec.toFloat(), FloatArray(n) { i -> val u = i / n.toFloat(); .5f - .5f * cos(2 * PI.toFloat() * u) }, calm, joints, hip, nodes.values.toList()), eq, lo.toList(), hi.toList(), fixes)
    }
    private class Track(n: Int) { val t = FloatArray(n * 3); val q = FloatArray(n * 4); fun set(i: Int, p: V, m: M) { for (c in 0..2) t[i * 3 + c] = p[c].toFloat(); quat(m).copyInto(q, i * 4) } }
    private fun smoothSigns(a: FloatArray) { for (i in 1 until a.size / 4) { var d = 0f; for (c in 0..3) d += a[i * 4 + c] * a[i * 4 - 4 + c]; if (d < 0) for (c in 0..3) a[i * 4 + c] = -a[i * 4 + c] } }

    companion object { fun read(text: String) = Poser(Json { ignoreUnknownKeys = true }.decodeFromString(RigFile.serializer(), text)) }
}
