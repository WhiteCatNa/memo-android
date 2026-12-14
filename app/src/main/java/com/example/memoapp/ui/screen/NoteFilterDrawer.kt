package com.example.memoapp.ui.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.NoteCounts
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.TagWithCount
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoPillShape
import com.example.memoapp.ui.components.drawableResOrNull

@Composable
fun NoteFilterDrawer(
    selectedFilter: NoteFilter,
    noteCounts: NoteCounts,
    tagsWithCount: List<TagWithCount>,
    backgroundSettings: BackgroundSettings = BackgroundSettings(preset = BackgroundPreset.DEFAULT),
    onSelectFilter: (NoteFilter) -> Unit,
    onManageTags: () -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenWorkspaceAi: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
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
            val drawerBannerRes = backgroundSettings.preset.drawableResOrNull()
            if (backgroundSettings.hasActiveWallpaper && drawerBannerRes != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .clip(MemoCardShape),
                ) {
                    Image(
                        painter = painterResource(id = drawerBannerRes),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.45f),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "白猫手帐 · ${backgroundSettings.preset.label}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                        )
                        Text(
                            text = "共 ${noteCounts.allCount} 篇在册记录",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                }
            } else {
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
            }

            Spacer(Modifier.height(6.dp))

            DrawerSectionTitle("分类")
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

            DrawerSectionTitle("收纳")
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "标签",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onManageTags) {
                    Text("管理", style = MaterialTheme.typography.labelMedium)
                }
            }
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

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )

            Text(
                text = "工具与偏好",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp),
            )
            DrawerItem(
                label = "从模板新建",
                icon = Icons.Outlined.Description,
                count = 0,
                selected = false,
                onClick = onOpenTemplates,
            )
            DrawerItem(
                label = "外观与背景",
                icon = Icons.Outlined.Palette,
                count = 0,
                selected = false,
                onClick = onOpenAppearance,
            )
            DrawerItem(
                label = "AI 全局问答与简报",
                icon = Icons.Outlined.AutoAwesome,
                count = 0,
                selected = false,
                onClick = onOpenWorkspaceAi,
            )
            DrawerItem(
                label = "AI 语音与 DeepSeek 设置",
                icon = Icons.Outlined.Mic,
                count = 0,
                selected = false,
                onClick = onOpenAiSettings,
            )
            DrawerSectionTitle("数据备份")
            DrawerItem(
                label = "导出完整备份 (.zip)",
                icon = Icons.Outlined.FileUpload,
                count = 0,
                selected = false,
                onClick = onExportBackup,
            )
            DrawerItem(
                label = "导入本地备份",
                icon = Icons.Outlined.FileDownload,
                count = 0,
                selected = false,
                onClick = onImportBackup,
            )
        }
    }
}

@Composable
private fun DrawerSectionTitle(title: String) {
    Text(
        text = title,
        modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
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
                    modifier = Modifier.widthIn(min = 28.dp),
                    textAlign = TextAlign.Center,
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
