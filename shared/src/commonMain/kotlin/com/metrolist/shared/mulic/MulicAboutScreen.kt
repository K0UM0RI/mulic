@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.mulic

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.BuildConfig
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.about
import com.metrolist.shared.generated.resources.about_play_favorite_song
import com.metrolist.shared.generated.resources.app_name
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.brand_github
import com.metrolist.shared.generated.resources.build_type_debug
import com.metrolist.shared.generated.resources.build_type_release
import com.metrolist.shared.generated.resources.credits_license_name
import com.metrolist.shared.generated.resources.devmode_already_active
import com.metrolist.shared.generated.resources.devtools_enabled
import com.metrolist.shared.generated.resources.metro_easter_egg_disabled
import com.metrolist.shared.generated.resources.metro_easter_egg_enabled
import com.metrolist.shared.generated.resources.mulic_about_based_on_desc
import com.metrolist.shared.generated.resources.mulic_about_based_on_section
import com.metrolist.shared.generated.resources.mulic_about_based_on_title
import com.metrolist.shared.generated.resources.mulic_about_issues
import com.metrolist.shared.generated.resources.mulic_about_maintainer_role
import com.metrolist.shared.generated.resources.mulic_about_maintainer_section
import com.metrolist.shared.generated.resources.mulic_about_privacy_policy
import com.metrolist.shared.generated.resources.mulic_about_terms
import com.metrolist.shared.generated.resources.mulic_about_upstream_contributors
import com.metrolist.shared.generated.resources.mulic_about_website
import com.metrolist.shared.generated.resources.open_github_profile
import com.metrolist.shared.generated.resources.open_website
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.settings.SliderStyle
import com.metrolist.shared.ui.components.CollapsingTopAppBar
import com.metrolist.shared.ui.components.ModalBottomSheet
import com.metrolist.shared.ui.components.PlayerMenuAction
import com.metrolist.shared.ui.components.PlayerMenuPrimaryActions
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.icons.MetrolistIconsBrand
import com.metrolist.shared.ui.screens.AboutContributor
import com.metrolist.shared.ui.screens.AboutContributors
import com.metrolist.shared.ui.screens.AboutScreenText
import com.metrolist.shared.ui.screens.AuthorInfoSheet
import com.metrolist.shared.ui.screens.contributorShape
import com.metrolist.shared.ui.screens.rememberAboutScreenText
import com.metrolist.shared.ui.utils.toPolygonShape
import com.metrolist.shared.ui.utils.verticalScrollWithDrag
import com.metrolist.shared.utils.getAppArchitecture
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MulicAboutScreen(
    logo: Painter,
    modifier: Modifier = Modifier,
    appName: String = "",
    version: String = BuildConfig.APP_VERSION,
    architecture: String = remember { getAppArchitecture().uppercase() },
    isDebug: Boolean = BuildConfig.DEBUG,
    colorScheme: ColorScheme = MaterialTheme.colorScheme,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    bottomInset: Dp = 0.dp,
    onNavigateBack: (() -> Unit)? = null,
    onDevtoolsUnlocked: () -> Unit = {},
    onPlayFavoriteSong: ((videoId: String) -> Unit)? = null,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var logoClickCount by rememberSaveable { mutableIntStateOf(0) }
    var showClickCount by rememberSaveable { mutableIntStateOf(0) }
    var devtoolsUnlocked by remember { mutableStateOf(Settings.shared.devtoolsUnlocked) }
    var showUpstreamContributors by rememberSaveable { mutableStateOf(false) }
    var showMaintainerSheet by remember { mutableStateOf(false) }
    var selectedContributor by remember { mutableStateOf<AboutContributor?>(null) }

    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val upstreamText = rememberAboutScreenText()
    val devtoolsEnabledMessage = stringResource(Res.string.devtools_enabled)
    val devmodeAlreadyActiveMessage = stringResource(Res.string.devmode_already_active)
    val metroEnabledMessage = stringResource(Res.string.metro_easter_egg_enabled)
    val metroDisabledMessage = stringResource(Res.string.metro_easter_egg_disabled)
    val playFavoriteMessage = stringResource(Res.string.about_play_favorite_song)
    val playLabel = stringResource(Res.string.play)
    val uriHandler = LocalUriHandler.current

    fun openUrl(url: String) {
        val _ = runCatching { uriHandler.openUri(url) }
    }

    val onContributorLongClick: ((AboutContributor) -> Unit)? =
        onPlayFavoriteSong?.let { play ->
            { contributor ->
                contributor.favoriteSongVideoId?.let { videoId ->
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        if (snackbarHostState.showSnackbar(playFavoriteMessage, playLabel) == SnackbarResult.ActionPerformed) {
                            play(videoId)
                        }
                    }
                }
            }
        }

    fun handleShowProfileClick(): Boolean {
        if (++showClickCount >= 7) {
            showClickCount = 0
            val enableMetro = Settings.shared.sliderStyle != SliderStyle.METRO
            Settings.shared.sliderStyle = if (enableMetro) SliderStyle.METRO else SliderStyle.DEFAULT
            Settings.shared.metroEasterEggUnlocked = true
            selectedContributor = null
            coroutineScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(if (enableMetro) metroEnabledMessage else metroDisabledMessage)
            }
            return true
        }
        return false
    }

    fun handleLogoClick() {
        if (devtoolsUnlocked) {
            coroutineScope.launch { snackbarHostState.showSnackbar(devmodeAlreadyActiveMessage) }
        } else if (++logoClickCount >= 3) {
            logoClickCount = 0
            devtoolsUnlocked = true
            Settings.shared.devtoolsUnlocked = true
            onDevtoolsUnlocked()
            coroutineScope.launch { snackbarHostState.showSnackbar(devtoolsEnabledMessage) }
        }
    }

    Scaffold(
        modifier =
            if (onNavigateBack != null) {
                modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
            } else {
                modifier
            },
        containerColor = if (onNavigateBack == null) Color.Transparent else colorScheme.surface,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (onNavigateBack != null) {
                CollapsingTopAppBar(
                    title = stringResource(Res.string.about),
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                MetrolistIcons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(Res.string.back),
                            )
                        }
                    },
                    colors =
                        TopAppBarDefaults.topAppBarColors(
                            containerColor = colorScheme.surface,
                            scrolledContainerColor = colorScheme.surfaceContainerHigh,
                        ),
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = bottomInset),
            )
        },
    ) { paddingValues ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScrollWithDrag(rememberScrollState())
                    .padding(contentPadding)
                    .padding(bottom = bottomInset),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MulicHeaderCard(
                logo = logo,
                appName = appName,
                version = version,
                architecture = architecture,
                isDebug = isDebug,
                colorScheme = colorScheme,
                onLogoClick = ::handleLogoClick,
            )

            PlayerMenuPrimaryActions(
                actions =
                    listOf(
                        PlayerMenuAction(
                            icon = MetrolistIconsBrand.Github,
                            title = stringResource(Res.string.brand_github),
                            onClick = { openUrl(MulicConfig.REPO_URL) },
                        ),
                        PlayerMenuAction(
                            icon = MetrolistIcons.Outlined.Language,
                            title = stringResource(Res.string.mulic_about_website),
                            onClick = { openUrl(MulicConfig.WEBSITE_URL) },
                        ),
                        PlayerMenuAction(
                            icon = MetrolistIcons.Outlined.Info,
                            title = stringResource(Res.string.mulic_about_issues),
                            onClick = { openUrl(MulicConfig.ISSUES_URL) },
                        ),
                    ),
            )

            MulicMaintainerSection(
                colorScheme = colorScheme,
                onClick = { showMaintainerSheet = true },
            )

            MulicUpstreamCreditsSection(
                colorScheme = colorScheme,
                upstreamText = upstreamText,
                expanded = showUpstreamContributors,
                onToggleExpanded = { showUpstreamContributors = !showUpstreamContributors },
                onOpenUpstreamRepo = { openUrl(MulicConfig.UPSTREAM_REPO_URL) },
                onContributorClick = { contributor ->
                    val unlockedNow = isShowContributor(contributor) && handleShowProfileClick()
                    if (!unlockedNow) {
                        selectedContributor = contributor
                    }
                },
                onContributorLongClick = onContributorLongClick,
            )

            MulicLegalLinksRow(
                colorScheme = colorScheme,
                onOpenLicense = { openUrl(MulicConfig.LICENSE_URL) },
                onOpenPrivacy = { openUrl(MulicConfig.PRIVACY_POLICY_URL) },
                onOpenTerms = { openUrl(MulicConfig.TERMS_URL) },
            )
        }
    }

    if (showMaintainerSheet) {
        MulicMaintainerSheet(
            colorScheme = colorScheme,
            onDismiss = { showMaintainerSheet = false },
            onOpenUrl = ::openUrl,
        )
    }

    selectedContributor?.let { contributor ->
        AuthorInfoSheet(
            contributor = contributor,
            colorScheme = colorScheme,
            onDismiss = { selectedContributor = null },
            onOpenUrl = ::openUrl,
            onProfileClick =
                if (isShowContributor(contributor)) {
                    { handleShowProfileClick() }
                } else {
                    null
                },
        )
    }
}

