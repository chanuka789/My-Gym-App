package com.spotter.coach

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.spotter.coach.coach.*
import com.spotter.coach.data.*
import com.spotter.coach.domain.Plan
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import java.io.File

/** A false DeepSeek answers, and the coach really changes the plan, the workouts and the settings of the app. */
@RunWith(RobolectricTestRunner::class)
class AgentTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>(); private val web = MockWebServer(); private val tools get() = Tools(app)
    @Before fun start() { ShadowLog.stream = null; web.start(); app.fake = DeepSeek(web.url("/").toString().trimEnd('/')); runBlocking { app.settings.update { Prefs(onboarded = true, since = 2) } } }
    @After fun stop() { app.fake = null; web.close() }
    private fun sse(vararg d: String) = MockResponse.Builder().addHeader("Content-Type", "text/event-stream").body(d.joinToString("") { "data: {\"choices\":[{\"delta\":$it}]}\n\n" } + "data: [DONE]\n\n").build()
    private fun q(s: String) = JsonPrimitive(s).toString()
    private fun call(name: String, args: String, id: String = "c1") = "{\"tool_calls\":[{\"index\":0,\"id\":\"$id\",\"type\":\"function\",\"function\":{\"name\":\"$name\",\"arguments\":${q(args)}}}]}"
    private fun ask(m: CoachModel, text: String): ChatMessage { val before = runBlocking { app.dao.recentChat(m.thread.value.coerceAtLeast(0), 999).size }; m.send(text); val end = System.currentTimeMillis() + 15_000; while (System.currentTimeMillis() < end) { val l = runBlocking { app.dao.recentChat(m.thread.value.coerceAtLeast(0), 999) }; if (l.size >= before + 2 && !l.last().fromUser && m.live.value == null) return l.last(); Thread.sleep(30) }; throw AssertionError("no answer") }
    private fun json(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun run(name: String, args: String) = runBlocking { tools.run(name, json(args)) }

    @Test fun `the coach thinks, changes the plan, shows it and can undo it`() {
        web.enqueue(sse("{\"reasoning_content\":\"The knees hurt.\"}", call("change_plan", """{"day":"A","title":"Easy knees","exercises":[{"exercise":"treadmill_walk","minutes":8},{"exercise":"chest_press_wide","sets":4},{"exercise":"row close"}],"note":"No knee load"}""")))
        web.enqueue(sse("{\"reasoning_content\":\"Good.\"}", "{\"content\":\"Done. Your day A is **easier** now.\\n<next>Show day A | Undo it</next>\"}")); web.enqueue(sse("{\"content\":\"Knee friendly plan\"}"))
        val m = CoachModel(app); val a = ask(m, "Make day A easier for my knees"); assertFalse(a.text, a.failed); assertEquals("Done. Your day A is **easier** now.", a.text)
        val p = runBlocking { app.settings.prefs.first() }; val d = Plan.days(app.catalog, p).first { it.key == "A" }; assertEquals("Easy knees", d.title); assertEquals(listOf("treadmill_walk", "chest_press_wide", "row_close"), d.items.map { it.exercise.id }); assertEquals(480, d.items[0].seconds); assertEquals(4, d.items[1].sets)
        val b = Blocks.read(a.blocks); assertEquals(listOf("Think", "Step", "PlanCard", "ChangeCard", "Think", "Say", "AskCard"), b.map { it::class.simpleName }); assertEquals(1, (b[1] as Step).state); assertEquals(listOf("Show day A", "Undo it"), (b.last() as AskCard).questions)
        // DeepSeek needs its own thoughts and tool calls back without any change
        web.takeRequest(); val second = json(web.takeRequest().body!!.utf8()).getValue("messages").jsonArray.map { it.jsonObject }; val call = second[second.size - 2]; assertEquals("The knees hurt.", call.getValue("reasoning_content").jsonPrimitive.content); assertEquals("c1", call.getValue("tool_calls").jsonArray[0].jsonObject.getValue("id").jsonPrimitive.content); assertEquals("tool", second.last().getValue("role").jsonPrimitive.content); assertEquals("c1", second.last().getValue("tool_call_id").jsonPrimitive.content)
        assertTrue(runBlocking { tools.undo((b[3] as ChangeCard).undo!!) }); assertEquals("Full body A", Plan.days(app.catalog, runBlocking { app.settings.prefs.first() }).first { it.key == "A" }.title)
        val end = System.currentTimeMillis() + 5000; while (runBlocking { app.dao.thread(m.thread.value)!!.title } != "Knee friendly plan" && System.currentTimeMillis() < end) Thread.sleep(30); assertEquals("Knee friendly plan", runBlocking { app.dao.thread(m.thread.value)!!.title })
        // the next question carries the whole history
        web.takeRequest(); web.enqueue(sse("{\"content\":\"Sure.\"}")); ask(m, "Thanks"); val third = json(web.takeRequest().body!!.utf8()).getValue("messages").jsonArray.map { it.jsonObject }; assertEquals(listOf("system", "system", "user", "assistant", "tool", "assistant", "user"), third.map { it.getValue("role").jsonPrimitive.content }); assertEquals("Good.", third[5].getValue("reasoning_content").jsonPrimitive.content)
    }
    @Test fun `a refused history is sent again as simple text, and errors are kept in the chat`() {
        web.enqueue(sse("{\"content\":\"One.\"}")); web.enqueue(sse("{\"content\":\"Title here\"}")); val m = CoachModel(app); ask(m, "First"); Thread.sleep(400)
        web.enqueue(MockResponse.Builder().code(400).body("{\"error\":{\"message\":\"reasoning_content missing\"}}").build()); web.enqueue(MockResponse.Builder().body("{\"data\":[{\"id\":\"deepseek-flash\"}]}").build()); web.enqueue(sse("{\"content\":\"Two.\"}")); assertEquals("Two.", ask(m, "Second").text)
        web.enqueue(MockResponse.Builder().code(402).build()); val e = ask(m, "Third"); assertTrue(e.failed); assertTrue(e.text, e.text.contains("balance"))
    }
    @Test fun `a wrong tool call is answered with a clear error and the coach goes on`() {
        web.enqueue(sse(call("show_exercise", """{"exercise":"moon walk xyz"}"""))); web.enqueue(sse(call("show_exercise", """{"exercise":"plank","mode":"mistake"}""", "c2"))); web.enqueue(sse("{\"content\":\"Here is the plank.\"}")); web.enqueue(sse("{\"content\":\"Plank help\"}")); val a = ask(CoachModel(app), "Show me the moon walk"); val b = Blocks.read(a.blocks)
        assertEquals(listOf(2, 1), b.filterIsInstance<Step>().map { it.state }); assertEquals(MoveCard("plank", "mistake"), b.filterIsInstance<MoveCard>().single()); web.takeRequest(); assertTrue(web.takeRequest().body!!.utf8().contains("not in the guide"))
    }
    @Test fun `every tool has a valid description`() { val names = tools.schema.map { it.jsonObject.getValue("function").jsonObject }; assertEquals(names.size, names.map { it.getValue("name") }.toSet().size); names.forEach { f -> assertTrue(f.toString(), f.getValue("description").jsonPrimitive.content.length > 20); val p = f.getValue("parameters").jsonObject; p["required"]?.jsonArray?.forEach { r -> assertTrue("$r", p.getValue("properties").jsonObject.containsKey(r.jsonPrimitive.content)) }; assertNotEquals(f.getValue("name").jsonPrimitive.content, tools.title(f.getValue("name").jsonPrimitive.content, JsonObject(emptyMap()))) } }

    @Test fun `workouts can be logged, changed, read and deleted`() = runBlocking {
        val r = tools.run("log_workout", json("""{"date":"yesterday","time":"18:30","minutes":50,"title":"Evening","sets":[{"exercise":"bench_press","weight_kg":30,"reps":10},{"exercise":"bench_press","weight_kg":32.5,"reps":8},{"exercise":"plank","seconds":45}]}""")); assertTrue(r.detail, r.ok); val id = (r.answer as JsonObject).getValue("id").jsonPrimitive.long; assertEquals(3, app.dao.sets(id).count { it.done })
        val e = tools.run("edit_workout", json("""{"workout":$id,"changes":[{"do":"update_set","exercise":"bench_press","set":2,"weight_kg":35},{"do":"add_set","exercise":"bench_press","reps":6},{"do":"swap_exercise","exercise":"plank","with":"side_plank"},{"do":"rename","title":"Chest"}]}""")); assertTrue(e.detail, e.ok); val s = app.dao.sets(id); assertEquals(listOf(30f, 35f, 35f), s.filter { it.exerciseId == "bench_press" }.map { it.weightKg }); assertEquals(6, s.filter { it.exerciseId == "bench_press" }.last().reps); assertTrue(s.any { it.exerciseId == "side_plank" }); assertEquals("Chest", app.dao.session(id)!!.title)
        assertTrue(tools.undo(e.blocks.filterIsInstance<ChangeCard>().single().undo!!)); assertEquals(listOf(30f, 32.5f), app.dao.sets(id).filter { it.exerciseId == "bench_press" }.map { it.weightKg }); assertEquals("Evening", app.dao.session(id)!!.title)
        val g = tools.run("get_workouts", json("""{"limit":5}""")).answer.toString(); assertTrue(g, g.contains("32.5 kg x 8")); val del = tools.run("delete_workout", json("""{"workout":$id}""")); assertNull(app.dao.session(id)); assertTrue(tools.undo((del.blocks.single() as ChangeCard).undo!!)); assertEquals(3, app.dao.sets(id).size)
        assertFalse(tools.run("edit_workout", json("""{"workout":99999,"changes":[]}""")).ok)
    }
    @Test fun `a workout can be started with own exercises and changed while it runs`() = runBlocking {
        val r = tools.run("start_workout", json("""{"title":"Quick","exercises":[{"exercise":"chest_press_wide","sets":2,"reps":12,"weight_kg":25},{"exercise":"treadmill_walk","sets":1,"seconds":600}]}""")); assertTrue(r.ok); val id = app.dao.activeSession().first()!!.id; assertEquals(listOf(25f, 25f, 0f), app.dao.sets(id).map { it.weightKg }); assertEquals(600, app.dao.sets(id).last().seconds)
        tools.run("edit_workout", json("""{"workout":"active","changes":[{"do":"update_set","exercise":"chest_press_wide","weight_kg":30}]}""")); assertEquals(listOf(30f, 30f), app.dao.sets(id).filter { it.exerciseId == "chest_press_wide" }.map { it.weightKg }); assertTrue(app.dao.sets(id).none { it.done }); assertTrue((tools.run("start_workout", json("{}")).answer as JsonObject).containsKey("note")); app.workouts.cancel(id)
    }
    @Test fun `settings, weight, notes and own movements work`() = runBlocking {
        val r = tools.run("change_settings", json("""{"goal":"muscle","training_days":[2,4,6],"reminder_time":"7:15","theme":"light","sounds":false}""")); val p = app.settings.prefs.first(); assertEquals("muscle", p.goal); assertEquals(listOf(2, 4, 6), p.days); assertEquals(7 to 15, p.remindHour to p.remindMinute); assertEquals("light", p.theme); assertFalse(p.sounds); assertTrue(tools.undo((r.blocks.single() as ChangeCard).undo!!)); val o = app.settings.prefs.first(); assertEquals("health", o.goal); assertEquals(18 to 0, o.remindHour to o.remindMinute); assertTrue(o.sounds)
        assertTrue(tools.run("save_body_weight", json("""{"kg":"81.4"}""")).ok); assertEquals(81.4f, app.dao.bodyWeights().first().last().kg); assertFalse(tools.run("save_body_weight", json("""{"kg":900}""")).ok); tools.run("remember", json("""{"text":"Left knee was hurt in 2024"}""")); val n = app.dao.coachNotes().first().single(); assertTrue(tools.run("forget", json("""{"id":${n.id}}""")).ok); assertTrue(app.dao.coachNotes().first().isEmpty())
        assertTrue(tools.run("create_animation", json("""{"title":"Wall sit","keys":[{"at":0,"legs":{"front":90,"knee":90}}]}""")).blocks.single() is MadeCard); assertFalse(tools.run("create_animation", json("""{"title":"x","keys":[]}""")).ok); assertTrue(tools.run("show_machine", json("""{"machine":"pec_deck","sure":"medium","others":["chest_press","nothing"]}""")).blocks.single().let { it is MachineCard && it.others == listOf("chest_press") }); listOf("get_plan", "get_progress", "get_workouts").forEach { assertTrue(it, tools.run(it, json("{}")).ok) }
    }
    @Test fun `an update keeps the old chat and all workouts`() {
        val c = app as Context; c.deleteDatabase("spotter.db"); val f = c.getDatabasePath("spotter.db"); f.parentFile!!.mkdirs(); val db = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(f, null); val v1 = Json.parseToJsonElement(File("schemas/com.spotter.coach.data.SpotterDb/1.json").readText()).jsonObject.getValue("database").jsonObject
        v1.getValue("entities").jsonArray.forEach { e -> val t = e.jsonObject.getValue("tableName").jsonPrimitive.content; db.execSQL(e.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", t)); e.jsonObject["indices"]?.jsonArray?.forEach { db.execSQL(it.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", t)) } }; v1.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
        db.execSQL("INSERT INTO Session VALUES (1, 100, 200, 'Full body A', '', 'A')"); db.execSQL("INSERT INTO SetEntry VALUES (1, 1, 'plank', 0, 0, 0, 0, 45, 0, 1, 150)"); db.execSQL("INSERT INTO ChatMessage VALUES (1, 111, 1, 'Hello', NULL, 0), (2, 222, 0, 'Hi there', NULL, 0)"); db.version = 1; db.close()
        val room = SpotterDb.open(c); runBlocking { val d = room.dao(); assertEquals("Full body A", d.finishedSessions().first().single().title); assertEquals(1, d.sets(1).size); val t = d.threads().first().single(); assertEquals("Earlier chat", t.title); assertEquals(222L, t.updatedAt); assertEquals(listOf("Hello", "Hi there"), d.recentChat(t.id, 10).map { it.text }) }; room.close(); c.deleteDatabase("spotter.db")
    }
}
