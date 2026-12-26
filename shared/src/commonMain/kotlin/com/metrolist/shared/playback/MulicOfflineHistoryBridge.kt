package com.metrolist.shared.playback

import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.auth.isDelegatedSessionLookupPending
import com.metrolist.shared.auth.requestDelegatedSessionResolution
import com.metrolist.shared.mulic.MulicFeatures
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Clock

/**
 * Bridge exposing upstream's internal [PendingYouTubePlaybackReportStore] to Mulic's
 * WorkManager background sync worker and settings UI without modifying upstream reporter files.
 */
object MulicOfflineHistoryBridge {
    val changes: StateFlow<Long>
        get() = PendingYouTubePlaybackReportStore.changes

    fun pendingCount(): Int = PendingYouTubePlaybackReportStore.all().count { it.pings.isNotEmpty() }

    /**
     * Replays queued offline YouTube playback and watchtime pings politely when online.
     * Returns the number of reports fully flushed during this run.
     */
    suspend fun drainPendingNow(
        repository: YouTubeRepository,
        throttleMs: Long = 2_000L,
        maxReportsPerRun: Int = 50,
    ): Int {
        if (!MulicFeatures.OFFLINE_YOUTUBE_HISTORY_SYNC) return 0
        if (!PlaybackNetworkStateStore.current.connected) return 0
        if (!Settings.shared.queueYouTubeHistoryWhenOffline || !repository.isPlaybackReportingEnabled()) return 0
        if (isDelegatedSessionLookupPending()) {
            requestDelegatedSessionResolution()
            return 0
        }
        val accountKey = repository.playbackReportingAccountKey() ?: return 0
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val candidates =
            PendingYouTubePlaybackReportStore
                .all()
                .filter { it.accountKey == accountKey && it.pings.isNotEmpty() && it.nextAttemptAtMs <= nowMs }
                .take(maxReportsPerRun)

        var flushedReports = 0
        for ((index, report) in candidates.withIndex()) {
            if (!PlaybackNetworkStateStore.current.connected) break
            val playbackSession = repository.playbackTrackingSession()
            if (repository.playbackReportingAccountKey() != accountKey) break

            val tracking =
                try {
                    repository.getPlaybackTracking(
                        videoId = report.videoId,
                        clientPlaybackNonce = report.clientPlaybackNonce,
                        playbackSession = playbackSession,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }

            val playbackUrl = tracking?.playbackUrl
            if (tracking == null || playbackUrl == null) {
                PendingYouTubePlaybackReportStore.markRetry(report.id, Clock.System.now().toEpochMilliseconds())
                continue
            }

            var opened = report.pings.none { it is PendingYouTubePlaybackPing.Start }
            var reportComplete = true
            for (ping in report.pings) {
                val success =
                    try {
                        when (ping) {
                            is PendingYouTubePlaybackPing.Start -> {
                                repository.registerPlayback(
                                    playbackTrackingUrl = playbackUrl,
                                    clientPlaybackNonce = tracking.clientPlaybackNonce,
                                    currentMediaTime = WatchTimeSegments.formatSeconds(ping.currentMediaTimeMs),
                                    format = report.format,
                                    playbackSession = playbackSession,
                                )
                            }

                            is PendingYouTubePlaybackPing.Watchtime -> {
                                val watchtimeUrl = tracking.watchtimeUrl
                                opened && watchtimeUrl != null &&
                                    repository.registerWatchtime(
                                        watchtimeTrackingUrl = watchtimeUrl,
                                        clientPlaybackNonce = tracking.clientPlaybackNonce,
                                        startTimes = ping.startSeconds,
                                        endTimes = ping.endSeconds,
                                        currentMediaTime = WatchTimeSegments.formatSeconds(ping.currentMediaTimeMs),
                                        realTime = WatchTimeSegments.formatSeconds(ping.realTimeMs),
                                        final = ping.final,
                                        format = report.format,
                                        playbackSession = playbackSession,
                                    )
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }

                if (!success) {
                    PendingYouTubePlaybackReportStore.markRetry(report.id, Clock.System.now().toEpochMilliseconds())
                    reportComplete = false
                    break
                }
                if (ping is PendingYouTubePlaybackPing.Start) opened = true
                PendingYouTubePlaybackReportStore.removePing(report.id, ping, retainEmpty = false)
            }

            if (reportComplete) flushedReports++
            if (throttleMs > 0L && index < candidates.lastIndex) {
                delay(throttleMs)
            }
        }
        return flushedReports
    }
}
