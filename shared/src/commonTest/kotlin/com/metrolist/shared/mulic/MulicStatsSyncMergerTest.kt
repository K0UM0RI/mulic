package com.metrolist.shared.mulic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MulicStatsSyncMergerTest {
    private fun event(
        songId: String,
        playedAtEpochMs: Long,
        title: String = "Song $songId",
        artists: String = "Artist",
        album: String? = null,
        durationSeconds: Long? = 180L,
        thumbnailUrl: String? = null,
        playTimeMs: Long? = 60_000L,
        source: String = "LOCAL",
        token: String? = null,
    ): MulicSyncedPlayEvent =
        MulicSyncedPlayEvent(
            songId = songId,
            title = title,
            artists = artists,
            album = album,
            durationSeconds = durationSeconds,
            thumbnailUrl = thumbnailUrl,
            playedAtEpochMs = playedAtEpochMs,
            playTimeMs = playTimeMs,
            source = source,
            remoteFeedbackToken = token,
        )

    @Test
    fun mergesDisjointDevicesWithoutDataLoss() {
        val local = listOf(event("s1", 10_000L), event("s2", 20_000L))
        val remote = listOf(event("s3", 30_000L), event("s4", 15_000L))

        val result = MulicStatsSyncMerger.merge(local, remote)
        assertEquals(listOf("s3", "s2", "s4", "s1"), result.mergedEvents.map { it.songId })
        assertEquals(listOf("s3", "s4"), result.toImportLocally.map { it.songId })
        assertTrue(result.hasLocalAdditions)
        assertTrue(result.hasRemoteAdditions)
    }

    @Test
    fun deduplicatesBySecondBucketAndTokenAndKeepsRicherMetadata() {
        val local =
            listOf(
                event(
                    songId = "s1",
                    playedAtEpochMs = 10_100L,
                    album = "Album A",
                    playTimeMs = 120_000L,
                    thumbnailUrl = null,
                ),
                event(songId = "s2", playedAtEpochMs = 50_000L, source = "YOUTUBE", token = "fb_123"),
            )
        val remote =
            listOf(
                event(
                    songId = "s1",
                    playedAtEpochMs = 10_900L,
                    album = null,
                    playTimeMs = 90_000L,
                    thumbnailUrl = "https://example.com/art.jpg",
                ),
                event(songId = "s2", playedAtEpochMs = 99_000L, source = "YOUTUBE", token = "fb_123"),
            )

        val result = MulicStatsSyncMerger.merge(local, remote)
        assertEquals(2, result.mergedEvents.size)
        assertTrue(result.toImportLocally.isEmpty())
        assertTrue(result.hasLocalAdditions)
        val mergedS1 = result.mergedEvents.first { it.songId == "s1" }
        assertEquals("Album A", mergedS1.album)
        assertEquals(120_000L, mergedS1.playTimeMs)
        assertEquals("https://example.com/art.jpg", mergedS1.thumbnailUrl)
    }

    @Test
    fun handlesFreshDeviceRestoreAndFirstUpload() {
        val remoteOnly = listOf(event("s1", 1_000L), event("s2", 2_000L))
        val restore = MulicStatsSyncMerger.merge(emptyList(), remoteOnly)
        assertEquals(2, restore.mergedEvents.size)
        assertEquals(2, restore.toImportLocally.size)
        assertFalse(restore.hasLocalAdditions)
        assertTrue(restore.hasRemoteAdditions)

        val localOnly = listOf(event("s3", 3_000L))
        val upload = MulicStatsSyncMerger.merge(localOnly, emptyList())
        assertEquals(1, upload.mergedEvents.size)
        assertTrue(upload.toImportLocally.isEmpty())
        assertTrue(upload.hasLocalAdditions)
        assertFalse(upload.hasRemoteAdditions)
    }

    @Test
    fun deletedPlaysAreNotImportedAgain() {
        val kept = event("s1", 1_000L)
        val deleted = event("s2", 2_000L)

        val result =
            MulicStatsSyncMerger.merge(
                local = listOf(kept),
                remote = listOf(kept, deleted),
                localDeletedKeys = setOf(deleted.syncKey),
            )
        assertEquals(listOf("s1"), result.mergedEvents.map { it.songId })
        assertTrue(result.toImportLocally.isEmpty())
        assertTrue(result.toDeleteLocally.isEmpty())
        assertTrue(result.hasLocalAdditions)
        assertEquals(setOf(deleted.syncKey), result.deletedKeys)
    }

    @Test
    fun deletionsFromAnotherDeviceApplyOnce() {
        val deleted = event("s1", 1_000L)
        val keys = setOf(deleted.syncKey)

        val firstSync = MulicStatsSyncMerger.merge(listOf(deleted), emptyList(), remoteDeletedKeys = keys)
        assertEquals(keys, firstSync.toDeleteLocally)
        assertTrue(firstSync.mergedEvents.isEmpty())
        assertFalse(firstSync.hasLocalAdditions)

        val afterBackupRestore = MulicStatsSyncMerger.merge(listOf(deleted), emptyList(), keys, keys)
        assertTrue(afterBackupRestore.toDeleteLocally.isEmpty())
        assertFalse(afterBackupRestore.hasLocalAdditions)
    }

    @Test
    fun rejectsUnreadablePayloads() {
        val newerSchema = MulicStatsSyncPayload(schemaVersion = 2, updatedAtEpochMs = 1L, deviceId = "dev-1", events = emptyList())

        assertFailsWith<IllegalArgumentException> { MulicStatsSyncMerger.decodePayload("""{"schemaVersion":1,"events":[""") }
        assertFailsWith<IllegalArgumentException> {
            MulicStatsSyncMerger.decodePayload(MulicStatsSyncMerger.encodePayload(newerSchema))
        }
    }

    @Test
    fun jsonRoundTripPreservesPayload() {
        val payload =
            MulicStatsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 1_700_000_000_000L,
                deviceId = "dev-1",
                events = listOf(event("s1", 12_345L, album = "Test Album", token = "tok-1")),
                deletedKeys = setOf("tok:tok-2"),
            )
        val encoded = MulicStatsSyncMerger.encodePayload(payload)
        val decoded = MulicStatsSyncMerger.decodePayload(encoded)
        assertEquals(payload, decoded)
    }

    @Test
    fun foldMergesDuplicateRemotePayloadsOldestToNewest() {
        assertNull(MulicStatsSyncMerger.mergeRemotePayloads(emptyList()))

        val s1 = event("s1", 10_000L)
        val s2Old = event("s2", 20_000L, album = null, playTimeMs = 45_000L)
        val s2New = event("s2", 20_200L, album = "Album B", playTimeMs = 90_000L)
        val s3 = event("s3", 30_000L)
        val s4 = event("s4", 40_000L)

        val older =
            MulicStatsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 1_000L,
                deviceId = "android-1",
                events = listOf(s1, s2Old),
                deletedKeys = setOf(s3.syncKey),
            )
        val newer =
            MulicStatsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 2_000L,
                deviceId = "desktop-1",
                events = listOf(s2New, s3, s4),
                deletedKeys = setOf(s1.syncKey),
            )

        val combined = MulicStatsSyncMerger.mergeRemotePayloads(listOf(older, newer))!!
        assertEquals(listOf("s4", "s2"), combined.events.map { it.songId })
        assertEquals(setOf(s1.syncKey, s3.syncKey), combined.deletedKeys)
        assertEquals(2_000L, combined.updatedAtEpochMs)
        assertEquals("desktop-1", combined.deviceId)
        val mergedS2 = combined.events.first { it.songId == "s2" }
        assertEquals("Album B", mergedS2.album)
        assertEquals(90_000L, mergedS2.playTimeMs)
    }
}
