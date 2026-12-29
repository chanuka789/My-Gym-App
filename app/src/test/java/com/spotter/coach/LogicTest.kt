package com.spotter.coach

import com.spotter.coach.coach.Coach
import com.spotter.coach.coach.CoachException
import com.spotter.coach.coach.DeepSeek
import com.spotter.coach.data.*
import com.spotter.coach.domain.Plan
import com.spotter.coach.domain.Progress
import com.spotter.coach.health.DayPoint
import com.spotter.coach.health.HealthDay
import com.spotter.coach.notify.Notify
import com.spotter.coach.three.Clip
import com.spotter.coach.three.Orbit
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

class LogicTest {
    private val c = Catalog.parse(File("src/main/assets/catalog.json").readText()); private val press = c.ex("chest_press_wide")!!
    private fun s(session: Long, kg: Float, reps: Int) = SetEntry(sessionId = session, exerciseId = press.id, exerciseOrder = 0, setIndex = 0, weightKg = kg, reps = reps, done = true)

    @Test fun `weight goes up only after two full workouts`() {
        assertNull(Progress.suggest(press, emptyList())); assertEquals(20f, Progress.suggest(press, listOf(s(1, 20f, 12)))!!.weightKg)
        val up = Progress.suggest(press, listOf(s(2, 20f, 12), s(2, 20f, 12), s(1, 20f, 12)))!!; assertEquals(22.5f, up.weightKg); assertTrue(up.up)
        assertEquals(20f, Progress.suggest(press, listOf(s(2, 20f, 11), s(1, 20f, 12)))!!.weightKg); assertEquals(20f, Progress.suggest(press, listOf(s(2, 20f, 12), s(1, 17.5f, 12)))!!.weightKg)
        assertTrue(Progress.suggest(press, listOf(s(2, 40f, 7), s(1, 40f, 8)))!!.weightKg < 40f)
    }
    @Test fun `streak counts weeks and allows an empty current week`() { val t = LocalDate.of(2026, 12, 29); assertEquals(0, Progress.weekStreak(emptyList(), t)); assertEquals(1, Progress.weekStreak(listOf(t), t)); assertEquals(2, Progress.weekStreak(listOf(t.minusWeeks(1), t.minusWeeks(2)), t)); assertEquals(1, Progress.weekStreak(listOf(t, t.minusWeeks(2)), t)) }
    @Test fun `plan days rotate and training days are found`() { val d = Plan.days(c, Prefs(), 1); assertEquals("A", Plan.next(d, null).key); assertEquals("B", Plan.next(d, "A").key); assertEquals("A", Plan.next(d, "C").key); assertEquals(LocalDate.of(2026, 12, 30), Plan.nextTrainingDay(Prefs(), LocalDate.of(2026, 12, 29))); assertEquals(2, Plan.week(Prefs(planStart = LocalDate.of(2026, 12, 22).toEpochDay()), LocalDate.of(2026, 12, 29))) }
    @Test fun `reminder is set for the next training day`() { val p = Prefs(); assertEquals(LocalDateTime.of(2026, 12, 30, 18, 0), Notify.nextReminder(p, LocalDateTime.of(2026, 12, 29, 20, 0))); assertEquals(LocalDateTime.of(2027, 1, 1, 18, 0), Notify.nextReminder(p, LocalDateTime.of(2026, 12, 30, 18, 0))); assertNull(Notify.nextReminder(p.copy(remind = false), LocalDateTime.now())) }

