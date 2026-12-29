package com.spotter.coach.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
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
    private suspend fun <T : Any> one(m: androidx.health.connect.client.aggregate.AggregateMetric<T>, from: Instant, to: Instant): T? = runCatching { client.aggregate(AggregateRequest(setOf(m), TimeRangeFilter.between(from, to)))[m] }.getOrNull()

    private fun sleepOf(l: List<SleepSessionRecord>): Sleep? {
        val s = l.maxByOrNull { Duration.between(it.startTime, it.endTime) } ?: return null; var deep = 0L; var light = 0L; var rem = 0L; var awake = 0L; val parts = ArrayList<Sleep.Part>()
        for (x in s.stages) { val m = Duration.between(x.startTime, x.endTime).seconds; val k = when (x.stage) { SleepSessionRecord.STAGE_TYPE_DEEP -> { deep += m; 0 }; SleepSessionRecord.STAGE_TYPE_REM -> { rem += m; 2 }; SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> { awake += m; 3 }; else -> { light += m; 1 } }; parts += Sleep.Part(k, x.startTime, x.endTime) }
        val all = Duration.between(s.startTime, s.endTime).seconds; return Sleep(s.startTime, s.endTime, ((all - awake) / 60).toInt(), (deep / 60).toInt(), (light / 60).toInt(), (rem / 60).toInt(), (awake / 60).toInt(), parts)
    }

    /** All details of one day, today or any earlier day. */
    suspend fun day(date: LocalDate, zone: ZoneId = ZoneId.systemDefault(), now: Instant = Instant.now()): DayHealth = coroutineScope {
        if (!connected()) return@coroutineScope DayHealth(date)
        val from = date.atStartOfDay(zone).toInstant(); val to = minOf(date.plusDays(1).atStartOfDay(zone).toInstant(), now); if (!to.isAfter(from)) return@coroutineScope DayHealth(date)
        val steps = async { one(StepsRecord.COUNT_TOTAL, from, to) }; val km = async { one(DistanceRecord.DISTANCE_TOTAL, from, to)?.inKilometers?.toFloat() }; val total = async { one(TotalCaloriesBurnedRecord.ENERGY_TOTAL, from, to)?.inKilocalories?.toInt() }; val active = async { one(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, from, to)?.inKilocalories?.toInt() }
        val floors = async { one(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL, from, to)?.toInt() }; val sport = async { one(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL, from, to)?.toMinutes()?.toInt() }
        val beats = async { runCatching { client.aggregateGroupByDuration(AggregateGroupByDurationRequest(setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_MAX), TimeRangeFilter.between(from, to), Duration.ofMinutes(10))).mapNotNull { g -> g.result[HeartRateRecord.BPM_AVG]?.let { a -> Beat(Duration.between(from, g.startTime).toMinutes().toInt(), (g.result[HeartRateRecord.BPM_MIN] ?: a).toInt(), a.toInt(), (g.result[HeartRateRecord.BPM_MAX] ?: a).toInt()) } } }.getOrDefault(emptyList()) }
        val avg = async { one(HeartRateRecord.BPM_AVG, from, to)?.toInt() }; val rest = async { read<RestingHeartRateRecord>(from, to).lastOrNull()?.beatsPerMinute?.toInt() }; val hrv = async { read<HeartRateVariabilityRmssdRecord>(from, to).map { it.heartRateVariabilityMillis }.takeIf { it.isNotEmpty() }?.average()?.toInt() }
        val ox = async { read<OxygenSaturationRecord>(from, to).map { it.percentage.value } }; val breath = async { read<RespiratoryRateRecord>(from, to).map { it.rate }.takeIf { it.isNotEmpty() }?.average()?.toFloat() }; val vo2 = async { read<Vo2MaxRecord>(from.minus(Duration.ofDays(30)), to, 1, true).firstOrNull()?.vo2MillilitersPerMinuteKilogram?.toFloat() }; val kg = async { read<WeightRecord>(from, to, 1, true).firstOrNull()?.weight?.inKilograms?.toFloat() }
        val sleep = async { sleepOf(read<SleepSessionRecord>(from.minus(Duration.ofHours(14)), to).filter { it.endTime.atZone(zone).toLocalDate() == date }) }
        val hours = async { runCatching { val h = IntArray(24); client.aggregateGroupByDuration(AggregateGroupByDurationRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(from, to), Duration.ofHours(1))).forEach { g -> h[g.startTime.atZone(zone).hour] += (g.result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt() }; h.toList() }.getOrDefault(emptyList()) }
        val sports = async { read<ExerciseSessionRecord>(from, to, 20).filter { it.metadata.dataOrigin.packageName != context.packageName }.map { detail(it) } }
        val b = beats.await(); val o = ox.await(); val t = total.await(); val a = active.await()
        DayHealth(date, steps.await(), km.await(), a, t, floors.await(), sport.await(), b, b.minOfOrNull { it.low }, avg.await(), b.maxOfOrNull { it.high }, rest.await(), hrv.await(), o.takeIf { it.isNotEmpty() }?.average()?.toInt(), o.minOrNull()?.toInt(), breath.await(), vo2.await(), kg.await(), sleep.await(), hours.await(), sports.await())
    }

    private suspend fun detail(w: ExerciseSessionRecord): WatchWorkout = WatchWorkout(w.title?.takeIf { it.isNotBlank() } ?: exerciseName(w.exerciseType), w.startTime, Duration.between(w.startTime, w.endTime).toMinutes().toInt(), one(HeartRateRecord.BPM_AVG, w.startTime, w.endTime)?.toInt(), one(HeartRateRecord.BPM_MAX, w.startTime, w.endTime)?.toInt(),
        (one(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, w.startTime, w.endTime) ?: one(TotalCaloriesBurnedRecord.ENERGY_TOTAL, w.startTime, w.endTime))?.inKilocalories?.toInt()?.takeIf { it > 0 }, one(DistanceRecord.DISTANCE_TOTAL, w.startTime, w.endTime)?.inKilometers?.toFloat()?.takeIf { it > .05f })

    /** One line per day, oldest first. */
    suspend fun days(last: LocalDate, n: Int, zone: ZoneId = ZoneId.systemDefault()): List<DayPoint> = coroutineScope {
        val first = last.minusDays(n - 1L); if (!connected()) return@coroutineScope emptyList(); val r = TimeRangeFilter.between(first.atStartOfDay(), last.plusDays(1).atStartOfDay())
        suspend fun <T : Any> per(m: androidx.health.connect.client.aggregate.AggregateMetric<T>): Map<LocalDate, T> = runCatching { client.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(setOf(m), r, Period.ofDays(1))).mapNotNull { g -> g.result[m]?.let { g.startTime.toLocalDate() to it } }.toMap() }.getOrDefault(emptyMap())
        val steps = async { per(StepsRecord.COUNT_TOTAL) }; val total = async { per(TotalCaloriesBurnedRecord.ENERGY_TOTAL) }; val active = async { per(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL) }; val km = async { per(DistanceRecord.DISTANCE_TOTAL) }
        val from = first.atStartOfDay(zone).toInstant(); val to = last.plusDays(1).atStartOfDay(zone).toInstant(); val rest = async { read<RestingHeartRateRecord>(from, to).associate { it.time.atZone(zone).toLocalDate() to it.beatsPerMinute.toInt() } }; val sleep = async { read<SleepSessionRecord>(from.minus(Duration.ofHours(14)), to).groupBy { it.endTime.atZone(zone).toLocalDate() } }
        (0 until n).map { first.plusDays(it.toLong()) }.map { d -> DayPoint(d, steps.await()[d] ?: 0, rest.await()[d], sleep.await()[d]?.let { sleepOf(it)?.asleepMin } ?: 0, total.await()[d]?.inKilocalories?.toInt() ?: 0, active.await()[d]?.inKilocalories?.toInt() ?: 0, km.await()[d]?.inKilometers?.toFloat() ?: 0f) }
    }

    suspend fun today(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): HealthDay = coroutineScope {
        if (!connected()) return@coroutineScope HealthDay(); val date = now.atZone(zone).toLocalDate(); val month = now.minus(Duration.ofDays(30)); val d = async { day(date, zone, now) }; val week = async { days(date, 7, zone) }
        val hr = async { read<HeartRateRecord>(now.minus(Duration.ofHours(24)), now, 50, true).flatMap { it.samples }.maxByOrNull { it.time } }; val sports = async { read<ExerciseSessionRecord>(now.minus(Duration.ofDays(14)), now, 20, true).filter { it.metadata.dataOrigin.packageName != context.packageName }.take(8).map { detail(it) } }
        val rest = async { read<RestingHeartRateRecord>(now.minus(Duration.ofDays(8)), now).lastOrNull()?.beatsPerMinute?.toInt() }; val hrv = async { read<HeartRateVariabilityRmssdRecord>(now.minus(Duration.ofDays(3)), now, 1, true).firstOrNull()?.heartRateVariabilityMillis?.toInt() }; val ox = async { read<OxygenSaturationRecord>(now.minus(Duration.ofDays(3)), now, 1, true).firstOrNull()?.percentage?.value?.toInt() }; val br = async { read<RespiratoryRateRecord>(now.minus(Duration.ofDays(3)), now, 1, true).firstOrNull()?.rate?.toFloat() }
        val vo2 = async { read<Vo2MaxRecord>(month, now, 1, true).firstOrNull()?.vo2MillilitersPerMinuteKilogram?.toFloat() }; val kg = async { read<WeightRecord>(now.minus(Duration.ofDays(365)), now, 1, true).firstOrNull()?.weight?.inKilograms?.toFloat() }; val cm = async { read<HeightRecord>(now.minus(Duration.ofDays(3650)), now, 1, true).firstOrNull()?.height?.inMeters?.let { (it * 100).toInt() } }
        val x = d.await(); HealthDay(x.steps ?: 0, x.distanceKm ?: 0f, x.totalKcal ?: 0, x.activeKcal ?: 0, x.floors ?: 0, hr.await()?.beatsPerMinute?.toInt(), hr.await()?.time, rest.await(), hrv.await(), ox.await(), br.await(), vo2.await(), x.sleepMin, kg.await(), cm.await(), week.await(), sports.await())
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
