package com.metrolist.shared.mulic

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.api.playlistSongs
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.db.hasCompleteStoredSongs
import com.metrolist.shared.db.loadAndCachePlaylist
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.filter_library
import com.metrolist.shared.generated.resources.mulic_folder_create_and_move
import com.metrolist.shared.generated.resources.mulic_folder_delete
import com.metrolist.shared.generated.resources.mulic_folder_delete_confirm
import com.metrolist.shared.generated.resources.mulic_folder_items_count
import com.metrolist.shared.generated.resources.mulic_folder_move_root
import com.metrolist.shared.generated.resources.mulic_folder_move_to
import com.metrolist.shared.generated.resources.mulic_folder_name_hint
import com.metrolist.shared.generated.resources.mulic_folder_new
import com.metrolist.shared.generated.resources.mulic_folder_new_subfolder
import com.metrolist.shared.generated.resources.mulic_folder_play
import com.metrolist.shared.generated.resources.mulic_folder_rename
import com.metrolist.shared.generated.resources.mulic_folder_shuffle
import com.metrolist.shared.generated.resources.ok
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.settings.BlockedContent
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.ui.components.PlayerMenuAction
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform
import kotlin.random.Random
import kotlin.time.Clock

@Serializable
data class PlaylistFolder(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val playlistIds: List<String> = emptyList(),
)

@Serializable
data class PlaylistFoldersState(
    val folders: List<PlaylistFolder> = emptyList(),
)

object MulicPlaylistFoldersStore {
    private val json = Json { ignoreUnknownKeys = true }

    private val _movePlaylistRequest = MutableStateFlow<String?>(null)
    val movePlaylistRequest: StateFlow<String?> = _movePlaylistRequest.asStateFlow()

    fun requestMovePlaylist(playlistId: String) {
        _movePlaylistRequest.value = playlistId
    }

    fun clearMovePlaylistRequest() {
        _movePlaylistRequest.value = null
    }

    fun parse(raw: String): PlaylistFoldersState {
        if (raw.isBlank()) return PlaylistFoldersState()
        return runCatching { json.decodeFromString<PlaylistFoldersState>(raw) }
            .getOrDefault(PlaylistFoldersState())
    }

    fun current(): PlaylistFoldersState = parse(Settings.shared.playlistFoldersJson)

    private fun save(state: PlaylistFoldersState) {
        Settings.shared.playlistFoldersJson = json.encodeToString(state)
    }

