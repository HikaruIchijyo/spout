package com.shadow.whalechan.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shadow.whalechan.MainActivity
import com.shadow.whalechan.R
import com.shadow.whalechan.data.Repo
import com.shadow.whalechan.data.StoryEngine
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

class DailyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = Repo(applicationContext)
        val settings = repo.settingsFlow().first()
        val date = StoryEngine.today()
        val existing = repo.getByDate(date)
        if (existing == null) {
            val last = runCatching { repo.getLastSeedTitle() }.getOrDefault("")
            val seed = StoryEngine.findStory(settings, last)
            val episode = StoryEngine.makeEpisode(seed, settings, date)
            repo.upsert(episode)
            runCatching { repo.setLastSeedTitle(seed.title) }
            showNotification(applicationContext, episode.hook)
        }
        return Result.success()
    }
}

private const val CHANNEL_ID = "daily_episode"
private const val WORK_NAME = "whalechan_daily"
private const val WORK_ONCE = "whalechan_daily_once"

fun ensureDailySchedule(context: Context, hour: Int = 9, minute: Int = 0) {
    val now = Calendar.getInstance()
    val next = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (before(now)) add(Calendar.DAY_OF_YEAR, 1)
    }
    val delay = next.timeInMillis - now.timeInMillis
    val req = PeriodicWorkRequestBuilder<DailyWorker>(24, TimeUnit.HOURS)
        .setInitialDelay(delay.coerceAtLeast(60_000L), TimeUnit.MILLISECONDS)
        .addTag(WORK_NAME)
        .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req
    )
}

fun runNow(context: Context) {
    val req = OneTimeWorkRequestBuilder<DailyWorker>().addTag(WORK_ONCE).build()
    WorkManager.getInstance(context).enqueueUniqueWork(WORK_ONCE, ExistingWorkPolicy.REPLACE, req)
}

private fun showNotification(context: Context, hook: String) {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Daily episode", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Whale-chan's daily story"
        })
    }
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pi = PendingIntent.getActivity(
        context, 0, intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val n = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("Whalechan Daily is ready")
        .setContentText(hook)
        .setStyle(NotificationCompat.BigTextStyle().bigText(hook))
        .setContentIntent(pi)
        .setAutoCancel(true)
        .build()
    try { nm.notify(1001, n) } catch (_: SecurityException) { /* permission not granted */ }
}
