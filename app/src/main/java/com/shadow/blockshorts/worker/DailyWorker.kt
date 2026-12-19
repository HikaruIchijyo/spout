package com.shadow.blockshorts.worker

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
import com.shadow.blockshorts.MainActivity
import com.shadow.blockshorts.R
import com.shadow.blockshorts.data.Narrator
import com.shadow.blockshorts.data.OnlineNarrator
import com.shadow.blockshorts.data.Repo
import com.shadow.blockshorts.data.StoryEngine
import com.shadow.blockshorts.data.VideoExporter
import com.shadow.blockshorts.data.VideoRenderer
import java.util.Calendar
import java.util.concurrent.TimeUnit

class DailyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = Repo(applicationContext)
        val settings = repo.readSettings()
        val date = StoryEngine.today()
        val existing = repo.getByDate(date)
        if (existing == null) {
            val seen = repo.getSeenTitles()
            val seed = StoryEngine.findStory(settings, seen)
            val recent = repo.getScriptHistory()
            val usedArt = repo.getArtHistory()
            val parts = settings.storyParts.coerceIn(1, 4)
            val episodes = if (parts > 1) {
                StoryEngine.generateSeries(seed.title, recent, date, parts).map {
                    it.copy(sourceTitle = seed.title, sourceUrl = seed.url, seedKind = seed.kind)
                }
            } else {
                listOf(StoryEngine.makeEpisode(
                    seed = seed, settings = settings, date = date,
                    forceFresh = false, recentScriptIds = recent, usedArtKeys = usedArt
                ))
            }
            episodes.forEach { episode ->
                if (!episode.isPart) repo.replaceForDate(date, episode) else repo.upsert(episode)
                repo.rememberSeedTitle(seed.title)
                repo.rememberScriptIds(episode.scriptIds)
                repo.rememberArtKeys(episode.artKeys)
                // Render while the phone is idle so the video is ready on open.
                runCatching {
                    val narration = runCatching {
                        OnlineNarrator.synthesize(applicationContext, episode, settings)
                    }.getOrNull() ?: runCatching {
                        Narrator.synthesize(applicationContext, episode, settings)
                    }.getOrNull()
                    VideoExporter.ensure(
                        applicationContext,
                        episode,
                        VideoRenderer.resolveAccent(applicationContext),
                        narration
                    ) { }
                }
            }
            showNotification(applicationContext, episodes.first().hook)
        }
        return Result.success()
    }
}

private const val CHANNEL_ID = "daily_episode"
private const val WORK_NAME = "spout_daily"
private const val WORK_ONCE = "spout_daily_once"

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
            description = "BlockShorts's daily episode"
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
        .setContentTitle("BlockShorts is ready")
        .setContentText(hook)
        .setStyle(NotificationCompat.BigTextStyle().bigText(hook))
        .setContentIntent(pi)
        .setAutoCancel(true)
        .build()
    try { nm.notify(1001, n) } catch (_: SecurityException) { /* permission not granted */ }
}
