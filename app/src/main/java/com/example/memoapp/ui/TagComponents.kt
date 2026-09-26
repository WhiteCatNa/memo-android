package com.example.memoapp.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.TagEntity
import com.example.memoapp.ui.glass.GlassDialog

@Composable
fun TagSection(
    tags: List<TagEntity>,
    onManage: () -> Unit,
) {
    Column {
        MetadataRow(
            label = "标签",
            value = if (tags.isEmpty()) "未分类" else tags.joinToString("  ") { "${it.icon} ${it.name}" },
            actionLabel = if (tags.isEmpty()) "添加" else "管理",
            onClick = onManage,
        )
        if (tags.isNotEmpty()) {
            TagChipRow(
                tags = tags,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
fun TagChipRow(
    tags: List<TagEntity>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tags.forEach { tag ->
            AssistChip(
                onClick = {},
                label = { Text("${tag.icon} ${tag.name}") },
                shape = MemoInputShape,
            )
        }
    }
}

@Composable
fun TagManagerDialog(
    allTags: List<TagEntity>,
    selectedTags: List<TagEntity>,
    onDismiss: () -> Unit,
    onApply: (List<Long>) -> Unit,
    onCreateTag: (String, String, ((Long) -> Unit)?) -> Unit,
    onUpdateTag: (TagEntity, String, String) -> Unit,
    onDeleteTag: (TagEntity) -> Unit,
) {
    var selectedIds by remember(selectedTags) {
        mutableStateOf(selectedTags.map { it.id }.toSet())
    }
    var newIcon by remember { mutableStateOf(TagEntity.DEFAULT_ICON) }
    var newName by remember { mutableStateOf("") }
    var editingTag by remember { mutableStateOf<TagEntity?>(null) }
    var deletingTag by remember { mutableStateOf<TagEntity?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        if (editingTag == null && deletingTag == null) {
            GlassDialog(
                onDismissRequest = onDismiss,
                title = { Text("管理标签") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "为这条备忘录选择标签",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (allTags.isEmpty()) {
                        Text(
                            text = "还没有标签，可以先新建一个。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        allTags.forEach { tag ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilterChip(
                                    selected = selectedIds.contains(tag.id),
                                    onClick = {
                                        selectedIds = if (selectedIds.contains(tag.id)) {
                                            selectedIds - tag.id
                                        } else {
                                            selectedIds + tag.id
                                        }
                                    },
                                    label = { Text("${tag.icon} ${tag.name}") },
                                    modifier = Modifier.weight(1f),
                                    shape = MemoInputShape,
                                )
                                IconButton(onClick = { editingTag = tag }) {
                                    Icon(Icons.Default.Edit, contentDescription = "编辑标签")
                                }
                                IconButton(onClick = { deletingTag = tag }) {
                                    Icon(Icons.Default.Delete, contentDescription = "删除标签")
                                }
                            }
                        }
                    }
                }
                Text(
                    text = "新建标签",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newIcon,
                        onValueChange = { newIcon = it.take(4) },
                        modifier = Modifier.width(76.dp),
                        singleLine = true,
                        shape = MemoInputShape,
                        label = { Text("图标") },
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = MemoInputShape,
                        label = { Text("名称") },
                    )
                }
                TextButton(
                    onClick = {
                        val name = newName.trim()
                        if (name.isNotBlank()) {
                            onCreateTag(name, newIcon) { tagId ->
                                selectedIds = selectedIds + tagId
                            }
                            newName = ""
                            newIcon = TagEntity.DEFAULT_ICON
                        }
                    },
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("新建并选中")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(selectedIds.toList()) }) {
                Text("保存")
            }
        },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("取消")
                    }
                },
            )
        }
        editingTag?.let { tag ->
            TagEditDialog(
                title = "编辑标签",
                initialName = tag.name,
                initialIcon = tag.icon,
                onDismiss = { editingTag = null },
                onConfirm = { name, icon ->
                    editingTag = null
                    onUpdateTag(tag, name, icon)
                },
            )
        }
        deletingTag?.let { tag ->
            GlassDialog(
                onDismissRequest = { deletingTag = null },
                title = { Text("删除标签？") },
                text = { Text("删除“${tag.icon} ${tag.name}”后，笔记不会被删除，只会移除这个标签。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            selectedIds = selectedIds - tag.id
                            deletingTag = null
                            onDeleteTag(tag)
                        },
                    ) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deletingTag = null }) {
                        Text("取消")
                    }
                },
            )
        }
    }
}

@Composable
private fun TagEditDialog(
    title: String,
    initialName: String,
    initialIcon: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var icon by remember(initialIcon) { mutableStateOf(initialIcon) }
    var name by remember(initialName) { mutableStateOf(initialName) }

    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = icon,
                    onValueChange = { icon = it.take(4) },
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("图标") },
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("名称") },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name, icon)
                    }
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}
