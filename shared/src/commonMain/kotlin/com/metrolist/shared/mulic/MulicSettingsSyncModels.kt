package com.metrolist.shared.mulic

import com.metrolist.shared.constants.DisplayProfilesJsonKey
import com.metrolist.shared.settings.DisplayProfile
import com.metrolist.shared.settings.PortableSetting
import com.metrolist.shared.settings.PortableSettings
import com.metrolist.shared.settings.SettingType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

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
) {
    /**
     * This result without the settings in [skippedKeys], which stay at their local value. They keep their timestamp from
     * [localTimestamps], so a later sync doesn't take the unapplied remote value for a local edit and upload over it.
     */
    fun withoutApplying(
        skippedKeys: Set<String>,
        localTimestamps: Map<String, Long>,
    ): MulicSettingsMergeResult =
        copy(
            toApplyLocally = toApplyLocally.filterNot { it.key in skippedKeys },
            mergedTimestamps = mergedTimestamps - skippedKeys + localTimestamps.filterKeys { it in skippedKeys },
        )
}

/** The settings written after [before] was read. A sync that started from [before] must leave them alone. */
fun Map<String, Long>.settingsEditedSince(before: Map<String, Long>): Map<String, Long> = filter { (key, time) -> before[key] != time }

/**
 * Pure-Kotlin per-key Last-Write-Wins (LWW) merger for syncing safe Mulic settings
 * and per-profile merged display profiles across devices via Google Drive's hidden `appDataFolder`.
 */
object MulicSettingsSyncMerger {
    private const val SCHEMA_VERSION = 1

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private data class ParsedDisplayProfile(
        val id: String,
        val updatedAtMs: Long,
        val raw: JsonObject,
    )

    private data class ParsedDisplayProfiles(
        val byId: LinkedHashMap<String, ParsedDisplayProfile>,
        val hadDuplicates: Boolean,
    )

