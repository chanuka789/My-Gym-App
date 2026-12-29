package com.spotter.coach.three

import android.content.Context
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.google.android.filament.*
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.*
import com.google.android.filament.utils.Utils
import androidx.core.content.edit
import com.spotter.coach.data.Equipment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What the stage should show. */
data class Scene3D(val equipment: Equipment, val clip: String, val person: Boolean, val lo: List<Float>, val hi: List<Float>, val yaw: Float, val zoom: Float = 1f)

/** Draws the character and the machine. One stage is shared by all screens, so the character is loaded only once. */
class Stage(private val context: Context, private val jointNames: List<String>) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val orbit = Orbit()
    val ready = MutableStateFlow(false); val failed = MutableStateFlow(false)
    var playing = true; var speed = 1f; var scrub = -1f
    /** Called on every frame with phase 0..1 and breath: 0 = out, 1 = in, 2 = steady. */
    var onFrame: ((phase: Float, breath: Int) -> Unit)? = null
    var aspect = 1f; private set

    private class Gl(val engine: Engine) {
        lateinit var renderer: Renderer; lateinit var scene: Scene; lateinit var view: View; lateinit var camera: Camera; lateinit var loader: AssetLoader; lateinit var resources: ResourceLoader
        lateinit var avatar: FilamentAsset; lateinit var joints: IntArray; lateinit var restT: Array<FloatArray>; var pelvis = 0
    }
    private var gl: Gl? = null; private var width = 0; private var height = 0
    private var swap: SwapChain? = null; private var helper: UiHelper? = null; private var display: DisplayHelper? = null; private var target: TextureView? = null
    private var machine: FilamentAsset? = null; private var machineId = ""; private var nodes = IntArray(0); private var rest = arrayOf<FloatArray>()
    private var clip: Clip? = null; private var personShown = false; private var current: Scene3D? = null; private var job: Job? = null
    private var time = 0f; private var last = 0L; private var running = false; private var fresh = -1
    private val cur = FloatArray(3); private val q = FloatArray(4); private val t = FloatArray(3); private val sc = FloatArray(3); private val m = FloatArray(16)

    private suspend fun bytes(path: String): ByteBuffer = withContext(Dispatchers.IO) { context.assets.open(path).use { s -> val a = s.readBytes(); ByteBuffer.allocateDirect(a.size).order(ByteOrder.nativeOrder()).put(a).apply { flip() } } }

    /** The view and the first scene both ask for the engine at the same time. The lock makes sure there is only one. */
    private val lock = Mutex()
    private suspend fun setup(): Gl? = lock.withLock { if (failed.value) null else gl ?: create() }

    // A graphics driver problem ends the whole app and cannot be caught. So the stage leaves a mark before it starts and removes it
    // after the first pictures. If the mark is still there next time, it uses the other graphics method, and after that still pictures.
    private val memory = context.getSharedPreferences("stage", Context.MODE_PRIVATE); private var proven = false
    /** This phone, Android version and app version have already shown 3D without a problem. */
    private val phone = "${android.os.Build.FINGERPRINT.hashCode()}-${com.spotter.coach.BuildConfig.VERSION_CODE}"
    private fun mark(on: Boolean) { memory.edit(commit = true) { putBoolean("starting", on) } }
    /** For a phone where the 3D looks wrong without any error. The other graphics method is used from the next start of the app. */
    fun switchMethod() { val other = if (memory.getInt("failures", 0) == 0) 1 else 0; memory.edit(commit = true) { clear(); putInt("failures", other) } }
    fun tryAgain() { memory.edit(commit = true) { clear() }; failed.value = false; current?.let { val s = it; current = null; show(s) }; target?.let { val t = it; target = null; attach(t) } }

    private suspend fun create(): Gl? {
        if (memory.getBoolean("starting", false)) memory.edit(commit = true) { putInt("failures", memory.getInt("failures", 0) + 1); putBoolean("starting", false) }
        val failures = memory.getInt("failures", 0); if (failures > 1) { failed.value = true; return null }
        return try {
            Utils.init(); Gltfio.init(); proven = memory.getString("works", "") == phone; if (!proven) mark(true)
            val engine = Engine.Builder().backend(if (failures == 0) Engine.Backend.OPENGL else Engine.Backend.VULKAN).build(); val g = Gl(engine); val em = EntityManager.get()
            g.renderer = engine.createRenderer(); g.scene = engine.createScene(); g.view = engine.createView(); g.camera = engine.createCamera(em.create()); g.camera.setExposure(1f)
            g.view.scene = g.scene; g.view.camera = g.camera; g.view.setShadowType(View.ShadowType.PCF)
            g.view.antiAliasing = View.AntiAliasing.FXAA; g.view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply { enabled = true; sampleCount = 4 }
            g.view.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply { enabled = true; radius = .18f; intensity = .9f; resolution = .5f }
            g.view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Linear()).build(engine)
            g.scene.skybox = Skybox.Builder().color(BG[0], BG[1], BG[2], 1f).build(engine)
            g.scene.indirectLight = IndirectLight.Builder().reflections(room(engine)).irradiance(2, floatArrayOf(.66f, .66f, .67f, .27f, .27f, .27f, -.09f, -.09f, -.08f, -.13f, -.13f, -.12f)).intensity(1f).build(engine)
            val sun = em.create()
            LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1f, .99f, .97f).intensity(2.95f).direction(-2.2f, -4.5f, -3f).castShadows(true)
                .shadowOptions(LightManager.ShadowOptions().apply { mapSize = 2048; shadowFar = 14f; normalBias = 1.2f; constantBias = .001f }).build(engine, sun)
            g.scene.addEntity(sun)
            g.loader = AssetLoader(engine, UbershaderProvider(engine), em); g.resources = ResourceLoader(engine)
            g.loader.createAsset(bytes("floor.glb"))?.let { g.resources.loadResources(it); it.releaseSourceData(); g.scene.addEntities(it.entities) }
            val a = checkNotNull(g.loader.createAsset(bytes("avatar.glb"))); g.resources.loadResources(a); a.releaseSourceData(); g.avatar = a
            val tm = engine.transformManager; g.joints = IntArray(jointNames.size) { a.getFirstEntityByName(jointNames[it]) }; g.pelvis = jointNames.indexOf("pelvis")
            g.restT = Array(jointNames.size) { val f = FloatArray(16); tm.getTransform(tm.getInstance(g.joints[it]), f); floatArrayOf(f[12], f[13], f[14]) }
            gl = g; g
        } catch (e: Throwable) { android.util.Log.e("Spotter3D", "3D is not available", e); failed.value = true; mark(false); null }
    }

    /** A small, soft studio for reflections: bright above, darker below. */
    private fun room(engine: Engine): Texture {
        val size = 16; val levels = 5; val tex = Texture.Builder().width(size).height(size).levels(levels).format(Texture.InternalFormat.R11F_G11F_B10F).sampler(Texture.Sampler.SAMPLER_CUBEMAP).build(engine)
        for (l in 0 until levels) {
            val s = size shr l; val b = ByteBuffer.allocateDirect(s * s * 6 * 12).order(ByteOrder.nativeOrder())
            for (face in 0..5) for (y in 0 until s) for (x in 0 until s) { val v = 1 - 2 * (y + .5f) / s; val h = when (face) { 2 -> 1f; 3 -> -1f; else -> v * .7f }; val c = (.55f + .45f * h).coerceIn(.12f, 1f) * .34f; b.putFloat(c); b.putFloat(c); b.putFloat(c * 1.02f) }
            b.flip(); tex.setImage(engine, l, 0, 0, 0, s, s, 6, Texture.PixelBufferDescriptor(b, Texture.Format.RGB, Texture.Type.FLOAT))
        }
        return tex
    }

    fun show(s: Scene3D, keepView: Boolean = false) {
        if (s == current) return
        val first = current == null || current?.equipment?.id != s.equipment.id; current = s; job?.cancel()
        if (first) { ready.value = false; fresh = -1 } // the still picture hides the old machine until the new one is drawn
        job = scope.launch {
            val g = setup() ?: return@launch
            val c = withContext(Dispatchers.IO) { context.assets.open("clips/${s.clip}.bin").use { Clip.read(ByteBuffer.wrap(it.readBytes())) } }
            if (machineId != s.equipment.id) {
                val data = bytes("machines/${s.equipment.id}.glb")
                machine?.let { old -> g.scene.removeEntities(old.entities); g.engine.flushAndWait(); g.loader.destroyAsset(old) }; machine = null; machineId = ""
                val a = g.loader.createAsset(data) ?: return@launch; g.resources.loadResources(a); a.releaseSourceData(); g.scene.addEntities(a.entities); machine = a; machineId = s.equipment.id
                val tm = g.engine.transformManager; nodes = IntArray(s.equipment.nodes.size) { a.getFirstEntityByName(s.equipment.nodes[it]) }
                rest = Array(nodes.size) { FloatArray(16).also { f -> if (nodes[it] != 0) tm.getTransform(tm.getInstance(nodes[it]), f) } }
            }
            if (s.person != personShown) { if (s.person) g.scene.addEntities(g.avatar.entities) else g.scene.removeEntities(g.avatar.entities); personShown = s.person }
            clip = c; time = 0f; if (first || !keepView) orbit.frame(s.lo, s.hi, aspect, s.zoom, s.yaw, first)
            if (!ready.value) fresh = 0
        }
    }
    fun reframe() { current?.let { orbit.frame(it.lo, it.hi, aspect, it.zoom, it.yaw, false) } }

    /** Also called from the frame loop: the size message can arrive before the engine is ready. */
    private fun resize(g: Gl, w: Int, h: Int) {
        if (w <= 0 || h <= 0 || (w == width && h == height)) return
        width = w; height = h; g.view.viewport = Viewport(0, 0, w, h); aspect = w.toFloat() / h; g.camera.setProjection(Orbit.FOV, aspect.toDouble(), .1, 60.0, Camera.Fov.VERTICAL)
        current?.let { orbit.frame(it.lo, it.hi, aspect, it.zoom, it.yaw, true) }
    }

    fun attach(tv: TextureView) {
        target?.let { detach(it) }; target = tv
        scope.launch {
            val g = setup() ?: return@launch; if (target !== tv) return@launch
            display = DisplayHelper(context)
            helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
                isOpaque = true
                renderCallback = object : UiHelper.RendererCallback {
                    override fun onNativeWindowChanged(surface: Surface) { swap?.let { g.engine.destroySwapChain(it) }; swap = g.engine.createSwapChain(surface, swapChainFlags); tv.display?.let { display?.attach(g.renderer, it) } }
                    override fun onDetachedFromSurface() { display?.detach(); swap?.let { g.engine.destroySwapChain(it); g.engine.flushAndWait() }; swap = null }
                    override fun onResized(width: Int, height: Int) = resize(g, width, height)
                }
                attachTo(tv)
            }
            start()
        }
    }
    fun detach(tv: TextureView) { if (target !== tv) return; stop(); helper?.detach(); helper = null; target = null; onFrame = null }

    private val loop = object : Choreographer.FrameCallback { override fun doFrame(now: Long) { if (!running) return; Choreographer.getInstance().postFrameCallback(this); frame(now) } }
    private fun start() { if (running) return; running = true; last = 0; Choreographer.getInstance().postFrameCallback(loop) }
    private fun stop() { running = false; Choreographer.getInstance().removeFrameCallback(loop) }
    fun pause() = stop()
    fun resume() { if (target != null && gl != null) start() }

    /** Emulator builds only: switch parts of the renderer off with `adb shell settings put global spotter3d <bits>`. */
    private var flags = -1; private var count = 0; private var shown = 0; private var keepSky: Skybox? = null; private var keepIbl: IndirectLight? = null; private var keepGrade: ColorGrading? = null
    private fun tune(g: Gl) {
        if (count++ % 20 != 0) return; val f = android.provider.Settings.Global.getInt(context.contentResolver, "spotter3d", 0); if (f == flags) return
        if (flags < 0) { keepSky = g.scene.skybox; keepIbl = g.scene.indirectLight; keepGrade = g.view.colorGrading }; flags = f; fun on(b: Int) = f shr b and 1 == 1
        g.view.isPostProcessingEnabled = !on(0); g.view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply { enabled = !on(1); sampleCount = 4 }; g.view.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply { enabled = !on(2) }
        g.scene.indirectLight = if (on(3)) null else keepIbl; g.view.colorGrading = if (on(4)) null else keepGrade; g.view.isShadowingEnabled = !on(5); g.scene.skybox = if (on(6)) null else keepSky
        g.renderer.clearOptions = Renderer.ClearOptions().apply { clear = true; clearColor = if (on(7)) doubleArrayOf(1.0, 0.0, 0.0, 1.0) else doubleArrayOf(0.0, 0.0, 0.0, 1.0) }; g.view.antiAliasing = if (on(8)) View.AntiAliasing.NONE else View.AntiAliasing.FXAA
        android.util.Log.i("Spotter3D", "flags $f viewport ${g.view.viewport.width}x${g.view.viewport.height} drawn $shown eye ${orbit.eye.toList()}")
    }

    private fun frame(now: Long) {
        val g = gl ?: return; target?.let { resize(g, it.width, it.height) }; val sw = swap ?: return; val c = clip ?: return
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(.1f); last = now
        if (scrub >= 0) time = scrub * c.seconds else if (playing) time += dt * speed
        orbit.step(dt); c.cursor(time, cur); pose(g, c); onFrame?.invoke(c.phaseAt(cur), c.breathAt(cur))
        val e = orbit.eye; g.camera.lookAt(e[0].toDouble(), e[1].toDouble(), e[2].toDouble(), orbit.cx.toDouble(), orbit.cy.toDouble(), orbit.cz.toDouble(), 0.0, 1.0, 0.0)
        if (com.spotter.coach.BuildConfig.EMULATOR) tune(g)
        if (helper?.isReadyToRender == true && g.renderer.beginFrame(sw, now)) { g.renderer.render(g.view); g.renderer.endFrame(); if (fresh >= 0 && ++fresh == 3) { ready.value = true; fresh = -1 }; if (++shown == 25 && !proven) { proven = true; memory.edit { putBoolean("starting", false); putString("works", phone) } } }
    }
    private fun pose(g: Gl, c: Clip) {
        val tm = g.engine.transformManager; tm.openLocalTransformTransaction()
        if (personShown) for (i in g.joints.indices) { if (i >= c.jointCount) break; c.joint(i, cur, q); if (i == g.pelvis) c.hipAt(cur, t) else g.restT[i].copyInto(t); Clip.matrix(t, q, 1f, 1f, 1f, m); tm.setTransform(tm.getInstance(g.joints[i]), m) }
        for (i in nodes.indices) if (nodes[i] != 0) tm.setTransform(tm.getInstance(nodes[i]), rest[i])
        for (p in c.parts) { val e = nodes.getOrElse(p.node) { 0 }; if (e == 0) continue; Clip.mixVec(p.t, 3, cur, t); Clip.mixQuat(p.q, cur, q); Clip.mixVec(p.s, 3, cur, sc); Clip.matrix(t, q, sc[0], sc[1], sc[2], m); tm.setTransform(tm.getInstance(e), m) }
        tm.commitLocalTransformTransaction(); if (personShown) g.avatar.instance.animator.updateBoneMatrices()
    }
    companion object { val BG = floatArrayOf(.63f, .635f, .65f) }
}
