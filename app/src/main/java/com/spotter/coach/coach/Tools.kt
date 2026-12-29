package com.spotter.coach.coach

import com.spotter.coach.SpotterApp
import com.spotter.coach.data.*
import com.spotter.coach.domain.Plan
import com.spotter.coach.domain.PlanDay
import com.spotter.coach.domain.Progress
import com.spotter.coach.health.DayHealth
import com.spotter.coach.notify.Notify
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Everything the coach can do in the app. DeepSeek sees [schema], chooses a tool, and the app runs it here.
 * Tools that show something return live cards. Tools that change something return a card with an Undo button.
 */
class Tools(private val app: SpotterApp) {
    class Result(val answer: JsonElement, val blocks: List<Block> = emptyList(), val detail: String = "", val ok: Boolean = true)
    private val dao get() = app.dao; private val c get() = app.catalog; private val zone get() = ZoneId.systemDefault()

    // ------------------------------------------------------------------ small language for the descriptions
    private fun str(about: String, vararg one: String) = buildJsonObject { put("type", "string"); put("description", about); if (one.isNotEmpty()) putJsonArray("enum") { one.forEach { add(it) } } }
    private fun num(about: String) = buildJsonObject { put("type", "number"); put("description", about) }
    private fun int(about: String) = buildJsonObject { put("type", "integer"); put("description", about) }
    private fun yes(about: String) = buildJsonObject { put("type", "boolean"); put("description", about) }
    private fun list(about: String, item: JsonObject) = buildJsonObject { put("type", "array"); put("description", about); put("items", item) }
    private fun obj(about: String, vararg p: Pair<String, JsonObject>, need: List<String> = emptyList()) = buildJsonObject { put("type", "object"); if (about.isNotEmpty()) put("description", about); putJsonObject("properties") { p.forEach { (k, v) -> put(k, v) } }; if (need.isNotEmpty()) putJsonArray("required") { need.forEach { add(it) } } }
    private fun tool(name: String, about: String, vararg p: Pair<String, JsonObject>, need: List<String> = emptyList()) = buildJsonObject { put("type", "function"); putJsonObject("function") { put("name", name); put("description", about); put("parameters", obj("", *p, need = need)) } }