private fun isShowContributor(contributor: AboutContributor): Boolean =
    contributor.githubHandle.equals("showtc", ignoreCase = true) ||
        contributor.name.equals("Show", ignoreCase = true)

@Composable
private fun MulicHeaderCard(
    logo: Painter,
    appName: String,
    version: String,
    architecture: String,
    isDebug: Boolean,
    colorScheme: ColorScheme,
    onLogoClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .mulicLogoStripes(logo, colorScheme.primary.copy(alpha = 0.08f))
                    .padding(horizontal = 24.dp, vertical = 28.dp),
        ) {
            Surface(
                onClick = onLogoClick,
                shape = RoundedCornerShape(28.dp),
                color = colorScheme.primaryContainer,
                modifier = Modifier.size(112.dp),
            ) {
                Image(
                    painter = logo,
                    contentDescription = stringResource(Res.string.app_name),
                    colorFilter = ColorFilter.tint(colorScheme.onPrimaryContainer, BlendMode.SrcIn),
                    modifier = Modifier.padding(12.dp),
                )
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = appName.ifBlank { stringResource(Res.string.app_name) },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(12.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MulicInfoBadge(version, colorScheme.surfaceContainerHighest, colorScheme.onSurfaceVariant)
                MulicInfoBadge(architecture, colorScheme.surfaceContainerHighest, colorScheme.onSurfaceVariant)
                MulicInfoBadge(
                    stringResource(if (isDebug) Res.string.build_type_debug else Res.string.build_type_release),
                    colorScheme.secondaryContainer,
                    colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

private fun Modifier.mulicLogoStripes(
    logo: Painter,
    tint: Color,
): Modifier =
    drawWithCache {
        val iconSize = 20.dp.toPx()
        val columnSpacing = 36.dp.toPx()
        val rowSpacing = 56.dp.toPx()
        val colorFilter = ColorFilter.tint(tint, BlendMode.SrcIn)
        val reach = size.width + size.height
        onDrawBehind {
            clipRect {
                rotate(-45f) {
                    var row = 0
                    var y = center.y - reach
                    while (y < center.y + reach) {
                        var x = center.x - reach + if (row % 2 == 0) 0f else columnSpacing / 2
                        while (x < center.x + reach) {
                            translate(x, y) { with(logo) { draw(Size(iconSize, iconSize), colorFilter = colorFilter) } }
                            x += columnSpacing
                        }
                        y += rowSpacing
                        row++
                    }
                }
            }
        }
    }

@Composable
private fun MulicInfoBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(shape = RoundedCornerShape(20.dp), color = containerColor, contentColor = contentColor) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun MulicMaintainerSection(
    colorScheme: ColorScheme,
    onClick: () -> Unit,
) {
    val avatarShape = MaterialShapes.Cookie9Sided.toPolygonShape()
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(Res.string.mulic_about_maintainer_section),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp).semantics { heading() },
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = colorScheme.surfaceContainer,
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onClick)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(60.dp),
                    shape = avatarShape,
                    color = colorScheme.surfaceContainerHighest,
                    tonalElevation = 4.dp,
                ) {
                    AsyncImage(
                        url = "https://github.com/${MulicConfig.GITHUB_OWNER}.png",
                        contentDescription = MulicConfig.MAINTAINER_NAME,
                        shape = avatarShape,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = MulicConfig.MAINTAINER_NAME,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(Res.string.mulic_about_maintainer_role),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = MetrolistIcons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MulicMaintainerSheet(
    colorScheme: ColorScheme,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val avatarShape = MaterialShapes.Cookie9Sided.toPolygonShape()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AsyncImage(
                    url = "https://github.com/${MulicConfig.GITHUB_OWNER}.png",
                    modifier = Modifier.size(72.dp).clip(avatarShape),
                    contentDescription = MulicConfig.MAINTAINER_NAME,
                    shape = avatarShape,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = MulicConfig.MAINTAINER_NAME,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(Res.string.mulic_about_maintainer_role),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth().clickable { onOpenUrl(MulicConfig.MAINTAINER_GITHUB_URL) },
                shape = MaterialTheme.shapes.medium,
                color = colorScheme.primaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = MetrolistIconsBrand.Github,
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(Res.string.open_github_profile),
                        color = colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth().clickable { onOpenUrl(MulicConfig.WEBSITE_URL) },
                shape = MaterialTheme.shapes.medium,
                color = colorScheme.tertiaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = MetrolistIcons.Outlined.Language,
                        contentDescription = null,
                        tint = colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(Res.string.open_website),
                        color = colorScheme.onTertiaryContainer,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun MulicUpstreamCreditsSection(
    colorScheme: ColorScheme,
    upstreamText: AboutScreenText,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenUpstreamRepo: () -> Unit,
    onContributorClick: (AboutContributor) -> Unit,
    onContributorLongClick: ((AboutContributor) -> Unit)?,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(Res.string.mulic_about_based_on_section),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp).semantics { heading() },
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 5.dp, bottomEnd = 5.dp),
                color = colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button, onClick = onOpenUpstreamRepo)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = MetrolistIconsBrand.Github,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(Res.string.mulic_about_based_on_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(Res.string.mulic_about_based_on_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = MetrolistIcons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape =
                    if (expanded) {
                        RoundedCornerShape(5.dp)
                    } else {
                        RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
                    },
                color = colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button, onClick = onToggleExpanded)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.mulic_about_upstream_contributors),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector =
                            if (expanded) {
                                MetrolistIcons.Outlined.KeyboardArrowUp
                            } else {
                                MetrolistIcons.Outlined.KeyboardArrowDown
                            },
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val contributors = AboutContributors.all
                    contributors.forEachIndexed { index, contributor ->
                        val shape =
                            if (index == contributors.lastIndex) {
                                RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
                            } else {
                                RoundedCornerShape(5.dp)
                            }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = shape,
                            color = colorScheme.surfaceContainer,
                        ) {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onLongClick =
                                                onContributorLongClick
                                                    ?.takeIf { contributor.favoriteSongVideoId != null }
                                                    ?.let { { it(contributor) } },
                                            onClick = { onContributorClick(contributor) },
                                        ).padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val avatarShape = contributorShape(contributor)
                                Surface(
                                    modifier = Modifier.size(44.dp),
                                    shape = avatarShape,
                                    color = colorScheme.surfaceContainerHighest,
                                    tonalElevation = 2.dp,
                                ) {
                                    AsyncImage(
                                        url = contributor.avatarUrl,
                                        contentDescription = null,
                                        shape = avatarShape,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = contributor.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onSurface,
                                    )
                                    Text(
                                        text = upstreamText.roleLabel(contributor.role),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = MetrolistIcons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MulicLegalLinksRow(
    colorScheme: ColorScheme,
    onOpenLicense: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MulicLegalChip(
            label = stringResource(Res.string.credits_license_name),
            colorScheme = colorScheme,
            onClick = onOpenLicense,
        )
        MulicLegalChip(
            label = stringResource(Res.string.mulic_about_privacy_policy),
            colorScheme = colorScheme,
            onClick = onOpenPrivacy,
        )
        MulicLegalChip(
            label = stringResource(Res.string.mulic_about_terms),
            colorScheme = colorScheme,
            onClick = onOpenTerms,
        )
    }
}

@Composable
private fun MulicLegalChip(
    label: String,
    colorScheme: ColorScheme,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainer,
        contentColor = colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
