package com.metrolist.shared.ui.settings

import androidx.compose.runtime.Composable
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.mulic_settings_content_filters
import com.metrolist.shared.generated.resources.mulic_settings_content_filters_desc
import com.metrolist.shared.generated.resources.mulic_settings_devices_casting
import com.metrolist.shared.generated.resources.mulic_settings_devices_casting_desc
import com.metrolist.shared.generated.resources.mulic_settings_layout_display
import com.metrolist.shared.generated.resources.mulic_settings_layout_display_desc
import com.metrolist.shared.generated.resources.mulic_settings_lyrics_display
import com.metrolist.shared.generated.resources.mulic_settings_lyrics_display_desc
import com.metrolist.shared.generated.resources.mulic_settings_sound_effects
import com.metrolist.shared.generated.resources.mulic_settings_sound_effects_desc
import com.metrolist.shared.generated.resources.mulic_settings_sources_sharing
import com.metrolist.shared.generated.resources.mulic_settings_sources_sharing_desc
import com.metrolist.shared.generated.resources.queue
import com.metrolist.shared.generated.resources.settings_home_library
import com.metrolist.shared.generated.resources.settings_home_library_description
import com.metrolist.shared.generated.resources.settings_mix_description
import com.metrolist.shared.generated.resources.settings_more_options
import com.metrolist.shared.generated.resources.settings_navigation_gestures
import com.metrolist.shared.generated.resources.settings_navigation_gestures_description
import com.metrolist.shared.generated.resources.settings_queue_description
import com.metrolist.shared.ui.components.mixingTitle
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun organizeSettingsRegistry(
    registry: SettingsUiRegistry,
    includeExtendedSubpages: Boolean = true,
): SettingsUiRegistry {
    val moreSettings = stringResource(Res.string.settings_more_options)
    if (!includeExtendedSubpages) {
        return registry
            .withSubpage(
                SettingsPageId.APPEARANCE,
                SettingsPageId.APPEARANCE_NAVIGATION,
                stringResource(Res.string.settings_navigation_gestures),
                stringResource(Res.string.settings_navigation_gestures_description),
                moreSettings,
                groupIds = setOf("tabs", "gestures", "misc"),
            ).withSubpage(
                SettingsPageId.PLAYER,
                SettingsPageId.PLAYER_QUEUE,
                stringResource(Res.string.queue),
                stringResource(Res.string.settings_queue_description),
                moreSettings,
                groupIds = setOf("queue"),
            ).withSubpage(
                SettingsPageId.PLAYER,
                SettingsPageId.PLAYER_MIX,
                mixingTitle(),
                stringResource(Res.string.settings_mix_description),
                moreSettings,
                groupIds = setOf("mix"),
            ).withSubpage(
                SettingsPageId.CONTENT,
                SettingsPageId.CONTENT_HOME,
                stringResource(Res.string.settings_home_library),
                stringResource(Res.string.settings_home_library_description),
                moreSettings,
                groupIds = setOf("homeSections", "autoPlaylists"),
            )
    }
    return registry
        .withSubpage(
            SettingsPageId.APPEARANCE,
            SettingsPageId.APPEARANCE_LAYOUT,
            stringResource(Res.string.mulic_settings_layout_display),
            stringResource(Res.string.mulic_settings_layout_display_desc),
            moreSettings,
            groupIds = setOf("listAppearance", "libraryGrid", "displayDensity"),
        ).withSubpage(
            SettingsPageId.APPEARANCE,
            SettingsPageId.APPEARANCE_NAVIGATION,
            stringResource(Res.string.settings_navigation_gestures),
            stringResource(Res.string.settings_navigation_gestures_description),
            moreSettings,
            groupIds = setOf("tabs", "gestures", "misc"),
        ).withSubpage(
            SettingsPageId.PLAYER,
            SettingsPageId.PLAYER_SOUND,
            stringResource(Res.string.mulic_settings_sound_effects),
            stringResource(Res.string.mulic_settings_sound_effects_desc),
            moreSettings,
            groupIds = setOf("sound"),
        ).withSubpage(
            SettingsPageId.PLAYER,
            SettingsPageId.PLAYER_QUEUE,
            stringResource(Res.string.queue),
            stringResource(Res.string.settings_queue_description),
            moreSettings,
            groupIds = setOf("queue"),
        ).withSubpage(
            SettingsPageId.PLAYER,
            SettingsPageId.PLAYER_MIX,
            mixingTitle(),
            stringResource(Res.string.settings_mix_description),
            moreSettings,
            groupIds = setOf("mix"),
        ).withSubpage(
            SettingsPageId.PLAYER,
            SettingsPageId.PLAYER_DEVICES,
            stringResource(Res.string.mulic_settings_devices_casting),
            stringResource(Res.string.mulic_settings_devices_casting_desc),
            moreSettings,
            groupIds = setOf("cast", "device"),
        ).withSubpage(
            SettingsPageId.CONTENT,
            SettingsPageId.CONTENT_FILTERS,
            stringResource(Res.string.mulic_settings_content_filters),
            stringResource(Res.string.mulic_settings_content_filters_desc),
            moreSettings,
            groupIds = setOf("filtering"),
        ).withSubpage(
            SettingsPageId.CONTENT,
            SettingsPageId.CONTENT_HOME,
            stringResource(Res.string.settings_home_library),
            stringResource(Res.string.settings_home_library_description),
            moreSettings,
            groupIds = setOf("homeSections", "autoPlaylists"),
        ).withSubpage(
            SettingsPageId.CONTENT,
            SettingsPageId.CONTENT_SOURCES,
            stringResource(Res.string.mulic_settings_sources_sharing),
            stringResource(Res.string.mulic_settings_sources_sharing_desc),
            moreSettings,
            groupIds = setOf("artistSources", "sharing"),
        ).withSubpage(
            SettingsPageId.LYRICS,
            SettingsPageId.LYRICS_DISPLAY,
            stringResource(Res.string.mulic_settings_lyrics_display),
            stringResource(Res.string.mulic_settings_lyrics_display_desc),
            moreSettings,
            groupIds = setOf("display", "accessibility", "lyricsAdvanced"),
        )
}

