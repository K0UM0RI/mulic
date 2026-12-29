package com.metrolist.desktop.mulic

import com.metrolist.desktop.utils.AppLogger
import com.metrolist.shared.mulic.MulicFeatures
import com.metrolist.shared.playback.MulicOfflineHistoryBridge
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object MulicDesktopOfflineHistorySync {
    private const val RETRY_INTERVAL_MS = 15L * 60L * 1000L
    private val mutex = Mutex()

    @Volatile
    private var started = false

    fun start(scope: CoroutineScope) {
        if (!MulicFeatures.OFFLINE_YOUTUBE_HISTORY_SYNC || started) return
        started = true
        scope.launch(Dispatchers.IO) {
            combine(PlaybackNetworkStateStore.state, MulicOfflineHistoryBridge.changes) { network, _ ->
                network.connected
            }.collect { connected ->
                if (connected && MulicOfflineHistoryBridge.pendingCount() > 0) {
                    drain()
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(RETRY_INTERVAL_MS)
                if (PlaybackNetworkStateStore.current.connected && MulicOfflineHistoryBridge.pendingCount() > 0) {
                    drain()
                }
            }
        }
    }

    private suspend fun drain() {
        mutex.withLock {
            try {
                MulicOfflineHistoryBridge.drainPendingNow(GlobalYouTubeRepository.instance)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.warning("MulicOfflineHistory", "Failed to replay offline history", error)
            }
        }
    }
}
