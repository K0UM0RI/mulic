package com.metrolist.shared.mulic

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.mulic_home_customize
import com.metrolist.shared.generated.resources.mulic_home_customize_reset_sections
import com.metrolist.shared.generated.resources.mulic_home_customize_sections
import com.metrolist.shared.generated.resources.mulic_home_customize_tabs
import com.metrolist.shared.generated.resources.mulic_home_tab_artists
import com.metrolist.shared.generated.resources.mulic_home_tab_discover
import com.metrolist.shared.generated.resources.mulic_home_tab_speed_dial
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.ContentMaxWidth
import com.metrolist.shared.ui.screens.HomeShelf
import com.metrolist.shared.ui.screens.HomeShelfStyle
import org.jetbrains.compose.resources.stringResource

enum class MulicHomeTab {
    SPEED_DIAL,
    DISCOVER,
    ARTISTS_SIMILAR,
}

fun parseHiddenHomeTabs(raw: String): Set<MulicHomeTab> =
    raw
        .split(',')
        .mapNotNull { token -> MulicHomeTab.entries.firstOrNull { it.name == token.trim() } }
        .toSet()

fun visibleHomeTabs(raw: String): List<MulicHomeTab> {
    val hidden = parseHiddenHomeTabs(raw)
    val visible = MulicHomeTab.entries.filterNot { it in hidden }
    return visible.ifEmpty { listOf(MulicHomeTab.SPEED_DIAL) }
}

fun toggleHomeTabVisibility(
    tab: MulicHomeTab,
    visible: Boolean,
) {
    val currentHidden = parseHiddenHomeTabs(Settings.shared.hiddenHomeTabs).toMutableSet()
    if (visible) {
        currentHidden.remove(tab)
    } else {
        // Always keep at least one tab visible so Home cannot become empty.
        val remaining = MulicHomeTab.entries.count { it !in currentHidden && it != tab }
        if (remaining > 0) {
            currentHidden.add(tab)
        }
    }
    Settings.shared.hiddenHomeTabs = currentHidden.joinToString(",") { it.name }
}

fun classifyShelfTab(shelf: HomeShelf): MulicHomeTab =
    when {
        shelf.style == HomeShelfStyle.SPEED_DIAL -> MulicHomeTab.SPEED_DIAL
        shelf.style == HomeShelfStyle.SIMILAR_TO -> MulicHomeTab.ARTISTS_SIMILAR
        shelf.headerArtistId != null -> MulicHomeTab.ARTISTS_SIMILAR
        shelf.items.isNotEmpty() && shelf.items.count { it is ArtistItem } * 2 >= shelf.items.size -> MulicHomeTab.ARTISTS_SIMILAR
        else -> MulicHomeTab.DISCOVER
    }

fun filterShelvesForHomeTab(
    shelves: List<HomeShelf>,
    activeTab: MulicHomeTab,
    chipSelected: Boolean,
): List<HomeShelf> =
    if (chipSelected) {
        shelves
    } else {
        shelves.filter { classifyShelfTab(it) == activeTab }
    }

@Composable
fun MulicHomeTab.label(): String =
    when (this) {
        MulicHomeTab.SPEED_DIAL -> stringResource(Res.string.mulic_home_tab_speed_dial)
        MulicHomeTab.DISCOVER -> stringResource(Res.string.mulic_home_tab_discover)
        MulicHomeTab.ARTISTS_SIMILAR -> stringResource(Res.string.mulic_home_tab_artists)
    }

@Composable
fun MulicHomeTabBar(
    visibleTabs: List<MulicHomeTab>,
    activeTab: MulicHomeTab,
    onSelectTab: (MulicHomeTab) -> Unit,
    onCustomizeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(
            modifier =
                Modifier
                    .widthIn(max = ContentMaxWidth)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                visibleTabs.forEach { tab ->
                    FilterChip(
                        selected = tab == activeTab,
                        onClick = { onSelectTab(tab) },
                        label = { Text(tab.label()) },
                    )
                }
            }
            IconButton(onClick = onCustomizeClick) {
                Icon(
                    imageVector = MetrolistIcons.Outlined.Tune,
                    contentDescription = stringResource(Res.string.mulic_home_customize),
                )
            }
        }
    }
}

@Composable
fun MulicHomeCustomizeDialog(
    shelves: List<HomeShelf>,
    hiddenTabsRaw: String,
    onDismiss: () -> Unit,
) {
    val hiddenTabs = parseHiddenHomeTabs(hiddenTabsRaw)
    val visibleCount = MulicHomeTab.entries.count { it !in hiddenTabs }
    val hiddenSections = Settings.shared.sectionVisibility.filterValues { !it }
    val distinctShelves = shelves.distinctBy { it.visibilityKey }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.mulic_home_customize)) },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(Res.string.mulic_home_customize_tabs),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                MulicHomeTab.entries.forEach { tab ->
                    val isVisible = tab !in hiddenTabs
                    val canDisable = !isVisible || visibleCount > 1
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = tab.label(),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = isVisible,
                            enabled = canDisable,
                            onCheckedChange = { checked -> toggleHomeTabVisibility(tab, checked) },
                        )
                    }
                }

                if (distinctShelves.isNotEmpty() || hiddenSections.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(Res.string.mulic_home_customize_sections),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        if (hiddenSections.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    hiddenSections.keys.forEach { key ->
                                        Settings.shared.toggleHomeSectionVisibility(key, true)
                                    }
                                },
                            ) {
                                Text(stringResource(Res.string.mulic_home_customize_reset_sections))
                            }
                        }
                    }

                    distinctShelves.forEach { shelf ->
                        val shown =
                            Settings.shared.shouldShowHomeSection(
                                sectionKey = shelf.visibilityKey,
                                legacyTitle = shelf.title,
                                legacyKey = shelf.legacyVisibilityKey,
                            )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = shelf.title.ifBlank { shelf.visibilityKey },
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = shown,
                                onCheckedChange = { checked ->
                                    Settings.shared.toggleHomeSectionVisibility(shelf.visibilityKey, checked)
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.close))
            }
        },
    )
}