    @Test fun `coach links are found and hidden from the text`() {
        val a = Coach.parse("This is a **pec deck**.\n[[machine:pec_deck]] [[exercise:pec_deck_fly]] [[machine:not_real]]", c); assertEquals("This is a pec deck.", a.text); assertEquals(listOf("pec_deck"), a.machines); assertEquals(listOf("pec_deck_fly"), a.exercises)
        assertEquals("Try this", Coach.parse("Try this [[exerc", c).text)
    }
    @Test fun `the coach sees only what the user allows`() {
        val h = HealthDay(steps = 4321, restingHr = 61); val off = Coach.system(c, Prefs(shareProfile = false, shareWorkouts = false, shareHealth = false), listOf(Session(1, 1, 2, "Full body A")), listOf(s(1, 33f, 9)), 81.5f, h)
        listOf("4321", "81.5", "33kg", "age 25").forEach { assertFalse(it, off.contains(it)) }; val on = Coach.system(c, Prefs(shareHealth = true), listOf(Session(1, 1, 2, "Full body A")), listOf(s(1, 33f, 9)), 81.5f, h); listOf("4321", "81.5", "33kg x9", "age 25", "pec_deck = Pec deck").forEach { assertTrue(it, on.contains(it)) }
    }
    @Test fun `DeepSeek answers arrive piece by piece and photos are attached`() = runTest {
        MockWebServer().use { w -> w.start(); w.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "text/event-stream").body("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":\"\"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\n: keep-alive\n\ndata: {\"choices\":[{\"delta\":{\"content\":\" there\"}}]}\n\ndata: [DONE]\n\n").build())
            val out = DeepSeek(w.url("/").toString().trimEnd('/')).ask("k", "sys", listOf(DeepSeek.Turn(true, "", "QUJD"))).toList(); assertEquals("Hello there", out.joinToString("")); val r = w.takeRequest(); assertEquals("Bearer k", r.headers["Authorization"]); assertEquals("/chat/completions", r.url.encodedPath)
            val b = Json.parseToJsonElement(r.body!!.utf8()).jsonObject; assertEquals("deepseek-flash", b["model"]!!.jsonPrimitive.content); assertEquals("disabled", b["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content); assertTrue(b["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content.startsWith("data:image/jpeg;base64,QUJD")) }
    }
    @Test fun `a renamed DeepSeek model is replaced by the closest one`() = runTest {
        MockWebServer().use { w -> w.start(); w.enqueue(MockResponse.Builder().code(400).build()); w.enqueue(MockResponse.Builder().body("{\"data\":[{\"id\":\"deepseek-pro-9\"},{\"id\":\"deepseek-flash-9\"}]}").build()); repeat(2) { w.enqueue(MockResponse.Builder().body("data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}\n\ndata: [DONE]\n\n").build()) }
            val d = DeepSeek(w.url("/").toString().trimEnd('/')); repeat(2) { assertEquals("Hi", d.ask("k", "s", listOf(DeepSeek.Turn(true, "hi"))).toList().joinToString("")) }
            val seen = List(4) { w.takeRequest() }; assertEquals("/models", seen[1].url.encodedPath); listOf(2, 3).forEach { assertTrue(seen[it].body!!.utf8().contains("deepseek-flash-9")) } }
    }
    @Test fun `DeepSeek problems are explained in plain words`() = runTest { MockWebServer().use { w -> w.start(); w.enqueue(MockResponse.Builder().code(401).build()); w.enqueue(MockResponse.Builder().code(402).build()); val d = DeepSeek(w.url("/").toString().trimEnd('/')); listOf("key", "balance").forEach { k -> val e = runCatching { d.ask("k", "s", listOf(DeepSeek.Turn(true, "hi"))).toList() }.exceptionOrNull(); assertTrue("$e", e is CoachException && e.message!!.contains(k)) } } }

    @Test fun `backup keeps everything and refuses wrong files`() {
        val b = BackupFile(createdAt = 5, prefs = Prefs(onboarded = true, days = listOf(2, 4), customDays = mapOf("A" to listOf("plank"))), sessions = listOf(Session(3, 1, 2, "Full body A", day = "A")), sets = listOf(s(3, 20f, 10)), weights = listOf(BodyWeight(1, 1, 80f)), notes = listOf(MachineNote("pec_deck", "Seat 4", null, true)))
        assertEquals(b, Backup.decode(Backup.encode(b))); assertTrue(runCatching { Backup.decode("{\"hello\":1}") }.isFailure); assertTrue(runCatching { Backup.decode(Backup.encode(b.copy(sessions = emptyList()))) }.isFailure); assertTrue(runCatching { Backup.decode(Backup.encode(b).replace("\"spotter\"", "\"other\"")) }.isFailure)
    }
    @Test fun `recovery hint uses sleep and heart rate`() { val d = LocalDate.of(2026, 12, 29); val w = (1..6).map { DayPoint(d.minusDays(it.toLong()), 0, 60, 400) }; assertTrue(HealthDay(sleepMin = 300, restingHr = 60, week = w).recovery!!.contains("Short sleep")); assertTrue(HealthDay(sleepMin = 400, restingHr = 70, week = w).recovery!!.contains("resting heart rate")); assertNull(HealthDay(sleepMin = 400, restingHr = 60, week = w).recovery) }
    @Test fun `belt lines jump back without sliding`() { val o = FloatArray(3); Clip.mixVec(floatArrayOf(0f, 0f, -.29f, 0f, 0f, 0f), 3, floatArrayOf(0f, 1f, .5f), o); assertEquals(-.29f, o[2]); Clip.mixVec(floatArrayOf(0f, 0f, 0f, 0f, 0f, .1f), 3, floatArrayOf(0f, 1f, .5f), o); assertEquals(.05f, o[2], 1e-4f) }
    @Test fun `labels are drawn at the right place`() { val o = Orbit().apply { frame(listOf(-.5f, 0f, -.5f), listOf(.5f, 1.8f, .5f), 1f, 1f, 0f, true) }; val m = o.project(listOf(0f, .9f, 0f), 1f)!!; assertEquals(.5f, m.first, .01f); assertEquals(.5f, m.second, .01f); assertTrue(o.project(listOf(.4f, .9f, 0f), 1f)!!.first > .6f); assertTrue(o.project(listOf(0f, 1.7f, 0f), 1f)!!.second < .25f) }
}
