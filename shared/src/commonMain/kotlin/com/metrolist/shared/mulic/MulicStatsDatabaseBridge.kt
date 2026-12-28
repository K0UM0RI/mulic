package com.metrolist.shared.mulic

import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.StoredHistoryRow
import com.metrolist.shared.db.history
import com.metrolist.shared.db.recordHistoryPlay
import com.metrolist.shared.db.withDatabaseTransaction
import com.metrolist.shared.model.AlbumTiny
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SongItem

/** Exports all locally stored listening history rows as portable [MulicSyncedPlayEvent]s. */
suspend fun MusicDatabase.exportMulicStatsEvents(): List<MulicSyncedPlayEvent> =
    history().map { it.toMulicSyncedPlayEvent() }

private fun StoredHistoryRow.toMulicSyncedPlayEvent() =
    MulicSyncedPlayEvent(
        songId = songId,
        title = title,
        artists = artists,
        album = album,
        durationSeconds = duration,
        thumbnailUrl = thumbnailUrl,
        playedAtEpochMs = playedAt,
        playTimeMs = playTimeMs,
        source = source,
        remoteFeedbackToken = remoteFeedbackToken,
        artistNames = artistNames,
        albumId = albumId,
    )

/** Receives the sync keys of plays the user deletes, so stats sync does not import them again. */
object MulicHistoryDeletions {
    var recorder: ((Set<String>) -> Unit)? = null
}

/** Call before deleting [ids]. Keys shared with a remaining play are skipped, since a key can cover several plays. */
internal suspend fun MusicDatabase.recordMulicHistoryDeletions(ids: Set<Long>) {
    val recorder = MulicHistoryDeletions.recorder ?: return
    val (deleted, remaining) = history().partition { it.id in ids }
    val keys = deleted.mapTo(mutableSetOf()) { it.toMulicSyncedPlayEvent().syncKey }
    remaining.forEach { keys.remove(it.toMulicSyncedPlayEvent().syncKey) }
    if (keys.isNotEmpty()) recorder(keys)
}

/** Removes plays that were deleted on another device. */
suspend fun MusicDatabase.deleteMulicStatsEvents(keys: Set<String>) {
    if (keys.isEmpty()) return
    withDatabaseTransaction {
        history()
            .filter { it.toMulicSyncedPlayEvent().syncKey in keys }
            .map { it.id }
            .chunked(500)
            .forEach { dao().deleteHistoryIds(it) }
    }
}

/** Imports remote [MulicSyncedPlayEvent]s into Room using upstream's idempotent `recordHistoryPlay`. */
suspend fun MusicDatabase.importMulicStatsEvents(events: List<MulicSyncedPlayEvent>): Int {
    var imported = 0
    for (event in events) {
        val artists =
            (
                event.artistNames?.takeIf { it.isNotEmpty() }
                    ?: event.artists
                        .split(",")
                        .map(String::trim)
                        .filter(String::isNotBlank)
            ).map { name -> ArtistTiny(id = null, name = name) }

        val song =
            SongItem(
                id = event.songId,
                title = event.title.ifBlank { event.songId },
                thumbnail = event.thumbnailUrl,
                artists = artists,
                album = event.album?.takeIf(String::isNotBlank)?.let { AlbumTiny(id = event.albumId.orEmpty(), name = it) },
                duration = event.durationSeconds,
            )

        val insertedId =
            recordHistoryPlay(
                song = song,
                playedAt = event.playedAtEpochMs,
                source = event.source,
                token = event.remoteFeedbackToken,
                remoteSynced = event.source == "YOUTUBE",
                playTimeMs = event.playTimeMs,
                utcOffsetMinutes = event.utcOffsetMinutes,
            )
        if (insertedId != null) imported++
    }
    return imported
}
