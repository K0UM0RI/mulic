package com.metrolist.android.mulic

import android.accounts.Account
import android.content.Context
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.mulic.MulicStatsSyncMerger
import com.metrolist.shared.mulic.MulicStatsSyncPayload
import com.metrolist.shared.mulic.exportMulicStatsEvents
import com.metrolist.shared.mulic.importMulicStatsEvents
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class MulicDriveSyncUiState(
    val connectedEmail: String? = null,
    val autoSyncEnabled: Boolean = true,
    val isSyncing: Boolean = false,
    val lastSyncEpochMs: Long = 0L,
    val lastSyncSummary: String = "",
    val lastError: String? = null,
)

data class MulicDriveSyncOutcome(
    val totalMergedEvents: Int,
    val importedLocally: Int,
    val uploadedToDrive: Boolean,
)

/**
 * Coordinates conflict-free listening stats sync with Google Drive's hidden `appDataFolder`.
 * Never invokes Google Sign-In automatically when no account email is persisted locally.
 */
object MulicDriveStatsSyncManager {
    private val syncMutex = Mutex()
    private val _state = MutableStateFlow(MulicDriveSyncUiState())
    val state: StateFlow<MulicDriveSyncUiState> = _state.asStateFlow()

    fun refreshState(context: Context) {
        val prefs = MulicDriveSyncPrefs(context)
        _state.value =
            _state.value.copy(
                connectedEmail = prefs.connectedEmail,
                autoSyncEnabled = prefs.autoSyncEnabled,
                lastSyncEpochMs = prefs.lastSyncEpochMs,
                lastSyncSummary = prefs.lastSyncSummary,
                lastError = prefs.lastError,
            )
    }

    suspend fun onAccountConnected(
        context: Context,
        email: String,
        database: MusicDatabase,
        accountOverride: Account? = null,
    ): Result<MulicDriveSyncOutcome> {
        val appContext = context.applicationContext
        val prefs = MulicDriveSyncPrefs(appContext)
        prefs.connectedEmail = email
        prefs.lastError = null
        refreshState(appContext)
        MulicDriveStatsSyncWorker.schedule(appContext, prefs.autoSyncEnabled)
        return syncNow(appContext, database, accountOverride = accountOverride)
    }

    fun setAutoSyncEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        val appContext = context.applicationContext
        val prefs = MulicDriveSyncPrefs(appContext)
        prefs.autoSyncEnabled = enabled
        refreshState(appContext)
        MulicDriveStatsSyncWorker.schedule(appContext, enabled && prefs.connectedEmail != null)
    }

    fun disconnect(context: Context) {
        val appContext = context.applicationContext
        val prefs = MulicDriveSyncPrefs(appContext)
        runCatching { MulicDriveAppDataClient.signOut(appContext) }
        prefs.connectedEmail = null
        prefs.lastError = null
        MulicDriveStatsSyncWorker.schedule(appContext, enabled = false)
        _state.value =
            MulicDriveSyncUiState(
                connectedEmail = null,
                autoSyncEnabled = prefs.autoSyncEnabled,
                isSyncing = false,
                lastSyncEpochMs = prefs.lastSyncEpochMs,
                lastSyncSummary = prefs.lastSyncSummary,
                lastError = null,
            )
    }

    suspend fun syncNow(
        context: Context,
        database: MusicDatabase,
        accountOverride: Account? = null,
    ): Result<MulicDriveSyncOutcome> {
        val appContext = context.applicationContext
        val prefs = MulicDriveSyncPrefs(appContext)
        if (prefs.connectedEmail == null) {
            return Result.failure(IllegalStateException("No Google Drive account connected."))
        }
        return syncMutex.withLock {
            _state.value = _state.value.copy(isSyncing = true, lastError = null)
            try {
                val localEvents = database.exportMulicStatsEvents()
                val files = MulicDriveAppDataClient.listFiles(appContext, accountOverride)
                val primaryFile = files.firstOrNull { it.name == MulicDriveAppDataClient.PRIMARY_FILE_NAME }
                val remoteRaw =
                    primaryFile?.let { file ->
                        MulicDriveAppDataClient.downloadFileText(appContext, file.id, accountOverride)
                    }
                val remoteEvents =
                    remoteRaw
                        ?.takeIf(String::isNotBlank)
                        ?.let { raw -> runCatching { MulicStatsSyncMerger.decodePayload(raw).events }.getOrDefault(emptyList()) }
                        .orEmpty()

                val mergeResult = MulicStatsSyncMerger.merge(localEvents, remoteEvents)
                val importedCount =
                    if (mergeResult.toImportLocally.isNotEmpty()) {
                        database.importMulicStatsEvents(mergeResult.toImportLocally)
                    } else {
                        0
                    }

                var uploaded = false
                if (primaryFile == null || mergeResult.hasLocalAdditions) {
                    val now = System.currentTimeMillis()
                    if (!remoteRaw.isNullOrBlank() && remoteEvents.isNotEmpty()) {
                        val snapshotName = "${MulicDriveAppDataClient.SNAPSHOT_PREFIX}$now.json"
                        runCatching {
                            MulicDriveAppDataClient.uploadFileText(appContext, null, snapshotName, remoteRaw, accountOverride)
                            val snapshots =
                                files
                                    .filter { it.name.startsWith(MulicDriveAppDataClient.SNAPSHOT_PREFIX) }
                                    .sortedByDescending { it.name }
                            snapshots
                                .drop(MulicDriveAppDataClient.MAX_SNAPSHOTS - 1)
                                .forEach { old -> runCatching { MulicDriveAppDataClient.deleteFile(appContext, old.id, accountOverride) } }
                        }
                    }
                    val payload =
                        MulicStatsSyncPayload(
                            schemaVersion = 1,
                            updatedAtEpochMs = now,
                            deviceId = prefs.deviceId,
                            events = mergeResult.mergedEvents,
                        )
                    MulicDriveAppDataClient.uploadFileText(
                        context = appContext,
                        existingFileId = primaryFile?.id,
                        name = MulicDriveAppDataClient.PRIMARY_FILE_NAME,
                        jsonContent = MulicStatsSyncMerger.encodePayload(payload),
                        accountOverride = accountOverride,
                    )
                    uploaded = true
                }

                val now = System.currentTimeMillis()
                val outcome =
                    MulicDriveSyncOutcome(
                        totalMergedEvents = mergeResult.mergedEvents.size,
                        importedLocally = importedCount,
                        uploadedToDrive = uploaded,
                    )
                prefs.lastSyncEpochMs = now
                prefs.lastSyncSummary = "${outcome.totalMergedEvents}:${outcome.importedLocally}"
                prefs.lastError = null
                _state.value =
                    _state.value.copy(
                        connectedEmail = prefs.connectedEmail,
                        autoSyncEnabled = prefs.autoSyncEnabled,
                        isSyncing = false,
                        lastSyncEpochMs = now,
                        lastSyncSummary = prefs.lastSyncSummary,
                        lastError = null,
                    )
                Result.success(outcome)
            } catch (e: CancellationException) {
                _state.value = _state.value.copy(isSyncing = false)
                throw e
            } catch (e: DriveConsentRequiredException) {
                _state.value = _state.value.copy(isSyncing = false)
                Result.failure(e)
            } catch (e: Exception) {
                val message = e.message ?: "Google Drive sync failed."
                prefs.lastError = message
                _state.value = _state.value.copy(isSyncing = false, lastError = message)
                Result.failure(e)
            }
        }
    }
}
