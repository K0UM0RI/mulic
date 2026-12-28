package com.metrolist.shared.mulic

import com.metrolist.shared.playback.MulicOfflineHistoryBridge
import com.metrolist.shared.playback.YouTubePlaybackReporter
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * Stops [YouTubePlaybackReporter] and [MulicOfflineHistoryBridge] from replaying the same queued report at once.
 * Each owner holds at most one report, so claiming the next one releases the previous one.
 */
internal object MulicPendingReplayClaims {
    private val lock = SynchronizedObject()
    private val reportIds = mutableMapOf<Any, String>()

    fun claim(
        owner: Any,
        reportId: String,
    ): Boolean =
        synchronized(lock) {
            reportIds.remove(owner)
            if (reportId in reportIds.values) return@synchronized false
            reportIds[owner] = reportId
            true
        }

    fun release(owner: Any) {
        synchronized(lock) { reportIds.remove(owner) }
    }
}