    fun createFolder(
        name: String,
        parentId: String? = null,
    ): PlaylistFolder? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val currentState = current()
        val validParent = parentId?.takeIf { id -> currentState.folders.any { it.id == id } }
        val folder =
            PlaylistFolder(
                id = "folder_${Clock.System.now().toEpochMilliseconds()}_${Random.nextInt(10000)}",
                name = trimmed,
                parentId = validParent,
            )
        save(currentState.copy(folders = currentState.folders + folder))
        return folder
    }

    fun renameFolder(
        folderId: String,
        newName: String,
    ) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val currentState = current()
        save(
            currentState.copy(
                folders =
                    currentState.folders.map { folder ->
                        if (folder.id == folderId) folder.copy(name = trimmed) else folder
                    },
            ),
        )
    }

    fun descendantIds(
        state: PlaylistFoldersState,
        folderId: String,
    ): Set<String> {
        val result = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(folderId)
        while (queue.isNotEmpty()) {
            val currentId = queue.removeFirst()
            state.folders
                .filter { it.parentId == currentId }
                .forEach { child ->
                    if (result.add(child.id)) queue.add(child.id)
                }
        }
        return result
    }

    fun moveFolder(
        folderId: String,
        newParentId: String?,
    ) {
        val currentState = current()
        if (newParentId == folderId) return
        if (newParentId != null && newParentId in descendantIds(currentState, folderId)) return
        val validParent = newParentId?.takeIf { id -> currentState.folders.any { it.id == id } }
        save(
            currentState.copy(
                folders =
                    currentState.folders.map { folder ->
                        if (folder.id == folderId) folder.copy(parentId = validParent) else folder
                    },
            ),
        )
    }

    fun deleteFolder(folderId: String) {
        val currentState = current()
        val target = currentState.folders.firstOrNull { it.id == folderId } ?: return
        val parentId = target.parentId
        val updatedFolders =
            currentState.folders
                .filterNot { it.id == folderId }
                .map { folder ->
                    var updated = folder
                    if (updated.parentId == folderId) {
                        updated = updated.copy(parentId = parentId)
                    }
                    if (parentId != null && updated.id == parentId && target.playlistIds.isNotEmpty()) {
                        updated = updated.copy(playlistIds = (updated.playlistIds + target.playlistIds).distinct())
                    }
                    updated
                }
        save(currentState.copy(folders = updatedFolders))
    }

    fun movePlaylistToFolder(
        playlistId: String,
        targetFolderId: String?,
    ) {
        val currentState = current()
        val updatedFolders =
            currentState.folders.map { folder ->
                val stripped = folder.playlistIds.filterNot { it.folderKey() == playlistId.folderKey() }
                if (folder.id == targetFolderId) {
                    folder.copy(playlistIds = stripped + playlistId.folderKey())
                } else {
                    folder.copy(playlistIds = stripped)
                }
            }
        save(currentState.copy(folders = updatedFolders))
    }

    /** YouTube playlist IDs come with and without this prefix, depending on the screen. */
    private fun String.folderKey(): String = removePrefix("VL")

    private fun PlaylistFolder.playlistKeys(): Set<String> = playlistIds.mapTo(mutableSetOf()) { it.folderKey() }

    /** The library items to list at the root (a null [folderId]) or inside a folder. */
    fun itemsInFolder(
        items: List<YTItem>,
        state: PlaylistFoldersState,
        folderId: String?,
    ): List<YTItem> {
        if (folderId == null) {
            val assigned = state.folders.flatMapTo(mutableSetOf()) { it.playlistKeys() }
            return if (assigned.isEmpty()) items else items.filterNot { it is PlaylistItem && it.id.folderKey() in assigned }
        }
        val keys =
            state.folders
                .firstOrNull { it.id == folderId }
                ?.playlistKeys()
                .orEmpty()
        return items.filter { it is PlaylistItem && it.id.folderKey() in keys }
    }

    fun folderForPlaylist(
        state: PlaylistFoldersState,
        playlistId: String,
    ): String? = state.folders.firstOrNull { playlistId.folderKey() in it.playlistKeys() }?.id

    fun folderPath(
        state: PlaylistFoldersState,
        folderId: String?,
    ): List<PlaylistFolder> {
        if (folderId == null) return emptyList()
        val byId = state.folders.associateBy { it.id }
        val path = mutableListOf<PlaylistFolder>()
        val visited = mutableSetOf<String>()
        var cursor: String? = folderId
        while (cursor != null && visited.add(cursor)) {
            val folder = byId[cursor] ?: break
            path.add(folder)
            cursor = folder.parentId
        }
        return path.reversed()
    }

    /** Counts what opening the folder lists, so playlists that have left the library do not count. */
    fun directChildrenCount(
        items: List<YTItem>,
        state: PlaylistFoldersState,
        folderId: String,
    ): Int = state.folders.count { it.parentId == folderId } + itemsInFolder(items, state, folderId).size

    fun collectPlaylistIdsRecursive(
        state: PlaylistFoldersState,
        folderId: String,
    ): List<String> {
        val targetIds = setOf(folderId) + descendantIds(state, folderId)
        return state.folders
            .filter { it.id in targetIds }
            .flatMap { it.playlistIds }
            .distinct()
    }

    suspend fun loadFolderSongs(
        state: PlaylistFoldersState,
        folderId: String,
    ): List<SongItem> =
        withContext(Dispatchers.IO) {
            val playlistIds = collectPlaylistIdsRecursive(state, folderId)
            if (playlistIds.isEmpty()) return@withContext emptyList()
            val database = runCatching { KoinPlatform.getKoin().get<MusicDatabase>() }.getOrNull() ?: return@withContext emptyList()
            playlistIds.flatMap { database.loadFolderPlaylistSongs(it) }.distinctBy { it.id }
        }

    /** The stored songs when they are complete, otherwise the online playlist, otherwise whatever is stored. */
    private suspend fun MusicDatabase.loadFolderPlaylistSongs(playlistId: String): List<SongItem> {
        val entity = dao().findPlaylistEntity(playlistId)
        val stored = entity?.let { dao().playlistSongs(it.id).first().map { row -> row.toSongItem() } }.orEmpty()
        if (entity != null && entity.hasCompleteStoredSongs(stored)) return stored
        return try {
            BlockedContent.filterSongs(loadAndCachePlaylist(GlobalYouTubeRepository.instance, playlistId).playlistSongs())
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            stored
        }
    }
}

