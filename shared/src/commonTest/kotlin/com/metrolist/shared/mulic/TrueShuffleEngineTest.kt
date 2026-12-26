package com.metrolist.shared.mulic

import com.metrolist.shared.model.SongItem
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TrueShuffleEngineTest {
    private fun song(
        id: String,
        isLocal: Boolean = false,
    ): SongItem =
        SongItem(
            id = id,
            title = "Track $id",
            thumbnail = null,
            artists = emptyList(),
            album = null,
            isLocal = isLocal,
        )

    @Test
    fun fisherYatesShufflePreservesAllTracksInLargePlaylist() {
        val original = (0 until 1200).map { song("s$it") }
        val shuffled = TrueShuffleEngine.fisherYatesShuffle(original, Random(42))

        assertEquals(original.size, shuffled.size)
        assertEquals(
            original.groupingBy { it.id }.eachCount(),
            shuffled.groupingBy { it.id }.eachCount(),
        )
        assertNotEquals(original.map { it.id }, shuffled.map { it.id })
        // Tail tracks from a large playlist should genuinely appear near the front.
        assertTrue(shuffled.take(50).any { it.id.removePrefix("s").toInt() >= 600 })
    }

    @Test
    fun fisherYatesShuffleHandlesEmptyAndSingleItem() {
        assertEquals(emptyList(), TrueShuffleEngine.fisherYatesShuffle(emptyList<SongItem>(), Random(1)))
        val single = listOf(song("only"))
        assertEquals(single, TrueShuffleEngine.fisherYatesShuffle(single, Random(1)))
    }

    @Test
    fun shuffleAvoidingFirstNeverRepeatsCurrentSongWhenAlternativesExist() {
        val items = listOf(song("a"), song("b"), song("c"))
        repeat(100) { seed ->
            val shuffled =
                TrueShuffleEngine.shuffleAvoidingFirst(
                    items = items,
                    avoidFirstKey = "a",
                    keyOf = { it.id },
                    random = Random(seed),
                )
            assertEquals(items.size, shuffled.size)
            assertNotEquals("a", shuffled.first().id)
            assertEquals(items.map { it.id }.toSet(), shuffled.map { it.id }.toSet())
        }

        val duplicates = listOf(song("a"), song("a"))
        val unchanged =
            TrueShuffleEngine.shuffleAvoidingFirst(
                items = duplicates,
                avoidFirstKey = "a",
                keyOf = { it.id },
                random = Random(7),
            )
        assertEquals(2, unchanged.size)
    }

    @Test
    fun pickStartIndexAvoidsCurrentSongAcrossLargePlaylist() {
        assertEquals(-1, TrueShuffleEngine.pickStartIndex(emptyList(), "a", Random(1)))
        assertEquals(0, TrueShuffleEngine.pickStartIndex(listOf(song("a")), "a", Random(1)))

        val playlist = (0 until 500).map { song("id_$it") }
        repeat(50) { seed ->
            val index = TrueShuffleEngine.pickStartIndex(playlist, "id_0", Random(seed))
            assertTrue(index in playlist.indices)
            assertNotEquals("id_0", playlist[index].id)
        }
    }

    @Test
    fun filterOfflinePlayableKeepsOnlyDownloadedCachedAndLocalTracks() {
        val playlist =
            listOf(
                song("dl_1"),
                song("stream_only"),
                song("cached_2"),
                song("custom_local", isLocal = true),
                song("local_99"),
            )
        val filtered = TrueShuffleEngine.filterOfflinePlayable(playlist, setOf("dl_1", "cached_2"))
        assertEquals(listOf("dl_1", "cached_2", "custom_local", "local_99"), filtered.map { it.id })
    }
}
