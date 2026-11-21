package com.example.memoapp.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.NoteCounts
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteLayoutMode
import com.example.memoapp.data.NoteSortOrder
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.TagWithCount
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.components.EmptyState
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoDialogShape
import com.example.memoapp.ui.components.MemoPillShape
import com.example.memoapp.ui.components.MinimalSearchBar
import com.example.memoapp.ui.components.NoteRow
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteListScreen(
    viewModel: MemoViewModel,
    snackbarHostState: SnackbarHostState,
    onShowMessage: (String, String?, (() -> Unit)?) -> Unit,
    onOpenNote: (Long, Boolean) -> Unit,
) {
    val notes by viewModel.notes.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val tagsWithCount by viewModel.tagsWithCount.collectAsState()
    val noteCounts by viewModel.noteCounts.collectAsState()
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val layoutMode by viewModel.layoutMode.collectAsState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showSortMenu by remember { mutableStateOf(false) }
    var actionTargetNote by remember { mutableStateOf<NoteWithTags?>(null) }
    var permanentlyDeletingNote by remember { mutableStateOf<NoteWithTags?>(null) }
    var showEmptyTrashDialog by remember { mutableStateOf(false) }
    val isTrashView = selectedFilter.type == NoteFilterType.TRASH

    // 侧边抽屉展开时优先响应系统返回键关闭抽屉，而不是直接退出应用
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    actionTargetNote?.let { target ->
        val note = target.note
        ModalBottomSheet(
            onDismissRequest = { actionTargetNote = null },
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(top = 20.dp, bottom = 16.dp),
            ) {
                Text(
                    text = note.title.ifBlank { "无标题备忘录" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                if (note.isTrashed) {
                    BottomSheetActionRow(
                        icon = Icons.Outlined.Restore,
                        label = "恢复备忘录",
                        onClick = {
                            actionTargetNote = null
                            viewModel.restoreNote(note.id) {
                                onShowMessage("已恢复备忘录", null, null)
                            }
                        },
                    )
                    BottomSheetActionRow(
                        icon = Icons.Outlined.Visibility,
                        label = "查看内容",
                        onClick = {
                            actionTargetNote = null
                            onOpenNote(note.id, false)
                        },
                    )
                    BottomSheetActionRow(
                        icon = Icons.Outlined.DeleteForever,
                        label = "永久删除",
                        isDestructive = true,
                        onClick = {
                            actionTargetNote = null
                            permanentlyDeletingNote = target
                        },
                    )
                } else {
                    BottomSheetActionRow(
                        icon = Icons.Outlined.PushPin,
                        label = if (note.isPinned) "取消置顶" else "置顶备忘录",
                        onClick = {
                            actionTargetNote = null
                            val nextPinned = !note.isPinned
                            viewModel.setPinned(note.id, nextPinned)
                            onShowMessage(if (nextPinned) "已置顶" else "已取消置顶", null, null)
                        },
                    )
                    BottomSheetActionRow(
                        icon = Icons.Outlined.ContentCopy,
                        label = "复制一份",
                        onClick = {
                            actionTargetNote = null
                            viewModel.duplicateNote(note.id) {
                                onShowMessage("已创建副本", null, null)
                            }
                        },
                    )
                    BottomSheetActionRow(
                        icon = if (note.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                        label = if (note.isArchived) "取消归档" else "移入归档",
                        onClick = {
                            actionTargetNote = null
                            val nextArchived = !note.isArchived
                            viewModel.setArchived(note.id, nextArchived)
                            if (nextArchived) {
                                onShowMessage("已移入归档", "撤销") {
                                    viewModel.setArchived(note.id, archived = false)
                                }
                            } else {
                                onShowMessage("已取消归档", null, null)
                            }
                        },
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                    BottomSheetActionRow(
                        icon = Icons.Outlined.DeleteOutline,
                        label = "移入最近删除",
                        isDestructive = true,
                        onClick = {
                            actionTargetNote = null
                            viewModel.moveNoteToTrash(note.id) {
                                onShowMessage("已移入最近删除", "撤销") {
                                    viewModel.restoreNote(note.id)
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    permanentlyDeletingNote?.let { target ->
        AlertDialog(
            onDismissRequest = { permanentlyDeletingNote = null },
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("永久删除备忘录") },
            text = {
                Text(
                    text = "将彻底删除“${target.note.title.ifBlank { "无标题备忘录" }}”及其关联图片，无法恢复。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        permanentlyDeletingNote = null
                        viewModel.deleteNote(target.note.id) {
                            onShowMessage("已永久删除", null, null)
                        }
                    },
                ) {
                    Text("永久删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { permanentlyDeletingNote = null }) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("清空最近删除") },
            text = {
                Text(
                    text = "将永久清除回收站中的全部 ${noteCounts.trashCount} 篇备忘录及关联图片，无法恢复。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEmptyTrashDialog = false
                        viewModel.emptyTrash { removed ->
                            if (removed > 0) {
                                onShowMessage("已清空 $removed 篇备忘录", null, null)
                            }
                        }
                    },
                ) {
                    Text("全部清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashDialog = false }) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            MemoDrawer(
                selectedFilter = selectedFilter,
                noteCounts = noteCounts,
                tagsWithCount = tagsWithCount,
                onSelectFilter = {
                    viewModel.setFilter(it)
                    scope.launch { drawerState.close() }
                },
            )
        },
    ) {
        Scaffold(
            topBar = {
                val topTitle = if (selectedFilter.type == NoteFilterType.ALL) {
                    "备忘录"
                } else {
                    selectedFilter.title
                }
                val subtitle = if (isTrashView) {
                    "${notes.size} 篇待清理"
                } else {
                    "${notes.size} 篇 · ${sortOrder.label}"
                }

                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Outlined.Menu, contentDescription = "打开分类")
                        }
                    },
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = topTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = viewModel::toggleLayoutMode) {
                            Icon(
                                imageVector = if (layoutMode == NoteLayoutMode.LIST) {
                                    Icons.Outlined.GridView
                                } else {
                                    Icons.Outlined.ViewAgenda
                                },
                                contentDescription = if (layoutMode == NoteLayoutMode.LIST) {
                                    "切换双列卡片"
                                } else {
                                    "切换单列列表"
                                },
                            )
                        }
                        if (!isTrashView) {
                            Box {
                                IconButton(onClick = { showSortMenu = true }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Sort,
                                        contentDescription = "切换排序方式",
                                    )
                                }
                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false },
                                    containerColor = MaterialTheme.colorScheme.surface,
                                ) {
                                    NoteSortOrder.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(option.label) },
                                            trailingIcon = {
                                                if (option == sortOrder) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Check,
                                                        contentDescription = "当前排序",
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            },
                                            onClick = {
                                                showSortMenu = false
                                                viewModel.setSortOrder(option)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (!isTrashView) {
                    FloatingActionButton(
                        onClick = { viewModel.createNote { noteId -> onOpenNote(noteId, true) } },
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
            },
            containerColor = Color.Transparent,
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(4.dp))
                MinimalSearchBar(
                    query = query,
                    onQueryChange = viewModel::setSearchQuery,
                )

                if (isTrashView) {
                    Spacer(Modifier.height(10.dp))
                    TrashInfoBanner(
                        hasItems = noteCounts.trashCount > 0,
                        onEmptyTrash = { showEmptyTrashDialog = true },
                    )
                }

                Spacer(Modifier.height(14.dp))

                if (notes.isEmpty()) {
                    EmptyState(
                        hasQuery = query.isNotBlank(),
                        filterTitle = selectedFilter.title,
                        isTrash = isTrashView,
                    )
                } else if (layoutMode == NoteLayoutMode.LIST) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 88.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(notes, key = { it.note.id }) { note ->
                            NoteRow(
                                noteWithTags = note,
                                compact = false,
                                onClick = {
                                    if (note.note.isTrashed) {
                                        actionTargetNote = note
                                    } else {
                                        onOpenNote(note.note.id, false)
                                    }
                                },
                                onLongClick = { actionTargetNote = note },
                            )
                        }
                    }
                } else {
                    LazyVerticalStaggeredGrid(
                        columns = StaggeredGridCells.Fixed(2),
                        verticalItemSpacing = 10.dp,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 88.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(notes, key = { it.note.id }) { note ->
                            NoteRow(
                                noteWithTags = note,
                                compact = true,
                                onClick = {
                                    if (note.note.isTrashed) {
                                        actionTargetNote = note
                                    } else {
                                        onOpenNote(note.note.id, false)
                                    }
                                },
                                onLongClick = { actionTargetNote = note },
                            )
                        }
                        item(span = StaggeredGridItemSpan.FullLine) {
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrashInfoBanner(
    hasItems: Boolean,
    onEmptyTrash: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "此处的备忘录可随时恢复，也可永久清除",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (hasItems) {
                TextButton(onClick = onEmptyTrash) {
                    Text(
                        text = "清空",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomSheetActionRow(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = contentColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
        )
    }
}

@Composable
private fun MemoDrawer(
    selectedFilter: NoteFilter,
    noteCounts: NoteCounts,
    tagsWithCount: List<TagWithCount>,
    onSelectFilter: (NoteFilter) -> Unit,
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "备忘录",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "共 ${noteCounts.allCount} 篇在册记录",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(6.dp))

            DrawerItem(
                label = "全部",
                icon = Icons.AutoMirrored.Outlined.Notes,
                count = noteCounts.allCount,
                selected = selectedFilter.type == NoteFilterType.ALL,
            ) {
                onSelectFilter(NoteFilter.All)
            }
            DrawerItem(
                label = "已置顶",
                icon = Icons.Outlined.PushPin,
                count = noteCounts.pinnedCount,
                selected = selectedFilter.type == NoteFilterType.PINNED,
            ) {
                onSelectFilter(NoteFilter.Pinned)
            }
            DrawerItem(
                label = "有提醒",
                icon = Icons.Outlined.NotificationsNone,
                count = noteCounts.remindersCount,
                selected = selectedFilter.type == NoteFilterType.REMINDERS,
            ) {
                onSelectFilter(NoteFilter.Reminders)
            }
            DrawerItem(
                label = "未分类",
                icon = Icons.Outlined.FolderOpen,
                count = noteCounts.untaggedCount,
                selected = selectedFilter.type == NoteFilterType.UNTAGGED,
            ) {
                onSelectFilter(NoteFilter.Untagged)
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )

            DrawerItem(
                label = "已归档",
                icon = Icons.Outlined.Inventory2,
                count = noteCounts.archivedCount,
                selected = selectedFilter.type == NoteFilterType.ARCHIVED,
            ) {
                onSelectFilter(NoteFilter.Archived)
            }
            DrawerItem(
                label = "最近删除",
                icon = Icons.Outlined.DeleteOutline,
                count = noteCounts.trashCount,
                selected = selectedFilter.type == NoteFilterType.TRASH,
            ) {
                onSelectFilter(NoteFilter.Trash)
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )

            Text(
                text = "标签",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp),
            )
            if (tagsWithCount.isEmpty()) {
                Text(
                    text = "暂无标签",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            } else {
                tagsWithCount.forEach { item ->
                    DrawerItem(
                        label = item.tag.name,
                        icon = Icons.Outlined.Tag,
                        count = item.noteCount,
                        selected = selectedFilter.type == NoteFilterType.TAG && selectedFilter.tagId == item.tag.id,
                    ) {
                        onSelectFilter(NoteFilter.tag(item.tag))
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerItem(
    label: String,
    icon: ImageVector,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(19.dp),
            )
        },
        badge = {
            if (count > 0) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        selected = selected,
        onClick = onClick,
        shape = MemoPillShape,
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
            unselectedContainerColor = Color.Transparent,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
}
