package com.metrolist.android.mulic

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.metrolist.android.App
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.mulic.MulicFeatures
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.koin.core.context.GlobalContext
import java.util.concurrent.TimeUnit

/**
 * Periodically syncs Mulic listening stats with Google Drive's hidden `appDataFolder`.
 * Exits immediately without touching Google Sign-In when no Drive account is connected.
 */
class MulicDriveStatsSyncWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        if (!MulicFeatures.DRIVE_APPDATA_STATS_SYNC) return Result.success()
        val prefs = MulicDriveSyncPrefs(applicationContext)
        if (prefs.connectedEmail == null || !prefs.autoSyncEnabled) return Result.success()
        if (!awaitStartup()) return Result.retry()
        val database = GlobalContext.get().get<MusicDatabase>()
        return MulicDriveStatsSyncManager
            .syncNow(applicationContext, database)
            .fold(
                onSuccess = { Result.success() },
                onFailure = { Result.retry() },
            )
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
        private const val WORK_NAME = "mulic-drive-stats-sync"

        fun schedule(
            context: Context,
            enabled: Boolean,
        ) {
            val workManager = WorkManager.getInstance(context.applicationContext)
            if (!enabled || !MulicFeatures.DRIVE_APPDATA_STATS_SYNC) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }
            val request =
                PeriodicWorkRequestBuilder<MulicDriveStatsSyncWorker>(12L, TimeUnit.HOURS)
                    .setConstraints(
                        Constraints
                            .Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .setRequiresBatteryNotLow(true)
                            .build(),
                    ).build()
            workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun scheduleFromPrefs(context: Context) {
            val prefs = MulicDriveSyncPrefs(context)
            schedule(context, enabled = prefs.connectedEmail != null && prefs.autoSyncEnabled)
        }
    }
}
