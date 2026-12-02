/*
 *     Copyright (C) 2026 Akane Foundation
 *
 *     Gramophone is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Gramophone is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.akanework.gramophone.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import kotlinx.coroutines.launch
import org.akanework.gramophone.R
import org.akanework.gramophone.ui.actions.LibraryActions
import org.akanework.gramophone.ui.actions.PlaylistDialogs
import org.akanework.gramophone.ui.actions.QueueDialogs
import org.akanework.gramophone.ui.actions.rememberAppActionEnv
import org.akanework.gramophone.ui.components.home.DECOR_HEIGHT
import org.akanework.gramophone.ui.components.home.FOLDER_CARD_HEIGHT
import org.akanework.gramophone.ui.components.home.LIBRARY_GROUP_CORNER
import org.akanework.gramophone.ui.components.home.LIBRARY_ITEM_GAP
import org.akanework.gramophone.ui.components.home.LIST_HEIGHT
import org.akanework.gramophone.ui.components.home.LibraryFastScroller
import org.akanework.gramophone.ui.components.home.LibraryFolderRow
import org.akanework.gramophone.ui.components.home.LibraryHeader
import org.akanework.gramophone.ui.components.home.NowPlayingState
import org.akanework.gramophone.ui.components.home.SortMenu
import org.akanework.gramophone.ui.components.home.libraryCellShape
import org.akanework.gramophone.ui.components.home.libraryItemCard
import org.akanework.gramophone.ui.components.home.libraryItemShape
import org.akanework.gramophone.ui.library.isGrid
import org.akanework.gramophone.ui.state.FolderPage
import org.akanework.gramophone.ui.state.FolderTabState
import org.akanework.gramophone.ui.state.LibraryMenuAction

/** Folder page transition: the slide, and the outgoing page's fade-out before the incoming fade-in. */
private const val FOLDER_SLIDE_MS = 200
private const val FOLDER_FADE_OUT_MS = 70
private const val FOLDER_FADE_IN_MS = 130

