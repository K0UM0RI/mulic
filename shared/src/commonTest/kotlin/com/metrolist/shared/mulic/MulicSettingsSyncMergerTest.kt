package com.metrolist.shared.mulic

import com.metrolist.shared.constants.DisplayProfilesJsonKey
import com.metrolist.shared.constants.ExtendedWideWidgetControlsKey
import com.metrolist.shared.settings.PortableSetting
import com.metrolist.shared.settings.PortableSettings
import com.metrolist.shared.settings.SettingType
import com.metrolist.shared.settings.Settings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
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

    private fun profileIds(rawJson: String): List<String> =
        Json
            .parseToJsonElement(rawJson)
            .jsonArray
            .map { it.jsonObject["id"]!!.jsonPrimitive.content }

    private fun profileNameById(
        rawJson: String,
        id: String,
    ): String =
        Json
            .parseToJsonElement(rawJson)
            .jsonArray
            .first { it.jsonObject["id"]!!.jsonPrimitive.content == id }
            .jsonObject["name"]!!
            .jsonPrimitive
            .content

    @Test
    fun mergesDisjointDisplayProfilesAcrossDevices() {
        val androidProfile =
            """{"id":"profile-a","name":"OLED Android","snapshot":{"themeMode":"DARK"},"updatedAtEpochMs":3000}"""
        val desktopProfile =
            """{"id":"profile-b","name":"Wide Desktop","snapshot":{"themeMode":"LIGHT"},"updatedAtEpochMs":2000}"""

        val local =
            PortableSettings(
                entries = listOf(PortableSetting(DisplayProfilesJsonKey, SettingType.STRING, "[$desktopProfile]")),
            )
        val remote =
            MulicSettingsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 3_000L,
                deviceId = "android-1",
                entries =
                    mapOf(
                        DisplayProfilesJsonKey to
                            MulicSyncedSettingEntry(SettingType.STRING, "[$androidProfile]", 3_000L, "android-1"),
                    ),
            )

        val result =
            MulicSettingsSyncMerger.merge(
                local = local,
                localTimestamps = mapOf(DisplayProfilesJsonKey to 2_000L),
                localDeviceId = "desktop-1",
                remote = remote,
            )

        assertTrue(result.needsUpload)
        assertEquals(1, result.toApplyLocally.size)
        val mergedJson = result.mergedEntries[DisplayProfilesJsonKey]!!.value
        assertEquals(listOf("profile-a", "profile-b"), profileIds(mergedJson))
        assertEquals(mergedJson, result.toApplyLocally.single().value)
    }

    @Test
    fun resolvesSameIdDisplayProfileConflictByTimestampAndDeviceId() {
        val localNewerProfile =
            """{"id":"p1","name":"Local Newer","snapshot":{"themeMode":"DARK"},"updatedAtEpochMs":5000}"""
        val remoteOlderProfile =
            """{"id":"p1","name":"Remote Older","snapshot":{"themeMode":"LIGHT"},"updatedAtEpochMs":3000}"""
        val newerWins =
            MulicSettingsSyncMerger.merge(
                local = PortableSettings(entries = listOf(PortableSetting(DisplayProfilesJsonKey, SettingType.STRING, "[$localNewerProfile]"))),
                localTimestamps = mapOf(DisplayProfilesJsonKey to 4_000L),
                localDeviceId = "dev-a",
                remote =
                    MulicSettingsSyncPayload(
                        schemaVersion = 1,
                        updatedAtEpochMs = 6_000L,
                        deviceId = "dev-z",
                        entries =
                            mapOf(
                                DisplayProfilesJsonKey to
                                    MulicSyncedSettingEntry(SettingType.STRING, "[$remoteOlderProfile]", 6_000L, "dev-z"),
                            ),
                    ),
            )
        assertTrue(newerWins.needsUpload)
        assertTrue(newerWins.toApplyLocally.isEmpty())
        assertEquals("Local Newer", profileNameById(newerWins.mergedEntries[DisplayProfilesJsonKey]!!.value, "p1"))

        val localTie =
            """{"id":"p1","name":"Local Tie","snapshot":{"themeMode":"DARK"},"updatedAtEpochMs":5000}"""
        val remoteTie =
            """{"id":"p1","name":"Remote Tie","snapshot":{"themeMode":"LIGHT"},"updatedAtEpochMs":5000}"""
        val remoteEntry =
            MulicSyncedSettingEntry(SettingType.STRING, "[$remoteTie]", 5_000L, "dev-z")
        val localLosesTie =
            MulicSettingsSyncMerger.merge(
                local = PortableSettings(entries = listOf(PortableSetting(DisplayProfilesJsonKey, SettingType.STRING, "[$localTie]"))),
                localTimestamps = mapOf(DisplayProfilesJsonKey to 5_000L),
                localDeviceId = "dev-a",
                remote = MulicSettingsSyncPayload(1, 5_000L, "dev-z", mapOf(DisplayProfilesJsonKey to remoteEntry)),
            )
        assertFalse(localLosesTie.needsUpload)
        assertEquals("Remote Tie", profileNameById(localLosesTie.toApplyLocally.single().value, "p1"))

        val localWinsTie =
            MulicSettingsSyncMerger.merge(
                local = PortableSettings(entries = listOf(PortableSetting(DisplayProfilesJsonKey, SettingType.STRING, "[$localTie]"))),
                localTimestamps = mapOf(DisplayProfilesJsonKey to 5_000L),
                localDeviceId = "dev-zz",
                remote = MulicSettingsSyncPayload(1, 5_000L, "dev-z", mapOf(DisplayProfilesJsonKey to remoteEntry)),
            )
        assertTrue(localWinsTie.needsUpload)
        assertTrue(localWinsTie.toApplyLocally.isEmpty())
        assertEquals("Local Tie", profileNameById(localWinsTie.mergedEntries[DisplayProfilesJsonKey]!!.value, "p1"))
    }

    @Test
    fun foldMergesDuplicateRemoteSettingsPayloadsOldestToNewest() {
        assertNull(MulicSettingsSyncMerger.mergeRemotePayloads(emptyList()))

        val profileA = """{"id":"a","name":"A","snapshot":{},"updatedAtEpochMs":1000}"""
        val profileB = """{"id":"b","name":"B","snapshot":{},"updatedAtEpochMs":2000}"""
        val older =
            MulicSettingsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 2_000L,
                deviceId = "android-1",
                entries =
                    mapOf(
                        "themeMode" to MulicSyncedSettingEntry(SettingType.INT, "1", 1_000L, "android-1"),
                        "slimNavBar" to MulicSyncedSettingEntry(SettingType.BOOLEAN, "true", 2_000L, "android-1"),
                        DisplayProfilesJsonKey to MulicSyncedSettingEntry(SettingType.STRING, "[$profileA]", 1_000L, "android-1"),
                    ),
            )
        val newer =
            MulicSettingsSyncPayload(
                schemaVersion = 1,
                updatedAtEpochMs = 3_000L,
                deviceId = "desktop-1",
                entries =
                    mapOf(
                        "themeMode" to MulicSyncedSettingEntry(SettingType.INT, "2", 3_000L, "desktop-1"),
                        "slimNavBar" to MulicSyncedSettingEntry(SettingType.BOOLEAN, "false", 1_500L, "desktop-1"),
                        DisplayProfilesJsonKey to MulicSyncedSettingEntry(SettingType.STRING, "[$profileB]", 2_000L, "desktop-1"),
                    ),
            )

        val merged = MulicSettingsSyncMerger.mergeRemotePayloads(listOf(older, newer))!!
        assertEquals("2", merged.entries["themeMode"]?.value)
        assertEquals("desktop-1", merged.entries["themeMode"]?.updatedByDeviceId)
        assertEquals("true", merged.entries["slimNavBar"]?.value)
        assertEquals("android-1", merged.entries["slimNavBar"]?.updatedByDeviceId)
        assertEquals(listOf("b", "a"), profileIds(merged.entries[DisplayProfilesJsonKey]!!.value))
    }

    @Test
    fun preservesUnknownDisplayProfileFieldsAndGuardsMalformedJson() {
        val futureRemote =
            """[{"id":"future-1","name":"Future","snapshot":{"themeMode":"DARK"},"updatedAtEpochMs":4000,"futureField":"keep"}]"""
        val validLocal =
            """[{"id":"local-1","name":"Local","snapshot":{"themeMode":"LIGHT"},"updatedAtEpochMs":1000}]"""
        val forwardCompat =
            MulicSettingsSyncMerger.merge(
                local = PortableSettings(entries = listOf(PortableSetting(DisplayProfilesJsonKey, SettingType.STRING, validLocal))),
                localTimestamps = mapOf(DisplayProfilesJsonKey to 1_000L),
                localDeviceId = "dev-a",
                remote =
                    MulicSettingsSyncPayload(
                        schemaVersion = 1,
                        updatedAtEpochMs = 4_000L,
                        deviceId = "dev-b",
                        entries =
                            mapOf(
                                DisplayProfilesJsonKey to
                                    MulicSyncedSettingEntry(SettingType.STRING, futureRemote, 4_000L, "dev-b"),
                            ),
                    ),
            )
        val mergedFuture =
            Json
                .parseToJsonElement(forwardCompat.mergedEntries[DisplayProfilesJsonKey]!!.value)
                .jsonArray
                .first { it.jsonObject["id"]!!.jsonPrimitive.content == "future-1" }
                .jsonObject
        assertEquals("keep", mergedFuture["futureField"]?.jsonPrimitive?.content)

        assertFalse(MulicSettingsSyncMerger.isValidDisplayProfilesCatalog("not-json"))
        assertFalse(MulicSettingsSyncMerger.isValidDisplayProfilesCatalog("{}"))
        assertFalse(MulicSettingsSyncMerger.isValidDisplayProfilesCatalog("""[{"id":"missing-snapshot"}]"""))
        assertFalse(MulicSettingsSyncMerger.isValidDisplayProfilesCatalog("""[{"id":"","name":"Blank","snapshot":{}}]"""))
        assertTrue(MulicSettingsSyncMerger.isValidDisplayProfilesCatalog("[]"))
        assertTrue(MulicSettingsSyncMerger.isValidDisplayProfilesCatalog(futureRemote))

        val malformedRemote = """{"broken":true}"""
        val guarded =
            MulicSettingsSyncMerger.merge(
                local = PortableSettings(entries = listOf(PortableSetting(DisplayProfilesJsonKey, SettingType.STRING, validLocal))),
                localTimestamps = mapOf(DisplayProfilesJsonKey to 2_000L),
                localDeviceId = "dev-a",
                remote =
                    MulicSettingsSyncPayload(
                        schemaVersion = 1,
                        updatedAtEpochMs = 5_000L,
                        deviceId = "dev-b",
                        entries =
                            mapOf(
                                DisplayProfilesJsonKey to
                                    MulicSyncedSettingEntry(SettingType.STRING, malformedRemote, 5_000L, "dev-b"),
                            ),
                    ),
            )
        assertTrue(guarded.toApplyLocally.isEmpty())
        assertFalse(guarded.needsUpload)
        assertEquals(malformedRemote, guarded.mergedEntries[DisplayProfilesJsonKey]?.value)

        val recoverLocal =
            MulicSettingsSyncMerger.merge(
                local = PortableSettings(entries = listOf(PortableSetting(DisplayProfilesJsonKey, SettingType.STRING, "corrupt"))),
                localTimestamps = mapOf(DisplayProfilesJsonKey to 2_000L),
                localDeviceId = "dev-a",
                remote =
                    MulicSettingsSyncPayload(
                        schemaVersion = 1,
                        updatedAtEpochMs = 5_000L,
                        deviceId = "dev-b",
                        entries =
                            mapOf(
                                DisplayProfilesJsonKey to
                                    MulicSyncedSettingEntry(SettingType.STRING, futureRemote, 5_000L, "dev-b"),
                            ),
                    ),
            )
        assertEquals(futureRemote, recoverLocal.toApplyLocally.single().value)
        assertFalse(recoverLocal.needsUpload)
    }

    @Test
    fun settingEditedDuringSyncWinsTheNextSync() {
        val before = mapOf("themeMode" to 1_000L, "slimNavBar" to 1_000L)
        val afterEdit = mapOf("themeMode" to 2_000L, "slimNavBar" to 1_000L, "crossfade" to 2_000L)

        val edited = afterEdit.settingsEditedSince(before)

        assertEquals(mapOf("themeMode" to 2_000L, "crossfade" to 2_000L), edited)
        val next =
            MulicSettingsSyncMerger.merge(
                local = PortableSettings(entries = listOf(PortableSetting("themeMode", SettingType.INT, "2"))),
                localTimestamps = before + edited,
                localDeviceId = "dev-a",
                remote = remoteSetting("themeMode", SettingType.INT, "0", 1_000L),
            )
        assertEquals("2", next.mergedEntries["themeMode"]?.value)
        assertTrue(next.toApplyLocally.isEmpty())
        assertTrue(next.needsUpload)
    }

    @Test
    fun settingThatCannotBeAppliedHereIsNotUploadedBack() {
        val local = PortableSettings(entries = listOf(PortableSetting("appFont", SettingType.STRING, "SYSTEM")))
        val remote = remoteSetting("appFont", SettingType.STRING, "OTHER", 5_000L)
        val localTimestamps = mapOf("appFont" to 1_000L)

        fun sync(timestamps: Map<String, Long>) =
            MulicSettingsSyncMerger
                .merge(local = local, localTimestamps = timestamps, localDeviceId = "dev-z", remote = remote)
                .withoutApplying(setOf("appFont"), timestamps)

        val first = sync(localTimestamps)
        val second = sync(first.mergedTimestamps)

        assertTrue(first.toApplyLocally.isEmpty())
        assertEquals(localTimestamps, first.mergedTimestamps)
        assertEquals("OTHER", second.mergedEntries["appFont"]?.value)
        assertFalse(second.needsUpload)
    }

    private fun remoteSetting(
        key: String,
        type: SettingType,
        value: String,
        updatedAtEpochMs: Long,
    ) = MulicSettingsSyncPayload(
        updatedAtEpochMs = updatedAtEpochMs,
        deviceId = "dev-b",
        entries = mapOf(key to MulicSyncedSettingEntry(type, value, updatedAtEpochMs, "dev-b")),
    )

    @Test
    fun syncExcludedKeysIncludesPlatformSpecificKeys() {
        assertTrue("launchAtStartup" in Settings.syncExcludedKeys)
        assertTrue("launchMinimizedToTray" in Settings.syncExcludedKeys)
        assertTrue(ExtendedWideWidgetControlsKey in Settings.syncExcludedKeys)
    }
}
