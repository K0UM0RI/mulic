package com.metrolist.desktop.mulic

import androidx.compose.runtime.Composable
import com.metrolist.desktop.state.app.AppState
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.mulic_download_lyrics
import com.metrolist.shared.generated.resources.mulic_downloading_lyrics
import com.metrolist.shared.generated.resources.mulic_lyrics_already_cached
import com.metrolist.shared.generated.resources.mulic_lyrics_download_failed
import com.metrolist.shared.generated.resources.mulic_lyrics_downloaded_count
import com.metrolist.shared.generated.resources.mulic_lyrics_offline_blocked
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.mulic.MulicLyricsDownloadResult
import com.metrolist.shared.mulic.MulicLyricsDownloader
import com.metrolist.shared.ui.components.PlayerMenuAction
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
fun rememberDesktopDownloadLyricsAction(
    onRun: ((List<SongItem>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
): PlayerMenuAction {
    val label = stringResource(Res.string.mulic_download_lyrics)
    return PlayerMenuAction(MetrolistIcons.Outlined.Lyrics, label) {
        onDismiss()
        onRun { songs ->
            AppState.scope.launch {
                AppState.snackbarHostState.showSnackbar(getString(Res.string.mulic_downloading_lyrics))
                val result = MulicLyricsDownloader.downloadForSongs(songs, forceRefresh = false)
                AppState.snackbarHostState.showSnackbar(formatResult(result))
            }
        }
    }
}

private suspend fun formatResult(result: MulicLyricsDownloadResult): String =
    when {
        result.blockedOffline && result.saved == 0 -> getString(Res.string.mulic_lyrics_offline_blocked)
        result.saved > 0 -> getString(Res.string.mulic_lyrics_downloaded_count, result.saved)
        result.skipped > 0 && result.failed == 0 -> getString(Res.string.mulic_lyrics_already_cached)
        else -> getString(Res.string.mulic_lyrics_download_failed)
    }