    val schema: JsonArray by lazy {
        val set = obj("One set", "exercise" to str("Exercise ID"), "weight_kg" to num("Weight in kg"), "reps" to int("Repetitions"), "seconds" to int("Time in seconds for cardio, planks and stretches"), need = listOf("exercise"))
        val limb = { bend: String -> obj("", "front" to num("Degrees to the front: 0 = hangs down, 90 = straight forward, 180 = up"), "out" to num("Degrees to the side, away from the body"), "turn" to num("Degrees the limb turns outward around itself. Arm out 90 with turn 90 and elbow 90 = forearm points up"), bend to num("Degrees of bend: 0 = straight, 140 = fully bent"), if (bend == "elbow") "palm" to str("Where the palm looks", "in", "out", "up", "down", "front", "back") else "foot" to str("Foot position", "flat", "free", "pointed")) }
        JsonArray(listOf(
            tool("show_exercise", "Shows the user a live 3D animation of themselves doing an exercise from the guide, inside the chat. Use it whenever you explain how to do an exercise.", "exercise" to str("Exercise ID"), "mode" to str("What to show first", "move", "setup", "mistake", "muscles"), "note" to str("One short sentence under the animation, for example the most important cue"), need = listOf("exercise")),
            tool("show_machine", "Shows a machine from the guide in live 3D inside the chat, with set-up steps and all its exercises. Use it when the user asks about a machine or sends a photo of one.", "machine" to str("Machine ID"), "sure" to str("How sure you are when it comes from a photo", "high", "medium", "low"), "others" to list("Other machines it could be, when you are not sure", str("Machine ID")), "note" to str("One short sentence: what you recognised or the most important tip"), need = listOf("machine")),
            tool("create_animation", "Makes a new 3D animation of the user from body angles and shows it in the chat. Use it for movements that are not in the guide, for example a special stretch, a warm-up or a machine that is not in the list. Prefer show_exercise when the guide has it. The figure looks to the front, the floor contact is calculated by the app. Write 2 to 6 key moments; the app makes smooth movement between them and repeats it. Values stay the same until you change them.",
                "title" to str("Name of the movement"), "position" to str("Base position", "stand", "sit", "lie_back", "lie_front", "lie_left", "lie_right", "hang"), "seat" to num("Seat height in metres, only for sit"), "hold" to str("What the hands hold", "none", "dumbbells", "dumbbell", "barbell", "kettlebell", "plate"), "seconds" to num("Length of one full repetition"),
                "keys" to list("Key moments", obj("", "at" to num("Moment from 0 to 1"), "body" to obj("", "lean" to num("Whole body leans forward (+) or back (-)"), "bend" to num("Spine rounds forward (+) or arches (-)"), "side" to num("Leans to the side"), "twist" to num("Upper body turns left (+) or right (-)"), "turn" to num("Whole body turns around")), "head" to obj("", "nod" to num("Down (+) or up (-)"), "turn" to num("Left (+) or right (-)")), "arms" to limb("elbow"), "left_arm" to limb("elbow"), "right_arm" to limb("elbow"), "legs" to limb("knee"), "left_leg" to limb("knee"), "right_leg" to limb("knee"), need = listOf("at"))),
                "steps" to list("2 to 5 short steps that explain the movement", str("Step")), "note" to str("Short tip or safety note"), need = listOf("title", "keys")),
            tool("show_muscles", "Shows a body picture with coloured muscles.", "title" to str("Title"), "main" to list("Muscles that work most", str("Muscle", *MUSCLE_IDS)), "second" to list("Muscles that help", str("Muscle", *MUSCLE_IDS)), need = listOf("title", "main")),
            tool("show_chart", "Draws a chart in the chat. Use real numbers only.", "title" to str("Title"), "type" to str("Kind of chart", "line", "bar"), "labels" to list("Names on the bottom", str("Label")), "lines" to list("One or more rows of numbers", obj("", "name" to str("Name"), "values" to list("One number for each label", num("Value")), need = listOf("name", "values"))), "unit" to str("Unit, for example kg"), "note" to str("One sentence about what the chart shows"), need = listOf("title", "type", "labels", "lines")),
            tool("show_table", "Shows a small table in the chat, at most 4 columns.", "title" to str("Title"), "columns" to list("Column names", str("Name")), "rows" to list("Rows", list("Cells", str("Cell"))), need = listOf("title", "columns", "rows")),
            tool("show_checklist", "Shows a list the user can tick off, for example a warm-up or a gym bag.", "title" to str("Title"), "items" to list("Items", str("Item")), need = listOf("title", "items")),
            tool("show_timer", "Shows a working timer in the chat. With rounds it becomes an interval timer.", "title" to str("Title"), "seconds" to int("Work time in seconds"), "rounds" to int("Number of rounds"), "rest" to int("Rest between rounds in seconds"), need = listOf("title", "seconds")),
            tool("show_heart_rate", "Shows the live heart rate of the user, if a sensor is connected.", "note" to str("Short text")),
            tool("show_health_day", "Shows a card with all health data of one day: calories, steps, heart rate line, sleep and workouts.", "date" to str("Date as YYYY-MM-DD"), need = listOf("date")),
            tool("create_app", "Builds a small working page inside the chat from your own HTML, CSS and JavaScript, for example a calculator, a quiz, a plate counter or a drawing that moves. It has no internet, so everything must be inside the code. Colours: use the CSS variables --ink (text), --soft (quiet text), --night (background of buttons with ink text on it), --glass (card), --line, --red. The page background is see-through. Use large touch areas and font-size 16px or more. Do not use it for things that another tool can show.", "title" to str("Title"), "html" to str("Content of the body with style and script tags"), "height" to int("Height in dp, 160 to 620"), need = listOf("title", "html")),
            tool("search_guide", "Searches the guide of the app for machines and exercises.", "query" to str("Words, for example 'chest' or 'cable'"), need = listOf("query")),
            tool("get_exercise", "Reads everything the guide knows about one exercise, and what the user did with it before.", "exercise" to str("Exercise ID"), need = listOf("exercise")),
            tool("get_workouts", "Reads finished workouts with every set, newest first, and the running workout.", "from" to str("First date YYYY-MM-DD"), "to" to str("Last date YYYY-MM-DD"), "exercise" to str("Only this exercise ID"), "limit" to int("At most this many workouts, normal is 10")),
            tool("get_plan", "Reads the training plan: all days with exercises, sets and times, training days of the week, goal and the next workout."),
            tool("get_progress", "Reads totals, personal bests, weekly volume, streak and body weight."),
            tool("get_health", "Reads watch data for one or more days: calories, steps, distance, heart rate, sleep, blood oxygen, HRV and watch workouts.", "date" to str("Last date YYYY-MM-DD, normal is today"), "days" to int("How many days, 1 to 60")),
            tool("change_plan", "Changes a day of the training plan or makes a new one. Give the full new list of exercises for that day in the right order.", "day" to str("A, B or C, or a new letter such as D"), "title" to str("New name of the day"), "exercises" to list("All exercises of the day", obj("", "exercise" to str("Exercise ID"), "sets" to int("Sets"), "minutes" to num("Minutes for cardio or stretches"), need = listOf("exercise"))), "delete" to yes("True removes this day"), "original" to yes("True brings back the original day"), "note" to str("Why, in one short sentence"), need = listOf("day")),
            tool("change_settings", "Changes settings of the user. Send only what should change.", "goal" to str("Goal", "health", "muscle", "strength", "fat"), "training_days" to list("Days of the week, 1 = Monday to 7 = Sunday", int("Day")), "sensitive" to list("Body areas to protect", str("Area", "shoulder", "back", "knee", "wrist", "heart")), "reminder" to yes("Training reminder"), "reminder_time" to str("HH:MM"), "age" to int("Age"), "height_cm" to int("Height"), "pounds" to yes("Show pounds"), "theme" to str("Look of the app", "system", "light", "dark"), "sounds" to yes("Sounds of the animations"), "restart_plan" to yes("Start week 1 today")),
            tool("start_workout", "Prepares and starts a workout now. Use a plan day, or your own list.", "day" to str("Plan day letter"), "title" to str("Name for an own workout"), "exercises" to list("Own list", obj("", "exercise" to str("Exercise ID"), "sets" to int("Sets"), "reps" to int("Reps"), "weight_kg" to num("Weight"), "seconds" to int("Seconds"), need = listOf("exercise"))), "note" to str("Short text")),
            tool("edit_workout", "Changes the running workout or a finished one: weights, reps, sets, exercises or the name.", "workout" to str("'active' or the workout ID from get_workouts"), "changes" to list("Changes in order", obj("", "do" to str("What to do", "update_set", "add_set", "remove_set", "add_exercise", "remove_exercise", "swap_exercise", "rename"), "exercise" to str("Exercise ID"), "with" to str("New exercise ID for swap_exercise"), "set" to int("Number of the set, starts at 1. Leave it out to change all sets"), "weight_kg" to num("Weight"), "reps" to int("Reps"), "seconds" to int("Seconds"), "done" to yes("Finished or not"), "sets" to int("How many sets for add_exercise"), "title" to str("New name"), need = listOf("do"))), need = listOf("workout", "changes")),
            tool("log_workout", "Saves a workout that the user already did.", "date" to str("YYYY-MM-DD"), "time" to str("Start HH:MM"), "minutes" to int("Length"), "title" to str("Name"), "sets" to list("All sets", set), need = listOf("date", "sets")),
            tool("delete_workout", "Deletes a finished workout. Only when the user clearly asks for it.", "workout" to int("Workout ID"), need = listOf("workout")),
            tool("save_body_weight", "Saves the body weight.", "kg" to num("Weight in kg"), "date" to str("YYYY-MM-DD, normal is today"), need = listOf("kg")),
            tool("save_machine_note", "Saves the user's own settings for a machine, for example the seat number.", "machine" to str("Machine ID"), "note" to str("Text"), "in_my_gym" to yes("The machine is in the user's gym"), need = listOf("machine")),
            tool("remember", "Remembers a lasting fact about the user for later chats, for example a preference or an old injury. Use it when the user tells you something that stays true.", "text" to str("One short sentence"), need = listOf("text")),
            tool("forget", "Removes a remembered fact.", "id" to int("ID of the fact"), need = listOf("id")),
            tool("web_search", "Searches the internet for facts you are not sure about or that can change, such as new studies, prices or opening hours.", "question" to str("A clear question"), need = listOf("question")),
        ))
    }