internal fun SettingsUiRegistry.withSubpage(
    parentId: SettingsPageId,
    id: SettingsPageId,
    title: String,
    subtitle: String,
    navigationGroupTitle: String,
    groupIds: Set<String> = emptySet(),
    itemIds: Set<String> = emptySet(),
): SettingsUiRegistry {
    val parent = get(parentId) ?: return this
    val moved = mutableListOf<SettingsGroupRegistration>()
    val remaining = mutableListOf<SettingsGroupRegistration>()
    parent.groups.forEach { group ->
        val (selected, retained) = group.items.partition { group.id in groupIds || it.id in itemIds }
        if (selected.isNotEmpty()) moved += group.copy(items = selected)
        if (retained.isNotEmpty()) remaining += group.copy(items = retained)
    }
    if (moved.isEmpty()) return this
    require(get(id) == null) { "Settings page already registered: $id" }
    val navigation =
        SettingsItemRegistration(
            id = "subpage:$id",
            title = title,
            description = subtitle,
            control = SettingsControl.NAVIGATION,
            destination = id,
        )
    val navigationGroup = remaining.firstOrNull { it.id == "subpages" }
    remaining.removeAll { it.id == "subpages" }
    remaining +=
        SettingsGroupRegistration(
            id = "subpages",
            title = navigationGroupTitle,
            items = navigationGroup?.items.orEmpty() + navigation,
        )
    val subpage = SettingsPageRegistration(id, title, subtitle, parent.icon, parent.tone, moved)
    return copy(pages = pages.map { if (it.id == parentId) it.copy(groups = remaining) else it } + subpage)
}
