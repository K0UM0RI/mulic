package com.metrolist.shared.mulic

import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.PlaylistItem
import kotlin.test.Test
import kotlin.test.assertEquals

class MulicPlaylistFoldersTest {
    private val artist = ArtistItem(id = "artist", title = "Artist", thumbnail = null)
    private val first = PlaylistItem(id = "PLfirst", title = "First", thumbnail = null)
    private val second = PlaylistItem(id = "PLsecond", title = "Second", thumbnail = null)
    private val items = listOf(artist, first, second)

    private fun folders(vararg playlistIds: String) =
        PlaylistFoldersState(
            listOf(
                PlaylistFolder(id = "folder", name = "Folder", playlistIds = playlistIds.toList()),
                PlaylistFolder(id = "child", name = "Child", parentId = "folder"),
            ),
        )

    @Test
    fun playlistsInAFolderLeaveTheRoot() {
        val state = folders("PLsecond")
        assertEquals(listOf(artist, first), MulicPlaylistFoldersStore.itemsInFolder(items, state, folderId = null))
        assertEquals(listOf(second), MulicPlaylistFoldersStore.itemsInFolder(items, state, folderId = "folder"))
    }

    @Test
    fun aBrowseIdMatchesThePlaylistItOpens() {
        val state = folders("VLPLsecond")
        assertEquals(listOf(second), MulicPlaylistFoldersStore.itemsInFolder(items, state, folderId = "folder"))
        assertEquals("folder", MulicPlaylistFoldersStore.folderForPlaylist(state, "PLsecond"))
    }

    @Test
    fun aPlaylistRemovedFromTheLibraryDoesNotCount() {
        val state = folders("PLfirst", "PLremoved")
        assertEquals(2, MulicPlaylistFoldersStore.directChildrenCount(items, state, "folder"))
    }
}
