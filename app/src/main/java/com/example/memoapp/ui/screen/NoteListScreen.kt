package com.example.memoapp.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.NoteCounts
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteSortOrder
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.TagWithCount
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.components.EmptyState
import com.example.memoapp.ui.components.MemoInputShape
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
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showSortMenu by remember { mutableStateOf(false) }
    var actionTargetNote by remember { mutableStateOf<NoteWithTags?>(null) }
    var deletingTargetNote by remember { mutableStateOf<NoteWithTags?>(null) }

    // 侧边抽屉展开时优先响应系统返回键关闭抽屉，而不是直接退出应用
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    actionTargetNote?.let { target ->
        val note = target.note
        AlertDialog(
            onDismissRequest = { actionTargetNote = null },
            title = { Text(note.title.ifBlank { "无标题备忘录" }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            actionTargetNote = null
                            val nextPinned = !note.isPinned
                            viewModel.setPinned(note.id, nextPinned)
                            onShowMessage(if (nextPinned) "已置顶" else "已取消置顶", null, null)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (note.isPinned) "取消置顶" else "置顶备忘录")
                    }
                    TextButton(
                        onClick = {
                            actionTargetNote = null
                            viewModel.duplicateNote(note.id) {
                                onShowMessage("已创建备忘录副本", null, null)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("复制一份")
                    }
                    TextButton(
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
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (note.isArchived) "取消归档" else "移入归档")
                    }
                    TextButton(
                        onClick = {
                            actionTargetNote = null
                            deletingTargetNote = target
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("删除备忘录", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTargetNote = null }) {
                    Text("关闭")
                }
            },
        )
    }

    deletingTargetNote?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingTargetNote = null },
            title = { Text("删除备忘录？") },
            text = { Text("将永久删除“${target.note.title.ifBlank { "无标题备忘录" }}”及其关联图片，无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingTargetNote = null
                        viewModel.deleteNote(target.note.id) {
                            onShowMessage("已删除备忘录", null, null)
                        }
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingTargetNote = null }) {
                    Text("取消")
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
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "打开分类")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = "备忘录",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = if (sortOrder == NoteSortOrder.UPDATED_DESC) {
                                    selectedFilter.title
                                } else {
                                    "${selectedFilter.title} · ${sortOrder.label}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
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
                            ) {
                                NoteSortOrder.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        trailingIcon = {
                                            if (option == sortOrder) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "当前排序",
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
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { viewModel.createNote { noteId -> onOpenNote(noteId, true) } },
                ) {
                    Icon(Icons.Default.Add, contentDescription = "新建")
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
                OutlinedTextField(
                    value = query,
                    onValueChange = viewModel::setSearchQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("搜索标题、正文或待办") },
                    trailingIcon = {
                        if (query.isNotBlank()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Close, contentDescription = "清空搜索")
                            }
                        }
                    },
                )

                Spacer(Modifier.height(12.dp))

                if (notes.isEmpty()) {
                    EmptyState(hasQuery = query.isNotBlank(), filterTitle = selectedFilter.title)
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(notes, key = { it.note.id }) { note ->
                            NoteRow(
                                noteWithTags = note,
                                onClick = { onOpenNote(note.note.id, false) },
                                onLongClick = { actionTargetNote = note },
                            )
                        }
                        item {
                            Spacer(Modifier.height(80.dp))
                        }
                    }
                }
            }
        }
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
        drawerContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "整理",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            DrawerItem("全部", "📝", noteCounts.allCount, selectedFilter.type == NoteFilterType.ALL) {
                onSelectFilter(NoteFilter.All)
            }
            DrawerItem("已置顶", "📌", noteCounts.pinnedCount, selectedFilter.type == NoteFilterType.PINNED) {
                onSelectFilter(NoteFilter.Pinned)
            }
            DrawerItem("有提醒", "⏰", noteCounts.remindersCount, selectedFilter.type == NoteFilterType.REMINDERS) {
                onSelectFilter(NoteFilter.Reminders)
            }
            DrawerItem("未分类", "📄", noteCounts.untaggedCount, selectedFilter.type == NoteFilterType.UNTAGGED) {
                onSelectFilter(NoteFilter.Untagged)
            }
            DrawerItem("已归档", "📦", noteCounts.archivedCount, selectedFilter.type == NoteFilterType.ARCHIVED) {
                onSelectFilter(NoteFilter.Archived)
            }
            Text(
                text = "标签",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
            )
            if (tagsWithCount.isEmpty()) {
                Text(
                    text = "还没有标签",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            } else {
                tagsWithCount.forEach { item ->
                    DrawerItem(
                        label = item.tag.name,
                        icon = item.tag.icon,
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
    icon: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = { Text(label) },
        icon = { Text(icon, style = MaterialTheme.typography.titleMedium) },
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
    )
}
