package com.spotter.coach.three

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import androidx.core.content.edit
import com.google.android.filament.*
import com.google.android.filament.gltfio.*
import com.google.android.filament.utils.Utils
import com.spotter.coach.BuildConfig
import com.spotter.coach.data.Equipment
import com.spotter.coach.data.Snd
import kotlinx.coroutines.*
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What the stage should show. [made] is a movement that the coach made; it is used instead of the file [clip]. */
data class Scene3D(val equipment: Equipment, val clip: String, val person: Boolean, val lo: List<Float>, val hi: List<Float>, val yaw: Float, val zoom: Float = 1f, val made: Clip? = null, val sound: Snd? = null)

/**
 * Draws the gym, the person and the machine. One stage is shared by all screens, so the big files are loaded only once.
 * All drawing happens on its own thread: buttons and scrolling stay smooth while the 3D is loading.
 */
class Stage(private val context: Context, private val jointNames: List<String>) {
    private val thread by lazy { HandlerThread("stage", Process.THREAD_PRIORITY_DISPLAY).apply { start() } }
    private val handler by lazy { Handler(thread.looper) }
    private val scope by lazy { CoroutineScope(SupervisorJob() + handler.asCoroutineDispatcher("stage")) }
    val orbit = Orbit()
    /** The place on the screen that shows the wanted scene. Until then a page shows its still picture. */
    val ready = MutableStateFlow<TextureView?>(null); val failed = MutableStateFlow(false)
    @Volatile var playing = true; @Volatile var speed = 1f; @Volatile var scrub = -1f
    /** Called on every frame with phase 0..1 and breath: 0 = out, 1 = in, 2 = steady. */
    @Volatile var onFrame: ((phase: Float, breath: Int) -> Unit)? = null
    /** Machine and body sounds follow the same clock as the picture. */
    @Volatile var ears: Ears? = null
    @Volatile var aspect = 1f; private set

    interface Ears { fun moment(scene: Scene3D, clip: Clip, time: Float, phase: Float, breath: Int, dt: Float); fun silence() }

    /** One copy of the person: the real one or the one in the mirror. */
    private class Body(val all: IntArray, val joints: IntArray, val animator: Animator, val face: IntArray, val tee: IntArray, val shorts: IntArray, val eyes: IntArray)
    private class Tool(val asset: FilamentAsset, val all: IntArray, val nodes: IntArray, val nodes2: IntArray, val rest: Array<FloatArray>)
    private class Gl(val engine: Engine) {
        lateinit var renderer: Renderer; lateinit var scene: Scene; lateinit var view: View; lateinit var camera: Camera; lateinit var loader: AssetLoader; lateinit var resources: ResourceLoader; lateinit var look: Look
        lateinit var body: Body; lateinit var twin: Body; lateinit var restT: Array<FloatArray>; var pelvis = 0; var eyeRest = arrayOf<FloatArray>(); val eyeM = FloatArray(16)
    }
    private var gl: Gl? = null; private var width = 0; private var height = 0; private var cloth: Cloth? = null; private val life = Life()
    private var tool: Tool? = null; private var toolId = ""
    private var clip: Clip? = null; private var personShown = false; @Volatile private var current: Scene3D? = null; private var drawn: Scene3D? = null; private var job: Job? = null
    private var time = 0f; private var last = 0L; private var lastDraw = 0L; private var fresh = -1; private var mirrorOn = true; private var phase0 = 0f
    @Volatile private var running = false; @Volatile private var dark = true; @Volatile private var quality = Quality.Auto
    private val cur = FloatArray(5); private val q = FloatArray(4); private val t = FloatArray(3); private val sc = FloatArray(3); private val m = FloatArray(16); private val w3 = FloatArray(3); private var wTee = FloatArray(0); private var wShorts = FloatArray(0)

