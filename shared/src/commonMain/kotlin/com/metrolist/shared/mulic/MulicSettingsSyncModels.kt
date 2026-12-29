package com.metrolist.shared.mulic

import com.metrolist.shared.settings.PortableSetting
import com.metrolist.shared.settings.PortableSettings
import com.metrolist.shared.settings.SettingType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class MulicSyncedSettingEntry(
    val type: SettingType,
    val value: String,
    val updatedAtEpochMs: Long,
    val updatedByDeviceId: String,
)

@Serializable
data class MulicSettingsSyncPayload(
    val schemaVersion: Int = 1,
    val updatedAtEpochMs: Long,
    val deviceId: String,
    val entries: Map<String, MulicSyncedSettingEntry> = emptyMap(),
)

data class MulicSettingsMergeResult(
    val mergedEntries: Map<String, MulicSyncedSettingEntry>,
    val toApplyLocally: List<PortableSetting>,
    val mergedTimestamps: Map<String, Long>,
    val needsUpload: Boolean,
)

/**
 * Pure-Kotlin per-key Last-Write-Wins (LWW) merger for syncing safe Mulic settings
 * and display profiles across devices via Google Drive's hidden `appDataFolder`.
 */
object MulicSettingsSyncMerger {
    private const val SCHEMA_VERSION = 1

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun merge(
        local: PortableSettings,
        localTimestamps: Map<String, Long>,
        localDeviceId: String,
        remote: MulicSettingsSyncPayload?,
        excludedKeys: Set<String> = emptySet(),
    ): MulicSettingsMergeResult {
        val localByKey =
            local.entries
                .asSequence()
                .filterNot { it.key in excludedKeys }
                .associateBy(PortableSetting::key)
        val remoteByKey =
            remote
                ?.entries
                .orEmpty()
                .filterKeys { it !in excludedKeys }

        val allKeys = (localByKey.keys + remoteByKey.keys).sorted()
        val mergedEntries = LinkedHashMap<String, MulicSyncedSettingEntry>(allKeys.size)
        val toApplyLocally = ArrayList<PortableSetting>()
        val mergedTimestamps = LinkedHashMap<String, Long>(allKeys.size)
        var needsUpload = false

        for (key in allKeys) {
            val l = localByKey[key]
            val r = remoteByKey[key]
            val localTs = localTimestamps[key] ?: 0L

            when {
                l != null && r == null -> {
                    mergedEntries[key] =
                        MulicSyncedSettingEntry(
                            type = l.type,
                            value = l.value,
                            updatedAtEpochMs = localTs,
                            updatedByDeviceId = localDeviceId,
                        )
                    mergedTimestamps[key] = localTs
                    needsUpload = true
                }

                l == null && r != null -> {
                    mergedEntries[key] = r
                    toApplyLocally.add(PortableSetting(key = key, type = r.type, value = r.value))
                    mergedTimestamps[key] = r.updatedAtEpochMs
                }

                l != null && r != null -> {
                    if (l.type == r.type && l.value == r.value) {
                        val winningTs = maxOf(localTs, r.updatedAtEpochMs)
                        val winningDevice =
                            if (localTs > r.updatedAtEpochMs) localDeviceId else r.updatedByDeviceId
                        mergedEntries[key] =
                            MulicSyncedSettingEntry(
                                type = r.type,
                                value = r.value,
                                updatedAtEpochMs = winningTs,
                                updatedByDeviceId = winningDevice,
                            )
                        mergedTimestamps[key] = winningTs
                    } else if (localTs == 0L) {
                        // Bootstrap rule: a freshly linked device pulls cloud settings instead of overwriting Drive with defaults.
                        mergedEntries[key] = r
                        toApplyLocally.add(PortableSetting(key = key, type = r.type, value = r.value))
                        mergedTimestamps[key] = r.updatedAtEpochMs
                    } else if (
                        localTs > r.updatedAtEpochMs ||
                        (localTs == r.updatedAtEpochMs && localDeviceId > r.updatedByDeviceId)
                    ) {
                        mergedEntries[key] =
                            MulicSyncedSettingEntry(
                                type = l.type,
                                value = l.value,
                                updatedAtEpochMs = localTs,
                                updatedByDeviceId = localDeviceId,
                            )
                        mergedTimestamps[key] = localTs
                        needsUpload = true
                    } else {
                        mergedEntries[key] = r
                        toApplyLocally.add(PortableSetting(key = key, type = r.type, value = r.value))
                        mergedTimestamps[key] = r.updatedAtEpochMs
                    }
                }
            }
        }

        return MulicSettingsMergeResult(
            mergedEntries = mergedEntries,
            toApplyLocally = toApplyLocally,
            mergedTimestamps = mergedTimestamps,
            needsUpload = needsUpload,
        )
    }

    fun encodePayload(payload: MulicSettingsSyncPayload): String = json.encodeToString(payload)

    fun decodePayload(rawJson: String): MulicSettingsSyncPayload =
        json.decodeFromString<MulicSettingsSyncPayload>(rawJson).also {
            require(it.schemaVersion <= SCHEMA_VERSION) { "Unsupported settings schema ${it.schemaVersion}" }
        }
}
