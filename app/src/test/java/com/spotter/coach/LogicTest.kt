package com.spotter.coach

import com.spotter.coach.coach.*
import com.spotter.coach.data.*
import com.spotter.coach.domain.Plan
import com.spotter.coach.domain.Progress
import com.spotter.coach.health.DayPoint
import com.spotter.coach.health.HealthDay
import com.spotter.coach.health.Pulse
import com.spotter.coach.notify.Notify
import com.spotter.coach.three.*
import com.spotter.coach.ui.Markdown
import com.spotter.coach.ui.Md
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

    @Test fun `follow-up questions are taken out of the answer`() {
        val (t, q) = Coach.split("Start light.\n<next>Show me the mistakes | How heavy?</next>"); assertEquals("Start light.", t); assertEquals(listOf("Show me the mistakes", "How heavy?"), q)
        assertEquals("Start light." to emptyList<String>(), Coach.split("Start light.\n<next>Show me")); assertEquals("Start light.", Coach.split("Start light.\n<ne").first); assertEquals("A <b", Coach.split("A <b").first)
    }
    @Test fun `the coach sees only what the user allows`() {
        val h = HealthDay(steps = 4321, restingHr = 61); val l = listOf(Session(1, 1, 2, "Full body A")); val off = Coach.today(c, Prefs(shareProfile = false, shareWorkouts = false, shareHealth = false), l, null, 81.5f, h, emptyList())
        listOf("4321", "81.5", "Full body A", "age 25").forEach { assertFalse(it, off.contains(it)) }; val on = Coach.today(c, Prefs(), l, null, 81.5f, h, listOf(CoachNote(7, 1, "likes mornings"))); listOf("4321", "81.5", "Full body A", "age 25", "7: likes mornings").forEach { assertTrue(it, on.contains(it)) }; assertTrue(Coach.rules(c).contains("pec_deck = Pec deck"))
    }
    private fun user(t: String) = buildJsonObject { put("role", "user"); put("content", t) }
    @Test fun `DeepSeek thoughts, text and tools arrive piece by piece`() = runTest {
        MockWebServer().use { w -> w.start(); w.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "text/event-stream").body("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":null,\"reasoning_content\":\"Hm\"}}]}\n\n: keep-alive\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"c1\",\"type\":\"function\",\"function\":{\"name\":\"get_plan\",\"arguments\":\"\"}}]}}]}\n\ndata: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{}\"}}]}}]}\n\ndata: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}],\"usage\":{\"total_tokens\":12}}\n\ndata: [DONE]\n\n").build())
            val out = DeepSeek(w.url("/").toString().trimEnd('/')).stream("k", listOf(user("hi"))).toList(); assertEquals(listOf(DeepSeek.Thought("Hm"), DeepSeek.Text("Hello"), DeepSeek.Call(0, "c1", "get_plan", ""), DeepSeek.Call(0, null, null, "{}"), DeepSeek.End("tool_calls", 12)), out); val r = w.takeRequest(); assertEquals("Bearer k", r.headers["Authorization"]); assertEquals("/chat/completions", r.url.encodedPath)
            val b = Json.parseToJsonElement(r.body!!.utf8()).jsonObject; assertEquals("deepseek-flash", b["model"]!!.jsonPrimitive.content); assertEquals("enabled", b["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content); assertFalse(b.containsKey("tool_choice")) }
    }
    @Test fun `a renamed DeepSeek model is replaced by the closest one`() = runTest {
        MockWebServer().use { w -> w.start(); w.enqueue(MockResponse.Builder().code(400).build()); w.enqueue(MockResponse.Builder().body("{\"data\":[{\"id\":\"deepseek-pro-9\"},{\"id\":\"deepseek-flash-9\"}]}").build()); repeat(2) { w.enqueue(MockResponse.Builder().body("data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}\n\ndata: [DONE]\n\n").build()) }
            val d = DeepSeek(w.url("/").toString().trimEnd('/')); repeat(2) { assertEquals("Hi", d.short("k", "hi")) }
            val seen = List(4) { w.takeRequest() }; assertEquals("/models", seen[1].url.encodedPath); listOf(2, 3).forEach { assertTrue(seen[it].body!!.utf8().contains("deepseek-flash-9")) } }
    }
    @Test fun `DeepSeek problems are explained in plain words`() = runTest { MockWebServer().use { w -> w.start(); w.enqueue(MockResponse.Builder().code(401).build()); w.enqueue(MockResponse.Builder().code(402).build()); val d = DeepSeek(w.url("/").toString().trimEnd('/')); listOf("key", "balance").forEach { k -> val e = runCatching { d.short("k", "hi") }.exceptionOrNull(); assertTrue("$e", e is CoachException && e.message!!.contains(k)) } } }

    @Test fun `text of the coach is split into headings, lists and tables`() {
        val l = Markdown.parse("## Plan\nHello **you**\nsecond line\n\n- one\n  - two\n1. first\n| A | B |\n|---|:-:|\n| 1 | 2 |\n```\ncode\n```\n> note"); assertEquals(listOf("Head", "Para", "Item", "Item", "Item", "Table", "Code", "Quote"), l.map { it::class.simpleName }); assertEquals(1, (l[3] as Md.Item).depth); assertEquals(listOf(listOf("A", "B"), listOf("1", "2")), (l[5] as Md.Table).rows)
        fun plain(s: String) = Markdown.inline(s, androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.graphics.Color.Gray).text
        assertEquals("Hello you and 2 * 3", plain("Hello **you** and 2 * 3")); assertEquals("almost bold", plain("almost **bold")); assertEquals("site x", plain("[site](https://a.b) `x`"))
    }
    @Test fun `answer parts can be saved and read again`() { val l = listOf(Think("a", 900), Step("get_plan", "Reading", "3 days", 1), Say("Hi"), MoveCard("plank", "mistake"), ChartCard("T", "bar", listOf("a"), listOf(Line("x", listOf(1f, null)))), ChangeCard("C", "d", buildJsonObject { put("do", "settings") }), AskCard(listOf("q"))); assertEquals(l, Blocks.read(Blocks.write(l))); assertEquals(emptyList<Block>(), Blocks.read("broken")) }
    @Test fun `heart rate values of a sensor are read correctly`() { assertEquals(72 to true, Pulse.read(byteArrayOf(0, 72))); assertEquals(300.coerceAtMost(200) to true, Pulse.read(byteArrayOf(1, 200.toByte(), 0))); assertEquals(150 to false, Pulse.read(byteArrayOf(4, 150.toByte()))); assertEquals(150 to true, Pulse.read(byteArrayOf(6, 150.toByte()))); assertNull(Pulse.read(byteArrayOf(0, 0))); assertNull(Pulse.read(byteArrayOf(1, 5))) }

    private val poser = Poser.read(File("src/main/assets/rig.json").readText()); private fun motion(s: String) = poser.make(Json.parseToJsonElement(s).jsonObject) { null }
    @Test fun `a movement of the coach stands on the floor and stays human`() {
        val m = motion("""{"title":"Squat","seconds":3,"hold":"dumbbells","keys":[{"at":0,"arms":{"front":0,"out":8}},{"at":0.5,"body":{"lean":30},"legs":{"front":95,"knee":100},"arms":{"front":10,"elbow":400}}]}"""); assertEquals("dumbbells", m.equipment); assertTrue(m.fixes > 0); assertEquals(36, m.clip.keys); assertEquals(53, m.clip.jointCount); assertTrue("floor ${m.lo[1]}", m.lo[1] in -.12f..0.02f); assertTrue("height ${m.hi[1]}", m.hi[1] in 1.6f..2.0f)
        val cur = FloatArray(5); val q = FloatArray(4); val v = FloatArray(3); m.clip.cursor(0f, cur); m.clip.hipAt(cur, v); val top = v.toList(); m.clip.cursor(1.5f, cur); m.clip.hipAt(cur, v); assertNotEquals(top, v.toList()); for (k in 0..30) { m.clip.cursor(k * .1f, cur); for (j in 0 until 53) { m.clip.joint(j, cur, q); assertEquals(1f, q.map { it * it }.sum(), .01f) } }; assertEquals(listOf(1, 2), m.clip.parts.map { it.node }.sorted())
    }
    @Test fun `the person can lie, sit and hang`() { val lie = motion("""{"position":"lie_back","keys":[{"at":0}]}"""); assertTrue("${lie.hi}", lie.hi[1] < .6f); val sit = motion("""{"position":"sit","seat":0.45,"keys":[{"at":0}]}"""); assertTrue("${sit.hi}", sit.hi[1] in 1.2f..1.6f); val hang = motion("""{"position":"hang","keys":[{"at":0,"arms":{"front":178}}]}"""); assertTrue("${hang.lo} ${hang.hi}", hang.hi[1] in 2.1f..2.5f); assertTrue(motion("{}").clip.keys >= 24) }
    @Test fun `movements between two keys are smooth`() { val o = FloatArray(3); val a = floatArrayOf(0f, 0f, 0f, 0f, 1f / 9, 0f, 0f, .0f, 0f, 0f, 0f, 0f); val c = Clip.of(4f, FloatArray(4), ByteArray(4), arrayOf(floatArrayOf(0f, 0f, 0f, 1f)), a, emptyList()); val cur = FloatArray(5); var before = 0f; for (k in 0..200) { c.cursor(k * .01f, cur); c.hipAt(cur, o); assertTrue(kotlin.math.abs(o[1] - before) < .004f); before = o[1] } }
    @Test fun `the clothes rule gives calm values for every exercise`() { val f = File("src/main/assets/stage/cloth.bin"); val r = Cloth.read(java.nio.ByteBuffer.wrap(f.readBytes())); val t = FloatArray(r.tee + 1); val s = FloatArray(r.shorts); val cur = FloatArray(5); c.exercises.forEach { e -> val clip = Clip.read(java.nio.ByteBuffer.wrap(File("src/main/assets/clips/${e.id}.bin").readBytes())); for (k in 0..3) { clip.cursor(clip.seconds * k / 4, cur); r.update({ i, o -> clip.joint(i, cur, o) }, t, s); assertTrue("${e.id} ${t.toList()}", (t + s).all { it.isFinite() && kotlin.math.abs(it) < 6f }) } } }
    @Test fun `the camera stays inside the gym`() { val o = Orbit(); o.rooms = Rooms.read(java.nio.ByteBuffer.wrap(File("src/main/assets/stage/rooms.bin").readBytes())); o.frame(listOf(-1f, 0f, -1f), listOf(1f, 2.3f, 1f), .8f, 1f, 0f, true); for (y in 0..350 step 10) for (p in listOf(-4f, 11f, 40f, 70f)) { o.yaw = y.toFloat(); o.look(y.toFloat()); o.pitch = p; repeat(90) { o.step(.033f) }; val e = o.eye; assertTrue("$y $p ${e.toList()}", e[0] in -7f..7f && e[1] in .05f..3.9f && e[2] in -6.2f..8.2f); assertTrue(o.fov in 28f..62f) } }
    @Test fun `every sound of every movement exists`() { val have = File("src/main/assets/sounds").list()!!.map { it.removeSuffix(".ogg") }.toSet(); c.exercises.forEach { e -> e.snd?.let { s -> s.loop?.let { assertTrue(it, it in have) }; s.events.forEach { x -> assertTrue("${e.id} ${x.name}", x.name in have || x.name + "_1" in have); assertTrue(x.at in 0f..1f && x.gain in 0f..1f) } } }; listOf("in_1", "out_1", "room", "bell").forEach { assertTrue(it, it in have) } }
    @Test fun `energy and heart zones are sensible`() { assertEquals(2, Progress.heartZone(25, 120)); assertEquals(5, Progress.heartZone(25, 185)); assertTrue(Progress.kcalPerMinute(150, 80f, 25) in 9f..14f); val sets = listOf(s(1, 40f, 10), s(1, 40f, 10)); assertTrue(Progress.kcal(sets, c, 80f, 1800) in 80..220) }
    @Test fun `plan days can be renamed, added, hidden and get their own sets`() { val p = Prefs(customDays = mapOf("D" to listOf("plank", "treadmill_walk", "bench_press")), customNames = mapOf("D" to "Short day"), customSets = mapOf("D/bench_press" to 5), customSeconds = mapOf("D/treadmill_walk" to 600), hiddenDays = listOf("B")); val d = Plan.days(c, p, 1); assertEquals(listOf("A", "C", "D"), d.map { it.key }); val x = d.last(); assertEquals("Short day", x.title); assertEquals(5, x.items.last().sets); assertEquals(600, x.items[1].seconds) }

    @Test fun `backup keeps everything and refuses wrong files`() {
        val b = BackupFile(createdAt = 5, prefs = Prefs(onboarded = true, days = listOf(2, 4), customDays = mapOf("A" to listOf("plank"))), sessions = listOf(Session(3, 1, 2, "Full body A", day = "A")), sets = listOf(s(3, 20f, 10)), weights = listOf(BodyWeight(1, 1, 80f)), notes = listOf(MachineNote("pec_deck", "Seat 4", null, true)))
        assertEquals(b, Backup.decode(Backup.encode(b))); assertTrue(runCatching { Backup.decode("{\"hello\":1}") }.isFailure); assertTrue(runCatching { Backup.decode(Backup.encode(b.copy(sessions = emptyList()))) }.isFailure); assertTrue(runCatching { Backup.decode(Backup.encode(b).replace("\"spotter\"", "\"other\"")) }.isFailure)
    }
    @Test fun `recovery hint uses sleep and heart rate`() { val d = LocalDate.of(2026, 12, 29); val w = (1..6).map { DayPoint(d.minusDays(it.toLong()), 0, 60, 400) }; assertTrue(HealthDay(sleepMin = 300, restingHr = 60, week = w).recovery!!.contains("Short sleep")); assertTrue(HealthDay(sleepMin = 400, restingHr = 70, week = w).recovery!!.contains("resting heart rate")); assertNull(HealthDay(sleepMin = 400, restingHr = 60, week = w).recovery) }
    @Test fun `belt lines jump back without sliding`() { val o = FloatArray(3); Clip.mixVec(floatArrayOf(0f, 0f, -.29f, 0f, 0f, 0f), 3, floatArrayOf(0f, 1f, .5f, 1f, 0f), o); assertEquals(-.29f, o[2]); Clip.mixVec(floatArrayOf(0f, 0f, 0f, 0f, 0f, .1f), 3, floatArrayOf(0f, 1f, .5f, 1f, 0f), o); assertEquals(.05f, o[2], 1e-4f) }
    @Test fun `labels are drawn at the right place`() { val o = Orbit().apply { frame(listOf(-.5f, 0f, -.5f), listOf(.5f, 1.8f, .5f), 1f, 1f, 0f, true) }; val m = o.project(listOf(0f, .9f, 0f), 1f)!!; assertEquals(.5f, m.first, .01f); assertEquals(.5f, m.second, .01f); assertTrue(o.project(listOf(.4f, .9f, 0f), 1f)!!.first > .6f); assertTrue(o.project(listOf(0f, 1.7f, 0f), 1f)!!.second < .25f) }
}
