package com.spotter.coach.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass

data class WatchWorkout(val title: String, val start: Instant, val minutes: Int, val avgHr: Int?, val maxHr: Int?, val kcal: Int? = null, val km: Float? = null)
/** One value of the 24-hour heart line. [minute] counts from midnight. */
data class Beat(val minute: Int, val low: Int, val avg: Int, val high: Int)
data class Sleep(val from: Instant, val to: Instant, val asleepMin: Int, val deep: Int = 0, val light: Int = 0, val rem: Int = 0, val awake: Int = 0, val parts: List<Part> = emptyList()) { data class Part(val kind: Int, val from: Instant, val to: Instant) }

/** Everything the watch saved for one day. A missing value is null, never a made-up number. */
data class DayHealth(
    val date: LocalDate, val steps: Long? = null, val distanceKm: Float? = null, val activeKcal: Int? = null, val totalKcal: Int? = null, val floors: Int? = null, val exerciseMin: Int? = null,
    val beats: List<Beat> = emptyList(), val lowHr: Int? = null, val avgHr: Int? = null, val highHr: Int? = null, val restingHr: Int? = null, val hrvMs: Int? = null, val spo2: Int? = null, val spo2Low: Int? = null, val breathing: Float? = null, val vo2max: Float? = null,
    val weightKg: Float? = null, val sleep: Sleep? = null, val stepsByHour: List<Int> = emptyList(), val workouts: List<WatchWorkout> = emptyList(),
) {
    val sleepMin get() = sleep?.asleepMin ?: 0
    val isEmpty get() = steps == null && totalKcal == null && activeKcal == null && beats.isEmpty() && sleep == null && restingHr == null && workouts.isEmpty()
}
/** One day of a longer line, for the week and month pictures. */
data class DayPoint(val date: LocalDate, val steps: Long = 0, val restingHr: Int? = null, val sleepMin: Int = 0, val totalKcal: Int = 0, val activeKcal: Int = 0, val distanceKm: Float = 0f)

data class HealthDay(
    val steps: Long = 0, val distanceKm: Float = 0f, val kcal: Int = 0, val activeKcal: Int = 0, val floors: Int = 0, val lastHr: Int? = null, val lastHrAt: Instant? = null, val restingHr: Int? = null,
    val hrvMs: Int? = null, val spo2: Int? = null, val breathing: Float? = null, val vo2max: Float? = null, val sleepMin: Int = 0, val weightKg: Float? = null, val heightCm: Int? = null,
    val week: List<DayPoint> = emptyList(), val workouts: List<WatchWorkout> = emptyList(),
) {
    /** A simple hint, not a medical score. */
    val recovery: String? get() {
        val base = week.mapNotNull { it.restingHr }.takeIf { it.size >= 3 }?.average()
        return when {
            sleepMin in 1..359 && base != null && restingHr != null && restingHr > base + 6 -> "Short sleep and a higher resting heart rate. Choose an easy day."
            sleepMin in 1..329 -> "Short sleep last night. Use lighter weights today."
            base != null && restingHr != null && restingHr > base + 8 -> "Your resting heart rate is higher than usual. Take it easy."
            sleepMin >= 420 -> "Good sleep last night. You are ready to train."
            else -> null
        }
    }
}

/** Reads what the watch app writes to Health Connect. Works without any server. */
class Health(private val context: Context) {
    val status: Int get() = runCatching { HealthConnectClient.getSdkStatus(context) }.getOrDefault(HealthConnectClient.SDK_UNAVAILABLE)
    val available get() = status == HealthConnectClient.SDK_AVAILABLE
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    val readPermissions = setOf(
        StepsRecord::class, DistanceRecord::class, FloorsClimbedRecord::class, TotalCaloriesBurnedRecord::class, ActiveCaloriesBurnedRecord::class, HeartRateRecord::class, RestingHeartRateRecord::class,
        HeartRateVariabilityRmssdRecord::class, OxygenSaturationRecord::class, RespiratoryRateRecord::class, Vo2MaxRecord::class, SleepSessionRecord::class, ExerciseSessionRecord::class, WeightRecord::class, HeightRecord::class,
    ).map { HealthPermission.getReadPermission(it) }.toSet()
    val writePermission = HealthPermission.getWritePermission(ExerciseSessionRecord::class)
    /** Without this one, Health Connect hides everything that is older than 30 days before the first connection. */
    val historyPermission = "android.permission.health.READ_HEALTH_DATA_HISTORY"
    val permissions = readPermissions + writePermission + historyPermission

