package com.spotter.coach.notify

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.spotter.coach.MainActivity
import com.spotter.coach.R
import com.spotter.coach.SpotterApp
import com.spotter.coach.data.Prefs
import com.spotter.coach.domain.Plan
import com.spotter.coach.domain.Progress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.*
import java.util.concurrent.TimeUnit

/** All notifications are made on the phone. Nothing is sent from a server. */
object Notify {
    const val REST = "rest"; const val REMIND = "remind"; const val NEWS = "news"
    private const val ID_REST = 1; private const val ID_REMIND = 2; private const val ID_NEWS = 3; private const val ID_RECORD = 4

    fun channels(c: Context) {
        val m = c.getSystemService(NotificationManager::class.java)
        m.createNotificationChannels(listOf(
            NotificationChannel(REST, "Rest timer", NotificationManager.IMPORTANCE_HIGH).apply { description = "Countdown between sets"; enableVibration(true); vibrationPattern = longArrayOf(0, 250, 120, 250) },
            NotificationChannel(REMIND, "Workout reminders", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "On your training days" },
            NotificationChannel(NEWS, "Progress and weekly report", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Records, missed days and your week" },
        ))
    }
    fun allowed(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    private fun open(c: Context, route: String) = PendingIntent.getActivity(c, route.hashCode(), Intent(c, MainActivity::class.java).putExtra("route", route).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    @android.annotation.SuppressLint("MissingPermission")
    private fun post(c: Context, id: Int, n: Notification) { if (allowed(c)) NotificationManagerCompat.from(c).notify(id, n) }
    private fun plain(c: Context, ch: String, title: String, text: String, route: String) = NotificationCompat.Builder(c, ch).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open(c, route)).setAutoCancel(true).build()

    // ---- rest timer
    fun startRest(c: Context, seconds: Int, next: String) {
        val end = System.currentTimeMillis() + seconds * 1000L
        val n = NotificationCompat.Builder(c, REST).setSmallIcon(R.drawable.ic_stat).setContentTitle("Rest").setContentText("Next: $next").setWhen(end).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setOngoing(true).setSilent(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_STOPWATCH).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setTimeoutAfter(seconds * 1000L + 1500).setContentIntent(open(c, "session"))
            .setRequestPromotedOngoing(true).addAction(0, "Skip rest", broadcast(c, RestReceiver::class.java, "skip")).build()
        post(c, ID_REST, n)
        c.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + seconds * 1000L, broadcast(c, RestReceiver::class.java, "done", next))
    }
    fun cancelRest(c: Context) { c.getSystemService(AlarmManager::class.java).cancel(broadcast(c, RestReceiver::class.java, "done")); NotificationManagerCompat.from(c).cancel(ID_REST) }
    fun restDone(c: Context, next: String) = post(c, ID_REST, NotificationCompat.Builder(c, REST).setSmallIcon(R.drawable.ic_stat).setContentTitle("Rest is over").setContentText("Next: $next").setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_ALARM).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setContentIntent(open(c, "session")).setAutoCancel(true).setTimeoutAfter(60_000).build())
    fun broadcast(c: Context, cls: Class<out BroadcastReceiver>, action: String, text: String = ""): PendingIntent = PendingIntent.getBroadcast(c, (cls.name + action).hashCode(), Intent(c, cls).setAction(action).putExtra("text", text), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    // ---- reminders
    /** The next reminder time after [now], or null when reminders are off. */
    fun nextReminder(p: Prefs, now: LocalDateTime): LocalDateTime? {
        if (!p.remind || p.days.isEmpty()) return null
        return (0L..7L).map { now.toLocalDate().plusDays(it).atTime(p.remindHour, p.remindMinute) }.firstOrNull { it.isAfter(now) && it.dayOfWeek.value in p.days }
    }
    fun schedule(c: Context, p: Prefs) {
        val am = c.getSystemService(AlarmManager::class.java); val pi = broadcast(c, ReminderReceiver::class.java, "remind"); am.cancel(pi)
        nextReminder(p, LocalDateTime.now())?.let { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi) }
        WorkManager.getInstance(c).enqueueUniquePeriodicWork("daily", ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<DailyWorker>(1, TimeUnit.DAYS).setInitialDelay(untilTen(LocalDateTime.now()), TimeUnit.MINUTES).build())
    }
    private fun untilTen(now: LocalDateTime): Long { var t = now.toLocalDate().atTime(10, 5); if (!t.isAfter(now)) t = t.plusDays(1); return Duration.between(now, t).toMinutes() }
    fun remind(c: Context, title: String, text: String) = post(c, ID_REMIND, plain(c, REMIND, title, text, "today"))
    fun news(c: Context, title: String, text: String) = post(c, ID_NEWS, plain(c, NEWS, title, text, "progress"))
    fun record(c: Context, text: String) = post(c, ID_RECORD, plain(c, NEWS, "New personal best", text, "progress"))
}

private fun BroadcastReceiver.async(block: suspend () -> Unit) { val r = goAsync(); CoroutineScope(Dispatchers.Default).launch { try { block() } finally { r.finish() } } }

class RestReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { val app = c.applicationContext as SpotterApp; if (i.action == "skip") { Notify.cancelRest(c); app.rest.stop() } else if (i.action == "done") { app.rest.stop(); Notify.restDone(c, i.getStringExtra("text").orEmpty()) } }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = async {
        val app = c.applicationContext as SpotterApp; val p = app.settings.prefs.first(); val today = LocalDate.now(); val start = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (p.onboarded && p.remind && Plan.isTrainingDay(p, today) && app.dao.countSince(start) == 0) {
            val d = Plan.next(Plan.days(app.catalog, p), app.dao.finishedSessions().first().firstOrNull { it.day.isNotEmpty() }?.day)
            Notify.remind(c, "Time to train", "${d.title}: ${d.items.size} exercises, about ${d.minutes} minutes.")
        }
        Notify.schedule(c, p)
    }
}

/** Alarms are lost after a restart or an app update, so set them again. */
class BootReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = async { Notify.schedule(c, (c.applicationContext as SpotterApp).settings.prefs.first()) } }

class DailyWorker(c: Context, w: WorkerParameters) : CoroutineWorker(c, w) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SpotterApp; val p = app.settings.prefs.first(); if (!p.onboarded) return Result.success()
        val zone = ZoneId.systemDefault(); val today = LocalDate.now(); val sessions = app.dao.finishedSessions().first(); val days = sessions.map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
        if (p.weekly && today.dayOfWeek == DayOfWeek.MONDAY) {
            val from = today.minusDays(7); val n = days.count { !it.isBefore(from) && it.isBefore(today) }; val ids = sessions.filterIndexed { i, _ -> !days[i].isBefore(from) && days[i].isBefore(today) }.map { it.id }.toSet(); val vol = Progress.volume(app.dao.allDoneSets().first().filter { it.sessionId in ids })
            Notify.news(applicationContext, "Your week", if (n == 0) "No workouts last week. One short workout is a good new start." else "$n ${if (n == 1) "workout" else "workouts"} and ${"%,d".format(vol.toInt())} kg lifted. Streak: ${Progress.weekStreak(days, today)} weeks.")
        } else if (p.missed && Plan.isTrainingDay(p, today.minusDays(1)) && today.minusDays(1) !in days && today !in days) Notify.news(applicationContext, "You missed a day", "No problem. You can do yesterday’s workout today.")
        return Result.success()
    }
}