    // ---------------------------------------------------------------- files
    private val early = ConcurrentHashMap<String, ByteBuffer>()
    /** Big files are stored without compression, so the phone uses them directly from the app file. This saves time and memory. Small ones are unpacked. */
    private fun read(path: String): ByteBuffer =
        runCatching { context.assets.openFd(path).use { f -> java.io.FileInputStream(f.fileDescriptor).channel.use { it.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, f.startOffset, f.length).load() } } }.getOrNull()?.order(ByteOrder.nativeOrder())
            ?: context.assets.open(path).use { s -> val a = s.readBytes(); ByteBuffer.allocateDirect(a.size).order(ByteOrder.nativeOrder()).put(a).apply { flip() } }
    private fun bytes(path: String): ByteBuffer = early.remove(path) ?: read(path)
    private suspend fun fetch(paths: List<String>) = withContext(Dispatchers.IO) { paths.map { p -> async { early[p] = read(p) } }.awaitAll() }

    // ---------------------------------------------------------------- start of the engine
    // The view and the first scene both ask for the engine at the same time. The lock makes sure there is only one.
    private val lock = Mutex()
    private suspend fun setup(): Gl? = lock.withLock { if (failed.value) null else gl ?: create() }
    /** Load everything before the first 3D screen is opened. */
    fun prepare() { scope.launch { setup() } }

    // A problem in a graphics driver ends the whole app and cannot be caught. So the stage leaves a mark while the driver starts and while it draws
    // the very first pictures. A mark that is still there at the next start means that the app ended just then. After two such ends it uses the other
    // graphics method, and after that still pictures. Closing the app at any other moment does not count.
    private val memory by lazy { context.getSharedPreferences("stage", Context.MODE_PRIVATE).also { m -> if (m.getInt("version", 0) != BuildConfig.VERSION_CODE) m.edit(commit = true) { clear(); putInt("version", BuildConfig.VERSION_CODE) } } }
    /** This phone, Android version and app version have already shown 3D without a problem. */
    private val phone = "${android.os.Build.FINGERPRINT.hashCode()}-${BuildConfig.VERSION_CODE}"; private var proven = false; private var marked = false
    private fun mark(on: Boolean) { if (marked == on) return; marked = on; memory.edit(commit = true) { putBoolean("starting", on) } }
    /** For a phone where the 3D looks wrong. The other graphics method is used from the next start of the app. */
    fun switchMethod() { val other = if (memory.getInt("method", 0) == 0) 1 else 0; memory.edit(commit = true) { clear(); putInt("version", BuildConfig.VERSION_CODE); putInt("method", other) } }
    /** The engine runs, but its pictures are wrong. Only a new start of the app can help. */
    val needsRestart get() = gl != null && failed.value
    fun tryAgain() { memory.edit(commit = true) { clear(); putInt("version", BuildConfig.VERSION_CODE) }; failed.value = false; current?.let { val s = it; current = null; show(s) }; start() }
    /** How the pictures are made, for the settings page. */
    fun about() = listOfNotNull(if (memory.getInt("method", 0) == 0) "OpenGL" else "Vulkan", Chip.name, if (memory.getBoolean("safe", false)) "simple drawing" else null, "level ${memory.getInt("step", 0)}", if (rate > 0) "${rate.roundToInt()} pictures per second" else null).joinToString("  ·  ")

    private suspend fun create(): Gl? {
        val method = method(memory); if (method > 1) { failed.value = true; return null }; step = memory.getInt("step", 0); safe = memory.getBoolean("safe", false)
        return try {
            val t0 = System.nanoTime(); Utils.init(); Gltfio.init(); proven = memory.getString("works", "") == phone; if (!proven) mark(true)
            val engine = Engine.Builder().backend(if (method == 0) Engine.Backend.OPENGL else Engine.Backend.VULKAN).build(); val g = Gl(engine); val em = EntityManager.get()
            g.renderer = engine.createRenderer(); g.scene = engine.createScene(); g.view = engine.createView(); g.camera = engine.createCamera(em.create()); g.camera.setExposure(1f); g.view.scene = g.scene; g.view.camera = g.camera
            val text = String(read("stage/look.json").let { b -> ByteArray(b.remaining()).also(b::get) }); g.look = Look(engine, g.scene, g.view, text, ::bytes)
            fetch(g.look.files(dark) + listOf("stage/room.glb", "stage/avatar.glb")); g.look.light(dark, quality, step, safe)
            cloth = runCatching { Cloth.read(read("stage/cloth.bin")) }.getOrNull(); wTee = FloatArray((cloth?.tee ?: 0) + 1); wShorts = FloatArray(cloth?.shorts ?: 0); runCatching { orbit.rooms = Rooms.read(read("stage/rooms.bin")) }
            g.loader = AssetLoader(engine, UbershaderProvider(engine), em); g.resources = ResourceLoader(engine)
            val room = checkNotNull(two(g, "stage/room.glb")); yield(); paint(g, room.second.flatMap { it.entities.asList() }.toIntArray(), "r_"); val rm = engine.renderableManager
            for ((k, i) in room.second.withIndex()) { for (e in i.entities) if (rm.hasComponent(e)) { val r = rm.getInstance(e); rm.setCastShadows(r, false); rm.setLayerMask(r, 0xff, if (k == 0) 1 else 2) }; g.scene.addEntities(i.entities.filter { !(rm.hasComponent(it) && rm.getMaterialInstanceAt(rm.getInstance(it), 0).name == "mirror") }.toIntArray()) }
            yield(); val (a, copies) = checkNotNull(two(g, "stage/avatar.glb")); paint(g, copies.flatMap { it.entities.asList() }.toIntArray(), "p_")
            val names = a.entities.asList().associateWith { a.getName(it) ?: "" }
            val bodies = copies.mapIndexed { k, i ->
                val by = HashMap<String, Int>(); for (e in i.entities) (a.getName(e) ?: names[e])?.let { by.putIfAbsent(it, e) }; val tee = by["m_cloth_tee"]; val shorts = by["m_cloth_shorts"]
                for (e in i.entities) if (rm.hasComponent(e)) { val r = rm.getInstance(e); rm.setCulling(r, false); rm.setLayerMask(r, 0xff, if (k == 0) 1 else 2); if (k == 1) rm.setCastShadows(r, false) }
                Body(if (k == 0) i.entities else i.entities.filter { (a.getName(it) ?: "") !in FAR_SKIP }.toIntArray(), IntArray(jointNames.size) { by[jointNames[it]] ?: 0 }, i.animator, listOfNotNull(by["m_face"], by["m_faceh"]).toIntArray(), listOfNotNull(tee).toIntArray(), listOfNotNull(shorts).toIntArray(), listOfNotNull(by["eye_r"], by["eye_l"]).toIntArray())
            }
            g.body = bodies[0]; g.twin = bodies[1]; g.pelvis = jointNames.indexOf("pelvis"); val tm = engine.transformManager
            g.restT = Array(jointNames.size) { val f = FloatArray(16); if (g.body.joints[it] != 0) tm.getTransform(tm.getInstance(g.body.joints[it]), f); floatArrayOf(f[12], f[13], f[14]) }
            g.eyeRest = Array(g.body.eyes.size) { val f = FloatArray(16); tm.getTransform(tm.getInstance(g.body.eyes[it]), f); f }
            android.util.Log.i("Spotter3D", "stage ready in ${(System.nanoTime() - t0) / 1_000_000} ms, ${if (method == 0) "OpenGL" else "Vulkan"}, step $step${if (safe) ", simple" else ""}"); mark(false); gl = g; g
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.e("Spotter3D", "3D is not available", e); failed.value = true; mark(false); null }
    }

    /** Loads a model twice: one for the room and one for the mirror. Both share the same memory on the graphics chip. */
    private fun two(g: Gl, path: String): Pair<FilamentAsset, List<FilamentInstance>>? {
        val copies = arrayOfNulls<FilamentInstance>(2); val a = g.loader.createInstancedAsset(bytes(path), copies) ?: return null; g.resources.loadResources(a); a.releaseSourceData()
        val tm = g.engine.transformManager; val f = FloatArray(16); for (i in 0..3) f[i * 5] = 1f; f[10] = -1f; f[14] = 2 * MIRROR_Z; val list = copies.filterNotNull(); if (list.size == 2) tm.setTransform(tm.getInstance(list[1].root), f); return a to list
    }
    /** Replaces the simple materials of the files with the real ones from look.json. */
    private fun paint(g: Gl, entities: IntArray, prefix: String) { val rm = g.engine.renderableManager; for (e in entities) { if (!rm.hasComponent(e)) continue; val r = rm.getInstance(e); for (i in 0 until rm.getPrimitiveCount(r)) { val n = rm.getMaterialInstanceAt(r, i).name; val x = g.look.instance(prefix + n); if (x != null) rm.setMaterialInstanceAt(r, i, x) else if (n != "mirror") android.util.Log.w("Spotter3D", "no material $prefix$n") } } }

    // ---------------------------------------------------------------- what is shown
    fun theme(dark: Boolean) { if (this.dark == dark) return; this.dark = dark; scope.launch { gl?.let { g -> fetch(g.look.files(dark).filter { "light_" in it || "street" in it || "ibl" in it }); g.look.light(this@Stage.dark, quality, step, safe); early.clear() } } }
    fun quality(q: Quality) { if (quality == q) return; quality = q; scope.launch { gl?.let { it.look.light(dark, q, step, safe) }; port?.resize() } }
    /** The person chose the quality by hand, so an automatic choice from before is forgotten. */
    fun freshQuality() { scope.launch { if (step == 0 && !safe) return@launch; step = 0; safe = false; memory.edit { remove("step"); remove("safe") }; guard.restart(); gl?.look?.quality(quality, 0, false); port?.resize() } }

    fun show(s: Scene3D, keepView: Boolean = false) {
        if (s == current) return
        val first = current == null || current?.equipment?.id != s.equipment.id; current = s
        if (first) ready.value = null // the still picture hides the old machine until the new one is drawn
        scope.launch {
            job?.cancel(); job = launch {
                if (first) fresh = -1; ears?.silence(); val g = setup() ?: return@launch
                val c = s.made ?: withContext(Dispatchers.IO) { context.assets.open("clips/${s.clip}.bin").use { Clip.read(ByteBuffer.wrap(it.readBytes())) } }
                if (toolId != s.equipment.id) {
                    val path = "machines/${s.equipment.id}.glb"; fetch(listOf(path)); drop(g)
                    val (a, copies) = two(g, path) ?: return@launch; val all = copies.flatMap { it.entities.asList() }.toIntArray(); paint(g, all, ""); val rm = g.engine.renderableManager; val tm = g.engine.transformManager
                    for ((k, i) in copies.withIndex()) for (e in i.entities) if (rm.hasComponent(e)) { val r = rm.getInstance(e); rm.setLayerMask(r, 0xff, if (k == 0) 1 else 2); if (k == 1) { rm.setCastShadows(r, false); rm.setCulling(r, false) } }
                    fun find(i: FilamentInstance, n: String) = i.entities.firstOrNull { a.getName(it) == n } ?: 0
                    val n1 = IntArray(s.equipment.nodes.size) { find(copies[0], s.equipment.nodes[it]) }; val n2 = IntArray(n1.size) { find(copies[1], s.equipment.nodes[it]) }
                    g.scene.addEntities(all); tool = Tool(a, all, n1, n2, Array(n1.size) { FloatArray(16).also { f -> if (n1[it] != 0) tm.getTransform(tm.getInstance(n1[it]), f) } }); toolId = s.equipment.id
                }
                if (s.person != personShown) { for (b in listOf(g.body, g.twin)) if (s.person) g.scene.addEntities(b.all) else g.scene.removeEntities(b.all); personShown = s.person }
                clip = c; time = 0f; phase0 = 0f; drawn = s; since = 0; if (first || !keepView) orbit.frame(s.lo, s.hi, aspect, s.zoom, s.yaw, first)
                if (ready.value !== port?.view) fresh = 0
            }
        }
    }
    private fun drop(g: Gl) { tool?.let { g.scene.removeEntities(it.all); g.engine.flushAndWait(); g.loader.destroyAsset(it.asset) }; tool = null; toolId = "" }
    fun reframe() { current?.let { orbit.frame(it.lo, it.hi, aspect, it.zoom, it.yaw, false) } }

    // ---------------------------------------------------------------- the place on the screen
    /** One place on the screen. When the screen changes, the old place keeps its last picture until it is gone, so nothing flashes. */
    private inner class Port(val view: TextureView) : TextureView.SurfaceTextureListener {
        var texture: SurfaceTexture? = null; var surface: Surface? = null; var swap: SwapChain? = null; var w = 0; var h = 0
        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) { handler.post { texture = st; w = width; h = height; resize() } }
        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) { handler.post { if (width != w || height != h) { w = width; h = height; resize() } } }
        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { handler.post { close(); texture = null; st.release() }; return false }
        override fun onSurfaceTextureUpdated(st: SurfaceTexture) { if (ready.value === view) guard.look(view) }
        /** Very sharp screens do not need every pixel: the picture is drawn a little smaller and enlarged by the screen. */
        fun resize() { val st = texture ?: return; val g = gl; close(); if (w <= 0 || h <= 0) return; val (a, b) = size(); st.setDefaultBufferSize(a, b); if (g != null) open(g) }
        fun open(g: Gl) { val st = texture ?: return; if (swap != null || w <= 0 || h <= 0) return; val s = Surface(st); surface = s; swap = g.engine.createSwapChain(s) }
        fun size(): Pair<Int, Int> { val f = min(1f, when { BuildConfig.EMULATOR -> 420f; quality == Quality.High -> 1440f; quality == Quality.Saver || step > 2 -> 720f; step > 1 -> 800f; step > 0 -> 920f; else -> 1080f } / w); return max(1, (w * f).toInt()) to max(1, (h * f).toInt()) }
        fun close() { val g = gl; swap?.let { if (g != null) { g.engine.destroySwapChain(it); g.engine.flushAndWait() } }; swap = null; surface?.release(); surface = null }
    }
    @Volatile private var port: Port? = null
    fun attach(tv: TextureView) {
        val p = Port(tv); val old = port; port = p; tv.surfaceTextureListener = p
        handler.post { old?.close(); fresh = if (drawn != null && drawn == current) 0 else -1 }; if (tv.isAvailable) tv.surfaceTexture?.let { p.onSurfaceTextureAvailable(it, tv.width, tv.height) }
        scope.launch { setup() ?: return@launch; if (port === p) start() }
    }
    fun detach(tv: TextureView) { ready.compareAndSet(tv, null); val p = port ?: return; if (p.view !== tv) return; port = null; stop(); onFrame = null; handler.post { p.close() } }

    /** The size message can arrive before the engine is ready, so this is also checked on every frame. */
    private fun fit(g: Gl, p: Port) { val (w, h) = p.size(); if (w == width && h == height) return; width = w; height = h; g.view.viewport = Viewport(0, 0, w, h); aspect = w.toFloat() / h; current?.let { orbit.frame(it.lo, it.hi, aspect, it.zoom, it.yaw, true) } }

    // ---------------------------------------------------------------- the clock
    private val loop = object : Choreographer.FrameCallback { override fun doFrame(now: Long) { if (!running) return; Choreographer.getInstance().postFrameCallback(this); frame(now) } }
    private fun start() { if (running || port == null) return; running = true; handler.post { last = 0; since = 0; beat = 0; Choreographer.getInstance().removeFrameCallback(loop); Choreographer.getInstance().postFrameCallback(loop) } }
    private fun stop() { running = false; handler.post { ears?.silence(); if (!proven) mark(false) } }
    fun pause() = stop()
    fun resume() { if (port != null && gl != null) start() }

    /** Changes when the phone is too slow (step) or draws something wrong (safe). Both are remembered. */
    private var step = 0; private var safe = false; private var shown = 0; private var beat = 0L; private var called = 0L; private var since = 0L; private var wanted = 0; private var made = 0; private var slow = 0; @Volatile private var rate = 0f
    private val guard = Guard { what -> scope.launch { trouble(what) } }

    /** Compares the pictures that were wanted with those that the graphics chip could make. Phones differ, so "Auto" finds the right amount of detail by itself. */
    private fun pace(now: Long, ok: Boolean) {
        if (since == 0L) { since = now; wanted = 0; made = 0; return }; wanted++; if (ok) made++; val span = now - since; if (span < 2_500_000_000L) return
        val share = made / wanted.toFloat(); rate = made * 1e9f / span; since = now; wanted = 0; made = 0; if (quality != Quality.Auto || BuildConfig.EMULATOR) return
        slow = if (share < .8f) slow + 1 else 0; if (slow < 2 || step >= 3) return
        slow = 0; since = 0; step++; memory.edit { putInt("step", step) }; android.util.Log.i("Spotter3D", "too slow, now step $step"); gl?.look?.quality(quality, step, safe); port?.resize()
    }
    /** The picture on the screen was wrong. First only simple functions are used. If that does not help, the other graphics method comes with the next start of the app. */
    private fun trouble(what: String) {
        val g = gl ?: return; android.util.Log.w("Spotter3D", "wrong picture: $what")
        if (!safe) { safe = true; memory.edit(commit = true) { putBoolean("safe", true) }; g.look.quality(quality, step, true); port?.resize() }
        else { memory.edit(commit = true) { putBoolean("safe", false); putInt("method", memory.getInt("method", 0) + 1) }; stop(); failed.value = true }
    }

    private fun frame(now: Long) {
        val g = gl ?: return; val p = port ?: return; val d = now - called; called = now; if (d in 1..60_000_000) beat = if (beat == 0L) d else min(beat + beat / 50, d)
        val gap = if (quality == Quality.Saver) 32_000_000L else if (beat > 9_500_000L) beat * 6 / 10 else 15_500_000L; if (now - lastDraw < gap) return // about 60 pictures per second are enough, also on a 120 Hz screen
        if (p.swap == null) p.open(g); val sw = p.swap ?: return; val c = clip ?: return; val s = drawn ?: return; fit(g, p)
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(.1f); last = now; lastDraw = now
        if (scrub >= 0) time = scrub * c.seconds else if (playing) time += dt * speed
        orbit.step(dt); c.cursor(time, cur); val ph = c.phaseAt(cur); val br = c.breathAt(cur); val moving = if (dt > 0) abs(ph - phase0) / dt else 0f; phase0 = ph
        life.step(dt, br, if (br == 2) .25f else min(1f, moving * 1.3f) * if (br == 0) .8f else .35f); mirrorOn = orbit.sees(MIRROR, aspect) && quality != Quality.Saver && step < 2 && !safe; g.view.setVisibleLayers(0xff, if (mirrorOn) 3 else 1)
        pose(g, c); onFrame?.invoke(ph, br); if (scrub < 0 && playing) ears?.moment(s, c, time, ph, br, dt) else ears?.silence()
        val e = orbit.eye; g.camera.setProjection(orbit.fov.toDouble(), aspect.toDouble(), .08, 40.0, Camera.Fov.VERTICAL); g.camera.lookAt(e[0].toDouble(), e[1].toDouble(), e[2].toDouble(), orbit.cx.toDouble(), orbit.cy.toDouble(), orbit.cz.toDouble(), 0.0, 1.0, 0.0)
        if (!proven && shown == 0) mark(true); val ok = g.renderer.beginFrame(sw, now); pace(now, ok); if (!ok) return
        g.renderer.render(g.view); g.renderer.endFrame(); if (fresh >= 0 && ++fresh == 3) { ready.value = p.view; fresh = -1 }
        if (++shown == 25 && !proven) { proven = true; marked = false; memory.edit { putBoolean("starting", false); putInt("ends", 0); putString("works", phone) } }
    }

    private val head by lazy { jointNames.indexOf("head") }
    private fun joint(c: Clip, i: Int, out: FloatArray) { if (i < c.jointCount) c.joint(i, cur, out) else { out[0] = 0f; out[1] = 0f; out[2] = 0f; out[3] = 1f } }
    private fun pose(g: Gl, c: Clip) {
        val tm = g.engine.transformManager; val rm = g.engine.renderableManager; val bodies = if (mirrorOn) listOf(g.body, g.twin) else listOf(g.body); tm.openLocalTransformTransaction()
        if (personShown) {
            for (i in g.body.joints.indices) { if (i >= c.jointCount) break; c.joint(i, cur, q); if (i == head) nudge(q, life.headX, life.headY); if (i == g.pelvis) c.hipAt(cur, t) else g.restT[i].copyInto(t); Clip.matrix(t, q, 1f, 1f, 1f, m); for (b in bodies) if (b.joints[i] != 0) tm.setTransform(tm.getInstance(b.joints[i]), m) }
            for (i in g.eyeRest.indices) { q[0] = 0f; q[1] = 0f; q[2] = 0f; q[3] = 1f; nudge(q, life.eyeY, life.eyeX); t[0] = 0f; t[1] = 0f; t[2] = 0f; Clip.matrix(t, q, 1f, 1f, 1f, g.eyeM); android.opengl.Matrix.multiplyMM(m, 0, g.eyeRest[i], 0, g.eyeM, 0); for (b in bodies) if (i < b.eyes.size) tm.setTransform(tm.getInstance(b.eyes[i]), m) }
        }
        tool?.let { o ->
            for (i in o.nodes.indices) { if (o.nodes[i] != 0) tm.setTransform(tm.getInstance(o.nodes[i]), o.rest[i]); if (mirrorOn && o.nodes2[i] != 0) tm.setTransform(tm.getInstance(o.nodes2[i]), o.rest[i]) }
            for (p in c.parts) { val e = o.nodes.getOrElse(p.node) { 0 }; if (e == 0) continue; Clip.mixVec(p.t, 3, cur, t); Clip.mixQuat(p.q, cur, q); Clip.mixVec(p.s, 3, cur, sc); Clip.matrix(t, q, sc[0], sc[1], sc[2], m); tm.setTransform(tm.getInstance(e), m); if (mirrorOn && o.nodes2[p.node] != 0) tm.setTransform(tm.getInstance(o.nodes2[p.node]), m) }
        }
        tm.commitLocalTransformTransaction(); if (!personShown) return
        val k = cloth; if (k != null) { k.update({ i, o -> joint(c, i, o) }, wTee, wShorts); wTee[k.tee] = life.air }
        w3[0] = life.blink; w3[1] = life.mouth; w3[2] = life.effort
        for (b in bodies) { b.animator.updateBoneMatrices(); for (e in b.face) rm.setMorphWeights(rm.getInstance(e), w3); if (k != null) { for (e in b.tee) rm.setMorphWeights(rm.getInstance(e), wTee); for (e in b.shorts) rm.setMorphWeights(rm.getInstance(e), wShorts) } }
    }
    /** A very small extra turn: x = nod, y = turn. */
    private fun nudge(q: FloatArray, x: Float, y: Float) { val a = x / 2; val b = y / 2; val (qx, qy, qz, qw) = q; q[0] = qx + a * qw + (-b) * -qz; q[1] = qy + b * qw - a * qz; q[2] = qz + a * qy - b * qx; q[3] = qw - a * qx - b * qy }
    companion object {
        /** 0 = OpenGL, 1 = Vulkan, 2 = still pictures. The next one is used after the app ended two times while the driver was starting. */
        internal fun method(m: android.content.SharedPreferences): Int {
            if (m.getBoolean("starting", false)) { val n = m.getInt("ends", 0) + 1; m.edit(commit = true) { putBoolean("starting", false); putInt("ends", if (n < 2) n else 0); if (n >= 2) putInt("method", m.getInt("method", 0) + 1) } }
            return m.getInt("method", 0)
        }
        const val MIRROR_Z = -6.2f; private val MIRROR = arrayOf(listOf(-5.2f, .3f, MIRROR_Z), listOf(5.2f, .3f, MIRROR_Z), listOf(5.2f, 2.8f, MIRROR_Z), listOf(-5.2f, 2.8f, MIRROR_Z))
        /** Too small to see in the mirror. */
        private val FAR_SKIP = setOf("m_fuzz", "m_hair_thin")
    }
}
