package com.metrolist.android.mulic

import android.accounts.Account
import android.content.Context
import com.metrolist.android.backup.BackupRestoreManager
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.mulic_drive_restore_none
import com.metrolist.shared.generated.resources.mulic_drive_sync_unreadable
import com.metrolist.shared.mulic.MulicDriveAppDataFile
import com.metrolist.shared.mulic.MulicDriveRestClient
import com.metrolist.shared.mulic.MulicHistoryDeletions
import com.metrolist.shared.mulic.MulicSettingsSyncMerger
import com.metrolist.shared.mulic.MulicSettingsSyncPayload
import com.metrolist.shared.mulic.MulicStatsSyncMerger
import com.metrolist.shared.mulic.MulicStatsSyncPayload
import com.metrolist.shared.mulic.deleteMulicStatsEvents
import com.metrolist.shared.mulic.exportMulicStatsEvents
import com.metrolist.shared.mulic.importMulicStatsEvents
import com.metrolist.shared.mulic.settingsEditedSince
import com.metrolist.shared.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.getString
import java.io.File
import java.io.IOException

data class MulicDriveSyncUiState(
    val connectedEmail: String? = null,
    val autoSyncEnabled: Boolean = true,
    val isSyncing: Boolean = false,
    val isBackingUp: Boolean = false,
    val isRestoringBackup: Boolean = false,
    val lastSyncEpochMs: Long = 0L,
    val lastSyncSummary: String = "",
    val lastError: String? = null,
    val remoteBackupModifiedTime: String? = null,
    val remoteBackupSizeBytes: Long = 0L,
)

data class MulicDriveSyncOutcome(
    val totalMergedEvents: Int,
    val importedLocally: Int,
    val uploadedToDrive: Boolean,
    val settingsImported: Int = 0,
)

/**
 * Coordinates conflict-free listening stats sync with Google Drive's hidden `appDataFolder`.
 * Never invokes Google Sign-In automatically when no account email is persisted locally.
 */
object MulicDriveStatsSyncManager {
    private const val MAX_SYNC_ATTEMPTS = 3

    private data class StatsSyncStepResult(
        val totalMergedEvents: Int,
        val importedLocally: Int,
        val uploadedToDrive: Boolean,
        val latestFiles: List<MulicDriveAppDataFile>,
    )

    private val syncMutex = Mutex()
    private val _state = MutableStateFlow(MulicDriveSyncUiState())
    val state: StateFlow<MulicDriveSyncUiState> = _state.asStateFlow()

    /** Remembers deleted plays on devices that have synced, including while Drive is disconnected. */
    fun trackHistoryDeletions(context: Context) {
        val prefs = MulicDriveSyncPrefs(context)
        MulicHistoryDeletions.recorder = { keys ->
            if (prefs.connectedEmail != null || prefs.lastSyncEpochMs > 0L) prefs.addDeletedKeys(keys)
        }
    }

    /** Tracks last-write timestamps for syncable settings so LWW merges preserve newer edits. */
    fun trackSettingsWrites(context: Context) {
        val prefs = MulicDriveSyncPrefs(context)
        Settings.shared.onPreferenceWritten = { key ->
            if (key !in Settings.shared.syncExcludedKeys) {
                prefs.setSettingTimestamp(key, System.currentTimeMillis())
            }
        }
    }

