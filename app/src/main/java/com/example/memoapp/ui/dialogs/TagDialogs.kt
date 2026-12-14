package com.example.memoapp.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.TagEntity
import com.example.memoapp.ui.components.MemoCompactInputShape
import com.example.memoapp.ui.components.MemoDialogShape
import com.example.memoapp.ui.components.MemoInputShape

@Composable
fun TagManagerDialog(
    allTags: List<TagEntity>,
    selectedTags: List<TagEntity>,
    onDismiss: () -> Unit,
    onApply: (List<Long>) -> Unit,
    onCreateTag: (String, String, ((Long) -> Unit)?) -> Unit,
    onUpdateTag: (TagEntity, String, String) -> Unit,
    onDeleteTag: (TagEntity) -> Unit,
    manageOnly: Boolean = false,
) {
    var selectedIds by remember {
        mutableStateOf(selectedTags.mapNotNull { tag -> tag.id.takeIf { it > 0L } }.toSet())
    }
    var knownTagIds by remember {
        mutableStateOf(allTags.mapNotNull { tag -> tag.id.takeIf { it > 0L } }.toSet())
    }
    var pendingCreatedTagIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var isCreatingTag by remember { mutableStateOf(false) }
    var pendingCreatedNamesLower by remember { mutableStateOf<Set<String>>(emptySet()) }
    var newName by remember { mutableStateOf("") }
    var editingTag by remember { mutableStateOf<TagEntity?>(null) }
    var deletingTag by remember { mutableStateOf<TagEntity?>(null) }

    LaunchedEffect(allTags) {
        val currentIds = allTags.mapNotNull { tag -> tag.id.takeIf { it > 0L } }.toSet()
        val removedIds = knownTagIds - currentIds
        if (removedIds.isNotEmpty()) {
            selectedIds = selectedIds - removedIds
            pendingCreatedTagIds = pendingCreatedTagIds - removedIds
        }
        pendingCreatedTagIds = pendingCreatedTagIds - currentIds
        knownTagIds = currentIds
        if (pendingCreatedNamesLower.isNotEmpty()) {
            val currentLowerNames = allTags.mapTo(hashSetOf()) { it.name.trim().lowercase() }
            pendingCreatedNamesLower = pendingCreatedNamesLower - currentLowerNames
        }
    }

    val validTagIds = remember(allTags, pendingCreatedTagIds) {
        buildSet {
            allTags.forEach { tag ->
                if (tag.id > 0L) add(tag.id)
            }
            pendingCreatedTagIds.forEach { id ->
                if (id > 0L) add(id)
            }
        }
    }
    val effectiveSelectedIds = remember(selectedIds, validTagIds) {
        selectedIds.filterTo(linkedSetOf()) { it > 0L && it in validTagIds }
    }
    val duplicateNewName = remember(newName, allTags, pendingCreatedNamesLower) {
        val trimmed = newName.trim()
        val lower = trimmed.lowercase()
        trimmed.isNotEmpty() && (
            lower in pendingCreatedNamesLower ||
                allTags.any { it.name.trim().equals(trimmed, ignoreCase = true) }
            )
    }

    editingTag?.let { tag ->
        val existingOtherNames = remember(allTags, tag.id) {
            allTags.filter { it.id != tag.id }.map { it.name.trim().lowercase() }.toSet()
        }
        TagEditDialog(
            title = "重命名标签",
            initialName = tag.name,
            existingLowerNames = existingOtherNames,
            onDismiss = { editingTag = null },
            onConfirm = { name ->
                editingTag = null
                onUpdateTag(tag, name, TagEntity.DEFAULT_ICON)
            },
        )
        return
    }

    deletingTag?.let { tag ->
        AlertDialog(
            onDismissRequest = { deletingTag = null },
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            icon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("删除标签？") },
            text = {
                Text(
                    text = "删除“${tag.name}”后，关联的备忘录不会被删除，仅移除此标签。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedIds = selectedIds - tag.id
                        pendingCreatedTagIds = pendingCreatedTagIds - tag.id
                        deletingTag = null
                        onDeleteTag(tag)
                    },
                ) {
                    Text("确认删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingTag = null }) {
                    Text("取消")
                }
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MemoDialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(if (manageOnly) "管理标签" else "选择标签") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (allTags.isEmpty()) {
                        Text(
                            text = "暂无标签，可在下方直接创建。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        allTags.forEach { tag ->
                            val isSelected = effectiveSelectedIds.contains(tag.id)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(if (manageOnly) Modifier else Modifier.toggleable(value = isSelected, role = Role.Checkbox) {
                                            selectedIds = if (isSelected) {
                                                selectedIds - tag.id
                                            } else {
                                                selectedIds + tag.id
                                            }
                                        }),
                                    shape = MemoCompactInputShape,
                                    color = if (!manageOnly && isSelected) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (!manageOnly && isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (!manageOnly && isSelected) Icons.Outlined.Check else Icons.Outlined.Tag,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = if (!manageOnly && isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                        Text(
                                            text = tag.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { editingTag = tag },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "编辑标签",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { deletingTag = tag },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "删除标签",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        isError = duplicateNewName,
                        shape = MemoInputShape,
                        label = { Text("新标签名称") },
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                    IconButton(
                        enabled = !isCreatingTag && newName.isNotBlank() && !duplicateNewName,
                        onClick = {
                            val name = newName.trim()
                            val lower = name.lowercase()
                            if (!isCreatingTag && name.isNotBlank() && !duplicateNewName && lower !in pendingCreatedNamesLower) {
                                isCreatingTag = true
                                pendingCreatedNamesLower = pendingCreatedNamesLower + lower
                                newName = ""
                                onCreateTag(name, TagEntity.DEFAULT_ICON) { tagId ->
                                    isCreatingTag = false
                                    if (!manageOnly && tagId > 0L) {
                                        selectedIds = selectedIds + tagId
                                        pendingCreatedTagIds = pendingCreatedTagIds + tagId
                                    } else if (tagId <= 0L) {
                                        pendingCreatedNamesLower = pendingCreatedNamesLower - lower
                                    }
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "新建并选中",
                        )
                    }
                }
                if (duplicateNewName) {
                    Text(
                        text = "已存在同名标签",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            if (manageOnly) {
                TextButton(onClick = onDismiss) {
                    Text("完成")
                }
            } else {
                TextButton(onClick = { onApply(effectiveSelectedIds.toList()) }) {
                    Text("应用（${effectiveSelectedIds.size}）")
                }
            }
        },
        dismissButton = if (manageOnly) null else {
            {
                TextButton(onClick = onDismiss) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
    )
}

@Composable
private fun TagEditDialog(
    title: String,
    initialName: String,
    existingLowerNames: Set<String> = emptySet(),
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    val isDuplicate = remember(name, existingLowerNames) {
        val trimmed = name.trim().lowercase()
        trimmed.isNotEmpty() && trimmed in existingLowerNames
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MemoDialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = isDuplicate,
                    shape = MemoInputShape,
                    label = { Text("标签名称") },
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                )
                if (isDuplicate) {
                    Text(
                        text = "已存在同名标签",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && !isDuplicate,
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotBlank() && !isDuplicate) {
                        onConfirm(trimmed)
                    }
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

@Composable
internal fun BatchTagDialog(
    allTags: List<TagEntity>,
    noteCount: Int,
    onDismiss: () -> Unit,
    onSelectTag: (TagEntity) -> Unit,
    onCreateAndApply: (String) -> Unit,
) {
    var newTagName by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    val trimmed = newTagName.trim()
    val duplicateExists = trimmed.isNotEmpty() && allTags.any { it.name.trim().equals(trimmed, ignoreCase = true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MemoDialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("为已选 $noteCount 篇添加标签") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (allTags.isNotEmpty()) {
                    Text("选择标签即可应用", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        allTags.forEach { tag ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isSubmitting) {
                                        if (!isSubmitting) {
                                            isSubmitting = true
                                            onSelectTag(tag)
                                        }
                                    },
                                shape = MemoCompactInputShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Tag,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = tag.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newTagName,
                        onValueChange = { newTagName = it },
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        isError = duplicateExists,
                        shape = MemoInputShape,
                        placeholder = { Text("新建并应用标签") },
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                    IconButton(
                        enabled = !isSubmitting && trimmed.isNotEmpty() && !duplicateExists,
                        onClick = {
                            if (!isSubmitting && trimmed.isNotEmpty() && !duplicateExists) {
                                isSubmitting = true
                                val nameToCreate = trimmed
                                newTagName = ""
                                onCreateAndApply(nameToCreate)
                            }
                        },
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "新建并应用")
                    }
                }
                if (duplicateExists) {
                    Text(
                        text = "已存在同名标签，请直接在上方选择",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}
