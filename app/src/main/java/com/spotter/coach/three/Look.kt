package com.spotter.coach.three

import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.utils.KTX1Loader
import kotlinx.serialization.json.*
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Real materials and light. Everything comes from assets/stage/look.json, the same file that the preview tool in tools/look uses,
 * so a picture made on the computer and the picture on the phone look the same.
 */
internal class Look(private val engine: Engine, private val scene: Scene, private val view: View, text: String, private val bytes: (String) -> ByteBuffer) {
    private val root = Json.parseToJsonElement(text).jsonObject
    private val surfaces = root.getValue("surface").jsonObject; private val room = root.getValue("room").jsonObject; private val person = root.getValue("person").jsonObject
    private val textures = HashMap<String, Texture>(); private val materials = HashMap<String, Material>(); private val made = HashMap<String, MaterialInstance>()
    private var sun = 0; private var grade: ColorGrading? = null; private var ibl: KTX1Loader.IndirectLightBundle? = null; private var sky: Skybox? = null
    var dark = true; private set
    /** Simple shadows have sharp edges, so they are drawn lighter. */
    private var hard = false

    init { check(com.spotter.coach.BuildConfig.EMULATOR || Texture.isTextureFormatSupported(engine, Texture.InternalFormat.RGBA_ASTC_6x6)) { "This graphics chip cannot read ASTC pictures" } }

    private fun JsonObject.nums(k: String): FloatArray? = this[k]?.jsonArray?.map { it.jsonPrimitive.float }?.toFloatArray()
    /** A value can be the same in both themes, or [night, day]. */
    private fun JsonObject.pick(k: String): FloatArray? { val a = this[k]?.jsonArray ?: return null; return if (a.firstOrNull() is JsonArray) a[if (dark) 0 else 1].jsonArray.map { it.jsonPrimitive.float }.toFloatArray() else nums(k) }
    private fun JsonObject.text(k: String) = this[k]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.num(k: String, or: Float) = this[k]?.jsonPrimitive?.floatOrNull ?: or

