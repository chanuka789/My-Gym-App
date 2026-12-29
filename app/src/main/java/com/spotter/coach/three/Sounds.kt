package com.spotter.coach.three

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.spotter.coach.data.Snd
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.random.Random

/**
 * Real gym sounds that follow the picture: plates touch when the weight lands, a shoe is heard when it meets the belt, and the person breathes.
 * The moments come from the movement itself (see tools/animation/kit/build.py). The recordings are cut by tools/sound/make.py.
 */
class Sounds(private val context: Context) : Stage.Ears {
    /** The switch on the corner of every animation and in Settings. */
    val on = MutableStateFlow(true)
    /** Gym room, steps and machines can be quieter than music from the user's headphones. */
    @Volatile var volume = .85f
    private val random = Random(3)
    private val pool by lazy {
        SoundPool.Builder().setMaxStreams(10).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build().apply { setOnLoadCompleteListener { _, id, ok -> if (ok == 0) loaded += id } }
    }
    private val loaded: MutableSet<Int> = ConcurrentHashMap.newKeySet(); private val ids = ConcurrentHashMap<String, Int>(); private val names by lazy { context.assets.list("sounds").orEmpty().map { it.removeSuffix(".ogg") }.toSet() }; private val last = HashMap<String, Int>()
    private fun id(name: String): Int = ids.getOrPut(name) { runCatching { context.assets.openFd("sounds/$name.ogg").use { pool.load(it, 1) } }.getOrDefault(0) }
    /** Reads the short sounds early, so the first plate is not silent. */
    fun prepare() { for (n in names) id(n) }

    /** One of several recordings of the same event, never the same one twice in a row, with a slightly different pitch each time. */
    fun play(name: String, gain: Float, rate: Float = 1f, spread: Float = .05f) {
        if (!on.value || gain <= .01f) return
        val all = if (name in names) listOf(name) else (1..4).map { "${name}_$it" }.filter { it in names }; if (all.isEmpty()) return
        var k = random.nextInt(all.size); if (all.size > 1 && last[name] == k) k = (k + 1) % all.size; last[name] = k; val i = id(all[k]); if (i !in loaded) return
        val g = min(1f, gain * volume * (1 + (random.nextFloat() - .5f) * .25f)); pool.play(i, g, g, 1, 0, (rate * (1 + (random.nextFloat() - .5f) * 2 * spread)).coerceIn(.5f, 2f))
    }

    private class Loop(val name: String) { var stream = 0; var gain = 0f; var goal = 0f; var rate = 1f }
    private val loops = HashMap<String, Loop>()
    private fun loop(name: String, goal: Float, rate: Float = 1f) { val l = loops.getOrPut(name) { Loop(name) }; l.goal = goal; l.rate = rate }
    private fun mixLoops(dt: Float) {
        val i = loops.values.iterator()
        while (i.hasNext()) {
            val l = i.next(); l.gain += (l.goal - l.gain) * (1 - exp(-dt * 9f)); val s = id(l.name)
            if (l.stream == 0 && l.gain > .012f && s in loaded) l.stream = pool.play(s, 0f, 0f, 2, -1, 1f)
            if (l.stream != 0) { val g = min(1f, l.gain * volume); pool.setVolume(l.stream, g, g); pool.setRate(l.stream, l.rate.coerceIn(.5f, 2f)) }
            if (l.gain < .006f && l.goal == 0f) { if (l.stream != 0) pool.stop(l.stream); i.remove() }
        }
    }

    private var key = ""; private var before = -1f; private var phase = 0f; private var breath = 2; private var air = 0f; private var quiet = true
    override fun moment(scene: Scene3D, clip: Clip, time: Float, phase: Float, breath: Int, dt: Float) {
        if (!on.value) { silence(); return }
        val s = scene.sound; val now = ((time / clip.seconds) % 1f + 1f) % 1f; quiet = false
        if (key != scene.clip) { key = scene.clip; before = now; this.phase = phase; this.breath = breath; air = 0f }
        loops.values.forEach { it.goal = 0f }; loop("room", .16f)
        if (s != null) {
            val speed = if (dt > 0) abs(phase - this.phase) / dt else 0f
            s.loop?.let { l -> if (s.by == "steady") loop(l, s.lvl * .5f, 1f) else loop(l, s.lvl * .55f * min(1f, speed * 1.4f), .85f + .35f * min(1f, speed)) }
            for (e in s.events) { val t = e.at; val hit = if (before <= now) t > before && t <= now else t > before || t <= now; if (hit && before != now) play(e.name, e.gain) }
        }
        if (scene.person) {
            if (breath < 2) { if (breath != this.breath) play(if (breath == 0) "out" else "in", if (breath == 0) .30f else .17f) }
            else if (s?.by == "steady") { air -= dt; if (air <= 0) { val hard = s.lvl > .7f; val out = this.breathOut; this.breathOut = !out; air = if (hard) .62f else 1.5f; play(if (out) "out" else "in", if (hard) .34f else .13f, if (hard) 1.12f else 1f) } }
        }
        before = now; this.phase = phase; this.breath = breath; mixLoops(dt)
    }
    private var breathOut = true
    override fun silence() { if (quiet) return; quiet = true; before = -1f; key = ""; loops.values.forEach { if (it.stream != 0) pool.stop(it.stream) }; loops.clear() }

    /** The end of a rest. */
    fun bell() = play("bell", .8f, spread = 0f)
}
