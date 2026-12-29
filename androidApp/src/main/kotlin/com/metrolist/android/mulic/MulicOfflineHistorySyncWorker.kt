package com.metrolist.android.mulic

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.metrolist.android.App
import com.metrolist.shared.mulic.MulicFeatures
import com.metrolist.shared.playback.MulicOfflineHistoryBridge
import com.metrolist.shared.state.GlobalYouTubeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/**
 * Replays queued offline YouTube Music playback/watchtime pings once network connectivity returns,
 * feeding offline listens back into official YouTube Music history, Recap, and recommendations.
 */
class MulicOfflineHistorySyncWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        if (!MulicFeatures.OFFLINE_YOUTUBE_HISTORY_SYNC) return Result.success()
        if (!awaitStartup()) return Result.retry()
        return syncMutex.withLock {
            MulicOfflineHistoryBridge.drainPendingNow(GlobalYouTubeRepository.instance)
            if (MulicOfflineHistoryBridge.pendingCount() > 0) {
                Result.retry()
            } else {
                cancelPeriodic(applicationContext)
                Result.success()
            }
        }
    }

    private suspend fun awaitStartup(): Boolean {
        val app = applicationContext as App
        if (app.recovery.isRecovering) return false
        return try {
            app.startup.await()
            true
        } catch (error: CancellationException) {
            currentCoroutineContext().ensureActive()
            false
        }
    }

    companion object {
        private val syncMutex = Mutex()
        private const val ONE_TIME_WORK_NAME = "mulic-offline-yt-history-sync"
        private const val PERIODIC_WORK_NAME = "mulic-offline-yt-history-periodic"

        private fun connectedConstraints(): Constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

        fun enqueueWhenOnline(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<MulicOfflineHistorySyncWorker>()
                    .setConstraints(connectedConstraints())
                    .build()
            WorkManager
                .getInstance(context.applicationContext)
                .enqueueUniqueWork(ONE_TIME_WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }

        fun schedulePeriodic(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<MulicOfflineHistorySyncWorker>(6L, TimeUnit.HOURS)
                    .setConstraints(connectedConstraints())
                    .build()
            WorkManager
                .getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancelPeriodic(context: Context) {
            WorkManager
                .getInstance(context.applicationContext)
                .cancelUniqueWork(PERIODIC_WORK_NAME)
        }

        fun observeAndSchedule(
            context: Context,
            scope: CoroutineScope,
        ) {
            if (!MulicFeatures.OFFLINE_YOUTUBE_HISTORY_SYNC) return
            val appContext = context.applicationContext
            if (MulicOfflineHistoryBridge.pendingCount() > 0) {
                schedulePeriodic(appContext)
                enqueueWhenOnline(appContext)
            } else {
                cancelPeriodic(appContext)
            }
            scope.launch {
                MulicOfflineHistoryBridge.changes.collect {
                    if (MulicOfflineHistoryBridge.pendingCount() > 0) {
                        schedulePeriodic(appContext)
                        enqueueWhenOnline(appContext)
                    } else {
                        cancelPeriodic(appContext)
                    }
                }
            }
        }
    }
}