    fun refreshState(context: Context) {
        val prefs = MulicDriveSyncPrefs(context)
        _state.value =
            _state.value.copy(
                connectedEmail = prefs.connectedEmail,
                autoSyncEnabled = prefs.autoSyncEnabled,
                lastSyncEpochMs = prefs.lastSyncEpochMs,
                lastSyncSummary = prefs.lastSyncSummary,
                lastError = prefs.lastError,
                remoteBackupModifiedTime = prefs.remoteBackupModifiedTime,
                remoteBackupSizeBytes = prefs.remoteBackupSizeBytes,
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
                remoteBackupModifiedTime = prefs.remoteBackupModifiedTime,
                remoteBackupSizeBytes = prefs.remoteBackupSizeBytes,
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
                val statsResult =
                    syncStats(
                        appContext = appContext,
                        database = database,
                        prefs = prefs,
                        accountOverride = accountOverride,
                    )
                val settingsImported =
                    syncSettings(
                        appContext = appContext,
                        prefs = prefs,
                        files = statsResult.latestFiles,
                        accountOverride = accountOverride,
                    )

                val now = System.currentTimeMillis()
                val outcome =
                    MulicDriveSyncOutcome(
                        totalMergedEvents = statsResult.totalMergedEvents,
                        importedLocally = statsResult.importedLocally,
                        uploadedToDrive = statsResult.uploadedToDrive,
                        settingsImported = settingsImported,
                    )
                prefs.lastSyncEpochMs = now
                prefs.lastSyncSummary = "${outcome.totalMergedEvents}:${outcome.importedLocally}:${outcome.settingsImported}"
                prefs.lastError = null
                _state.value =
                    _state.value.copy(
                        connectedEmail = prefs.connectedEmail,
                        autoSyncEnabled = prefs.autoSyncEnabled,
                        isSyncing = false,
                        lastSyncEpochMs = now,
                        lastSyncSummary = prefs.lastSyncSummary,
                        lastError = null,
                        remoteBackupModifiedTime = prefs.remoteBackupModifiedTime,
                        remoteBackupSizeBytes = prefs.remoteBackupSizeBytes,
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

    suspend fun backupToDriveNow(
        context: Context,
        database: MusicDatabase,
        accountOverride: Account? = null,
    ): Result<MulicDriveAppDataFile> {
        val appContext = context.applicationContext
        val prefs = MulicDriveSyncPrefs(appContext)
        if (prefs.connectedEmail == null) {
            return Result.failure(IllegalStateException("No Google Drive account connected."))
        }
        return syncMutex.withLock {
            _state.value = _state.value.copy(isBackingUp = true, lastError = null)
            val tempFile = File(appContext.cacheDir, MulicDriveAppDataClient.PRIMARY_BACKUP_FILE_NAME)
            try {
                BackupRestoreManager(appContext, database).backup(tempFile).getOrThrow()
                val files = MulicDriveAppDataClient.listFiles(appContext, accountOverride)
                val existing = files.firstOrNull { it.name == MulicDriveAppDataClient.PRIMARY_BACKUP_FILE_NAME }
                val uploaded =
                    MulicDriveAppDataClient.uploadFile(
                        context = appContext,
                        existingFileId = existing?.id,
                        name = MulicDriveAppDataClient.PRIMARY_BACKUP_FILE_NAME,
                        mimeType = "application/zip",
                        source = tempFile,
                        accountOverride = accountOverride,
                    )
                prefs.remoteBackupModifiedTime = uploaded.modifiedTime
                prefs.remoteBackupSizeBytes = uploaded.sizeBytes ?: tempFile.length()
                prefs.lastError = null
                _state.value =
                    _state.value.copy(
                        isBackingUp = false,
                        lastError = null,
                        remoteBackupModifiedTime = prefs.remoteBackupModifiedTime,
                        remoteBackupSizeBytes = prefs.remoteBackupSizeBytes,
                    )
                Result.success(uploaded)
            } catch (e: CancellationException) {
                _state.value = _state.value.copy(isBackingUp = false)
                throw e
            } catch (e: DriveConsentRequiredException) {
                _state.value = _state.value.copy(isBackingUp = false)
                Result.failure(e)
            } catch (e: Exception) {
                val message = e.message ?: "Google Drive backup failed."
                prefs.lastError = message
                _state.value = _state.value.copy(isBackingUp = false, lastError = message)
                Result.failure(e)
            } finally {
                tempFile.delete()
            }
        }
    }

    suspend fun restoreFromDriveNow(
        context: Context,
        database: MusicDatabase,
        accountOverride: Account? = null,
    ): Result<Unit> {
        val appContext = context.applicationContext
        val prefs = MulicDriveSyncPrefs(appContext)
        if (prefs.connectedEmail == null) {
            return Result.failure(IllegalStateException("No Google Drive account connected."))
        }
        return syncMutex.withLock {
            _state.value = _state.value.copy(isRestoringBackup = true, lastError = null)
            val tempFile = File(appContext.cacheDir, "restore-${MulicDriveAppDataClient.PRIMARY_BACKUP_FILE_NAME}")
            try {
                val files = MulicDriveAppDataClient.listFiles(appContext, accountOverride)
                val backupFile =
                    files.firstOrNull { it.name == MulicDriveAppDataClient.PRIMARY_BACKUP_FILE_NAME }
                        ?: throw IOException(getString(Res.string.mulic_drive_restore_none))
                prefs.remoteBackupModifiedTime = backupFile.modifiedTime
                prefs.remoteBackupSizeBytes = backupFile.sizeBytes ?: 0L
                MulicDriveAppDataClient.downloadFileToFile(appContext, backupFile.id, tempFile, accountOverride)
                BackupRestoreManager(appContext, database).restore(tempFile).getOrThrow()
                _state.value =
                    _state.value.copy(
                        isRestoringBackup = false,
                        lastError = null,
                        remoteBackupModifiedTime = prefs.remoteBackupModifiedTime,
                        remoteBackupSizeBytes = prefs.remoteBackupSizeBytes,
                    )
                Result.success(Unit)
            } catch (e: CancellationException) {
                _state.value = _state.value.copy(isRestoringBackup = false)
                throw e
            } catch (e: DriveConsentRequiredException) {
                _state.value = _state.value.copy(isRestoringBackup = false)
                Result.failure(e)
            } catch (e: Exception) {
                val message = e.message ?: "Google Drive restore failed."
                prefs.lastError = message
                _state.value = _state.value.copy(isRestoringBackup = false, lastError = message)
                Result.failure(e)
            } finally {
                tempFile.delete()
            }
        }
    }

    private suspend fun syncStats(
        appContext: Context,
        database: MusicDatabase,
        prefs: MulicDriveSyncPrefs,
        accountOverride: Account?,
    ): StatsSyncStepResult {
        var files = MulicDriveAppDataClient.listFiles(appContext, accountOverride)
        for (attempt in 1..MAX_SYNC_ATTEMPTS) {
            val backupFile = files.firstOrNull { it.name == MulicDriveAppDataClient.PRIMARY_BACKUP_FILE_NAME }
            if (backupFile != null) {
                prefs.remoteBackupModifiedTime = backupFile.modifiedTime
                prefs.remoteBackupSizeBytes = backupFile.sizeBytes ?: 0L
            }
            val localEvents = database.exportMulicStatsEvents()
            val statsFiles =
                MulicDriveRestClient.sortOldestFirst(
                    files.filter { it.name == MulicDriveAppDataClient.PRIMARY_FILE_NAME },
                )
            val canonicalFile = statsFiles.lastOrNull()
            val expectedIds = statsFiles.map { it.id }.toSet()
            val expectedModifiedTime = canonicalFile?.modifiedTime
            val downloadedStats =
                statsFiles.map { file ->
                    file to MulicDriveAppDataClient.downloadFileText(appContext, file.id, accountOverride)
                }
            // Stop here if any copy cannot be read. Treating it as empty would overwrite the synced history.
            val remotePayloads =
                downloadedStats.mapNotNull { (_, raw) ->
                    raw.takeIf(String::isNotBlank)?.let { nonBlank ->
                        try {
                            MulicStatsSyncMerger.decodePayload(nonBlank)
                        } catch (e: IllegalArgumentException) {
                            throw IOException(getString(Res.string.mulic_drive_sync_unreadable), e)
                        }
                    }
                }
            val remotePayload = MulicStatsSyncMerger.mergeRemotePayloads(remotePayloads)
            val remoteEvents = remotePayload?.events.orEmpty()
            val mergeResult =
                MulicStatsSyncMerger.merge(
                    local = localEvents,
                    remote = remoteEvents,
                    localDeletedKeys = prefs.deletedKeys,
                    remoteDeletedKeys = remotePayload?.deletedKeys.orEmpty(),
                )
            val needsUpload = canonicalFile == null || mergeResult.hasLocalAdditions || statsFiles.size > 1
            if (needsUpload) {
                val latestFiles = MulicDriveAppDataClient.listFiles(appContext, accountOverride)
                val latestStatsFiles =
                    MulicDriveRestClient.sortOldestFirst(
                        latestFiles.filter { it.name == MulicDriveAppDataClient.PRIMARY_FILE_NAME },
                    )
                val latestCanonical = latestStatsFiles.lastOrNull()
                val remoteChanged =
                    latestStatsFiles.map { it.id }.toSet() != expectedIds ||
                        latestCanonical?.modifiedTime != expectedModifiedTime
                if (remoteChanged) {
                    if (attempt < MAX_SYNC_ATTEMPTS) {
                        files = latestFiles
                        continue
                    }
                    throw IOException("Google Drive stats changed concurrently after $MAX_SYNC_ATTEMPTS attempts. Please retry sync.")
                }

                val now = System.currentTimeMillis()
                val canonicalRaw = downloadedStats.lastOrNull()?.second
                if (canonicalFile != null && !canonicalRaw.isNullOrBlank() && remoteEvents.isNotEmpty()) {
                    val snapshotName = "${MulicDriveAppDataClient.SNAPSHOT_PREFIX}$now.json"
                    runCatching {
                        MulicDriveAppDataClient.uploadFileText(appContext, null, snapshotName, canonicalRaw, accountOverride)
                        val snapshots =
                            latestFiles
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
                        deletedKeys = mergeResult.deletedKeys,
                    )
                MulicDriveAppDataClient.uploadFileText(
                    context = appContext,
                    existingFileId = canonicalFile?.id,
                    name = MulicDriveAppDataClient.PRIMARY_FILE_NAME,
                    jsonContent = MulicStatsSyncMerger.encodePayload(payload),
                    accountOverride = accountOverride,
                )
                statsFiles.dropLast(1).forEach { duplicate ->
                    runCatching { MulicDriveAppDataClient.deleteFile(appContext, duplicate.id, accountOverride) }
                }
                database.deleteMulicStatsEvents(mergeResult.toDeleteLocally)
                prefs.addDeletedKeys(mergeResult.deletedKeys)
                val importedCount =
                    if (mergeResult.toImportLocally.isNotEmpty()) {
                        database.importMulicStatsEvents(mergeResult.toImportLocally)
                    } else {
                        0
                    }
                return StatsSyncStepResult(
                    totalMergedEvents = mergeResult.mergedEvents.size,
                    importedLocally = importedCount,
                    uploadedToDrive = true,
                    latestFiles = latestFiles,
                )
            }

            database.deleteMulicStatsEvents(mergeResult.toDeleteLocally)
            prefs.addDeletedKeys(mergeResult.deletedKeys)
            val importedCount =
                if (mergeResult.toImportLocally.isNotEmpty()) {
                    database.importMulicStatsEvents(mergeResult.toImportLocally)
                } else {
                    0
                }
            return StatsSyncStepResult(
                totalMergedEvents = mergeResult.mergedEvents.size,
                importedLocally = importedCount,
                uploadedToDrive = false,
                latestFiles = files,
            )
        }
        throw IOException("Google Drive stats changed concurrently after $MAX_SYNC_ATTEMPTS attempts. Please retry sync.")
    }

    private suspend fun syncSettings(
        appContext: Context,
        prefs: MulicDriveSyncPrefs,
        files: List<MulicDriveAppDataFile>,
        accountOverride: Account?,
    ): Int {
        var currentFiles = files
        for (attempt in 1..MAX_SYNC_ATTEMPTS) {
            val settingsFiles =
                MulicDriveRestClient.sortOldestFirst(
                    currentFiles.filter { it.name == MulicDriveAppDataClient.PRIMARY_SETTINGS_FILE_NAME },
                )
            val canonicalFile = settingsFiles.lastOrNull()
            val expectedIds = settingsFiles.map { it.id }.toSet()
            val expectedModifiedTime = canonicalFile?.modifiedTime
            val downloadedSettings =
                settingsFiles.map { file ->
                    file to MulicDriveAppDataClient.downloadFileText(appContext, file.id, accountOverride)
                }
            val remotePayloads = ArrayList<MulicSettingsSyncPayload>(downloadedSettings.size)
            for ((_, raw) in downloadedSettings) {
                if (raw.isNotBlank()) {
                    val decoded =
                        try {
                            MulicSettingsSyncMerger.decodePayload(raw)
                        } catch (_: IllegalArgumentException) {
                            // Abort settings upload so corrupt or newer-schema remote data is never overwritten.
                            return 0
                        }
                    remotePayloads.add(decoded)
                }
            }
            val remotePayload = MulicSettingsSyncMerger.mergeRemotePayloads(remotePayloads)
            val localTimestamps = prefs.settingsTimestamps
            val mergeResult =
                MulicSettingsSyncMerger.merge(
                    local = Settings.shared.exportSyncSettings(),
                    localTimestamps = localTimestamps,
                    localDeviceId = prefs.deviceId,
                    remote = remotePayload,
                    excludedKeys = Settings.shared.syncExcludedKeys,
                )
            val needsUpload = canonicalFile == null || mergeResult.needsUpload || settingsFiles.size > 1
            if (needsUpload) {
                val latestFiles = MulicDriveAppDataClient.listFiles(appContext, accountOverride)
                val latestSettingsFiles =
                    MulicDriveRestClient.sortOldestFirst(
                        latestFiles.filter { it.name == MulicDriveAppDataClient.PRIMARY_SETTINGS_FILE_NAME },
                    )
                val latestCanonical = latestSettingsFiles.lastOrNull()
                val remoteChanged =
                    latestSettingsFiles.map { it.id }.toSet() != expectedIds ||
                        latestCanonical?.modifiedTime != expectedModifiedTime
                if (remoteChanged) {
                    if (attempt < MAX_SYNC_ATTEMPTS) {
                        currentFiles = latestFiles
                        continue
                    }
                    throw IOException("Google Drive settings changed concurrently after $MAX_SYNC_ATTEMPTS attempts. Please retry sync.")
                }

                val now = System.currentTimeMillis()
                val canonicalRaw = downloadedSettings.lastOrNull()?.second
                if (canonicalFile != null && !canonicalRaw.isNullOrBlank()) {
                    val snapshotName = "${MulicDriveAppDataClient.SETTINGS_SNAPSHOT_PREFIX}$now.json"
                    runCatching {
                        MulicDriveAppDataClient.uploadFileText(appContext, null, snapshotName, canonicalRaw, accountOverride)
                        val snapshots =
                            latestFiles
                                .filter { it.name.startsWith(MulicDriveAppDataClient.SETTINGS_SNAPSHOT_PREFIX) }
                                .sortedByDescending { it.name }
                        snapshots
                            .drop(MulicDriveAppDataClient.MAX_SETTINGS_SNAPSHOTS - 1)
                            .forEach { old -> runCatching { MulicDriveAppDataClient.deleteFile(appContext, old.id, accountOverride) } }
                    }
                }
                val payload =
                    MulicSettingsSyncPayload(
                        schemaVersion = 1,
                        updatedAtEpochMs = now,
                        deviceId = prefs.deviceId,
                        entries = mergeResult.mergedEntries,
                    )
                MulicDriveAppDataClient.uploadFileText(
                    context = appContext,
                    existingFileId = canonicalFile?.id,
                    name = MulicDriveAppDataClient.PRIMARY_SETTINGS_FILE_NAME,
                    jsonContent = MulicSettingsSyncMerger.encodePayload(payload),
                    accountOverride = accountOverride,
                )
                settingsFiles.dropLast(1).forEach { duplicate ->
                    runCatching { MulicDriveAppDataClient.deleteFile(appContext, duplicate.id, accountOverride) }
                }
            }

            val editedDuringSync = prefs.settingsTimestamps.settingsEditedSince(localTimestamps).keys
            val toApply = mergeResult.toApplyLocally.filterNot { it.key in editedDuringSync }
            val appliedCount =
                if (toApply.isNotEmpty()) {
                    Settings.shared.importSyncSettings(toApply)
                } else {
                    0
                }
            prefs.replaceSettingsTimestamps(mergeResult.mergedTimestamps, readBefore = localTimestamps)
            return appliedCount
        }
        throw IOException("Google Drive settings changed concurrently after $MAX_SYNC_ATTEMPTS attempts. Please retry sync.")
    }
}