/** Null for playlists outside the library, since a folder could not show them. */
@Composable
fun rememberMovePlaylistToFolderAction(
    playlist: PlaylistItem,
    onDismiss: () -> Unit,
): PlayerMenuAction? {
    val label = stringResource(Res.string.mulic_folder_move_to)
    val inLibrary by produceState(playlist.libraryAddedAt != null, playlist.id, playlist.libraryAddedAt) {
        if (playlist.libraryAddedAt == null) {
            val entity =
                KoinPlatform
                    .getKoin()
                    .get<MusicDatabase>()
                    .dao()
                    .findPlaylistEntity(playlist.id)
            value = entity != null && (entity.isLocal || entity.bookmarkedAt != null)
        }
    }
    if (!inLibrary || playlist.id.startsWith("auto:")) return null
    return PlayerMenuAction(MetrolistIcons.Outlined.DriveFileMove, label) {
        onDismiss()
        MulicPlaylistFoldersStore.requestMovePlaylist(playlist.id)
    }
}

/** Shows the folder picker for playlist menus. It sits at the app root because those menus open on every screen. */
@Composable
fun MulicMovePlaylistDialogHost() {
    val request by MulicPlaylistFoldersStore.movePlaylistRequest.collectAsState()
    val playlistId = request ?: return
    val foldersJson = Settings.shared.playlistFoldersJson
    val state = remember(foldersJson) { MulicPlaylistFoldersStore.parse(foldersJson) }
    val currentFolderId = MulicPlaylistFoldersStore.folderForPlaylist(state, playlistId)
    MulicMoveToFolderDialog(
        state = state,
        currentFolderId = currentFolderId,
        onSelectFolder = { targetId -> MulicPlaylistFoldersStore.movePlaylistToFolder(playlistId, targetId) },
        onCreateAndSelectFolder = { name ->
            MulicPlaylistFoldersStore.createFolder(name, parentId = currentFolderId)?.let { created ->
                MulicPlaylistFoldersStore.movePlaylistToFolder(playlistId, created.id)
            }
        },
        onDismiss = MulicPlaylistFoldersStore::clearMovePlaylistRequest,
    )
}

@Composable
fun MulicFolderBreadcrumbBar(
    path: List<PlaylistFolder>,
    onNavigateRoot: () -> Unit,
    onNavigateFolder: (String) -> Unit,
    onPlayFolder: () -> Unit,
    onShuffleFolder: () -> Unit,
    onNewSubfolder: () -> Unit,
    onRenameFolder: () -> Unit,
    onMoveFolder: () -> Unit,
    onDeleteFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMoreMenu by remember { mutableStateOf(false) }
    val currentFolder = path.lastOrNull() ?: return

    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = {
                    val parent = path.dropLast(1).lastOrNull()
                    if (parent != null) onNavigateFolder(parent.id) else onNavigateRoot()
                },
            ) {
                Icon(
                    imageVector = MetrolistIcons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(Res.string.filter_library),
                )
            }
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onNavigateRoot) {
                    Text(stringResource(Res.string.filter_library))
                }
                path.forEach { crumb ->
                    Icon(
                        imageVector = MetrolistIcons.Outlined.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { onNavigateFolder(crumb.id) }) {
                        Text(
                            text = crumb.name,
                            fontWeight = if (crumb.id == currentFolder.id) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { showMoreMenu = true }) {
                    Icon(MetrolistIcons.Outlined.MoreVert, contentDescription = null)
                }
                DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.mulic_folder_rename)) },
                        leadingIcon = { Icon(MetrolistIcons.Outlined.Edit, contentDescription = null) },
                        onClick = {
                            showMoreMenu = false
                            onRenameFolder()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.mulic_folder_move_to)) },
                        leadingIcon = { Icon(MetrolistIcons.Outlined.DriveFileMove, contentDescription = null) },
                        onClick = {
                            showMoreMenu = false
                            onMoveFolder()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.mulic_folder_delete)) },
                        leadingIcon = {
                            Icon(
                                MetrolistIcons.Outlined.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            showMoreMenu = false
                            onDeleteFolder()
                        },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssistChip(
                onClick = onPlayFolder,
                label = { Text(stringResource(Res.string.mulic_folder_play)) },
                leadingIcon = { Icon(MetrolistIcons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
            AssistChip(
                onClick = onShuffleFolder,
                label = { Text(stringResource(Res.string.mulic_folder_shuffle)) },
                leadingIcon = { Icon(MetrolistIcons.Outlined.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
            AssistChip(
                onClick = onNewSubfolder,
                label = { Text(stringResource(Res.string.mulic_folder_new_subfolder)) },
                leadingIcon = {
                    Icon(MetrolistIcons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                },
            )
        }
    }
}

@Composable
fun MulicPlaylistFolderItem(
    folder: PlaylistFolder,
    itemCount: Int,
    isGridView: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onNewSubfolder: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }

    @Composable
    fun folderMenu() {
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.mulic_folder_play)) },
                leadingIcon = { Icon(MetrolistIcons.Outlined.PlayArrow, contentDescription = null) },
                onClick = {
                    showMenu = false
                    onPlay()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.mulic_folder_shuffle)) },
                leadingIcon = { Icon(MetrolistIcons.Outlined.Shuffle, contentDescription = null) },
                onClick = {
                    showMenu = false
                    onShuffle()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.mulic_folder_new_subfolder)) },
                leadingIcon = { Icon(MetrolistIcons.Outlined.CreateNewFolder, contentDescription = null) },
                onClick = {
                    showMenu = false
                    onNewSubfolder()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.mulic_folder_rename)) },
                leadingIcon = { Icon(MetrolistIcons.Outlined.Edit, contentDescription = null) },
                onClick = {
                    showMenu = false
                    onRename()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.mulic_folder_move_to)) },
                leadingIcon = { Icon(MetrolistIcons.Outlined.DriveFileMove, contentDescription = null) },
                onClick = {
                    showMenu = false
                    onMove()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.mulic_folder_delete)) },
                leadingIcon = {
                    Icon(
                        MetrolistIcons.Outlined.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    showMenu = false
                    onDelete()
                },
            )
        }
    }

    if (isGridView) {
        Column(
            modifier = modifier.fillMaxWidth().clickable(onClick = onOpen),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Box(Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = MetrolistIcons.Outlined.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(40.dp).align(Alignment.Center),
                    )
                    Box(Modifier.align(Alignment.TopEnd).padding(2.dp)) {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = MetrolistIcons.Outlined.MoreVert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        folderMenu()
                    }
                }
            }
            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(Res.string.mulic_folder_items_count, itemCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth().clickable(onClick = onOpen),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = MetrolistIcons.Outlined.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(Res.string.mulic_folder_items_count, itemCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(MetrolistIcons.Outlined.MoreVert, contentDescription = null)
                    }
                    folderMenu()
                }
            }
        }
    }
}

