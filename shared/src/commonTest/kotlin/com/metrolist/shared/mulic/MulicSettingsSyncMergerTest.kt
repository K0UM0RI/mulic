package com.metrolist.shared.mulic

import com.metrolist.shared.settings.PortableSetting
import com.metrolist.shared.settings.PortableSettings
import com.metrolist.shared.settings.SettingType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MulicSettingsSyncMergerTest {
    @Test
    fun freshDeviceAcceptsRemoteInsteadOfOverwritingWithDefaults() {
        val local =
            PortableSettings(
                entries =
                    listOf(
                        PortableSetting("themeMode", SettingType.INT, "0"),
                        PortableSetting("slimNavBar", SettingType.BOOLEAN, "false"),
                    ),
            )
        val remote =
            MulicSettingsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 5_000L,
                deviceId = "dev-b",
                entries =
                    mapOf(
                        "themeMode" to MulicSyncedSettingEntry(SettingType.INT, "2", 5_000L, "dev-b"),
                        "slimNavBar" to MulicSyncedSettingEntry(SettingType.BOOLEAN, "true", 4_000L, "dev-b"),
                    ),
            )

        val result =
            MulicSettingsSyncMerger.merge(
                local = local,
                localTimestamps = emptyMap(),
                localDeviceId = "dev-a",
                remote = remote,
            )

        assertEquals(
            listOf(
                PortableSetting("slimNavBar", SettingType.BOOLEAN, "true"),
                PortableSetting("themeMode", SettingType.INT, "2"),
            ),
            result.toApplyLocally,
        )
        assertFalse(result.needsUpload)
        assertEquals(5_000L, result.mergedTimestamps["themeMode"])
        assertEquals(4_000L, result.mergedTimestamps["slimNavBar"])
    }

    @Test
    fun newerLocalWinsOverOlderRemoteAndMarksNeedsUpload() {
        val local =
            PortableSettings(
                entries = listOf(PortableSetting("lyricsTextSize", SettingType.FLOAT, "40.0")),
            )
        val remote =
            MulicSettingsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 1_000L,
                deviceId = "dev-b",
                entries =
                    mapOf(
                        "lyricsTextSize" to MulicSyncedSettingEntry(SettingType.FLOAT, "32.0", 1_000L, "dev-b"),
                    ),
            )

        val result =
            MulicSettingsSyncMerger.merge(
                local = local,
                localTimestamps = mapOf("lyricsTextSize" to 2_000L),
                localDeviceId = "dev-a",
                remote = remote,
            )

        assertTrue(result.toApplyLocally.isEmpty())
        assertTrue(result.needsUpload)
        assertEquals("40.0", result.mergedEntries["lyricsTextSize"]?.value)
        assertEquals(2_000L, result.mergedEntries["lyricsTextSize"]?.updatedAtEpochMs)
        assertEquals("dev-a", result.mergedEntries["lyricsTextSize"]?.updatedByDeviceId)
    }

    @Test
    fun deterministicTieBreakOnUpdatedByDeviceId() {
        val local =
            PortableSettings(
                entries = listOf(PortableSetting("appLayout", SettingType.INT, "1")),
            )
        val remote =
            MulicSettingsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 3_000L,
                deviceId = "dev-z",
                entries =
                    mapOf(
                        "appLayout" to MulicSyncedSettingEntry(SettingType.INT, "2", 3_000L, "dev-z"),
                    ),
            )

        val localLoses =
            MulicSettingsSyncMerger.merge(
                local = local,
                localTimestamps = mapOf("appLayout" to 3_000L),
                localDeviceId = "dev-a",
                remote = remote,
            )
        assertEquals(listOf(PortableSetting("appLayout", SettingType.INT, "2")), localLoses.toApplyLocally)
        assertFalse(localLoses.needsUpload)
        assertEquals("dev-z", localLoses.mergedEntries["appLayout"]?.updatedByDeviceId)

        val localWins =
            MulicSettingsSyncMerger.merge(
                local = local,
                localTimestamps = mapOf("appLayout" to 3_000L),
                localDeviceId = "dev-zz",
                remote = remote,
            )
        assertTrue(localWins.toApplyLocally.isEmpty())
        assertTrue(localWins.needsUpload)
        assertEquals("dev-zz", localWins.mergedEntries["appLayout"]?.updatedByDeviceId)
    }

    @Test
    fun identicalValuesDoNotTriggerLocalWriteOrUpload() {
        val local =
            PortableSettings(
                entries = listOf(PortableSetting("themeMode", SettingType.INT, "1")),
            )
        val remote =
            MulicSettingsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 9_000L,
                deviceId = "dev-b",
                entries =
                    mapOf(
                        "themeMode" to MulicSyncedSettingEntry(SettingType.INT, "1", 9_000L, "dev-b"),
                    ),
            )

        val result =
            MulicSettingsSyncMerger.merge(
                local = local,
                localTimestamps = mapOf("themeMode" to 5_000L),
                localDeviceId = "dev-a",
                remote = remote,
            )

        assertTrue(result.toApplyLocally.isEmpty())
        assertFalse(result.needsUpload)
        assertEquals(9_000L, result.mergedTimestamps["themeMode"])
        assertEquals("dev-b", result.mergedEntries["themeMode"]?.updatedByDeviceId)
    }

    @Test
    fun jsonRoundTripPreservesDisplayProfilesAndRejectsNewerSchema() {
        val profilesJson = """[{"id":"p1","name":"OLED Night","density":0.95}]"""
        val payload =
            MulicSettingsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 1_700_000_000_000L,
                deviceId = "dev-1",
                entries =
                    mapOf(
                        "displayProfilesJson" to
                            MulicSyncedSettingEntry(SettingType.STRING, profilesJson, 1_700_000_000_000L, "dev-1"),
                        "activeDisplayProfileId" to
                            MulicSyncedSettingEntry(SettingType.STRING, "p1", 1_700_000_000_500L, "dev-1"),
                    ),
            )

        val encoded = MulicSettingsSyncMerger.encodePayload(payload)
        val decoded = MulicSettingsSyncMerger.decodePayload(encoded)
        assertEquals(payload, decoded)
        assertEquals(profilesJson, decoded.entries["displayProfilesJson"]?.value)
        assertEquals("p1", decoded.entries["activeDisplayProfileId"]?.value)

        val newerSchema = payload.copy(schemaVersion = 2)
        assertFailsWith<IllegalArgumentException> {
            MulicSettingsSyncMerger.decodePayload(MulicSettingsSyncMerger.encodePayload(newerSchema))
        }
    }
}