    suspend fun granted(): Set<String> = if (!available) emptySet() else runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
    suspend fun connected() = granted().any { it in readPermissions }

    private suspend inline fun <reified T : Record> read(from: Instant, to: Instant, limit: Int = 1000, newestFirst: Boolean = false): List<T> =
        runCatching { client.readRecords(ReadRecordsRequest(T::class, TimeRangeFilter.between(from, to), ascendingOrder = !newestFirst, pageSize = limit)).records }.getOrDefault(emptyList())
    /** Every value is asked for on its own, so one missing permission does not hide the others. */
    private suspend fun <T : Any> one(m: AggregateMetric<T>, from: Instant, to: Instant): T? = runCatching { client.aggregate(AggregateRequest(setOf(m), TimeRangeFilter.between(from, to)))[m] }.getOrNull()

    /** Several sums with one question. This is faster, and Health Connect limits the number of questions. If it fails, every sum is asked for on its own. */
    private inner class Sums(private val all: AggregationResult?, private val from: Instant, private val to: Instant) { suspend fun <T : Any> get(m: AggregateMetric<T>): T? = if (all != null) all[m] else one(m, from, to) }
    private suspend fun sums(have: Set<String>, from: Instant, to: Instant, vararg m: Pair<KClass<out Record>, AggregateMetric<*>>): Sums {
        val ok = m.filter { HealthPermission.getReadPermission(it.first) in have }.map { it.second }.toSet()
        return Sums(if (ok.isEmpty()) null else runCatching { client.aggregate(AggregateRequest(ok, TimeRangeFilter.between(from, to))) }.getOrNull(), from, to)
    }
    /** Health Connect only counts apps from its own priority list. If it gives nothing, the records are added up here. The app with the most data wins, so nothing counts twice. */
    private suspend inline fun <reified T : Record> added(from: Instant, to: Instant, crossinline value: (T) -> Pair<Instant, Double>): Map<Instant, Double> = runCatching {
        val byApp = HashMap<String, HashMap<Instant, Double>>(); var token: String? = null; var pages = 0
        do { val a = client.readRecords(ReadRecordsRequest(T::class, TimeRangeFilter.between(from, to), pageSize = 1000, pageToken = token)); for (x in a.records) { val (t, v) = value(x); byApp.getOrPut(x.metadata.dataOrigin.packageName) { HashMap() }.merge(t, v) { p, q -> p + q } }; token = a.pageToken } while (token != null && ++pages < 8)
        byApp.values.maxByOrNull { it.values.sum() } ?: emptyMap()
    }.getOrDefault(emptyMap())
    private fun Map<Instant, Double>.total() = if (isEmpty()) null else values.sum()
    private fun Map<Instant, Double>.byDay(zone: ZoneId) = entries.groupBy { it.key.atZone(zone).toLocalDate() }.mapValues { e -> e.value.sumOf { it.value } }

    /** Earlier days do not change any more, so they are kept for some minutes. Going back and forth is then instant. */
    private val kept = ConcurrentHashMap<LocalDate, Triple<Long, Int, DayHealth>>()

    private fun sleepOf(l: List<SleepSessionRecord>): Sleep? {
        val s = l.maxByOrNull { Duration.between(it.startTime, it.endTime) } ?: return null; var deep = 0L; var light = 0L; var rem = 0L; var awake = 0L; val parts = ArrayList<Sleep.Part>()
        for (x in s.stages) { val m = Duration.between(x.startTime, x.endTime).seconds; val k = when (x.stage) { SleepSessionRecord.STAGE_TYPE_DEEP -> { deep += m; 0 }; SleepSessionRecord.STAGE_TYPE_REM -> { rem += m; 2 }; SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> { awake += m; 3 }; else -> { light += m; 1 } }; parts += Sleep.Part(k, x.startTime, x.endTime) }
        val all = Duration.between(s.startTime, s.endTime).seconds; return Sleep(s.startTime, s.endTime, ((all - awake) / 60).toInt(), (deep / 60).toInt(), (light / 60).toInt(), (rem / 60).toInt(), (awake / 60).toInt(), parts)
    }