    private data class DisplayProfilesMergeOutcome(
        val entry: MulicSyncedSettingEntry,
        val applyLocally: Boolean,
        val needsUpload: Boolean,
    )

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
                    if (key == DisplayProfilesJsonKey && (r.type != SettingType.STRING || parseDisplayProfiles(r.value) == null)) {
                        mergedEntries[key] = r
                    } else {
                        mergedEntries[key] = r
                        toApplyLocally.add(PortableSetting(key = key, type = r.type, value = r.value))
                        mergedTimestamps[key] = r.updatedAtEpochMs
                    }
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
                    } else if (key == DisplayProfilesJsonKey && l.type == SettingType.STRING && r.type == SettingType.STRING) {
                        val outcome =
                            mergeDisplayProfileValues(
                                localRaw = l.value,
                                localTs = localTs,
                                localDeviceId = localDeviceId,
                                remoteEntry = r,
                            )
                        if (outcome == null) {
                            mergedEntries[key] = r
                            if (localTs > 0L) mergedTimestamps[key] = localTs
                        } else {
                            mergedEntries[key] = outcome.entry
                            mergedTimestamps[key] = outcome.entry.updatedAtEpochMs
                            if (outcome.applyLocally) {
                                toApplyLocally.add(PortableSetting(key = key, type = SettingType.STRING, value = outcome.entry.value))
                            }
                            if (outcome.needsUpload) needsUpload = true
                        }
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

    /**
     * Fold-merges multiple same-name remote settings payloads ordered oldest to newest,
     * applying per-key LWW and per-profile merging for [DisplayProfilesJsonKey].
     */
    fun mergeRemotePayloads(payloads: List<MulicSettingsSyncPayload>): MulicSettingsSyncPayload? {
        if (payloads.isEmpty()) return null
        return payloads.reduce { acc, next ->
            val allKeys = (acc.entries.keys + next.entries.keys).sorted()
            val mergedEntries = LinkedHashMap<String, MulicSyncedSettingEntry>(allKeys.size)
            for (key in allKeys) {
                val first = acc.entries[key]
                val second = next.entries[key]
                mergedEntries[key] =
                    when {
                        first != null && second == null -> first
                        first == null && second != null -> second
                        else -> mergeRemoteEntry(key, requireNotNull(first), requireNotNull(second))
                    }
            }
            MulicSettingsSyncPayload(
                schemaVersion = SCHEMA_VERSION,
                updatedAtEpochMs = maxOf(acc.updatedAtEpochMs, next.updatedAtEpochMs),
                deviceId = if (next.updatedAtEpochMs >= acc.updatedAtEpochMs) next.deviceId else acc.deviceId,
                entries = mergedEntries,
            )
        }
    }

    fun isValidDisplayProfilesCatalog(raw: String): Boolean = parseDisplayProfiles(raw) != null

    private fun mergeRemoteEntry(
        key: String,
        first: MulicSyncedSettingEntry,
        second: MulicSyncedSettingEntry,
    ): MulicSyncedSettingEntry {
        if (first.type == second.type && first.value == second.value) {
            return if (
                second.updatedAtEpochMs > first.updatedAtEpochMs ||
                (second.updatedAtEpochMs == first.updatedAtEpochMs && second.updatedByDeviceId >= first.updatedByDeviceId)
            ) {
                second
            } else {
                first
            }
        }
        if (key == DisplayProfilesJsonKey && first.type == SettingType.STRING && second.type == SettingType.STRING) {
            val merged =
                mergeDisplayProfileValues(
                    localRaw = first.value,
                    localTs = first.updatedAtEpochMs,
                    localDeviceId = first.updatedByDeviceId,
                    remoteEntry = second,
                )
            return merged?.entry ?: first
        }
        return if (
            second.updatedAtEpochMs > first.updatedAtEpochMs ||
            (second.updatedAtEpochMs == first.updatedAtEpochMs && second.updatedByDeviceId >= first.updatedByDeviceId)
        ) {
            second
        } else {
            first
        }
    }

    private fun mergeDisplayProfileValues(
        localRaw: String,
        localTs: Long,
        localDeviceId: String,
        remoteEntry: MulicSyncedSettingEntry,
    ): DisplayProfilesMergeOutcome? {
        val remoteParsed = parseDisplayProfiles(remoteEntry.value) ?: return null
        val localParsed = parseDisplayProfiles(localRaw)
            ?: return DisplayProfilesMergeOutcome(
                entry = remoteEntry,
                applyLocally = true,
                needsUpload = false,
            )

        val allIds = LinkedHashSet<String>(localParsed.byId.size + remoteParsed.byId.size)
        allIds.addAll(localParsed.byId.keys)
        allIds.addAll(remoteParsed.byId.keys)

        val mergedMap = LinkedHashMap<String, ParsedDisplayProfile>(allIds.size)
        var localChanged = localParsed.hadDuplicates
        var remoteChanged = remoteParsed.hadDuplicates

        for (id in allIds) {
            val localItem = localParsed.byId[id]
            val remoteItem = remoteParsed.byId[id]
            when {
                localItem != null && remoteItem == null -> {
                    mergedMap[id] = localItem
                    remoteChanged = true
                }

                localItem == null && remoteItem != null -> {
                    mergedMap[id] = remoteItem
                    localChanged = true
                }

                localItem != null && remoteItem != null -> {
                    if (localItem.raw == remoteItem.raw) {
                        mergedMap[id] = remoteItem
                    } else if (
                        isPrimaryProfileNewer(
                            primary = localItem,
                            primaryEntryTs = localTs,
                            primaryDeviceId = localDeviceId,
                            secondary = remoteItem,
                            secondaryEntryTs = remoteEntry.updatedAtEpochMs,
                            secondaryDeviceId = remoteEntry.updatedByDeviceId,
                        )
                    ) {
                        mergedMap[id] = localItem
                        remoteChanged = true
                    } else {
                        mergedMap[id] = remoteItem
                        localChanged = true
                    }
                }
            }
        }

        val sorted =
            mergedMap.values.sortedWith(
                compareByDescending<ParsedDisplayProfile> { it.updatedAtMs }.thenBy { it.id },
            )
        val finalValue =
            when {
                localChanged && !remoteChanged -> remoteEntry.value
                remoteChanged && !localChanged -> localRaw
                else -> json.encodeToString(JsonArray.serializer(), JsonArray(sorted.map { it.raw }))
            }
        val winningTs = maxOf(localTs, remoteEntry.updatedAtEpochMs, sorted.maxOfOrNull { it.updatedAtMs } ?: 0L)
        val winningDevice =
            when {
                localChanged && !remoteChanged -> remoteEntry.updatedByDeviceId
                remoteChanged && !localChanged -> localDeviceId
                localTs > remoteEntry.updatedAtEpochMs ||
                    (localTs == remoteEntry.updatedAtEpochMs && localDeviceId >= remoteEntry.updatedByDeviceId) -> localDeviceId
                else -> remoteEntry.updatedByDeviceId
            }

        return DisplayProfilesMergeOutcome(
            entry =
                MulicSyncedSettingEntry(
                    type = SettingType.STRING,
                    value = finalValue,
                    updatedAtEpochMs = winningTs,
                    updatedByDeviceId = winningDevice,
                ),
            applyLocally = localChanged,
            needsUpload = remoteChanged,
        )
    }

    private fun isPrimaryProfileNewer(
        primary: ParsedDisplayProfile,
        primaryEntryTs: Long,
        primaryDeviceId: String,
        secondary: ParsedDisplayProfile,
        secondaryEntryTs: Long,
        secondaryDeviceId: String,
    ): Boolean =
        when {
            primary.updatedAtMs != secondary.updatedAtMs -> primary.updatedAtMs > secondary.updatedAtMs
            primaryEntryTs != secondaryEntryTs -> primaryEntryTs > secondaryEntryTs
            else -> primaryDeviceId > secondaryDeviceId
        }

    private fun parseDisplayProfiles(raw: String): ParsedDisplayProfiles? {
        if (raw.isBlank()) return ParsedDisplayProfiles(LinkedHashMap(), hadDuplicates = false)
        return runCatching {
            val array = json.parseToJsonElement(raw) as? JsonArray ?: return@runCatching null
            val byId = LinkedHashMap<String, ParsedDisplayProfile>(array.size)
            var hadDuplicates = false
            for (element in array) {
                val obj = element as? JsonObject ?: return@runCatching null
                val profile = json.decodeFromJsonElement(DisplayProfile.serializer(), obj)
                if (profile.id.isBlank()) return@runCatching null
                val parsed = ParsedDisplayProfile(id = profile.id, updatedAtMs = profile.updatedAtEpochMs, raw = obj)
                val existing = byId[profile.id]
                if (existing == null) {
                    byId[profile.id] = parsed
                } else {
                    hadDuplicates = true
                    if (parsed.updatedAtMs >= existing.updatedAtMs) {
                        byId[profile.id] = parsed
                    }
                }
            }
            ParsedDisplayProfiles(byId = byId, hadDuplicates = hadDuplicates)
        }.getOrNull()
    }

    fun encodePayload(payload: MulicSettingsSyncPayload): String = json.encodeToString(payload)

    fun decodePayload(rawJson: String): MulicSettingsSyncPayload =
        json.decodeFromString<MulicSettingsSyncPayload>(rawJson).also {
            require(it.schemaVersion <= SCHEMA_VERSION) { "Unsupported settings schema ${it.schemaVersion}" }
        }
}
