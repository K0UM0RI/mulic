package com.metrolist.shared.mulic

import com.metrolist.shared.model.SongItem
import kotlin.random.Random

/**
 * Unbiased Fisher-Yates shuffle helpers with anti-repeat selection and strict offline filtering.
 * Isolated from upstream Metrolist playback files to keep future upstream merges clean.
 */
object TrueShuffleEngine {
    /** Returns a uniformly permuted copy of [items] using in-place Fisher-Yates shuffling. */
    fun <T> fisherYatesShuffle(
        items: List<T>,
        random: Random = Random.Default,
    ): List<T> {
        if (items.size <= 1) return items.toList()
        val result = items.toMutableList()
        for (i in result.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = result[i]
            result[i] = result[j]
            result[j] = tmp
        }
        return result
    }

    /**
     * Shuffles [items] with Fisher-Yates and avoids placing [avoidFirstKey] at index 0
     * whenever at least one alternative key exists in [items].
     */
    fun <T> shuffleAvoidingFirst(
        items: List<T>,
        avoidFirstKey: String?,
        keyOf: (T) -> String,
        random: Random = Random.Default,
    ): List<T> {
        val result = fisherYatesShuffle(items, random).toMutableList()
        if (result.size >= 2 && avoidFirstKey != null && keyOf(result[0]) == avoidFirstKey) {
            val candidates = (1..result.lastIndex).filter { keyOf(result[it]) != avoidFirstKey }
            if (candidates.isNotEmpty()) {
                val swapIndex = candidates[random.nextInt(candidates.size)]
                val tmp = result[0]
                result[0] = result[swapIndex]
                result[swapIndex] = tmp
            }
        }
        return result
    }

    /** Picks a random start index in [songs], avoiding [avoidSongId] when alternatives exist. */
    fun pickStartIndex(
        songs: List<SongItem>,
        avoidSongId: String?,
        random: Random = Random.Default,
    ): Int {
        if (songs.isEmpty()) return -1
        if (songs.size == 1) return 0
        if (avoidSongId != null) {
            val candidates = songs.indices.filter { songs[it].id != avoidSongId }
            if (candidates.isNotEmpty()) {
                return candidates[random.nextInt(candidates.size)]
            }
        }
        return random.nextInt(songs.size)
    }

    /** Filters [songs] strictly to tracks playable offline (downloaded/cached IDs or local tracks). */
    fun filterOfflinePlayable(
        songs: List<SongItem>,
        availableSongIds: Set<String>,
    ): List<SongItem> =
        songs.filter { song ->
            song.isLocal || song.id.startsWith("local_") || song.id in availableSongIds
        }
}