    /** All details of one day, today or any earlier day. */
    suspend fun day(date: LocalDate, zone: ZoneId = ZoneId.systemDefault(), now: Instant = Instant.now()): DayHealth = coroutineScope {
        val have = granted(); if (have.none { it in readPermissions }) return@coroutineScope DayHealth(date)
        val old = date < now.atZone(zone).toLocalDate().minusDays(1); if (old) kept[date]?.let { (at, rights, d) -> if (rights == have.hashCode() && now.toEpochMilli() - at < 600_000) return@coroutineScope d }
        val from = date.atStartOfDay(zone).toInstant(); val to = minOf(date.plusDays(1).atStartOfDay(zone).toInstant(), now); if (!to.isAfter(from)) return@coroutineScope DayHealth(date)
        val sum = async { sums(have, from, to, StepsRecord::class to StepsRecord.COUNT_TOTAL, DistanceRecord::class to DistanceRecord.DISTANCE_TOTAL, TotalCaloriesBurnedRecord::class to TotalCaloriesBurnedRecord.ENERGY_TOTAL, ActiveCaloriesBurnedRecord::class to ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, FloorsClimbedRecord::class to FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL, ExerciseSessionRecord::class to ExerciseSessionRecord.EXERCISE_DURATION_TOTAL, HeartRateRecord::class to HeartRateRecord.BPM_AVG) }
        val beats = async { runCatching { client.aggregateGroupByDuration(AggregateGroupByDurationRequest(setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_MAX), TimeRangeFilter.between(from, to), Duration.ofMinutes(10))).mapNotNull { g -> g.result[HeartRateRecord.BPM_AVG]?.let { a -> Beat(Duration.between(from, g.startTime).toMinutes().toInt(), (g.result[HeartRateRecord.BPM_MIN] ?: a).toInt(), a.toInt(), (g.result[HeartRateRecord.BPM_MAX] ?: a).toInt()) } } }.getOrDefault(emptyList()) }
        val rest = async { read<RestingHeartRateRecord>(from, to).lastOrNull()?.beatsPerMinute?.toInt() }; val hrv = async { read<HeartRateVariabilityRmssdRecord>(from, to).map { it.heartRateVariabilityMillis }.takeIf { it.isNotEmpty() }?.average()?.toInt() }
        val ox = async { read<OxygenSaturationRecord>(from, to).map { it.percentage.value } }; val breath = async { read<RespiratoryRateRecord>(from, to).map { it.rate }.takeIf { it.isNotEmpty() }?.average()?.toFloat() }; val vo2 = async { read<Vo2MaxRecord>(from.minus(Duration.ofDays(30)), to, 1, true).firstOrNull()?.vo2MillilitersPerMinuteKilogram?.toFloat() }; val kg = async { read<WeightRecord>(from, to, 1, true).firstOrNull()?.weight?.inKilograms?.toFloat() }
        val sleep = async { sleepOf(read<SleepSessionRecord>(from.minus(Duration.ofHours(14)), to).filter { it.endTime.atZone(zone).toLocalDate() == date }) }
        val hours = async { runCatching { val h = IntArray(24); client.aggregateGroupByDuration(AggregateGroupByDurationRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(from, to), Duration.ofHours(1))).forEach { g -> h[g.startTime.atZone(zone).hour] += (g.result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt() }; h.toList() }.getOrDefault(emptyList()) }
        val sports = async { read<ExerciseSessionRecord>(from, to, 20).filter { it.metadata.dataOrigin.packageName != context.packageName }.map { detail(it) } }
        val s = sum.await(); val b = beats.await(); val o = ox.await(); val active = s.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories ?: added<ActiveCaloriesBurnedRecord>(from, to) { it.startTime to it.energy.inKilocalories }.total()
        var perHour = hours.await(); val steps = s.get(StepsRecord.COUNT_TOTAL) ?: added<StepsRecord>(from, to) { it.startTime to it.count.toDouble() }.let { m -> if (m.isNotEmpty()) perHour = IntArray(24).also { h -> m.forEach { (t, v) -> h[t.atZone(zone).hour] += v.toInt() } }.toList(); m.total()?.toLong() }
        val km = s.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers ?: added<DistanceRecord>(from, to) { it.startTime to it.distance.inKilometers }.total(); val floors = s.get(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL) ?: added<FloorsClimbedRecord>(from, to) { it.startTime to it.floors }.total()
        DayHealth(date, steps, km?.toFloat(), active?.toInt(), s.get(TotalCaloriesBurnedRecord.ENERGY_TOTAL)?.inKilocalories?.toInt(), floors?.toInt(), s.get(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)?.toMinutes()?.toInt(), b, b.minOfOrNull { it.low }, s.get(HeartRateRecord.BPM_AVG)?.toInt(), b.maxOfOrNull { it.high }, rest.await(), hrv.await(), o.takeIf { it.isNotEmpty() }?.average()?.toInt(), o.minOrNull()?.toInt(), breath.await(), vo2.await(), kg.await(), sleep.await(), perHour, sports.await())
            .also { if (old) kept[date] = Triple(now.toEpochMilli(), have.hashCode(), it) }
    }

    private suspend fun detail(w: ExerciseSessionRecord): WatchWorkout = WatchWorkout(w.title?.takeIf { it.isNotBlank() } ?: exerciseName(w.exerciseType), w.startTime, Duration.between(w.startTime, w.endTime).toMinutes().toInt(), one(HeartRateRecord.BPM_AVG, w.startTime, w.endTime)?.toInt(), one(HeartRateRecord.BPM_MAX, w.startTime, w.endTime)?.toInt(),
        (one(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, w.startTime, w.endTime) ?: one(TotalCaloriesBurnedRecord.ENERGY_TOTAL, w.startTime, w.endTime))?.inKilocalories?.toInt()?.takeIf { it > 0 }, one(DistanceRecord.DISTANCE_TOTAL, w.startTime, w.endTime)?.inKilometers?.toFloat()?.takeIf { it > .05f })

    /** One line per day, oldest first. */
    suspend fun days(last: LocalDate, n: Int, zone: ZoneId = ZoneId.systemDefault()): List<DayPoint> = coroutineScope {
        val have = granted(); val first = last.minusDays(n - 1L); if (have.none { it in readPermissions }) return@coroutineScope emptyList(); val r = TimeRangeFilter.between(first.atStartOfDay(), last.plusDays(1).atStartOfDay())
        val from = first.atStartOfDay(zone).toInstant(); val to = last.plusDays(1).atStartOfDay(zone).toInstant()
        val all = listOf(StepsRecord::class to StepsRecord.COUNT_TOTAL, TotalCaloriesBurnedRecord::class to TotalCaloriesBurnedRecord.ENERGY_TOTAL, ActiveCaloriesBurnedRecord::class to ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, DistanceRecord::class to DistanceRecord.DISTANCE_TOTAL).filter { HealthPermission.getReadPermission(it.first) in have }.map { it.second }.toSet()
        suspend fun ask(m: Set<AggregateMetric<*>>) = if (m.isEmpty()) emptyList() else runCatching { client.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(m, r, Period.ofDays(1))) }.getOrNull()
        val sums = async { ask(all) }; val rest = async { read<RestingHeartRateRecord>(from, to).associate { it.time.atZone(zone).toLocalDate() to it.beatsPerMinute.toInt() } }; val sleep = async { read<SleepSessionRecord>(from.minus(Duration.ofHours(14)), to).groupBy { it.endTime.atZone(zone).toLocalDate() } }
        suspend fun <T : Any> per(m: AggregateMetric<T>, number: (T) -> Double): Map<LocalDate, Double> = (sums.await() ?: ask(setOf(m)).orEmpty()).mapNotNull { g -> g.result[m]?.let { g.startTime.toLocalDate() to number(it) } }.toMap()
        val steps = per(StepsRecord.COUNT_TOTAL) { it.toDouble() }.ifEmpty { added<StepsRecord>(from, to) { it.startTime to it.count.toDouble() }.byDay(zone) }; val km = per(DistanceRecord.DISTANCE_TOTAL) { it.inKilometers }.ifEmpty { added<DistanceRecord>(from, to) { it.startTime to it.distance.inKilometers }.byDay(zone) }
        val active = per(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL) { it.inKilocalories }.ifEmpty { added<ActiveCaloriesBurnedRecord>(from, to) { it.startTime to it.energy.inKilocalories }.byDay(zone) }; val total = per(TotalCaloriesBurnedRecord.ENERGY_TOTAL) { it.inKilocalories }; val beat = rest.await(); val nights = sleep.await()
        (0 until n).map { first.plusDays(it.toLong()) }.map { d -> DayPoint(d, steps[d]?.toLong() ?: 0, beat[d], nights[d]?.let { sleepOf(it)?.asleepMin } ?: 0, total[d]?.toInt() ?: 0, active[d]?.toInt() ?: 0, km[d]?.toFloat() ?: 0f) }
    }

    suspend fun today(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): HealthDay = coroutineScope {
        if (!connected()) return@coroutineScope HealthDay(); val date = now.atZone(zone).toLocalDate(); val d = async { day(date, zone, now) }; val week = async { days(date, 7, zone) }
        val hr = async { read<HeartRateRecord>(now.minus(Duration.ofHours(24)), now, 50, true).flatMap { it.samples }.maxByOrNull { it.time } }; val sports = async { read<ExerciseSessionRecord>(now.minus(Duration.ofDays(14)), now, 20, true).filter { it.metadata.dataOrigin.packageName != context.packageName }.take(8).map { detail(it) } }
        val kg = async { read<WeightRecord>(now.minus(Duration.ofDays(365)), now, 1, true).firstOrNull()?.weight?.inKilograms?.toFloat() }; val cm = async { read<HeightRecord>(now.minus(Duration.ofDays(3650)), now, 1, true).firstOrNull()?.height?.inMeters?.let { (it * 100).toInt() } }; val x = d.await(); val few = now.minus(Duration.ofDays(3))
        // the watch sends some values only at night, so an earlier one is used when today has none
        val rest = x.restingHr ?: read<RestingHeartRateRecord>(now.minus(Duration.ofDays(8)), now).lastOrNull()?.beatsPerMinute?.toInt(); val hrv = x.hrvMs ?: read<HeartRateVariabilityRmssdRecord>(few, now, 1, true).firstOrNull()?.heartRateVariabilityMillis?.toInt(); val ox = x.spo2 ?: read<OxygenSaturationRecord>(few, now, 1, true).firstOrNull()?.percentage?.value?.toInt(); val breath = x.breathing ?: read<RespiratoryRateRecord>(few, now, 1, true).firstOrNull()?.rate?.toFloat()
        HealthDay(x.steps ?: 0, x.distanceKm ?: 0f, x.totalKcal ?: 0, x.activeKcal ?: 0, x.floors ?: 0, hr.await()?.beatsPerMinute?.toInt(), hr.await()?.time, rest, hrv, ox, breath, x.vo2max, x.sleepMin, kg.await(), cm.await(), week.await(), sports.await())
    }

    /** Heart rate during one gym session, if the watch recorded it. */
    suspend fun heartRate(from: Instant, to: Instant): Pair<Int, Int>? { if (!available) return null; return (one(HeartRateRecord.BPM_AVG, from, to) ?: return null).toInt() to (one(HeartRateRecord.BPM_MAX, from, to) ?: return null).toInt() }
    suspend fun heartLine(from: Instant, to: Instant): List<Pair<Instant, Int>> = if (!available) emptyList() else read<HeartRateRecord>(from, to).flatMap { it.samples }.map { it.time to it.beatsPerMinute.toInt() }.sortedBy { it.first }
    /** The newest value that the watch has sent. It is often some minutes old. */
    suspend fun lastBeat(within: Duration = Duration.ofMinutes(30), now: Instant = Instant.now()): Pair<Instant, Int>? = heartLine(now.minus(within), now).lastOrNull()
    suspend fun kcal(from: Instant, to: Instant): Int? = if (!available) null else (one(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, from, to) ?: one(TotalCaloriesBurnedRecord.ENERGY_TOTAL, from, to))?.inKilocalories?.toInt()?.takeIf { it > 0 }

    suspend fun saveWorkout(title: String, start: Instant, end: Instant, notes: String): Boolean {
        if (writePermission !in granted() || !end.isAfter(start)) return false
        val off = ZoneId.systemDefault().rules.getOffset(start)
        return runCatching { client.insertRecords(listOf(ExerciseSessionRecord(startTime = start, startZoneOffset = off, endTime = end, endZoneOffset = off, metadata = Metadata.manualEntry(), exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, title = title, notes = notes))) }.isSuccess
    }

    private fun exerciseName(t: Int) = when (t) {
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Run"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walk"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hike"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING, ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Bike"
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Strength training"
        ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> "Rowing"
        ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "Elliptical"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "Swim"
        ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "Interval training"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
        else -> "Workout"
    }
}
