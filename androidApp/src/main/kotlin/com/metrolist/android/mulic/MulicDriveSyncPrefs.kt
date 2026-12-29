package com.metrolist.android.mulic

import android.content.Context
import androidx.core.content.edit
import java.util.UUID

/**
 * Local preferences for Mulic's hidden Google Drive `appDataFolder` stats sync.
 * No OAuth tokens or secrets are stored here.
 */
internal class MulicDriveSyncPrefs(
    context: Context,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var connectedEmail: String?
        get() = prefs.getString(KEY_CONNECTED_EMAIL, null)?.takeIf(String::isNotBlank)
        set(value) {
            prefs.edit {
                if (value.isNullOrBlank()) remove(KEY_CONNECTED_EMAIL) else putString(KEY_CONNECTED_EMAIL, value)
            }
        }

    var autoSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SYNC, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_SYNC, value) }

    var lastSyncEpochMs: Long
        get() = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
        set(value) = prefs.edit { putLong(KEY_LAST_SYNC_MS, value) }

    var lastSyncSummary: String
        get() = prefs.getString(KEY_LAST_SYNC_SUMMARY, "").orEmpty()
        set(value) = prefs.edit { putString(KEY_LAST_SYNC_SUMMARY, value) }

    var lastError: String?
        get() = prefs.getString(KEY_LAST_ERROR, null)?.takeIf(String::isNotBlank)
        set(value) {
            prefs.edit {
                if (value.isNullOrBlank()) remove(KEY_LAST_ERROR) else putString(KEY_LAST_ERROR, value)
            }
        }

    val deletedKeys: Set<String>
        get() = prefs.getStringSet(KEY_DELETED_KEYS, null)?.toSet().orEmpty()

    fun addDeletedKeys(keys: Set<String>) =
        synchronized(deletedKeysLock) {
            val current = deletedKeys
            if (!current.containsAll(keys)) prefs.edit { putStringSet(KEY_DELETED_KEYS, current + keys) }
        }

    var remoteBackupModifiedTime: String?
        get() = prefs.getString(KEY_REMOTE_BACKUP_MODIFIED, null)?.takeIf(String::isNotBlank)
        set(value) {
            prefs.edit {
                if (value.isNullOrBlank()) remove(KEY_REMOTE_BACKUP_MODIFIED) else putString(KEY_REMOTE_BACKUP_MODIFIED, value)
            }
        }

    var remoteBackupSizeBytes: Long
        get() = prefs.getLong(KEY_REMOTE_BACKUP_SIZE, 0L)
        set(value) = prefs.edit { putLong(KEY_REMOTE_BACKUP_SIZE, value) }

    val deviceId: String
        get() {
            val existing = prefs.getString(KEY_DEVICE_ID, null)
            if (!existing.isNullOrBlank()) return existing
            val generated = UUID.randomUUID().toString()
            prefs.edit { putString(KEY_DEVICE_ID, generated) }
            return generated
        }

    private companion object {
        val deletedKeysLock = Any()
        const val PREFS_NAME = "mulic_drive_sync"
        const val KEY_CONNECTED_EMAIL = "connected_email"
        const val KEY_AUTO_SYNC = "auto_sync_enabled"
        const val KEY_LAST_SYNC_MS = "last_sync_epoch_ms"
        const val KEY_LAST_SYNC_SUMMARY = "last_sync_summary"
        const val KEY_LAST_ERROR = "last_error"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_DELETED_KEYS = "deleted_keys"
        const val KEY_REMOTE_BACKUP_MODIFIED = "remote_backup_modified_time"
        const val KEY_REMOTE_BACKUP_SIZE = "remote_backup_size_bytes"
    }
}