@Composable
fun MulicFolderNameDialog(
    title: String,
    initialName: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(Res.string.mulic_folder_name_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onConfirm(name.trim())
                    onDismiss()
                },
            ) {
                Text(stringResource(Res.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

@Composable
fun MulicDeleteFolderDialog(
    folder: PlaylistFolder,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.mulic_folder_delete)) },
        text = { Text(stringResource(Res.string.mulic_folder_delete_confirm, folder.name)) },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
            ) {
                Text(stringResource(Res.string.mulic_folder_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

@Composable
fun MulicMoveToFolderDialog(
    state: PlaylistFoldersState,
    currentFolderId: String?,
    excludedFolderIds: Set<String> = emptySet(),
    onSelectFolder: (String?) -> Unit,
    onCreateAndSelectFolder: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val candidates = state.folders.filterNot { it.id in excludedFolderIds }
    var isCreatingFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.mulic_folder_move_to)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (onCreateAndSelectFolder != null) {
                    if (!isCreatingFolder) {
                        Surface(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { isCreatingFolder = true },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(MetrolistIcons.Outlined.CreateNewFolder, contentDescription = null)
                                Text(
                                    text = stringResource(Res.string.mulic_folder_new),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = newFolderName,
                                    onValueChange = { newFolderName = it },
                                    singleLine = true,
                                    label = { Text(stringResource(Res.string.mulic_folder_name_hint)) },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions =
                                        KeyboardActions(
                                            onDone = {
                                                val trimmed = newFolderName.trim()
                                                if (trimmed.isNotEmpty()) {
                                                    onCreateAndSelectFolder(trimmed)
                                                    onDismiss()
                                                }
                                            },
                                        ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TextButton(
                                        onClick = {
                                            isCreatingFolder = false
                                            newFolderName = ""
                                        },
                                    ) {
                                        Text(stringResource(Res.string.cancel))
                                    }
                                    TextButton(
                                        enabled = newFolderName.isNotBlank(),
                                        onClick = {
                                            onCreateAndSelectFolder(newFolderName.trim())
                                            onDismiss()
                                        },
                                    ) {
                                        Text(stringResource(Res.string.mulic_folder_create_and_move))
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Surface(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectFolder(null)
                                onDismiss()
                            },
                    shape = RoundedCornerShape(10.dp),
                    color =
                        if (currentFolderId == null) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(MetrolistIcons.Outlined.Folder, contentDescription = null)
                        Text(
                            text = stringResource(Res.string.mulic_folder_move_root),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                candidates.forEach { folder ->
                    val label = MulicPlaylistFoldersStore.folderPath(state, folder.id).joinToString(" / ") { it.name }
                    Surface(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectFolder(folder.id)
                                    onDismiss()
                                },
                        shape = RoundedCornerShape(10.dp),
                        color =
                            if (currentFolderId == folder.id) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(MetrolistIcons.Outlined.Folder, contentDescription = null)
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}
