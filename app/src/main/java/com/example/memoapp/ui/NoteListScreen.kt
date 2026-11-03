package com.example.memoapp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.TagEntity
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun NoteListScreen(
    viewModel: MemoViewModel,
    onOpenNote: (Long) -> Unit,
) {
    val notes by viewModel.notes.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val tags by viewModel.tags.collectAsState()
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    val createNote = { viewModel.createNote(onOpenNote) }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            MemoDrawer(
                selectedFilter = selectedFilter,
                tags = tags,
                onSelectFilter = {
                    viewModel.setFilter(it)
                    scope.launch {
                        drawerState.close()
                        listState.animateScrollToItem(0)
                    }
                },
            )
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {
                            focus.clearFocus()
                            scope.launch { drawerState.open() }
                        }) {
                            Icon(Icons.Outlined.Menu, contentDescription = "打开分类")
                        }
                    },
                    title = {
                        Text(
                            text = "memo",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = createNote,
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text("新建笔记") },
                    shape = MaterialTheme.shapes.large,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { padding ->
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize()
                        .testTag("note-list"),
                    contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "header") {
                        Column {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = if (selectedFilter.type == NoteFilterType.ALL) "全部笔记" else selectedFilter.title,
                                    style = MaterialTheme.typography.headlineLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${notes.size} 篇",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                            }
                            Spacer(Modifier.height(20.dp))
                            OutlinedTextField(
                                value = query,
                                onValueChange = viewModel::setSearchQuery,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = "搜索笔记" },
                                singleLine = true,
                                shape = MemoInputShape,
                                placeholder = { Text("搜索标题或正文") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Search, contentDescription = null)
                                },
                                trailingIcon = {
                                    if (query.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                            Icon(Icons.Outlined.Close, contentDescription = "清空搜索")
                                        }
                                    }
                                },
                                colors = memoFieldColors(),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    NoteFilter.All to Icons.Outlined.Description,
                                    NoteFilter.Pinned to Icons.Outlined.PushPin,
                                    NoteFilter.Reminders to Icons.Outlined.Alarm,
                                ).forEach { (filter, icon) ->
                                    FilterChip(
                                        selected = selectedFilter.type == filter.type,
                                        onClick = { viewModel.setFilter(filter) },
                                        label = { Text(filter.title) },
                                        leadingIcon = {
                                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        shape = MemoCompactInputShape,
                                        colors = memoFilterColors(),
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
        
                        }
                    }
                    if (notes.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(
                                hasQuery = query.isNotBlank(),
                                filterTitle = selectedFilter.title,
                                onCreate = createNote,
                                onClearQuery = { viewModel.setSearchQuery("") },
                            )
                        }
                    } else {
                        items(notes, key = { it.note.id }) { note ->
                            NoteRow(
                                noteWithTags = note,
                                onClick = { onOpenNote(note.note.id) },
                                modifier = Modifier.animateItem(),
                            )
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
    tags: List<TagEntity>,
    onSelectFilter: (NoteFilter) -> Unit,
) {
    ModalDrawerSheet(
        modifier = Modifier.widthIn(max = 320.dp),
        drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(12.dp).size(24.dp),
                    )
                }
                Column {
                    Text("memo", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "留住每一个想法",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val filters = listOf(
                NoteFilter.All to Icons.Outlined.Description,
                NoteFilter.Pinned to Icons.Outlined.PushPin,
                NoteFilter.Reminders to Icons.Outlined.Alarm,
                NoteFilter.Untagged to Icons.Outlined.FolderOpen,
                NoteFilter.Archived to Icons.Outlined.Archive,
            )
            filters.forEach { (filter, icon) ->
                NavigationDrawerItem(
                    label = { Text(filter.title) },
                    icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    selected = selectedFilter.type == filter.type,
                    onClick = { onSelectFilter(filter) },
                    shape = MemoCompactInputShape,
                    colors = memoDrawerColors(),
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Text(
                "我的标签",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (tags.isEmpty()) {
                Text(
                    "在笔记中添加标签，\n让想法井井有条。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            } else {
                tags.forEach { tag ->
                    NavigationDrawerItem(
                        label = { Text(tag.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        icon = { Text(tag.icon, style = MaterialTheme.typography.titleMedium) },
                        selected = selectedFilter.type == NoteFilterType.TAG && selectedFilter.tagId == tag.id,
                        onClick = { onSelectFilter(NoteFilter.tag(tag)) },
                        shape = MemoCompactInputShape,
                        colors = memoDrawerColors(),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyState(
    hasQuery: Boolean,
    filterTitle: String,
    onCreate: () -> Unit,
    onClearQuery: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Icon(
                imageVector = if (hasQuery) Icons.Outlined.Search else Icons.Outlined.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(24.dp).size(32.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            if (hasQuery) "没有找到相关笔记" else "从一个想法开始",
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (hasQuery) "换个关键词，再找找看。" else "「$filterTitle」里还没有笔记，写下此刻的想法吧。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        TextButton(onClick = if (hasQuery) onClearQuery else onCreate) {
            Text(if (hasQuery) "清空搜索" else "新建一篇笔记")
        }
    }
}

@Composable
private fun NoteRow(
    noteWithTags: NoteWithTags,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val note = noteWithTags.note
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = note.title.ifBlank { "无标题笔记" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (note.isPinned) {
                    Icon(
                        Icons.Outlined.PushPin,
                        contentDescription = "已置顶",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (note.body.isNotBlank()) {
                Text(
                    text = note.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (noteWithTags.tags.isNotEmpty()) {
                TagChipRow(tags = noteWithTags.tags)
            }
            Text(
                text = "编辑于 ${formatShortTime(note.updatedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            note.reminderAt?.let { reminderAt ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Outlined.Alarm,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "${if (note.reminderDone) "已提醒" else "提醒"} ${formatShortTime(reminderAt)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