    private fun sampler(wrap: TextureSampler.WrapMode) = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, wrap).apply { anisotropy = 8f }
    private val repeat = sampler(TextureSampler.WrapMode.REPEAT); private val clamp = sampler(TextureSampler.WrapMode.CLAMP_TO_EDGE)
    private fun texture(name: String, srgb: Boolean) = textures.getOrPut(name) { KTX1Loader.createTexture(engine, bytes("stage/tex/$name.ktx"), KTX1Loader.Options().apply { this.srgb = srgb }) }
    private fun material(name: String) = materials.getOrPut(name) { val b = bytes("stage/mat/$name.filamat"); Material.Builder().payload(b, b.remaining()).build(engine) }

    private fun MaterialInstance.v3(n: String, v: FloatArray?) { if (v != null) setParameter(n, v[0], v[1], v[2]) }
    private fun MaterialInstance.v4(n: String, v: FloatArray?) { if (v != null) setParameter(n, v[0], v[1], v[2], v[3]) }

    private fun fill(m: MaterialInstance, d: JsonObject, kind: String, k: Float, points: Boolean) {
        when (kind) {
            "hair" -> { m.v3("color", d.nums("color")); m.v3("tip", d.nums("tip")); m.v4("look", d.nums("look")); return }
            "eye" -> { m.setParameter("baseMap", texture(d.text("tex") + "_c", true), repeat); m.v4("look", d.nums("look")); return }
            "glass" -> { m.v4("color", d.nums("color")); m.setParameter("rough", d.num("rough", .02f)); return }
        }
        val tex = d.text("tex")!!; val base = if (d["themed"] != null) tex + if (dark) "_night" else "_day" else tex
        m.setParameter("baseMap", texture(base + "_c", true), repeat); m.setParameter("nraMap", texture((d.text("normal") ?: tex) + "_n", false), repeat); m.v3("color", d.pick("color")); m.v4("look", d.nums("look")); m.v4("look2", d.nums("look2"))
        when (kind) {
            "skin" -> { m.setParameter("poreMap", texture("pore_n", false), repeat); m.v3("scatter", d.nums("scatter")) }
            "cloth" -> { val w = d.text("weave"); m.setParameter("weaveMap", texture(w + "_n", false), repeat); m.setParameter("weaveCol", texture(w + "_c", true), repeat); m.v3("sheen", d.nums("sheen")); m.setParameter("lift", d.num("lift", 0f)) }
            else -> {
                val t = d.nums("tile")!!; m.setParameter("tile", t[0] * k, t[1] * k, 0f, 0f); m.v3("glow", d.pick("glow") ?: ZERO)
                if (kind == "room") { val l = theme(); m.setParameter("lightMap", texture(if (dark) "light_night" else "light_day", false), clamp); val o = d.nums("macro") ?: ZERO; m.setParameter("macro", o[0], o[1], 0f, 0f); m.setParameter("bake", l.num("room", 1f), l.num("shadow", .85f) * if (hard) .55f else 1f, l.num("contact", .9f), if (points) if (dark) 1f else 2f else 0f) }
            }
        }
    }
    private fun theme() = root.getValue("themes").jsonObject.getValue(if (dark) "dark" else "light").jsonObject

    /** Material for a part of a machine, of the person ("p_...") or of the room ("r_..."). */
    fun instance(key: String): MaterialInstance? = made[key] ?: spec(key)?.let { (d, kind, k, points) -> material(kind).createInstance(key).also { fill(it, d, kind, k, points); made[key] = it } }
    private data class Spec(val d: JsonObject, val kind: String, val k: Float, val points: Boolean)
    private fun spec(key: String): Spec? = when {
        key.startsWith("p_") -> person[key.drop(2)]?.jsonObject?.let { Spec(it, it.text("kind") ?: "surface", 4f, false) }
        key.startsWith("r_s_") -> surfaces[key.drop(4)]?.jsonObject?.let { Spec(it, "room", 4f, true) }
        key.startsWith("r_") -> room[key.drop(2)]?.jsonObject?.let { Spec(it, "room", 1f, it["points"] != null) }
        else -> surfaces[key]?.jsonObject?.let { Spec(it, "surface", 4f, false) }
    }
    /** All files that are needed for the first picture. They are read before the engine needs them. */
    fun files(dark: Boolean): List<String> {
        val t = sortedSetOf("pore_n", if (dark) "light_night" else "light_day"); val all = surfaces.values + room.values + person.values
        for (e in all) { val d = e.jsonObject; val x = d.text("tex"); if (x != null) { t += (if (d["themed"] != null) x + if (dark) "_night" else "_day" else x) + "_c"; if (d.text("kind") != "eye") t += (d.text("normal") ?: x) + "_n" }; d.text("weave")?.let { t += it + "_n"; t += it + "_c" } }
        return t.map { "stage/tex/$it.ktx" } + listOf("surface", "room", "skin", "cloth", "hair", "eye", "glass").map { "stage/mat/$it.filamat" } + ibl(dark)
    }
    private fun ibl(dark: Boolean) = if (dark) "stage/ibl/night_ibl.ktx" else "stage/ibl/day_ibl.ktx"

    /** Night for the dark theme, daylight for the light theme. */
    fun light(dark: Boolean, quality: Quality, step: Int = 0, safe: Boolean = false) {
        this.dark = dark; val l = theme(); val em = EntityManager.get()
        for ((k, m) in made) if (k.startsWith("r_")) spec(k)?.let { fill(m, it.d, it.kind, it.k, it.points) }
        val old = ibl; val b = KTX1Loader.createIndirectLight(engine, bytes(ibl(dark))); ibl = b
        b.indirectLight?.let { i -> i.intensity = l.num("iblPower", 1f); val a = Math.toRadians(l.num("iblTurn", 0f).toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat(); i.setRotation(floatArrayOf(c, 0f, -s, 0f, 1f, 0f, s, 0f, c)); scene.indirectLight = i }
        old?.indirectLight?.let(engine::destroyIndirectLight); old?.cubemap?.let(engine::destroyTexture)
        if (sky == null) { val s = Skybox.Builder().made { color(.02f, .02f, .022f, 1f).build(engine) }; sky = s; scene.skybox = s }
        if (sun != 0) { scene.remove(sun); engine.lightManager.destroy(sun); em.destroy(sun) }
        sun = em.create(); val d = l.nums("sun") ?: floatArrayOf(-.4f, -1f, -.5f); val n = hypot(hypot(d[0], d[1]), d[2]); val c = l.nums("sunColor") ?: floatArrayOf(1f, 1f, 1f)
        LightManager.Builder(LightManager.Type.DIRECTIONAL).made { color(c[0], c[1], c[2]).intensity(l.num("sunPower", 2f)).direction(d[0] / n, d[1] / n, d[2] / n).castShadows(true)
            .shadowOptions(LightManager.ShadowOptions().apply { mapSize = if (quality == Quality.Saver) 1024 else 2048; shadowFar = 7.5f; normalBias = .5f; constantBias = .0008f; shadowBulbRadius = l.num("bulb", .1f); stable = false; lispsm = false }).build(engine, sun) }
        scene.addEntity(sun)
        val tone = when (l.text("tone")) { "ACES" -> ToneMapper.ACES(); "AGX" -> ToneMapper.Agx(); else -> ToneMapper.Filmic() }
        val g = keep(tone) { ColorGrading.Builder().made { quality(ColorGrading.QualityLevel.HIGH).toneMapper(tone).exposure(l.num("exposure", 0f)).contrast(l.num("contrast", 1f)).saturation(l.num("saturation", 1f)).build(engine) } }
        view.colorGrading = g; grade?.let(engine::destroyColorGrading); grade = g; quality(quality, step, safe)
    }

    /**
     * What the graphics chip has to do. [step] goes up when the phone is too slow in "Auto": first fewer pixels, at the end simple shadows and edges.
     * [safe] is for a chip that draws something wrong: then only the most simple functions are used.
     *
     * There is no glow effect and no automatic resolution of the engine: the glow spreads one broken pixel over the whole picture, and phone chips
     * calculate with so few digits that this really happens. The stage chooses the resolution itself.
     */
    fun quality(q: Quality, step: Int = 0, safe: Boolean = false) {
        val saver = q == Quality.Saver || com.spotter.coach.BuildConfig.EMULATOR; val high = q == Quality.High; val smooth = !saver && !safe && (high || step < 3)
        view.setShadowType(if (!smooth) View.ShadowType.PCF else if (high) View.ShadowType.PCSS else View.ShadowType.DPCF); view.antiAliasing = View.AntiAliasing.FXAA
        if (hard == smooth) { hard = !smooth; for ((k, m) in made) if (k.startsWith("r_")) spec(k)?.let { fill(m, it.d, it.kind, it.k, it.points) } }
        view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply { enabled = smooth; sampleCount = 4 }
        view.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply { enabled = !safe; radius = .22f; power = 1.1f; intensity = 1f; resolution = if (high) 1f else .5f; quality = if (saver || step > 1) View.QualityLevel.LOW else View.QualityLevel.MEDIUM; lowPassFilter = View.QualityLevel.MEDIUM; upsampling = View.QualityLevel.HIGH; bilateralThreshold = .04f }
        view.bloomOptions = View.BloomOptions().apply { enabled = false }; view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply { enabled = false }
        view.vignetteOptions = View.VignetteOptions().apply { enabled = true; midPoint = .75f; roundness = .6f; feather = .8f }
        view.renderQuality = View.RenderQuality().apply { hdrColorBuffer = View.QualityLevel.HIGH }
    }
    private companion object { val ZERO = floatArrayOf(0f, 0f, 0f) }
}

/** Android may clean up a helper object while the engine still reads it, and then the app would crash. This keeps the object until the work is done. */
internal inline fun <T> keep(o: Any, work: () -> T): T = try { work() } finally { java.lang.ref.Reference.reachabilityFence(o) }
internal inline fun <B : Any, T> B.made(work: B.() -> T): T = try { work() } finally { java.lang.ref.Reference.reachabilityFence(this) }

/** How much power the 3D pictures may use. */
enum class Quality { Auto, High, Saver }
