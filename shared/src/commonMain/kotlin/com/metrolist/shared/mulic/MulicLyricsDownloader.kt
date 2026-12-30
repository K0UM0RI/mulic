package com.metrolist.shared.mulic

import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.LyricsEntity
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isPodcast
import com.metrolist.shared.repository.LyricsRepository
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.koin.mp.KoinPlatform

data class MulicLyricsDownloadResult(
    val saved: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val blockedOffline: Boolean = false,
)

/**
 * Targeted on-demand lyrics downloader for a single song, playlist, or album.
 * Fetched lyrics are cached in Room via [LyricsRepository] so they remain available offline.
 */
object MulicLyricsDownloader {
    private const val MAX_CONCURRENT_FETCHES = 3

    suspend fun downloadForSongs(
        songs: List<SongItem>,
        forceRefresh: Boolean = false,
    ): MulicLyricsDownloadResult =
        withContext(Dispatchers.IO) {
            if (PlaybackNetworkStateStore.blocked.value) {
                return@withContext MulicLyricsDownloadResult(blockedOffline = true)
            }
            val koin = KoinPlatform.getKoinOrNull() ?: return@withContext MulicLyricsDownloadResult(failed = songs.size)
            val lyricsRepo = koin.getOrNull<LyricsRepository>() ?: return@withContext MulicLyricsDownloadResult(failed = songs.size)
            val database = koin.getOrNull<MusicDatabase>()
            val uniqueSongs = songs.filterNot { it.isPodcast }.distinctBy { it.id }
            if (uniqueSongs.isEmpty()) return@withContext MulicLyricsDownloadResult()

            val semaphore = Semaphore(MAX_CONCURRENT_FETCHES)
            val outcomes =
                coroutineScope {
                    uniqueSongs
                        .map { song ->
                            async {
                                semaphore.withPermit {
                                    if (PlaybackNetworkStateStore.blocked.value) return@withPermit Outcome.BLOCKED
                                    if (!forceRefresh && database != null) {
                                        val cached = database.dao().cachedLyrics(song.id)
                                        if (cached != null &&
                                            cached.provider != LyricsEntity.LYRICS_NOT_FOUND &&
                                            cached.lyrics.isNotBlank()
                                        ) {
                                            return@withPermit Outcome.SKIPPED
                                        }
                                    }
                                    try {
                                        val artist = song.artists.joinToString(", ") { it.name }
                                        val result =
                                            lyricsRepo.getLyrics(
                                                videoId = song.id,
                                                title = song.title,
                                                artist = artist,
                                                duration = song.duration?.toLong(),
                                                album = song.album?.name,
                                                preferredProviders = Settings.shared.lyricsFetchProviders,
                                                skipCache = forceRefresh,
                                            )
                                        if (result != null && result.lyrics.isNotBlank()) Outcome.SAVED else Outcome.FAILED
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        Outcome.FAILED
                                    }
                                }
                            }
                        }.awaitAll()
                }
            MulicLyricsDownloadResult(
                saved = outcomes.count { it == Outcome.SAVED },
                skipped = outcomes.count { it == Outcome.SKIPPED },
                failed = outcomes.count { it == Outcome.FAILED },
                blockedOffline = outcomes.any { it == Outcome.BLOCKED },
            )
        }

    private enum class Outcome { SAVED, SKIPPED, FAILED, BLOCKED }
}
