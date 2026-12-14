package com.example.memoapp.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteLayoutMode
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.ui.components.MinimalSearchBar
import com.example.memoapp.ui.components.NoteRow
import com.example.memoapp.ui.theme.LocalAnimeStyle

@Composable
fun NoteListFeedContent(
    notes: List<NoteWithTags>,
    query: String,
    searchHistory: List<String>,
    selectedFilter: NoteFilter,
    layoutMode: NoteLayoutMode,
    selectionMode: Boolean,
    selectedNoteIds: Set<Long>,
    isTrashView: Boolean,
    trashCount: Int,
    contentPadding: PaddingValues,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSelectSearchHistory: (String) -> Unit,
    onRemoveSearchHistory: (String) -> Unit,
    onClearSearchHistory: () -> Unit,
    onRequestEmptyTrash: () -> Unit,
    onAskAiWithQuery: (String) -> Unit,
    onCreateNote: () -> Unit,
    onResetFilterOrQuery: () -> Unit,
    onToggleNoteSelection: (Long) -> Unit,
    onOpenNoteFromList: (Long) -> Unit,
    onShowNoteActions: (NoteWithTags) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        MinimalSearchBar(
            query = query,
            onQueryChange = onQueryChange,
            onSearchSubmit = onSearchSubmit,
        )

        if (!selectionMode && !isTrashView && query.isBlank() && searchHistory.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            SearchHistoryRow(
                history = searchHistory,
                onSelect = onSelectSearchHistory,
                onRemove = onRemoveSearchHistory,
                onClearAll = onClearSearchHistory,
            )
        }

        if (isTrashView) {
            Spacer(Modifier.height(10.dp))
            TrashInfoBanner(
                hasItems = trashCount > 0,
                onEmptyTrash = onRequestEmptyTrash,
            )
        }

        Spacer(Modifier.height(8.dp))

        if (notes.isEmpty()) {
            NoteListEmptyState(
                filter = selectedFilter,
                hasQuery = query.isNotBlank(),
                queryText = query,
                onAskAiWithQuery = { onAskAiWithQuery(query) },
                onCreate = onCreateNote,
                onReset = onResetFilterOrQuery,
            )
        } else if (layoutMode == NoteLayoutMode.LIST) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 156.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(notes, key = { it.note.id }) { note ->
                    NoteRow(
                        noteWithTags = note,
                        compact = false,
                        highlightQuery = query,
                        selectionMode = selectionMode,
                        selected = note.note.id in selectedNoteIds,
                        onClick = {
                            when {
                                selectionMode -> onToggleNoteSelection(note.note.id)
                                note.note.isTrashed -> onShowNoteActions(note)
                                else -> onOpenNoteFromList(note.note.id)
                            }
                        },
                        onLongClick = {
                            if (selectionMode) {
                                onToggleNoteSelection(note.note.id)
                            } else {
                                onShowNoteActions(note)
                            }
                        },
                    )
                }
            }
        } else {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(2),
                verticalItemSpacing = 10.dp,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 156.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(notes, key = { it.note.id }) { note ->
                    NoteRow(
                        noteWithTags = note,
                        compact = true,
                        highlightQuery = query,
                        selectionMode = selectionMode,
                        selected = note.note.id in selectedNoteIds,
                        onClick = {
                            when {
                                selectionMode -> onToggleNoteSelection(note.note.id)
                                note.note.isTrashed -> onShowNoteActions(note)
                                else -> onOpenNoteFromList(note.note.id)
                            }
                        },
                        onLongClick = {
                            if (selectionMode) {
                                onToggleNoteSelection(note.note.id)
                            } else {
                                onShowNoteActions(note)
                            }
                        },
                    )
                }
                item(span = StaggeredGridItemSpan.FullLine) {
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
fun NoteListFloatingActionButtons(
    onOpenVoiceAi: () -> Unit,
    onCreateNote: () -> Unit,
) {
    val animeStyle = LocalAnimeStyle.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FloatingActionButton(
            onClick = onOpenVoiceAi,
            modifier = Modifier
                .size(48.dp)
                .testTag("voice_ai_fab"),
            shape = CircleShape,
            containerColor = if (animeStyle.enabled) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
            contentColor = if (animeStyle.enabled) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            },
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = 2.dp,
                pressedElevation = 4.dp,
            ),
        ) {
            Icon(
                imageVector = Icons.Outlined.Mic,
                contentDescription = "AI 语音速记",
                modifier = Modifier.size(22.dp),
            )
        }
        if (animeStyle.enabled) {
            Surface(
                onClick = onCreateNote,
                shape = CircleShape,
                shadowElevation = 6.dp,
                color = Color.Transparent,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(
                            Brush.linearGradient(
                                listOf(animeStyle.gradientStart, animeStyle.gradientEnd),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "新建",
                        tint = Color.White,
                    )
                }
            }
        } else {
            FloatingActionButton(
                onClick = onCreateNote,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 2.dp,
                    pressedElevation = 4.dp,
                ),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "新建")
            }
        }
    }
}
