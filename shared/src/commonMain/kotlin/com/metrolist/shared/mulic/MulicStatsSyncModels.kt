package com.metrolist.shared.mulic

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class MulicSyncedPlayEvent(
    val songId: String,
    val title: String,
    val artists: String,
    val album: String? = null,
    val durationSeconds: Long? = null,
    val thumbnailUrl: String? = null,
    val playedAtEpochMs: Long,
    val playTimeMs: Long? = null,
    val source: String = "LOCAL",
    val remoteFeedbackToken: String? = null,
    val artistNames: List<String>? = null,
    val albumId: String? = null,
    val utcOffsetMinutes: Int? = null,
) {
    /** Deterministic key shared across devices for conflict-free deduplication. */
    val syncKey: String
        get() =
            remoteFeedbackToken
                ?.takeIf(String::isNotBlank)
                ?.let { "tok:$it" }
                ?: "$songId|${playedAtEpochMs / 1_000L}|$source"
}

@Serializable
data class MulicStatsSyncPayload(
    val schemaVersion: Int = 1,
    val updatedAtEpochMs: Long,
    val deviceId: String,
    val events: List<MulicSyncedPlayEvent>,
    val deletedKeys: Set<String> = emptySet(),
)

data class MulicStatsMergeResult(
    val mergedEvents: List<MulicSyncedPlayEvent>,
    val toImportLocally: List<MulicSyncedPlayEvent>,
    val hasLocalAdditions: Boolean,
    val hasRemoteAdditions: Boolean,
    val deletedKeys: Set<String> = emptySet(),
    val toDeleteLocally: Set<String> = emptySet(),
)

/**
 * Pure-Kotlin conflict-free merger for syncing Mulic listening history across devices
 * via Google Drive's hidden `appDataFolder`.
 */
object MulicStatsSyncMerger {
    private const val SCHEMA_VERSION = 1

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    /**
     * Keys in [localDeletedKeys] or [remoteDeletedKeys] stay out of the merged history. Local plays are only
     * removed for deletions this device has not seen yet, so plays restored from a backup are kept.
     */
    fun merge(
        local: List<MulicSyncedPlayEvent>,
        remote: List<MulicSyncedPlayEvent>,
        localDeletedKeys: Set<String> = emptySet(),
        remoteDeletedKeys: Set<String> = emptySet(),
    ): MulicStatsMergeResult {
        val deletedKeys = localDeletedKeys + remoteDeletedKeys
        val localByKey = LinkedHashMap<String, MulicSyncedPlayEvent>()
        local.forEach { event ->
            val key = event.syncKey
            localByKey[key] = localByKey[key]?.let { mergeEvent(it, event) } ?: event
        }
        val remoteByKey = LinkedHashMap<String, MulicSyncedPlayEvent>()
        remote.forEach { event ->
            val key = event.syncKey
            remoteByKey[key] = remoteByKey[key]?.let { mergeEvent(it, event) } ?: event
        }

        val allKeys = LinkedHashSet<String>(localByKey.size + remoteByKey.size)
        allKeys.addAll(localByKey.keys)
        allKeys.addAll(remoteByKey.keys)

        val merged = ArrayList<MulicSyncedPlayEvent>(allKeys.size)
        val toImport = ArrayList<MulicSyncedPlayEvent>()
        var hasLocalAdditions = !remoteDeletedKeys.containsAll(localDeletedKeys)

        for (key in allKeys) {
            if (key in deletedKeys) {
                if (key in remoteByKey) hasLocalAdditions = true
                continue
            }
            val l = localByKey[key]
            val r = remoteByKey[key]
            when {
                l != null && r == null -> {
                    merged.add(l)
                    hasLocalAdditions = true
                }

                l == null && r != null -> {
                    merged.add(r)
                    toImport.add(r)
                }

                l != null && r != null -> {
                    val combined = mergeEvent(l, r)
                    merged.add(combined)
                    if (combined != r) hasLocalAdditions = true
                }
            }
        }

        merged.sortWith(compareByDescending<MulicSyncedPlayEvent> { it.playedAtEpochMs }.thenBy { it.songId })
        toImport.sortWith(compareByDescending<MulicSyncedPlayEvent> { it.playedAtEpochMs }.thenBy { it.songId })

        return MulicStatsMergeResult(
            mergedEvents = merged,
            toImportLocally = toImport,
            hasLocalAdditions = hasLocalAdditions,
            hasRemoteAdditions = toImport.isNotEmpty(),
            deletedKeys = deletedKeys,
            toDeleteLocally = (remoteDeletedKeys - localDeletedKeys).intersect(localByKey.keys),
        )
    }

    /**
     * Fold-merges multiple same-name remote stats payloads ordered oldest to newest,
     * preserving the union of events and deletion tombstones.
     */
    fun mergeRemotePayloads(payloads: List<MulicStatsSyncPayload>): MulicStatsSyncPayload? {
        if (payloads.isEmpty()) return null
        return payloads.reduce { acc, next ->
            val merged =
                merge(
                    local = acc.events,
                    remote = next.events,
                    localDeletedKeys = acc.deletedKeys,
                    remoteDeletedKeys = next.deletedKeys,
                )
            MulicStatsSyncPayload(
                schemaVersion = SCHEMA_VERSION,
                updatedAtEpochMs = maxOf(acc.updatedAtEpochMs, next.updatedAtEpochMs),
                deviceId = if (next.updatedAtEpochMs >= acc.updatedAtEpochMs) next.deviceId else acc.deviceId,
                events = merged.mergedEvents,
                deletedKeys = merged.deletedKeys,
            )
        }
    }

    private fun mergeEvent(
        primary: MulicSyncedPlayEvent,
        secondary: MulicSyncedPlayEvent,
    ): MulicSyncedPlayEvent =
        primary.copy(
            title = primary.title.ifBlank { secondary.title },
            artists = primary.artists.ifBlank { secondary.artists },
            album = primary.album?.takeIf(String::isNotBlank) ?: secondary.album?.takeIf(String::isNotBlank),
            durationSeconds = primary.durationSeconds?.takeIf { it > 0L } ?: secondary.durationSeconds?.takeIf { it > 0L },
            thumbnailUrl = primary.thumbnailUrl?.takeIf(String::isNotBlank) ?: secondary.thumbnailUrl?.takeIf(String::isNotBlank),
            playTimeMs =
                when {
                    primary.playTimeMs == null -> secondary.playTimeMs
                    secondary.playTimeMs == null -> primary.playTimeMs
                    else -> maxOf(primary.playTimeMs, secondary.playTimeMs)
                },
            remoteFeedbackToken =
                primary.remoteFeedbackToken?.takeIf(String::isNotBlank)
                    ?: secondary.remoteFeedbackToken?.takeIf(String::isNotBlank),
            artistNames = primary.artistNames?.takeIf { it.isNotEmpty() } ?: secondary.artistNames?.takeIf { it.isNotEmpty() },
            albumId = primary.albumId?.takeIf(String::isNotBlank) ?: secondary.albumId?.takeIf(String::isNotBlank),
            utcOffsetMinutes = primary.utcOffsetMinutes ?: secondary.utcOffsetMinutes,
        )

    fun encodePayload(payload: MulicStatsSyncPayload): String = json.encodeToString(payload)

    fun decodePayload(rawJson: String): MulicStatsSyncPayload =
        json.decodeFromString<MulicStatsSyncPayload>(rawJson).also {
            require(it.schemaVersion <= SCHEMA_VERSION) { "Unsupported stats schema ${it.schemaVersion}" }
        }
}
