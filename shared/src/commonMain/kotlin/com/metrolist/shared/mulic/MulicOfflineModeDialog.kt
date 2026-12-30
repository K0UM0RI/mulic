@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.mulic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.offline_mode
import com.metrolist.shared.generated.resources.offline_mode_desc
import com.metrolist.shared.generated.resources.offline_mode_no_internet
import com.metrolist.shared.generated.resources.offline_mode_no_internet_desc
import com.metrolist.shared.generated.resources.offline_mode_off
import com.metrolist.shared.generated.resources.offline_mode_wifi_only
import com.metrolist.shared.generated.resources.offline_mode_wifi_only_desc
import com.metrolist.shared.settings.OfflineMode
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.utils.verticalScrollWithDrag
import com.metrolist.shared.utils.isDesktop
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private fun OfflineMode.mulicLabel(): StringResource =
    when (this) {
        OfflineMode.OFF -> Res.string.offline_mode_off
        OfflineMode.WIFI_ONLY -> Res.string.offline_mode_wifi_only
        OfflineMode.NO_INTERNET -> Res.string.offline_mode_no_internet
    }

private fun OfflineMode.mulicDescription(): StringResource =
    when (this) {
        OfflineMode.OFF -> Res.string.offline_mode_desc
        OfflineMode.WIFI_ONLY -> Res.string.offline_mode_wifi_only_desc
        OfflineMode.NO_INTERNET -> Res.string.offline_mode_no_internet_desc
    }

@Composable
fun MulicOfflineModeDialog(onDismiss: () -> Unit) {
    val settings = Settings.shared
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.offline_mode)) },
        text = {
            Column(
                Modifier.verticalScrollWithDrag(rememberScrollState()).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OfflineMode.entries
                    // Desktop networks are never reported as metered mobile data.
                    .filterNot { isDesktop && it == OfflineMode.WIFI_ONLY }
                    .forEach { mode ->
                        val selected = settings.offlineMode == mode
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .selectable(
                                        selected = selected,
                                        role = Role.RadioButton,
                                        onClick = {
                                            settings.offlineMode = mode
                                            PlaybackNetworkStateStore.setOfflineMode(mode)
                                            onDismiss()
                                        },
                                    ).padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(mode.mulicLabel()),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = stringResource(mode.mulicDescription()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.close))
            }
        },
    )
}
