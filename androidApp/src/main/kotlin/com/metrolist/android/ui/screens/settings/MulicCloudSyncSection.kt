package com.metrolist.android.ui.screens.settings

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.metrolist.android.mulic.DriveConsentRequiredException
import com.metrolist.android.mulic.DriveSignInResult
import com.metrolist.android.mulic.MulicDriveAppDataClient
import com.metrolist.android.mulic.MulicDriveStatsSyncManager
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.mulic_drive_backup_last
import com.metrolist.shared.generated.resources.mulic_drive_backup_now
import com.metrolist.shared.generated.resources.mulic_drive_backup_now_desc
import com.metrolist.shared.generated.resources.mulic_drive_backup_success
import com.metrolist.shared.generated.resources.mulic_drive_backup_uploading
import com.metrolist.shared.generated.resources.mulic_drive_restore_confirm_message
import com.metrolist.shared.generated.resources.mulic_drive_restore_confirm_title
import com.metrolist.shared.generated.resources.mulic_drive_restore_downloading
import com.metrolist.shared.generated.resources.mulic_drive_restore_now
import com.metrolist.shared.generated.resources.mulic_drive_restore_now_desc
import com.metrolist.shared.generated.resources.mulic_drive_sync_auto
import com.metrolist.shared.generated.resources.mulic_drive_sync_auto_desc
import com.metrolist.shared.generated.resources.mulic_drive_sync_connect
import com.metrolist.shared.generated.resources.mulic_drive_sync_connect_desc
import com.metrolist.shared.generated.resources.mulic_drive_sync_connected
import com.metrolist.shared.generated.resources.mulic_drive_sync_desc
import com.metrolist.shared.generated.resources.mulic_drive_sync_disconnect
import com.metrolist.shared.generated.resources.mulic_drive_sync_disconnect_desc
import com.metrolist.shared.generated.resources.mulic_drive_sync_now
import com.metrolist.shared.generated.resources.mulic_drive_sync_sign_in_failed
import com.metrolist.shared.generated.resources.mulic_drive_sync_summary
import com.metrolist.shared.generated.resources.mulic_drive_sync_syncing
import com.metrolist.shared.generated.resources.mulic_drive_sync_title
import com.metrolist.shared.generated.resources.mulic_offline_yt_history_all_synced
import com.metrolist.shared.generated.resources.mulic_offline_yt_history_desc
import com.metrolist.shared.generated.resources.mulic_offline_yt_history_pending
import com.metrolist.shared.generated.resources.mulic_offline_yt_history_sync_now
import com.metrolist.shared.generated.resources.mulic_offline_yt_history_synced_toast
import com.metrolist.shared.generated.resources.mulic_offline_yt_history_title
import com.metrolist.shared.generated.resources.mulic_offline_yt_history_toggle
import com.metrolist.shared.generated.resources.mulic_offline_yt_history_toggle_desc
import com.metrolist.shared.mulic.MulicFeatures
import com.metrolist.shared.playback.MulicOfflineHistoryBridge
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTubeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MulicCloudSyncSection(database: MusicDatabase) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = Settings.shared

    if (MulicFeatures.OFFLINE_YOUTUBE_HISTORY_SYNC) {
        val historyChanges by MulicOfflineHistoryBridge.changes.collectAsState()
        var pendingCount by remember { mutableIntStateOf(0) }
        var isFlushingHistory by remember { mutableStateOf(false) }

        LaunchedEffect(historyChanges) {
            pendingCount = withContext(Dispatchers.IO) { MulicOfflineHistoryBridge.pendingCount() }
        }

        val pendingLabel =
            if (pendingCount > 0) {
                stringResource(Res.string.mulic_offline_yt_history_pending, pendingCount)
            } else {
                stringResource(Res.string.mulic_offline_yt_history_all_synced)
            }

        SettingsSubScreenGroup(
            title = stringResource(Res.string.mulic_offline_yt_history_title),
            description = stringResource(Res.string.mulic_offline_yt_history_desc),
            items =
                listOf(
                    switchSettingsItem(
                        title = stringResource(Res.string.mulic_offline_yt_history_toggle),
                        description = stringResource(Res.string.mulic_offline_yt_history_toggle_desc),
                        checked = settings.queueYouTubeHistoryWhenOffline,
                        currentChecked = { settings.queueYouTubeHistoryWhenOffline },
                        onCheckedChange = { settings.queueYouTubeHistoryWhenOffline = it },
                    ),
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.mulic_offline_yt_history_sync_now),
                        description = pendingLabel,
                        enabled = !isFlushingHistory && pendingCount > 0,
                        onClick = {
                            scope.launch {
                                isFlushingHistory = true
                                val flushed =
                                    withContext(Dispatchers.IO) {
                                        MulicOfflineHistoryBridge.drainPendingNow(GlobalYouTubeRepository.instance)
                                    }
                                pendingCount = withContext(Dispatchers.IO) { MulicOfflineHistoryBridge.pendingCount() }
                                isFlushingHistory = false
                                Toast
                                    .makeText(
                                        context,
                                        getString(Res.string.mulic_offline_yt_history_synced_toast, flushed),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                            }
                        },
                    ),
                ),
        )
    }

    if (MulicFeatures.DRIVE_APPDATA_STATS_SYNC) {
        val driveState by MulicDriveStatsSyncManager.state.collectAsState()
        val signInFailedText = stringResource(Res.string.mulic_drive_sync_sign_in_failed)
        var showRestoreConfirm by remember { mutableStateOf(false) }
        val isDriveBusy = driveState.isSyncing || driveState.isBackingUp || driveState.isRestoringBackup

        LaunchedEffect(context) {
            MulicDriveStatsSyncManager.refreshState(context)
        }

        val consentLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    scope.launch {
                        MulicDriveStatsSyncManager
                            .syncNow(context, database)
                            .onSuccess { outcome ->
                                Toast
                                    .makeText(
                                        context,
                                        getString(
                                            Res.string.mulic_drive_sync_summary,
                                            outcome.totalMergedEvents,
                                            outcome.importedLocally,
                                        ),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                            }.onFailure { error ->
                                Toast.makeText(context, error.message ?: signInFailedText, Toast.LENGTH_LONG).show()
                            }
                    }
                }
            }

        val signInLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                when (val parsed = MulicDriveAppDataClient.parseSignInResult(result.data)) {
                    DriveSignInResult.Cancelled -> Unit

                    is DriveSignInResult.Failure -> {
                        Toast.makeText(context, parsed.message, Toast.LENGTH_LONG).show()
                    }

                    is DriveSignInResult.Success -> {
                        scope.launch {
                            MulicDriveStatsSyncManager
                                .onAccountConnected(
                                    context,
                                    parsed.data.email,
                                    database,
                                    accountOverride = parsed.data.account,
                                ).onSuccess { outcome ->
                                    Toast
                                        .makeText(
                                            context,
                                            getString(
                                                Res.string.mulic_drive_sync_summary,
                                                outcome.totalMergedEvents,
                                                outcome.importedLocally,
                                            ),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                }.onFailure { error ->
                                    if (error is DriveConsentRequiredException) {
                                        consentLauncher.launch(error.consentIntent)
                                    } else {
                                        Toast.makeText(context, error.message ?: signInFailedText, Toast.LENGTH_LONG).show()
                                    }
                                }
                        }
                    }
                }
            }

        val driveItems =
            if (driveState.connectedEmail == null) {
                listOf(
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.mulic_drive_sync_connect),
                        description = stringResource(Res.string.mulic_drive_sync_connect_desc),
                        enabled = !isDriveBusy,
                        onClick = {
                            MulicDriveAppDataClient.prepareFreshSignInIntent(context) { intent ->
                                signInLauncher.launch(intent)
                            }
                        },
                    ),
                )
            } else {
                val summaryParts = driveState.lastSyncSummary.split(":")
                val statusDescription =
                    when {
                        driveState.isSyncing -> {
                            stringResource(Res.string.mulic_drive_sync_syncing)
                        }

                        !driveState.lastError.isNullOrBlank() -> {
                            driveState.lastError.orEmpty()
                        }

                        summaryParts.size >= 2 -> {
                            val total = summaryParts[0].toIntOrNull() ?: 0
                            val imported = summaryParts[1].toIntOrNull() ?: 0
                            stringResource(Res.string.mulic_drive_sync_summary, total, imported)
                        }

                        else -> {
                            stringResource(Res.string.mulic_drive_sync_connected, driveState.connectedEmail.orEmpty())
                        }
                    }

                listOf(
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.mulic_drive_sync_now),
                        description =
                            "${stringResource(Res.string.mulic_drive_sync_connected, driveState.connectedEmail.orEmpty())} • $statusDescription",
                        enabled = !isDriveBusy,
                        onClick = {
                            scope.launch {
                                MulicDriveStatsSyncManager
                                    .syncNow(context, database)
                                    .onSuccess { outcome ->
                                        Toast
                                            .makeText(
                                                context,
                                                getString(
                                                    Res.string.mulic_drive_sync_summary,
                                                    outcome.totalMergedEvents,
                                                    outcome.importedLocally,
                                                ),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                    }.onFailure { error ->
                                        if (error is DriveConsentRequiredException) {
                                            consentLauncher.launch(error.consentIntent)
                                        } else {
                                            Toast.makeText(context, error.message ?: signInFailedText, Toast.LENGTH_LONG).show()
                                        }
                                    }
                            }
                        },
                    ),
                    switchSettingsItem(
                        title = stringResource(Res.string.mulic_drive_sync_auto),
                        description = stringResource(Res.string.mulic_drive_sync_auto_desc),
                        checked = driveState.autoSyncEnabled,
                        currentChecked = { MulicDriveStatsSyncManager.state.value.autoSyncEnabled },
                        onCheckedChange = { MulicDriveStatsSyncManager.setAutoSyncEnabled(context, it) },
                    ),
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.mulic_drive_backup_now),
                        description =
                            when {
                                driveState.isBackingUp -> stringResource(Res.string.mulic_drive_backup_uploading)
                                !driveState.remoteBackupModifiedTime.isNullOrBlank() ->
                                    stringResource(Res.string.mulic_drive_backup_last, driveState.remoteBackupModifiedTime.orEmpty())
                                else -> stringResource(Res.string.mulic_drive_backup_now_desc)
                            },
                        enabled = !isDriveBusy,
                        onClick = {
                            scope.launch {
                                MulicDriveStatsSyncManager
                                    .backupToDriveNow(context, database)
                                    .onSuccess {
                                        Toast
                                            .makeText(
                                                context,
                                                getString(Res.string.mulic_drive_backup_success),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                    }.onFailure { error ->
                                        if (error is DriveConsentRequiredException) {
                                            consentLauncher.launch(error.consentIntent)
                                        } else {
                                            Toast.makeText(context, error.message ?: signInFailedText, Toast.LENGTH_LONG).show()
                                        }
                                    }
                            }
                        },
                    ),
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.mulic_drive_restore_now),
                        description =
                            if (driveState.isRestoringBackup) {
                                stringResource(Res.string.mulic_drive_restore_downloading)
                            } else {
                                stringResource(Res.string.mulic_drive_restore_now_desc)
                            },
                        enabled = !isDriveBusy,
                        onClick = { showRestoreConfirm = true },
                    ),
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.mulic_drive_sync_disconnect),
                        description = stringResource(Res.string.mulic_drive_sync_disconnect_desc),
                        enabled = !isDriveBusy,
                        onClick = { MulicDriveStatsSyncManager.disconnect(context) },
                    ),
                )
            }

        SettingsSubScreenGroup(
            title = stringResource(Res.string.mulic_drive_sync_title),
            description = stringResource(Res.string.mulic_drive_sync_desc),
            items = driveItems,
        )

        if (showRestoreConfirm) {
            AlertDialog(
                onDismissRequest = { showRestoreConfirm = false },
                title = { Text(stringResource(Res.string.mulic_drive_restore_confirm_title)) },
                text = { Text(stringResource(Res.string.mulic_drive_restore_confirm_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showRestoreConfirm = false
                            scope.launch {
                                MulicDriveStatsSyncManager
                                    .restoreFromDriveNow(context, database)
                                    .onFailure { error ->
                                        if (error is DriveConsentRequiredException) {
                                            consentLauncher.launch(error.consentIntent)
                                        } else {
                                            Toast.makeText(context, error.message ?: signInFailedText, Toast.LENGTH_LONG).show()
                                        }
                                    }
                            }
                        },
                    ) {
                        Text(stringResource(Res.string.mulic_drive_restore_now))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showRestoreConfirm = false }) {
                        Text(stringResource(Res.string.cancel))
                    }
                },
            )
        }
    }
}
