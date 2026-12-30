package com.metrolist.android.mulic

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.mulic_download_lyrics
import com.metrolist.shared.generated.resources.mulic_downloading_lyrics
import com.metrolist.shared.generated.resources.mulic_lyrics_already_cached
import com.metrolist.shared.generated.resources.mulic_lyrics_download_failed
import com.metrolist.shared.generated.resources.mulic_lyrics_downloaded_count
import com.metrolist.shared.generated.resources.mulic_lyrics_offline_blocked
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isPodcast
import com.metrolist.shared.mulic.MulicLyricsDownloadResult
import com.metrolist.shared.mulic.MulicLyricsDownloader
import com.metrolist.shared.ui.components.PlayerMenuAction
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
fun rememberDownloadSongLyricsAction(
    song: SongItem,
    onDismiss: () -> Unit,
): PlayerMenuAction? {
    if (song.isPodcast) return null
    val context = LocalContext.current.applicationContext
    val appScope: CoroutineScope = koinInject()
    val label = stringResource(Res.string.mulic_download_lyrics)
    return PlayerMenuAction(MetrolistIcons.Outlined.Lyrics, label) {
        onDismiss()
        appScope.launch {
            showToast(context, getString(Res.string.mulic_downloading_lyrics))
            val result = MulicLyricsDownloader.downloadForSongs(listOf(song), forceRefresh = false)
            showResultToast(context, result)
        }
    }
}

@Composable
fun rememberDownloadCollectionLyricsAction(
    loadSongs: suspend () -> List<SongItem>,
    onDismiss: () -> Unit,
): PlayerMenuAction {
    val context = LocalContext.current.applicationContext
    val appScope: CoroutineScope = koinInject()
    val label = stringResource(Res.string.mulic_download_lyrics)
    return PlayerMenuAction(MetrolistIcons.Outlined.Lyrics, label) {
        onDismiss()
        appScope.launch {
            showToast(context, getString(Res.string.mulic_downloading_lyrics))
            val songs =
                try {
                    loadSongs()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            if (songs.isEmpty()) {
                showToast(context, getString(Res.string.mulic_lyrics_download_failed))
                return@launch
            }
            val result = MulicLyricsDownloader.downloadForSongs(songs, forceRefresh = false)
            showResultToast(context, result)
        }
    }
}

private suspend fun showResultToast(
    context: Context,
    result: MulicLyricsDownloadResult,
) {
    val message =
        when {
            result.blockedOffline && result.saved == 0 -> getString(Res.string.mulic_lyrics_offline_blocked)
            result.saved > 0 -> getString(Res.string.mulic_lyrics_downloaded_count, result.saved)
            result.skipped > 0 && result.failed == 0 -> getString(Res.string.mulic_lyrics_already_cached)
            else -> getString(Res.string.mulic_lyrics_download_failed)
        }
    showToast(context, message)
}

private suspend fun showToast(
    context: Context,
    message: String,
) {
    withContext(Dispatchers.Main) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