/** Saves each folder's scroll position under its path. */
private val GridStatesSaver = listSaver<HashMap<List<String>, LazyGridState>, Any>(
    save = { states ->
        states.flatMap { (path, grid) ->
            listOf(ArrayList(path), grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
        }
    },
    restore = { saved ->
        HashMap<List<String>, LazyGridState>().apply {
            saved.chunked(3).forEach { (path, index, offset) ->
                @Suppress("UNCHECKED_CAST")
                put(path as List<String>, LazyGridState(index as Int, offset as Int))
            }
        }
    },
)

/** The Folders / Filesystem tab, laid out like [LibraryTabScreen]: folders first, then songs. */
@Composable
fun FolderTabScreen(
    state: FolderTabState,
    nowPlaying: NowPlayingState,
    reselectTick: Int,
    modifier: Modifier = Modifier,
    isFocused: Boolean,
) {
    val env = rememberAppActionEnv()
    val scope = rememberCoroutineScope()
    val songs = state.songs
    CollectFolderPage(state)
    ReportFullyDrawnWhen(songs.loaded)
    val page = state.page
    val layoutType = songs.layoutType
    val isGrid = layoutType.isGrid
    val columns = libraryColumns(layoutType)
    val density = LocalDensity.current
    val rowHeightPx = with(density) {
        LIST_HEIGHT.roundToPx()
    }
    // One scroll state per folder, so the outgoing and incoming pages never share a grid state.
    // The current folder's ancestors keep theirs, so going up returns to where the parent was.
    // Saved, so leaving the tab or recreating the page keeps them too.
    val gridStates = rememberSaveable(state, saver = GridStatesSaver) {
        HashMap<List<String>, LazyGridState>()
    }
    fun gridStateFor(path: List<String>) = gridStates.getOrPut(path) { LazyGridState() }
    LaunchedEffect(page?.path) {
        val path = page?.path ?: return@LaunchedEffect
        gridStates.keys.removeAll { it.size > path.size || it != path.subList(0, it.size) }
    }
    var folderSortOpen by remember { mutableStateOf(false) }
    var songSortOpen by remember { mutableStateOf(false) }

    // The folders header, the parent folder row if any, the folders, then the songs header.
    fun songsHeaderIndex(page: FolderPage) =
        1 + (if (page.path.isNotEmpty()) 1 else 0) + page.folders.size

    fun scrollTo(gridState: LazyGridState, index: Int) {
        scope.launch { gridState.animateScrollToItem(index, -rowHeightPx / 2) }
    }

    fun goToPlayingSong(page: FolderPage) {
        val id = nowPlaying.currentMediaId
        val index = if (id != null) page.songs.indexOfFirst { it.mediaId == id } else -1
        if (index >= 0) scrollTo(gridStateFor(page.path), songsHeaderIndex(page) + 1 + index)
    }
    // Only a tap after this page was made counts, as on LibraryTabScreen.
    val firstTick = remember { reselectTick }
    LaunchedEffect(reselectTick) {
        if (reselectTick > firstTick) state.page?.let { goToPlayingSong(it) }
    }

    AnimatedContent(
        targetState = page,
        modifier = modifier.fillMaxSize(),
        // A new page only for another folder. A resort or rescan of the same folder updates it.
        contentKey = { it?.path },
        transitionSpec = {
            val from = initialState?.path
            val to = targetState?.path
            if (from == null || to == null) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                // Shared axis: a quarter-width slide, the outgoing page fading out before the
                // incoming one fades in, so the two never show on top of each other.
                val up = to.size < from.size
                (slideInHorizontally(tween(FOLDER_SLIDE_MS, easing = FastOutSlowInEasing)) {
                    if (up) -it / 4 else it / 4
                } + fadeIn(tween(FOLDER_FADE_IN_MS, delayMillis = FOLDER_FADE_OUT_MS)))
                    .togetherWith(
                        slideOutHorizontally(tween(FOLDER_SLIDE_MS, easing = FastOutSlowInEasing)) {
                            if (up) it / 4 else -it / 4
                        } + fadeOut(tween(FOLDER_FADE_OUT_MS))
                    )
            }
        },
        label = "folder",
    ) { animatedPage ->
        if (animatedPage == null) return@AnimatedContent
        // Everything below comes from this page's own folder, so the outgoing page keeps showing
        // its folder (and parent row) while the incoming one shows the new folder.
        val gridState = remember { gridStateFor(animatedPage.path) }
        val showParent = animatedPage.path.isNotEmpty()
        val folders = animatedPage.folders
        val items = animatedPage.songs
        val allItems = items + folders.flatMap { it.getSongsRecursive() }

        val keys = remember(items) { uniqueKeys(items) { "song:" + it.mediaId } }
        val songsHeaderIndex = songsHeaderIndex(animatedPage)

        BackHandler(isFocused && showParent) {
            state.enter(null)
        }

        Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = libraryContentPadding(),
            verticalArrangement = Arrangement.spacedBy(LIBRARY_ITEM_GAP),
            horizontalArrangement = if (isGrid) Arrangement.spacedBy(LIBRARY_ITEM_GAP) else Arrangement.Start,
        ) {
            item(key = "folders-header", span = { GridItemSpan(maxLineSpan) }) {
                val count = folders.size
                LibraryHeader(
                    modifier = Modifier.libraryItemCard(libraryItemShape(topStart = true, topEnd = true)),
                    counterText = pluralStringResource(R.plurals.folders_plural, count, count),
                    onSort = { folderSortOpen = true },
                    onJumpDown = { scrollTo(gridState, songsHeaderIndex) },
                    sortMenu = {
                        SortMenu(state.sort, folderSortOpen, onDismiss = { folderSortOpen = false })
                    },
                )
            }
            if (showParent) {
                item(key = "..", span = { GridItemSpan(maxLineSpan) }) {
                    LibraryFolderRow(
                        title = stringResource(R.string.upper_folder),
                        subtitle = "",
                        hasMenu = false,
                        onClick = { state.enter(null) },
                        modifier = Modifier.libraryItemCard(),
                        actions = listOf(),
                        onAction = { },
                    )
                }
            }
            items(folders, key = { "folder:" + it.folderName }, span = { GridItemSpan(maxLineSpan) }) { node ->
                val songs = node.getSongsRecursive()
                LibraryFolderRow(
                    title = node.folderName,
                    subtitle = pluralStringResource(R.plurals.songs, songs.size, songs.size),
                    hasMenu = true,
                    onClick = { state.enter(node.folderName) },
                    modifier = Modifier
                        .animateItem()
                        .libraryItemCard(),
                    actions = buildList {
                        add(LibraryMenuAction.PlayNext)
                        add(LibraryMenuAction.AddToQueue)
                        add(LibraryMenuAction.AddToPlaylist)
                    },
                    onAction = { action ->
                        when (action) {
                            LibraryMenuAction.Play -> LibraryActions.playAll(
                                env, songs, node.folderName
                            )
                            LibraryMenuAction.PlayNext -> LibraryActions.playNext(env, songs)
                            LibraryMenuAction.AddToQueue -> QueueDialogs.addToQueue(env,songs)
                            LibraryMenuAction.AddToPlaylist -> PlaylistDialogs.addToPlaylist(env, songs)
                            else -> {}
                        }
                    }
                )
            }
            item(key = "songs-header", span = { GridItemSpan(maxLineSpan) }) {
                val folderCount = items.size
                val totalCount = allItems.size
                val queueTitle = animatedPage.title
                LibraryHeader(
                    modifier = Modifier.libraryItemCard(
                        libraryItemShape(bottomStart = allItems.isEmpty(), bottomEnd = allItems.isEmpty())
                    ),
                    counterText = if (folders.isEmpty()) {
                        pluralStringResource(R.plurals.songs, totalCount, totalCount)
                    } else {
                        pluralStringResource(R.plurals.folder_song_count, folderCount, folderCount, totalCount)
                    },
                    onCounterClick = { goToPlayingSong(animatedPage) },
                    onPlayAll = { LibraryActions.playAll(env, allItems, queueTitle) },
                    onShuffleAll = { LibraryActions.shuffleAll(env, allItems, queueTitle) },
                    onSort = { songSortOpen = true },
                    onJumpUp = { scrollTo(gridState, 0) },
                    sortMenu = {
                        LibrarySortMenu(songs, songSortOpen, onDismiss = { songSortOpen = false })
                    },
                )
            }
            itemsIndexed(items, key = { index, _ -> keys[index] }) { index, item: MediaItem ->
                LibraryItem(
                    songs, item, index, nowPlaying, env, layoutType,
                    Modifier.animateItem(),
                    cardShape = { libraryCellShape(index, items.size, columns, it) },
                )
            }
        }
        val gapPx = with(LocalDensity.current) { LIBRARY_ITEM_GAP.roundToPx() }
        val folderRowPx = with(LocalDensity.current) { FOLDER_CARD_HEIGHT.roundToPx() } + gapPx
        val decorPx = with(LocalDensity.current) { DECOR_HEIGHT.roundToPx() } + gapPx
        LibraryFastScroller(
            gridState = gridState,
            itemCount = items.size,
            headerCount = songsHeaderIndex + 1,
            columns = columns,
            rowHeightPx = libraryRowHeightPx(layoutType, columns) + gapPx,
            headerHeightPx = decorPx * 2 + folderRowPx * (songsHeaderIndex - 1),
            hintFor = { i -> items.getOrNull(i)?.let { songs.fastScrollHintFor(it, i) } ?: "-" },
            modifier = Modifier.padding(vertical = LIBRARY_GROUP_CORNER),
        )
        }
    }
}

