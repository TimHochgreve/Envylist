package app.envylist.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.envylist.container
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Shortly after midnight: every list draws its daily quest and the widgets show the new day. */
class DailyQuestWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = applicationContext.container.repository
        repo.ensureQuests()
        repo.refreshWidgets() // yesterday's quest frame disappears even if nothing new was drawn
        schedule(applicationContext)
        return Result.success()
    }

    companion object {
        const val NAME = "daily-quest"

        /** Plans the next run for one minute after the coming midnight (local time). */
        fun schedule(context: Context) {
            val zone = ZoneId.systemDefault()
            val next = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).plusMinutes(1)
            val delay = Duration.between(ZonedDateTime.now(zone), next).toMillis().coerceAtLeast(60_000)
            WorkManager.getInstance(context).enqueueUniqueWork(
                NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<DailyQuestWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build(),
            )
        }
    }
}