    // ------------------------------------------------------------------ what the user reads while a tool works
    fun title(name: String, a: JsonObject): String = when (name) {
        "show_exercise" -> "Showing ${ex(a)?.let(c::title) ?: "an exercise"} in 3D"; "show_machine" -> "Showing the ${c.eq(a.s("machine"))?.name ?: "machine"}"; "create_animation" -> "Making a new 3D movement" + a.s("title").let { if (it.isEmpty()) "" else ": $it" }; "show_muscles" -> "Drawing the muscles"; "show_chart" -> "Drawing a chart"; "show_table" -> "Making a table"; "show_checklist" -> "Writing a checklist"; "show_timer" -> "Setting a timer"
        "show_heart_rate" -> "Opening your heart rate"; "show_health_day" -> "Opening your health day"; "create_app" -> "Building “${a.s("title").ifEmpty { "a small app" }}”"; "search_guide" -> "Searching the guide for “${a.s("query")}”"; "get_exercise" -> "Reading about ${ex(a)?.name ?: "an exercise"}"; "get_workouts" -> "Reading your workouts"; "get_plan" -> "Reading your plan"; "get_progress" -> "Checking your progress"
        "get_health" -> "Reading your watch data"; "change_plan" -> "Changing plan day ${a.s("day")}"; "change_settings" -> "Changing your settings"; "start_workout" -> "Preparing your workout"; "edit_workout" -> "Changing your workout"; "log_workout" -> "Saving your workout"; "delete_workout" -> "Deleting a workout"; "save_body_weight" -> "Saving your weight"; "save_machine_note" -> "Saving your machine settings"
        "remember" -> "Remembering this"; "forget" -> "Forgetting this"; "web_search" -> "Searching the web: ${a.s("question")}"; else -> name.replace('_', ' ').replaceFirstChar(Char::uppercase)
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
    private fun JsonObject.i(k: String) = (this[k] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() ?: it.contentOrNull?.trim()?.toDoubleOrNull()?.toInt() }
    private fun JsonObject.f(k: String) = (this[k] as? JsonPrimitive)?.let { it.floatOrNull ?: it.contentOrNull?.trim()?.toFloatOrNull() }
    private fun JsonObject.b(k: String) = (this[k] as? JsonPrimitive)?.let { it.booleanOrNull ?: when (it.contentOrNull?.lowercase()) { "true", "yes", "1" -> true; "false", "no", "0" -> false; else -> null } }
    private fun JsonObject.strings(k: String) = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
    private fun JsonObject.objects(k: String) = (this[k] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    private fun date(s: String, or: LocalDate = LocalDate.now()) = when (s.lowercase()) { "" -> or; "today" -> LocalDate.now(); "yesterday" -> LocalDate.now().minusDays(1); else -> runCatching { LocalDate.parse(s.take(10)) }.getOrDefault(or) }
    /** Finds an exercise also when the ID has a small mistake or is a name. */
    private fun find(id: String): Exercise? { if (id.isBlank()) return null; c.ex(id)?.let { return it }; val w = id.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim(); return c.exercises.firstOrNull { it.name.lowercase() == w || c.title(it).lowercase() == w } ?: c.exercises.maxByOrNull { e -> val t = (e.id.replace('_', ' ') + " " + e.name).lowercase().split(' ').toSet(); w.split(' ').count { it in t } * 10 - t.size }?.takeIf { e -> val t = (e.id.replace('_', ' ') + " " + e.name).lowercase(); w.split(' ').count { it in t } >= (w.split(' ').size + 1) / 2 } }
    private fun ex(a: JsonObject) = find(a.s("exercise"))
    private fun machine(id: String): Equipment? = c.eq(id) ?: c.equipment.firstOrNull { it.name.equals(id, true) } ?: c.search(id.replace('_', ' ')).firstOrNull()
    private fun bad(text: String) = Result(buildJsonObject { put("error", text) }, detail = text, ok = false)
    private fun fine(text: String = "shown to the user") = buildJsonObject { put("ok", text) }

    // ------------------------------------------------------------------ the work
    suspend fun run(name: String, a: JsonObject, photo: String? = null): Result {
        val prefs = app.settings.prefs.first()
        return when (name) {
            "show_exercise" -> { val e = ex(a) ?: return bad("This exercise ID is not in the guide. Use search_guide."); Result(buildJsonObject { put("ok", "The animation is on the screen. The app also shows these steps, so do not repeat them all."); put("exercise", e.id); put("machine", e.eq); strings("steps", e.move); strings("mistakes", e.wrong); strings("muscles", e.muscles.map(::muscleName)); put("target", "${e.sets} x ${e.reps}, rest ${e.rest} s") }, listOf(MoveCard(e.id, a.s("mode").ifEmpty { "move" }, a.s("note")))) }
            "show_machine" -> {
                val q = machine(a.s("machine")) ?: return bad("This machine ID is not in the guide. Describe it in words, use search_guide, or make your own animation with create_animation."); val sure = a.s("sure").ifEmpty { "high" }
                if (photo != null && sure == "high") { val n = dao.machineNote(q.id) ?: MachineNote(q.id); if (n.photoPath == null || !n.inMyGym) dao.upsert(n.copy(photoPath = n.photoPath ?: photo, inMyGym = true)) }
                Result(buildJsonObject { put("ok", "The machine is on the screen with 3D, set-up steps and its exercises."); put("name", q.name); put("about", q.about); strings("setup", q.setup); putJsonArray("exercises") { c.exercisesFor(q.id).forEach { e -> addJsonObject { put("id", e.id); put("name", e.name); strings("steps", e.move); strings("mistakes", e.wrong) } } }; dao.machineNote(q.id)?.note?.takeIf { it.isNotBlank() }?.let { put("user_settings", it) } }, listOf(MachineCard(q.id, a.s("note"), sure, a.strings("others").mapNotNull { machine(it)?.id }.filter { it != q.id }.distinct().take(3), photo)))
            }
            "create_animation" -> { if (a.objects("keys").isEmpty()) return bad("Give at least one key moment in 'keys'."); val made = runCatching { app.poser.make(a) { null } }.getOrElse { return bad("The movement could not be made: ${it.message}") }
                Result(buildJsonObject { put("ok", "The movement is on the screen."); if (made.fixes > 0) put("note", "${made.fixes} angles were outside the normal range of the body and were limited.") }, listOf(MadeCard(a.s("title").ifEmpty { "Your movement" }, a, a.strings("steps"), a.s("note")))) }
            "show_muscles" -> { val m = a.strings("main").filter { it in MUSCLE_IDS }; if (m.isEmpty()) return bad("Use muscle names from the list."); Result(fine(), listOf(MuscleCard(a.s("title").ifEmpty { "Muscles" }, m, a.strings("second").filter { it in MUSCLE_IDS && it !in m }))) }
            "show_chart" -> { val labels = a.strings("labels"); val lines = a.objects("lines").map { l -> Line(l.s("name"), (l["values"] as? JsonArray)?.map { (it as? JsonPrimitive)?.floatOrNull }.orEmpty()) }.filter { it.values.any { v -> v != null } }; if (lines.isEmpty() || labels.isEmpty()) return bad("The chart needs labels and at least one row of numbers."); Result(fine(), listOf(ChartCard(a.s("title"), if (a.s("type") == "bar") "bar" else "line", labels, lines.take(4), a.s("unit"), a.s("note")))) }
            "show_table" -> { val rows = (a["rows"] as? JsonArray)?.mapNotNull { r -> (r as? JsonArray)?.map { (it as? JsonPrimitive)?.contentOrNull.orEmpty() } }.orEmpty(); if (rows.isEmpty()) return bad("The table has no rows."); Result(fine(), listOf(TableCard(a.s("title"), a.strings("columns"), rows.take(30)))) }
            "show_checklist" -> { val l = a.strings("items"); if (l.isEmpty()) return bad("The list has no items."); Result(fine(), listOf(ListCard(a.s("title"), l.take(20), List(l.take(20).size) { false }))) }
            "show_timer" -> Result(fine(), listOf(TimerCard(a.s("title").ifEmpty { "Timer" }, (a.i("seconds") ?: 60).coerceIn(5, 7200), (a.i("rounds") ?: 1).coerceIn(1, 40), (a.i("rest") ?: 0).coerceIn(0, 600))))
            "show_heart_rate" -> { val s = app.pulse.state.value; val last = runCatching { app.health.lastBeat() }.getOrNull(); Result(buildJsonObject { if (s.bpm > 0) put("bpm_now", s.bpm) else if (last != null) { put("last_bpm", last.second); put("minutes_ago", java.time.Duration.between(last.first, Instant.now()).toMinutes()) } else put("note", "No live sensor is connected and the watch has sent nothing in the last 30 minutes.") }, listOf(HeartCard(a.s("note")))) }
            "show_health_day" -> { val d = date(a.s("date")); val h = app.health.day(d); Result(if (h.isEmpty) buildJsonObject { put("note", "There is no watch data for $d.") } else healthJson(h), listOf(DayCard(d.toString()))) }
            "create_app" -> { val html = a.s("html"); if (html.length < 20) return bad("The page is empty."); Result(fine("the page works in the chat"), listOf(AppCard(a.s("title").ifEmpty { "Small app" }, html, (a.i("height") ?: 360).coerceIn(140, 640)))) }
            "search_guide" -> { val words = a.s("query"); val eq = c.search(words).take(12); val more = c.exercises.filter { e -> words.lowercase().split(' ').any { it.length > 2 && (e.name.lowercase().contains(it) || e.muscles.any { m -> muscleName(m).lowercase().contains(it) }) } }.take(15); Result(buildJsonObject { putJsonArray("machines") { eq.forEach { q -> addJsonObject { put("id", q.id); put("name", q.name); put("group", q.group); strings("exercises", c.exercisesFor(q.id).map { it.id }) } } }; putJsonArray("exercises") { more.forEach { e -> addJsonObject { put("id", e.id); put("name", c.title(e)); strings("muscles", e.muscles.map(::muscleName)) } } } }, detail = "${eq.size} machines, ${more.size} exercises") }
            "get_exercise" -> { val e = ex(a) ?: return bad("Not found in the guide."); val r = dao.recentSets(e.id); Result(buildJsonObject { put("id", e.id); put("name", c.title(e)); put("machine", e.eq); strings("setup", c.eq(e.eq)?.setup.orEmpty() + e.setup); strings("steps", e.move); strings("mistakes", e.wrong); strings("main_muscles", e.muscles.map(::muscleName)); strings("help_muscles", e.second.map(::muscleName)); put("sets", e.sets); put("reps", e.reps); put("rest_seconds", e.rest); put("level", e.level); strings("last_sets", r.take(9).map { "${day(it.at)}: ${show(it, e)}" }); Progress.suggest(e, r)?.let { put("next_weight", "${it.weightKg} kg. ${it.text}") } }, detail = if (r.isEmpty()) "Never done before" else "Last: ${show(r.first(), e)}") }
            "get_workouts" -> workouts(a)
            "get_plan" -> { val d = Plan.days(c, prefs); val last = dao.finishedSessions().first().firstOrNull { it.day.isNotEmpty() }?.day; Result(planJson(d, prefs, Plan.next(d, last).key), detail = "${d.size} days, week ${Plan.week(prefs, LocalDate.now())}") }
            "get_progress" -> progress(prefs)
            "get_health" -> { val last = date(a.s("date")); val n = (a.i("days") ?: 1).coerceIn(1, 60); if (!app.health.connected()) return bad("Watch data is not connected. The user can connect it in Settings, Watch and health."); val d = app.health.day(last); val line = if (n > 1) app.health.days(last, n) else emptyList(); Result(buildJsonObject { put("day", healthJson(d)); if (n > 1) putJsonArray("days") { line.forEach { p -> addJsonObject { put("date", p.date.toString()); put("steps", p.steps); put("burned_kcal", p.totalKcal); put("active_kcal", p.activeKcal); put("sleep_min", p.sleepMin); p.restingHr?.let { put("resting_bpm", it) } } } } }, detail = if (n > 1) "$n days" else day(last)) }
            "change_plan" -> changePlan(a, prefs)
            "change_settings" -> changeSettings(a, prefs)
            "start_workout" -> startWorkout(a, prefs)
            "edit_workout" -> editWorkout(a)
            "log_workout" -> logWorkout(a)
            "delete_workout" -> { val s = a.i("workout")?.toLong()?.let { dao.session(it) } ?: return bad("There is no workout with this ID."); val l = dao.sets(s.id); val undo = buildJsonObject { put("do", "restore_workout"); put("session", js.encodeToJsonElement(Session.serializer(), s)); put("sets", setsJson(l)) }; dao.deleteSession(s.id); Result(fine("deleted"), listOf(ChangeCard("Workout deleted", "${s.title}, ${day(s.startedAt)}", undo))) }
            "save_body_weight" -> { val kg = a.f("kg") ?: return bad("Give the weight in kg."); if (kg !in 25f..350f) return bad("This weight is not possible."); val d = date(a.s("date")); val t = if (d == LocalDate.now()) System.currentTimeMillis() else d.atTime(8, 0).atZone(zone).toInstant().toEpochMilli(); val id = dao.insert(BodyWeight(at = t, kg = kg)); Result(fine("saved"), listOf(ChangeCard("Weight saved", "${Coach.trim(kg)} kg, ${day(d)}", buildJsonObject { put("do", "delete_weight"); put("id", id) }))) }
            "save_machine_note" -> { val q = machine(a.s("machine")) ?: return bad("This machine is not in the guide."); val n = dao.machineNote(q.id); val new = (n ?: MachineNote(q.id)).let { it.copy(note = a.s("note").ifEmpty { it.note }, inMyGym = a.b("in_my_gym") ?: true) }; dao.upsert(new); Result(fine("saved"), listOf(ChangeCard("Saved for ${q.name}", new.note.ifEmpty { "In my gym" }, buildJsonObject { put("do", "machine_note"); put("note", js.encodeToJsonElement(MachineNote.serializer(), n ?: MachineNote(q.id))) }))) }
            "remember" -> { val t = a.s("text").take(300); if (t.isEmpty()) return bad("Nothing to remember."); val id = dao.insert(CoachNote(at = System.currentTimeMillis(), text = t)); Result(fine("remembered"), listOf(ChangeCard("I will remember this", t, buildJsonObject { put("do", "delete_note"); put("id", id) }))) }
            "forget" -> { val n = dao.coachNotes().first().firstOrNull { it.id == a.i("id")?.toLong() } ?: return bad("There is no note with this ID."); dao.deleteCoachNote(n.id); Result(fine("forgotten"), listOf(ChangeCard("Forgotten", n.text, buildJsonObject { put("do", "restore_note"); put("text", n.text) }))) }
            "web_search" -> { val key = app.apiKey() ?: return bad("No key."); val (t, l) = try { app.deepSeek.web(key, a.s("question")) } catch (e: CoachException) { return bad("The web search did not work: ${e.message}") }; Result(buildJsonObject { put("answer", t); putJsonArray("sources") { l.forEach { x -> addJsonObject { put("title", x.title); put("url", x.url) } } } }, if (l.isEmpty()) emptyList() else listOf(LinkCard(l)), "${l.size} sources") }
            else -> bad("This tool does not exist.")
        }
    }

    // ------------------------------------------------------------------ reading
    private val js = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private fun JsonObjectBuilder.strings(k: String, l: List<String>) = putJsonArray(k) { l.forEach { add(it) } }
    private fun setsJson(l: List<SetEntry>) = js.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(SetEntry.serializer()), l)
    private fun day(ms: Long) = day(Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()); private fun day(d: LocalDate) = d.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.UK))
    private fun show(s: SetEntry, e: Exercise?) = if (s.seconds > 0) "${s.seconds} s" else if (e?.usesWeight == false && s.weightKg <= 0f) "${s.reps} reps" else "${Coach.trim(s.weightKg)} kg x ${s.reps}"

    private suspend fun workouts(a: JsonObject): Result {
        val from = date(a.s("from"), LocalDate.of(2000, 1, 1)).atStartOfDay(zone).toInstant().toEpochMilli(); val to = date(a.s("to")).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(); val only = ex(a)?.id; val limit = (a.i("limit") ?: 10).coerceIn(1, 40)
        val found = dao.sessionsBetween(from, to).map { it to dao.sets(it.id).filter { s -> s.done && (only == null || s.exerciseId == only) } }.filter { it.second.isNotEmpty() || only == null }.take(limit); val run = dao.activeSession().first(); val kg = weight()
        fun one(s: Session, l: List<SetEntry>) = buildJsonObject { put("id", s.id); put("title", s.title); put("date", Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate().toString()); put("start", Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalTime().withSecond(0).withNano(0).toString()); val end = s.endedAt ?: System.currentTimeMillis(); put("minutes", (end - s.startedAt) / 60000); if (kg != null) put("kcal_estimate", Progress.kcal(l, c, kg, ((end - s.startedAt) / 1000).toInt())); putJsonObject("sets") { l.groupBy { it.exerciseId }.forEach { (id, x) -> put(id, x.joinToString("; ") { show(it, c.ex(id)) + if (s.endedAt == null && !it.done) " (open)" else "" }) } } }
        return Result(buildJsonObject { if (run != null) put("running", one(run, dao.sets(run.id))); putJsonArray("finished") { found.forEach { (s, l) -> add(one(s, l)) } } }, detail = "${found.size} ${if (found.size == 1) "workout" else "workouts"}")
    }
    private suspend fun weight(): Float? = dao.bodyWeights().first().lastOrNull()?.kg
    private suspend fun progress(p: Prefs): Result {
        val s = dao.finishedSessions().first(); val ids = s.map { it.id }.toSet(); val sets = dao.allDoneSets().first().filter { it.sessionId in ids }; val days = s.map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }; val today = LocalDate.now(); val mon = today.with(java.time.DayOfWeek.MONDAY); val w = dao.bodyWeights().first()
        return Result(buildJsonObject {
            put("workouts", s.size); put("week_streak", Progress.weekStreak(days, today)); put("plan_week", Plan.week(p, today))
            putJsonArray("weeks") { (7 downTo 0).forEach { k -> val a = mon.minusWeeks(k.toLong()); val b = a.plusWeeks(1); val here = s.filterIndexed { i, _ -> !days[i].isBefore(a) && days[i].isBefore(b) }.map { it.id }.toSet(); addJsonObject { put("from", a.toString()); put("workouts", here.size); put("lifted_kg", Progress.volume(sets.filter { it.sessionId in here }).toInt()) } } }
            putJsonArray("bests") { sets.filter { it.weightKg > 0 }.groupBy { it.exerciseId }.forEach { (id, l) -> val b = l.maxBy { it.weightKg * 1000 + it.reps }; addJsonObject { put("exercise", id); put("best", show(b, c.ex(id))); put("date", Instant.ofEpochMilli(b.at).atZone(zone).toLocalDate().toString()) } } }
            putJsonArray("body_weight") { w.takeLast(20).forEach { addJsonObject { put("date", Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate().toString()); put("kg", it.kg) } } }
        }, detail = "${s.size} workouts")
    }
    fun planJson(d: List<PlanDay>, p: Prefs, next: String) = buildJsonObject {
        put("goal", p.goal); put("week", Plan.week(p, LocalDate.now())); put("weeks_total", Plan.WEEKS); putJsonArray("training_days") { p.days.forEach { add(it) } }; strings("sensitive", p.injuries); put("next_day", next)
        putJsonArray("days") { d.forEach { x -> addJsonObject { put("day", x.key); put("title", x.title); put("minutes", x.minutes); putJsonArray("exercises") { x.items.forEach { i -> addJsonObject { put("exercise", i.exercise.id); put("sets", i.sets); if (i.seconds != null) put("minutes", i.seconds / 60f) else put("reps", i.exercise.reps) } } } } } }
    }
    private fun healthJson(h: DayHealth) = buildJsonObject {
        put("date", h.date.toString()); h.totalKcal?.let { put("burned_kcal", it) }; h.activeKcal?.let { put("active_kcal", it) }; h.steps?.let { put("steps", it) }; h.distanceKm?.let { put("distance_km", (it * 100).toInt() / 100f) }; h.floors?.let { put("floors", it) }; h.exerciseMin?.let { put("exercise_min", it) }; h.restingHr?.let { put("resting_bpm", it) }; h.avgHr?.let { put("average_bpm", it) }; h.lowHr?.let { put("lowest_bpm", it) }; h.highHr?.let { put("highest_bpm", it) }
        h.hrvMs?.let { put("hrv_ms", it) }; h.spo2?.let { put("blood_oxygen_percent", it) }; h.breathing?.let { put("breaths_per_minute", it) }; h.vo2max?.let { put("vo2max", it) }; h.sleep?.let { s -> putJsonObject("sleep") { put("asleep_min", s.asleepMin); put("deep_min", s.deep); put("light_min", s.light); put("rem_min", s.rem); put("awake_min", s.awake); put("from", s.from.atZone(zone).toLocalTime().toString().take(5)); put("to", s.to.atZone(zone).toLocalTime().toString().take(5)) } }
        if (h.workouts.isNotEmpty()) putJsonArray("watch_workouts") { h.workouts.forEach { w -> addJsonObject { put("title", w.title); put("start", w.start.atZone(zone).toLocalTime().toString().take(5)); put("minutes", w.minutes); w.avgHr?.let { put("average_bpm", it) }; w.maxHr?.let { put("highest_bpm", it) }; w.kcal?.let { put("kcal", it) }; w.km?.let { put("km", it) } } } }
    }

    // ------------------------------------------------------------------ changing
    private fun keep(p: Prefs, vararg keys: String) = buildJsonObject { put("do", "settings"); put("old", JsonObject(app.settings.encode(p).filterKeys { it in keys })) }
    private suspend fun changePlan(a: JsonObject, p: Prefs): Result {
        val day = a.s("day").uppercase().take(1).takeIf { it.isNotEmpty() && it[0] in 'A'..'Z' } ?: return bad("Give the day as one letter."); val undo = keep(p, "customDays", "customNames", "customSets", "customSeconds", "hiddenDays"); val before = Plan.days(c, p).firstOrNull { it.key == day }?.items?.map { it.exercise.id }.orEmpty(); val note = a.s("note")
        fun <T> Map<String, T>.without() = filterKeys { !it.startsWith("$day/") }
        if (a.b("delete") == true) { if (Plan.keys(p).size <= 1) return bad("The last day cannot be removed."); app.settings.update { it.copy(hiddenDays = (it.hiddenDays + day).distinct(), customDays = if (day in listOf("A", "B", "C")) it.customDays else it.customDays - day) }; return Result(fine("day $day removed"), listOf(ChangeCard("Plan day $day removed", note, undo))) }
        if (a.b("original") == true) { app.settings.update { it.copy(customDays = it.customDays - day, customNames = it.customNames - day, customSets = it.customSets.without(), customSeconds = it.customSeconds.without(), hiddenDays = it.hiddenDays - day) }; return Result(fine("original day is back"), listOf(PlanCard(day, before, note), ChangeCard("Original day $day is back", "", undo))) }
        val items = a.objects("exercises").mapNotNull { x -> find(x.s("exercise"))?.let { it to x } }.distinctBy { it.first.id }; val unknown = a.objects("exercises").map { it.s("exercise") }.filter { find(it) == null }; val title = a.s("title")
        if (items.isEmpty() && title.isEmpty()) return bad("Give the full list of exercises with IDs from the guide." + if (unknown.isNotEmpty()) " Not found: ${unknown.joinToString()}" else "")
        app.settings.update { q ->
            val sets = q.customSets.toMutableMap(); val sec = q.customSeconds.toMutableMap(); if (items.isNotEmpty()) { sets.keys.removeAll { it.startsWith("$day/") }; sec.keys.removeAll { it.startsWith("$day/") } }
            items.forEach { (e, x) -> x.i("sets")?.let { sets["$day/${e.id}"] = it.coerceIn(1, 10) }; x.f("minutes")?.let { sec["$day/${e.id}"] = (it * 60).toInt().coerceIn(10, 7200) } }
            q.copy(customDays = if (items.isEmpty()) q.customDays else q.customDays + (day to items.map { it.first.id }), customNames = if (title.isEmpty()) q.customNames else q.customNames + (day to title.take(40)), customSets = sets, customSeconds = sec, hiddenDays = q.hiddenDays - day)
        }
        val now = app.settings.prefs.first(); return Result(buildJsonObject { put("ok", "saved"); if (unknown.isNotEmpty()) strings("not_found", unknown); put("plan", planJson(Plan.days(c, now).filter { it.key == day }, now, day)) }, listOf(PlanCard(day, before, note), ChangeCard("Plan day $day changed", note, undo)))
    }
    private suspend fun changeSettings(a: JsonObject, p: Prefs): Result {
        val said = ArrayList<String>(); val keys = ArrayList<String>(); var n = p; fun ch(key: String, text: String, f: (Prefs) -> Prefs) { n = f(n); keys += key; said += text }
        a.s("goal").takeIf { it in listOf("health", "muscle", "strength", "fat") }?.let { g -> ch("goal", "Goal: ${Coach.goalName(g)}") { it.copy(goal = g) } }
        (a["training_days"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }?.filter { it in 1..7 }?.distinct()?.sorted()?.takeIf { it.isNotEmpty() }?.let { d -> ch("days", "Training days: " + d.joinToString { listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[it - 1] }) { it.copy(days = d) } }
        if (a["sensitive"] is JsonArray) { val l = a.strings("sensitive").filter { it in listOf("shoulder", "back", "knee", "wrist", "heart") }; ch("injuries", if (l.isEmpty()) "No sensitive areas" else "Sensitive: ${l.joinToString()}") { it.copy(injuries = l) } }
        a.b("reminder")?.let { v -> ch("remind", if (v) "Reminder on" else "Reminder off") { it.copy(remind = v) } }; a.s("reminder_time").takeIf { it.isNotEmpty() }?.let { t -> runCatching { LocalTime.parse(if (t.length == 4) "0$t" else t.take(5)) }.getOrNull()?.let { x -> keys += "remindMinute"; ch("remindHour", "Reminder at $x") { it.copy(remindHour = x.hour, remindMinute = x.minute) } } }
        a.i("age")?.takeIf { it in 12..100 }?.let { v -> ch("age", "Age $v") { it.copy(age = v) } }; a.i("height_cm")?.takeIf { it in 100..230 }?.let { v -> ch("heightCm", "Height $v cm") { it.copy(heightCm = v) } }; a.b("pounds")?.let { v -> ch("useLb", if (v) "Weights in pounds" else "Weights in kilograms") { it.copy(useLb = v) } }
        a.s("theme").takeIf { it in listOf("system", "light", "dark") }?.let { v -> ch("theme", "Look: $v") { it.copy(theme = v) } }; a.b("sounds")?.let { v -> ch("sounds", if (v) "Sounds on" else "Sounds off") { it.copy(sounds = v) } }; if (a.b("restart_plan") == true) ch("planStart", "Week 1 starts today") { it.copy(planStart = LocalDate.now().toEpochDay()) }
        if (said.isEmpty()) return bad("Nothing to change."); val new = JsonObject(app.settings.encode(n).filterKeys { it in keys }); app.settings.merge(new); Notify.schedule(app, app.settings.prefs.first()); return Result(fine(said.joinToString("; ")), listOf(ChangeCard("Settings changed", said.joinToString("\n"), keep(p, *keys.toTypedArray()))))
    }
    private suspend fun startWorkout(a: JsonObject, p: Prefs): Result {
        dao.activeSession().first()?.let { return Result(buildJsonObject { put("note", "A workout is already running. It is on the screen. Use edit_workout to change it."); put("id", it.id) }, listOf(WorkoutCard(it.id, a.s("note")))) }
        val list = a.objects("exercises").mapNotNull { x -> find(x.s("exercise"))?.let { it to x } }; val id: Long
        if (list.isEmpty()) { val days = Plan.days(c, p); val d = days.firstOrNull { it.key == a.s("day").uppercase().take(1) } ?: Plan.next(days, dao.finishedSessions().first().firstOrNull { it.day.isNotEmpty() }?.day); id = app.workouts.start(d) }
        else { id = dao.insert(Session(startedAt = System.currentTimeMillis(), title = a.s("title").ifEmpty { "Coach workout" }.take(40))); list.forEachIndexed { i, (e, x) -> val s = Progress.suggest(e, dao.recentSets(e.id)); repeat((x.i("sets") ?: e.sets).coerceIn(1, 10)) { k -> dao.insert(SetEntry(sessionId = id, exerciseId = e.id, exerciseOrder = i, setIndex = k, weightKg = x.f("weight_kg") ?: s?.weightKg ?: 0f, reps = if (e.isTimed) 0 else x.i("reps") ?: e.repRange.last, seconds = if (e.isTimed) x.i("seconds") ?: e.targetSeconds else 0)) } } }
        return Result(buildJsonObject { put("ok", "The workout is ready and running."); put("id", id) }, listOf(WorkoutCard(id, a.s("note")), ChangeCard("Workout started", dao.session(id)?.title.orEmpty(), buildJsonObject { put("do", "cancel_workout"); put("id", id) })))
    }
    private suspend fun editWorkout(a: JsonObject): Result {
        val s = (if (a.s("workout").lowercase() in listOf("active", "", "running", "current")) dao.activeSession().first() else a.i("workout")?.toLong()?.let { dao.session(it) }) ?: return bad("There is no such workout. Use get_workouts to find the ID, or start_workout."); val old = dao.sets(s.id); var l = old.toMutableList(); var title = s.title; val said = ArrayList<String>(); val wrong = ArrayList<String>()
        for (x in a.objects("changes")) {
            val e = find(x.s("exercise")); val what = x.s("do"); if (what == "rename") { title = x.s("title").ifEmpty { title }.take(40); said += "Name: $title"; continue }; if (e == null) { wrong += "Exercise '${x.s("exercise")}' was not found"; continue }; val mine = l.filter { it.exerciseId == e.id }.sortedBy { it.setIndex }; val name = c.title(e)
            fun SetEntry.with() = copy(weightKg = x.f("weight_kg") ?: weightKg, reps = x.i("reps") ?: reps, seconds = x.i("seconds") ?: seconds, done = x.b("done") ?: done, at = if ((x.b("done") ?: done) && at == 0L) System.currentTimeMillis() else at)
            when (what) {
                "update_set" -> { val pick = x.i("set"); val t = if (pick == null) mine else mine.filterIndexed { i, _ -> i == pick - 1 }; if (t.isEmpty()) wrong += "$name has no set $pick" else { val ids = t.map { it.id }.toSet(); l = l.map { if (it.id in ids) it.with() else it }.toMutableList(); said += "$name: " + show(t.first().with(), e) + if (pick != null) " (set $pick)" else " (all sets)" } }
                "add_set" -> { val b = mine.lastOrNull(); l += (b ?: SetEntry(sessionId = s.id, exerciseId = e.id, exerciseOrder = (l.maxOfOrNull { it.exerciseOrder } ?: -1) + 1, setIndex = -1, reps = if (e.isTimed) 0 else e.repRange.last, seconds = if (e.isTimed) e.targetSeconds else 0)).let { it.copy(id = -l.size.toLong() - 1000, setIndex = it.setIndex + 1, done = s.endedAt != null, at = if (s.endedAt != null) s.endedAt!! else 0).with() }; said += "$name: one more set" }
                "remove_set" -> { val t = mine.getOrNull((x.i("set") ?: mine.size) - 1); if (t == null) wrong += "$name has no such set" else { l.removeAll { it.id == t.id }; said += "$name: one set removed" } }
                "add_exercise" -> { if (mine.isNotEmpty()) { wrong += "$name is already in the workout"; continue }; val o = (l.maxOfOrNull { it.exerciseOrder } ?: -1) + 1; repeat((x.i("sets") ?: e.sets).coerceIn(1, 10)) { k -> l += SetEntry(id = -l.size.toLong() - 1000, sessionId = s.id, exerciseId = e.id, exerciseOrder = o, setIndex = k, reps = if (e.isTimed) 0 else e.repRange.last, seconds = if (e.isTimed) e.targetSeconds else 0, done = s.endedAt != null, at = s.endedAt ?: 0).with() }; said += "Added $name" }
                "remove_exercise" -> { l.removeAll { it.exerciseId == e.id }; said += "Removed $name" }
                "swap_exercise" -> { val n = find(x.s("with")); if (n == null || mine.isEmpty()) wrong += "The swap was not possible" else { val w = Progress.suggest(n, dao.recentSets(n.id))?.weightKg ?: 0f; l = l.map { if (it.exerciseId == e.id) it.copy(exerciseId = n.id, weightKg = x.f("weight_kg") ?: w, reps = if (n.isTimed) 0 else x.i("reps") ?: n.repRange.last, seconds = if (n.isTimed) x.i("seconds") ?: n.targetSeconds else 0) else it }.toMutableList(); said += "$name → ${c.title(n)}" } }
                else -> wrong += "'$what' is not possible"
            }
        }
        if (said.isEmpty()) return bad(wrong.joinToString("; ").ifEmpty { "Nothing to change." }); if (l.isEmpty()) return bad("The workout would be empty. Use delete_workout instead.")
        dao.replaceSets(s.id, l.map { if (it.id < 0) it.copy(id = 0) else it }); if (title != s.title) dao.update(s.copy(title = title)); val undo = buildJsonObject { put("do", "workout"); put("session", js.encodeToJsonElement(Session.serializer(), s)); put("sets", setsJson(old)) }
        return Result(buildJsonObject { put("ok", said.joinToString("; ")); if (wrong.isNotEmpty()) strings("not_done", wrong) }, listOf(WorkoutCard(s.id), ChangeCard("Workout changed", said.joinToString("\n"), undo)))
    }
    private suspend fun logWorkout(a: JsonObject): Result {
        val sets = a.objects("sets").mapNotNull { x -> find(x.s("exercise"))?.let { it to x } }; if (sets.isEmpty()) return bad("Give at least one set with an exercise ID from the guide."); val d = date(a.s("date")); val t = runCatching { LocalTime.parse(a.s("time").take(5)) }.getOrDefault(LocalTime.of(18, 0)); val start = d.atTime(t).atZone(zone).toInstant().toEpochMilli().coerceAtMost(System.currentTimeMillis() - 60_000); val end = (start + (a.i("minutes") ?: 45).coerceIn(1, 600) * 60_000L).coerceAtMost(System.currentTimeMillis())
        val id = dao.insert(Session(startedAt = start, endedAt = end, title = a.s("title").ifEmpty { "Workout" }.take(40))); val order = sets.map { it.first.id }.distinct(); val count = HashMap<String, Int>()
        sets.forEach { (e, x) -> val k = count.getOrDefault(e.id, 0); count[e.id] = k + 1; dao.insert(SetEntry(sessionId = id, exerciseId = e.id, exerciseOrder = order.indexOf(e.id), setIndex = k, weightKg = x.f("weight_kg") ?: 0f, reps = x.i("reps") ?: 0, seconds = x.i("seconds") ?: if (e.isTimed) e.targetSeconds else 0, done = true, at = end)) }
        return Result(buildJsonObject { put("ok", "saved"); put("id", id) }, listOf(WorkoutCard(id), ChangeCard("Workout saved", "${day(d)}, ${sets.size} sets", buildJsonObject { put("do", "delete_workout"); put("id", id) })))
    }

    /** The Undo button on a change card. */
    suspend fun undo(o: JsonObject): Boolean = runCatching {
        fun session() = js.decodeFromJsonElement(Session.serializer(), o.getValue("session"))
        fun sets() = js.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(SetEntry.serializer()), o.getValue("sets"))
        fun id() = o.getValue("id").jsonPrimitive.long
        when (o.s("do")) {
            "settings" -> { app.settings.merge(o.getValue("old").jsonObject); Notify.schedule(app, app.settings.prefs.first()) }
            "workout" -> { val s = session(); if (dao.session(s.id) == null) return false; dao.update(s); dao.replaceSets(s.id, sets()) }
            "restore_workout" -> { val s = session(); if (dao.session(s.id) == null) dao.restore(s, sets()) }
            "cancel_workout" -> { dao.session(id())?.takeIf { it.endedAt == null }?.let { app.workouts.cancel(it.id) } ?: return false }
            "delete_workout" -> dao.deleteSession(id()); "delete_weight" -> dao.deleteWeight(id()); "delete_note" -> dao.deleteCoachNote(id()); "restore_note" -> dao.insert(CoachNote(at = System.currentTimeMillis(), text = o.s("text")))
            "machine_note" -> dao.upsert(js.decodeFromJsonElement(MachineNote.serializer(), o.getValue("note"))); else -> return false
        }; true
    }.getOrDefault(false)

    companion object { val MUSCLE_IDS = arrayOf("chest", "front_delts", "side_delts", "rear_delts", "biceps", "triceps", "forearms", "abs", "obliques", "traps", "mid_back", "lats", "lower_back", "glutes", "hip_abductors", "hip_flexors", "quads", "hamstrings", "adductors", "calves", "shins") }
}
