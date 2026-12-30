package com.spotter.coach

import android.app.Application
import com.spotter.coach.coach.DeepSeek
import com.spotter.coach.data.*
import com.spotter.coach.domain.*
import com.spotter.coach.health.Health
import com.spotter.coach.notify.Notify
import com.spotter.coach.three.Stage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant

data class Rest(val endAt: Long, val total: Int, val next: String)
class RestTimer { val state = MutableStateFlow<Rest?>(null); fun start(seconds: Int, next: String) { state.value = Rest(System.currentTimeMillis() + seconds * 1000L, seconds, next) }; fun stop() { state.value = null } }

open class SpotterApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val catalog by lazy { Catalog.load(this) }
    private val db by lazy { SpotterDb.open(this) }
    open val dao: SpotterDao by lazy { db.dao() }
    val settings by lazy { SettingsStore(this) }
    val health by lazy { Health(this) }
    open val deepSeek: DeepSeek by lazy { if (BuildConfig.EMULATOR) DeepSeek("http://127.0.0.1:8787") else DeepSeek() } // tests on the virtual phone use a pretend server on the computer
    open suspend fun apiKey(): String? = settings.readApiKey()
    val rest = RestTimer()
    val workouts by lazy { Workouts(this) }
    val sounds by lazy { com.spotter.coach.three.Sounds(this) }
    val stage by lazy { Stage(this, catalog.joints).also { it.ears = sounds } }
    /** Makes movements from the words of the coach. */
    val poser by lazy { com.spotter.coach.three.Poser.read(assets.open("rig.json").bufferedReader().use { it.readText() }) }
    private var beatAt = 0L
    /** Live heart rate. During a workout it is saved every 5 seconds. */
    val pulse by lazy { com.spotter.coach.health.Pulse(this, scope) { bpm -> val now = System.currentTimeMillis(); if (now - beatAt >= 5000 && dao.activeSession().first() != null) { beatAt = now; dao.insert(HeartSample(at = now, bpm = bpm)) } } }
    val coach by lazy { com.spotter.coach.coach.CoachModel(this) }

    override fun onCreate() { super.onCreate(); Notify.channels(this); scope.launch { runCatching { settings.upgrade(); val p = settings.prefs.first(); if (p.onboarded) Notify.schedule(this@SpotterApp, p) } } }
}

/** Everything that changes a workout goes through here. */
class Workouts(private val app: SpotterApp) {
    private val dao get() = app.dao

    suspend fun start(day: PlanDay): Long {
        dao.activeSession().first()?.let { return it.id }
        val id = dao.insert(Session(startedAt = System.currentTimeMillis(), title = day.title, day = day.key))
        day.items.forEachIndexed { i, item -> addSets(id, item.exercise, i, item.sets, item.seconds) }; return id
    }
    suspend fun startWith(e: Exercise): Long {
        dao.activeSession().first()?.let { s -> add(s.id, e); return s.id }
        val id = dao.insert(Session(startedAt = System.currentTimeMillis(), title = "Free workout")); addSets(id, e, 0, e.sets); return id
    }
    suspend fun add(session: Long, e: Exercise) { val have = dao.sets(session); if (have.none { it.exerciseId == e.id }) addSets(session, e, (have.maxOfOrNull { it.exerciseOrder } ?: -1) + 1, e.sets) }
    private suspend fun addSets(session: Long, e: Exercise, order: Int, n: Int, seconds: Int? = null) {
        val recent = dao.recentSets(e.id); val s = Progress.suggest(e, recent); val lastTime = recent.firstOrNull()
        repeat(n.coerceAtLeast(1)) { k -> dao.insert(SetEntry(sessionId = session, exerciseId = e.id, exerciseOrder = order, setIndex = k, weightKg = s?.weightKg ?: lastTime?.weightKg ?: 0f, reps = if (e.isTimed) 0 else e.repRange.last, seconds = if (e.isTimed) seconds ?: e.targetSeconds else 0)) }
    }
    suspend fun addSet(last: SetEntry) { dao.insert(last.copy(id = 0, setIndex = last.setIndex + 1, done = false, at = 0)) }

    /** Marks a set and starts the rest timer. Returns text when it is a new best. */
    suspend fun setDone(s: SetEntry, done: Boolean): String? {
        dao.update(s.copy(done = done, at = if (done) System.currentTimeMillis() else 0))
        if (!done) { app.rest.stop(); Notify.cancelRest(app); return null }
        val e = app.catalog.ex(s.exerciseId) ?: return null; val all = dao.sets(s.sessionId); val open = all.filter { !it.done && it.id != s.id }; val here = all.indexOfFirst { it.id == s.id }
        val next = open.firstOrNull { all.indexOf(it) > here } ?: open.firstOrNull() // first what comes after this set, then what was skipped before
        if (next != null && e.rest > 0) { val name = app.catalog.ex(next.exerciseId)?.let(app.catalog::title).orEmpty(); app.rest.start(e.rest, name); Notify.startRest(app, e.rest, name) } else { app.rest.stop(); Notify.cancelRest(app) }
        if (!e.usesWeight || s.weightKg <= 0f) return null
        val best = dao.bestWeight(e.id, s.sessionId) ?: return null; val already = all.any { it.id != s.id && it.exerciseId == s.exerciseId && it.done && it.weightKg >= s.weightKg }
        return if (s.weightKg > best && !already) "${app.catalog.title(e)}: ${com.spotter.coach.coach.Coach.trim(s.weightKg)} kg" else null
    }

    /** Ends the workout. An empty workout is removed. Returns false when nothing was done. */
    suspend fun finish(id: Long): Boolean {
        app.rest.stop(); Notify.cancelRest(app); val s = dao.session(id) ?: return false; val done = dao.sets(id).filter { it.done }
        if (done.isEmpty()) { dao.deleteSession(id); return false }
        dao.deleteUndone(id); val end = System.currentTimeMillis(); dao.update(s.copy(endedAt = end)); app.pulse.close()
        if (app.settings.prefs.first().saveToHealth) runCatching { app.health.saveWorkout(s.title, Instant.ofEpochMilli(s.startedAt), Instant.ofEpochMilli(end), done.map { it.exerciseId }.distinct().mapNotNull { app.catalog.ex(it)?.let(app.catalog::title) }.joinToString()) }
        return true
    }
    suspend fun cancel(id: Long) { app.rest.stop(); app.pulse.close(); Notify.cancelRest(app); dao.deleteSession(id) }
}
