package com.example.memoapp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.TagEntity
import com.example.memoapp.ui.glass.GlassMotion
import com.example.memoapp.ui.glass.GlassSnackbarHost
import com.example.memoapp.ui.glass.GlassSurface
import com.example.memoapp.ui.glass.GlassTopBar
import com.example.memoapp.ui.glass.ProvideHazeState
import com.example.memoapp.ui.glass.memoHazeSource
import com.example.memoapp.ui.glass.rememberGlassScroll
import com.example.memoapp.ui.glass.rememberMemoHazeState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun NoteListScreen(
    viewModel: MemoViewModel,
    onOpenNote: (Long) -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val notes by viewModel.notes.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val tags by viewModel.tags.collectAsState()
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val pendingDelete by viewModel.pendingDelete.collectAsState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scheme = MaterialTheme.colorScheme
    val hazeState = rememberMemoHazeState()
    val listState = rememberLazyListState()
    val glassScroll = rememberGlassScroll(listState)
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val showFabLabel = glassScroll.fabExpanded || notes.isEmpty()
    val fabWidth by animateDpAsState(
        targetValue = if (showFabLabel) 112.dp else 56.dp,
        animationSpec = spring(dampingRatio = GlassMotion.Damping, stiffness = Spring.StiffnessMedium),
        label = "fab-width",
    )
    val drawerProgress by animateFloatAsState(
        targetValue = if (drawerState.targetValue == DrawerValue.Open) 1f else 0f,
        animationSpec = spring(dampingRatio = GlassMotion.Damping, stiffness = Spring.StiffnessMedium),
        label = "drawer-progress",
    )

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    LaunchedEffect(pendingDelete?.token) {
        val pending = pendingDelete ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = "已删除备忘录",
            actionLabel = "撤销",
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoPendingDelete(pending.token)
        } else {
            viewModel.commitPendingDelete(pending.token)
        }
    }

    ProvideHazeState(hazeState) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            scrimColor = Color.Black.copy(alpha = 0.12f),
            drawerContent = {
                MemoDrawer(
                    selectedFilter = selectedFilter,
                    tags = tags,
                    onSelectFilter = {
                        viewModel.setFilter(it)
                        scope.launch { drawerState.close() }
                    },
                )
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val scale = 1f - 0.04f * drawerProgress
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    },
            ) {
                Scaffold(
                    floatingActionButton = {
                        GlassSurface(
                            modifier = Modifier
                                .navigationBarsPadding()
                                .size(width = fabWidth, height = 56.dp),
                            shape = RoundedCornerShape(28.dp),
                            tint = scheme.primary.copy(alpha = 0.50f),
                            blurRadius = 16.dp,
                            shadowElevation = 14.dp,
                            pressedScale = true,
                            onClick = { viewModel.createNote(onOpenNote) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = if (showFabLabel) null else "新建",
                                    tint = scheme.onPrimary,
                                )
                                AnimatedVisibility(visible = showFabLabel) {
                                    Text(
                                        text = "新建",
                                        color = scheme.onPrimary,
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                }
                            }
                        }
                    },
                    containerColor = scheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = {
                        GlassSnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.navigationBarsPadding(),
                        )
                    },
                ) { _ ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .memoHazeSource(hazeState),
                    ) {
                        if (notes.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = statusTop + 120.dp),
                            ) {
                                EmptyState(
                                    hasQuery = query.isNotBlank(),
                                    filterTitle = selectedFilter.title,
                                    onCreate = { viewModel.createNote(onOpenNote) },
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = statusTop + 120.dp,
                                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(notes, key = { it.note.id }) { note ->
                                    NoteRow(
                                        noteWithTags = note,
                                        onClick = { onOpenNote(note.note.id) },
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedVisibilityScope = animatedVisibilityScope,
                                    )
                                }
                            }
                        }
                    }
                }
                Column(modifier = Modifier.align(Alignment.TopCenter)) {
                    GlassTopBar(
                        scrollProgress = glassScroll.progress,
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Default.Menu, contentDescription = "打开分类")
                            }
                        },
                        title = {
                            Column(modifier = Modifier.padding(start = 4.dp)) {
                                Text(
                                    text = "备忘录",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = selectedFilter.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                    GlassSurface(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(top = 8.dp, bottom = 8.dp)
                            .fillMaxWidth(),
                        shape = MemoSearchShape,
                        tint = scheme.surface.copy(alpha = 0.04f + 0.05f * glassScroll.progress),
                        blurRadius = 4.dp + (4.dp * glassScroll.progress),
                        shadowElevation = 16.dp,
                    ) {
                        TextField(
                            value = query,
                            onValueChange = viewModel::setSearchQuery,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = MemoSearchShape,
                            placeholder = { Text("搜索标题、正文或待办") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (query.isNotBlank()) {
                                    IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "清空搜索")
                                    }
                                }
                            },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent,
                            ),
                        )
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
    val scheme = MaterialTheme.colorScheme
    ModalDrawerSheet(
        drawerContainerColor = Color.Transparent,
        drawerTonalElevation = 0.dp,
        drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
            tint = scheme.surface.copy(alpha = 0.42f),
            blurRadius = 28.dp,
            layerZIndex = 2f,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "整理",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                DrawerItem("全部", "📝", selectedFilter.type == NoteFilterType.ALL) {
                    onSelectFilter(NoteFilter.All)
                }
                DrawerItem("已置顶", "📌", selectedFilter.type == NoteFilterType.PINNED) {
                    onSelectFilter(NoteFilter.Pinned)
                }
                DrawerItem("有提醒", "⏰", selectedFilter.type == NoteFilterType.REMINDERS) {
                    onSelectFilter(NoteFilter.Reminders)
                }
                DrawerItem("未分类", "📄", selectedFilter.type == NoteFilterType.UNTAGGED) {
                    onSelectFilter(NoteFilter.Untagged)
                }
                DrawerItem("已归档", "📦", selectedFilter.type == NoteFilterType.ARCHIVED) {
                    onSelectFilter(NoteFilter.Archived)
                }
                Text(
                    text = "标签",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                )
                if (tags.isEmpty()) {
                    Text(
                        text = "还没有标签",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                } else {
                    tags.forEach { tag ->
                        DrawerItem(
                            label = tag.name,
                            icon = tag.icon,
                            selected = selectedFilter.type == NoteFilterType.TAG && selectedFilter.tagId == tag.id,
                        ) {
                            onSelectFilter(NoteFilter.tag(tag))
                        }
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
    selected: Boolean,
    onClick: () -> Unit,
) {
    if (selected) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
            captureBlur = false,
            shadowElevation = 0.dp,
            pressedScale = true,
            onClick = onClick,
        ) {
            DrawerItemLabel(icon = icon, label = label, selected = true)
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .clickable(onClick = onClick),
        ) {
            DrawerItemLabel(icon = icon, label = label, selected = false)
        }
    }
}

@Composable
private fun DrawerItemLabel(
    icon: String,
    label: String,
    selected: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(icon, style = MaterialTheme.typography.titleMedium)
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyState(
    hasQuery: Boolean,
    filterTitle: String,
    onCreate: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer),
            ) {
                Icon(
                    imageVector = if (hasQuery) Icons.Outlined.SearchOff else Icons.Outlined.EditNote,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp),
                )
            }
            Text(
                text = if (hasQuery) "没有找到匹配的备忘录" else "${filterTitle}还没有备忘录",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
            )
            Text(
                text = if (hasQuery) "试试标题、正文或待办里的其他关键词" else "点右下角写第一条",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            if (!hasQuery) {
                FilledTonalButton(onClick = onCreate) {
                    Text("新建")
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun NoteRow(
    noteWithTags: NoteWithTags,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val note = noteWithTags.note
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = GlassMotion.Damping, stiffness = Spring.StiffnessMedium),
        label = "card-press",
    )
    with(sharedTransitionScope) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .sharedBounds(
                    sharedContentState = rememberSharedContentState(key = "note-${note.id}"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ ->
                        spring(dampingRatio = GlassMotion.Damping, stiffness = Spring.StiffnessMedium)
                    },
                )
                .clickable(
                    interactionSource = interaction,
                    indication = ripple(),
                    onClick = onClick,
                ),
            shape = MemoCardShape,
            colors = CardDefaults.cardColors(
                containerColor = if (note.isPinned) {
                    scheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    scheme.surfaceContainerLowest
                },
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (note.isPinned) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = scheme.primary,
                        )
                    }
                    Text(
                        text = note.title.ifBlank { "无标题备忘录" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 28.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (note.body.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = note.body,
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 20.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (noteWithTags.tags.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    TagChipRow(tags = noteWithTags.tags)
                }
                val todoItems = noteWithTags.todos.filter { it.text.isNotBlank() }
                if (todoItems.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "待办 ${todoItems.count { it.isDone }}/${todoItems.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = buildString {
                        append("编辑于 ${formatShortTime(note.updatedAt)}")
                        note.reminderAt?.let {
                            append(" · 提醒 ${formatShortTime(it)}")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
