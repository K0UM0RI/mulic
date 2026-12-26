package com.metrolist.shared.mulic

import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.history
import com.metrolist.shared.db.recordHistoryPlay
import com.metrolist.shared.model.AlbumTiny
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SongItem

/** Exports all locally stored listening history rows as portable [MulicSyncedPlayEvent]s. */
suspend fun MusicDatabase.exportMulicStatsEvents(): List<MulicSyncedPlayEvent> =
    history().map { row ->
        MulicSyncedPlayEvent(
            songId = row.songId,
            title = row.title,
            artists = row.artists,
            album = row.album,
            durationSeconds = row.duration,
            thumbnailUrl = row.thumbnailUrl,
            playedAtEpochMs = row.playedAt,
            playTimeMs = row.playTimeMs,
            source = row.source,
            remoteFeedbackToken = row.remoteFeedbackToken,
            artistNames = row.artistNames,
            albumId = row.albumId,
        )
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
