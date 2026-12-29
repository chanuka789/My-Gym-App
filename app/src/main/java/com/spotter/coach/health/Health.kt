package com.spotter.coach.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.*

data class DayPoint(val date: LocalDate, val steps: Long = 0, val restingHr: Int? = null, val sleepMin: Int = 0)
data class WatchWorkout(val title: String, val start: Instant, val minutes: Int, val avgHr: Int?, val maxHr: Int?)
data class HealthDay(
    val steps: Long = 0, val distanceKm: Float = 0f, val kcal: Int = 0, val floors: Int = 0, val lastHr: Int? = null, val lastHrAt: Instant? = null, val restingHr: Int? = null,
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
        StepsRecord::class, DistanceRecord::class, FloorsClimbedRecord::class, TotalCaloriesBurnedRecord::class, HeartRateRecord::class, RestingHeartRateRecord::class,
        HeartRateVariabilityRmssdRecord::class, OxygenSaturationRecord::class, RespiratoryRateRecord::class, Vo2MaxRecord::class, SleepSessionRecord::class, ExerciseSessionRecord::class, WeightRecord::class, HeightRecord::class,
    ).map { HealthPermission.getReadPermission(it) }.toSet()
    val writePermission = HealthPermission.getWritePermission(ExerciseSessionRecord::class)
    val permissions = readPermissions + writePermission

    suspend fun granted(): Set<String> = if (!available) emptySet() else runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())

    private suspend inline fun <reified T : Record> read(from: Instant, to: Instant, limit: Int = 1000, newestFirst: Boolean = false): List<T> =
        runCatching { client.readRecords(ReadRecordsRequest(T::class, TimeRangeFilter.between(from, to), ascendingOrder = !newestFirst, pageSize = limit)).records }.getOrDefault(emptyList())

    suspend fun today(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): HealthDay {
        if (granted().intersect(readPermissions).isEmpty()) return HealthDay()
        val today = now.atZone(zone).toLocalDate(); val start = today.atStartOfDay(zone).toInstant(); val month = now.minus(Duration.ofDays(30))
        val agg = runCatching { client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL, DistanceRecord.DISTANCE_TOTAL, TotalCaloriesBurnedRecord.ENERGY_TOTAL, FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL), TimeRangeFilter.between(start, now))) }.getOrNull()
        val hr = read<HeartRateRecord>(now.minus(Duration.ofHours(24)), now, 50, true).flatMap { it.samples }.maxByOrNull { it.time }
        val sleeps = read<SleepSessionRecord>(now.minus(Duration.ofDays(8)), now)
        val resting = read<RestingHeartRateRecord>(now.minus(Duration.ofDays(8)), now)
        val steps = runCatching {
            client.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(today.minusDays(6).atStartOfDay(), today.plusDays(1).atStartOfDay()), Period.ofDays(1)))
                .associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L) }
        }.getOrDefault(emptyMap())
        fun sleepOn(d: LocalDate) = sleeps.filter { it.endTime.atZone(zone).toLocalDate() == d }.maxOfOrNull { Duration.between(it.startTime, it.endTime).toMinutes().toInt() } ?: 0
        fun restOn(d: LocalDate) = resting.lastOrNull { it.time.atZone(zone).toLocalDate() == d }?.beatsPerMinute?.toInt()
        val watch = read<ExerciseSessionRecord>(now.minus(Duration.ofDays(14)), now, 20, true).filter { it.metadata.dataOrigin.packageName != context.packageName }.take(8).map { w ->
            val a = runCatching { client.aggregate(AggregateRequest(setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MAX), TimeRangeFilter.between(w.startTime, w.endTime))) }.getOrNull()
            WatchWorkout(w.title ?: exerciseName(w.exerciseType), w.startTime, Duration.between(w.startTime, w.endTime).toMinutes().toInt(), a?.get(HeartRateRecord.BPM_AVG)?.toInt(), a?.get(HeartRateRecord.BPM_MAX)?.toInt())
        }
        return HealthDay(
            steps = agg?.get(StepsRecord.COUNT_TOTAL) ?: 0, distanceKm = agg?.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers?.toFloat() ?: 0f, kcal = agg?.get(TotalCaloriesBurnedRecord.ENERGY_TOTAL)?.inKilocalories?.toInt() ?: 0,
            floors = agg?.get(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL)?.toInt() ?: 0, lastHr = hr?.beatsPerMinute?.toInt(), lastHrAt = hr?.time, restingHr = resting.lastOrNull()?.beatsPerMinute?.toInt(),
            hrvMs = read<HeartRateVariabilityRmssdRecord>(now.minus(Duration.ofDays(3)), now, 1, true).firstOrNull()?.heartRateVariabilityMillis?.toInt(),
            spo2 = read<OxygenSaturationRecord>(now.minus(Duration.ofDays(3)), now, 1, true).firstOrNull()?.percentage?.value?.toInt(),
            breathing = read<RespiratoryRateRecord>(now.minus(Duration.ofDays(3)), now, 1, true).firstOrNull()?.rate?.toFloat(),
            vo2max = read<Vo2MaxRecord>(month, now, 1, true).firstOrNull()?.vo2MillilitersPerMinuteKilogram?.toFloat(),
            sleepMin = sleepOn(today), weightKg = read<WeightRecord>(now.minus(Duration.ofDays(365)), now, 1, true).firstOrNull()?.weight?.inKilograms?.toFloat(),
            heightCm = read<HeightRecord>(now.minus(Duration.ofDays(3650)), now, 1, true).firstOrNull()?.height?.inMeters?.let { (it * 100).toInt() },
            week = (6 downTo 0).map { today.minusDays(it.toLong()) }.map { DayPoint(it, steps[it] ?: 0, restOn(it), sleepOn(it)) }, workouts = watch,
        )
    }

    /** Heart rate during one gym session, if the watch recorded it. */
    suspend fun heartRate(from: Instant, to: Instant): Pair<Int, Int>? {
        if (granted().isEmpty()) return null
        val a = runCatching { client.aggregate(AggregateRequest(setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MAX), TimeRangeFilter.between(from, to))) }.getOrNull() ?: return null
        return (a[HeartRateRecord.BPM_AVG] ?: return null).toInt() to (a[HeartRateRecord.BPM_MAX] ?: return null).toInt()
    }

    suspend fun saveWorkout(title: String, start: Instant, end: Instant, notes: String): Boolean {
        if (writePermission !in granted() || !end.isAfter(start)) return false
        val off = ZoneId.systemDefault().rules.getOffset(start)
        return runCatching { client.insertRecords(listOf(ExerciseSessionRecord(startTime = start, startZoneOffset = off, endTime = end, endZoneOffset = off, metadata = Metadata.manualEntry(), exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, title = title, notes = notes))) }.isSuccess
    }

    private fun exerciseName(t: Int) = when (t) {
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Run"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walk"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING, ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Bike"
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Strength training"
        ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> "Rowing"
        ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "Elliptical"
        else -> "Workout"
    }
}
