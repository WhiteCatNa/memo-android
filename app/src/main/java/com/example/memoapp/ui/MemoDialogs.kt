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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.TagEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
internal fun TagManagerDialog(
    allTags: List<TagEntity>,
    selectedTags: List<TagEntity>,
    onDismiss: () -> Unit,
    onApply: (List<Long>) -> Unit,
    onCreateTag: (String, String, ((Long) -> Unit)?) -> Unit,
    onUpdateTag: (TagEntity, String, String) -> Unit,
    onDeleteTag: (TagEntity) -> Unit,
) {
    var selectedIds by remember {
        mutableStateOf(selectedTags.map { it.id }.toSet())
    }
    var newIcon by remember { mutableStateOf(TagEntity.DEFAULT_ICON) }
    var newName by remember { mutableStateOf("") }
    var editingTag by remember { mutableStateOf<TagEntity?>(null) }
    var deletingTag by remember { mutableStateOf<TagEntity?>(null) }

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
        AlertDialog(
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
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

    AlertDialog(
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        onDismissRequest = onDismiss,
        title = { Text("管理标签") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                                )
                                IconButton(onClick = { editingTag = tag }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "编辑标签")
                                }
                                IconButton(onClick = { deletingTag = tag }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "删除标签")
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
                        colors = memoFieldColors(),
                        value = newIcon,
                        onValueChange = { newIcon = it.take(4) },
                        modifier = Modifier.width(76.dp),
                        singleLine = true,
                        shape = MemoCompactInputShape,
                        label = { Text("图标") },
                    )
                    OutlinedTextField(
                        colors = memoFieldColors(),
                        value = newName,
                        onValueChange = { newName = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = MemoInputShape,
                        label = { Text("名称") },
                    )
                }
                TextButton(
                    enabled = newName.isNotBlank(),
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
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Text("新建并选中")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(selectedIds.filter { id -> allTags.any { it.id == id } }) }) {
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

    AlertDialog(
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                        colors = memoFieldColors(),
                    value = icon,
                    onValueChange = { icon = it.take(4) },
                    singleLine = true,
                    shape = MemoCompactInputShape,
                    label = { Text("图标") },
                )
                OutlinedTextField(
                        colors = memoFieldColors(),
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
                enabled = name.isNotBlank(),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderDialog(
    initialReminderAt: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    onClear: () -> Unit,
) {
    var reminderTime by rememberSaveable(initialReminderAt) {
        mutableLongStateOf(initialReminderAt ?: (System.currentTimeMillis() + 60 * 60 * 1000))
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val selected = Calendar.getInstance().apply { timeInMillis = reminderTime }

    if (showDatePicker) {
        val utcDay = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(selected.get(Calendar.YEAR), selected.get(Calendar.MONTH), selected.get(Calendar.DAY_OF_MONTH))
        }
        val dateState = rememberDatePickerState(initialSelectedDateMillis = utcDay.timeInMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    enabled = dateState.selectedDateMillis != null,
                    onClick = {
                        dateState.selectedDateMillis?.let { millis ->
                            val day = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
                            reminderTime = Calendar.getInstance().apply {
                                timeInMillis = reminderTime
                                set(Calendar.YEAR, day.get(Calendar.YEAR))
                                set(Calendar.MONTH, day.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, day.get(Calendar.DAY_OF_MONTH))
                            }.timeInMillis
                        }
                        error = null
                        showDatePicker = false
                    },
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = selected.get(Calendar.HOUR_OF_DAY),
            initialMinute = selected.get(Calendar.MINUTE),
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("选择时间") },
            text = {
                Column(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .verticalScroll(rememberScrollState()),
                ) { TimeInput(state = timeState) }
            },
            confirmButton = {
                TextButton(onClick = {
                    reminderTime = Calendar.getInstance().apply {
                        timeInMillis = reminderTime
                        set(Calendar.HOUR_OF_DAY, timeState.hour)
                        set(Calendar.MINUTE, timeState.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    error = null
                    showTimePicker = false
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("取消") }
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = { Icon(Icons.Outlined.Alarm, contentDescription = null) },
        title = { Text("设置提醒") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "选一个时间，让想法准时回来。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onClick = {
                        reminderTime = System.currentTimeMillis() + 60 * 60 * 1000
                        error = null
                    }) { Text("一小时后") }
                    TextButton(onClick = {
                        reminderTime = Calendar.getInstance().apply {
                            add(Calendar.DAY_OF_YEAR, 1)
                            set(Calendar.HOUR_OF_DAY, 9)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                        error = null
                    }) { Text("明早 9 点") }
                }
                Button(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MemoInputShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Text(
                        SimpleDateFormat("yyyy年M月d日 EEEE", Locale.getDefault()).format(Date(reminderTime)),
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                Button(
                    onClick = { showTimePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MemoInputShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Text(
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(reminderTime)),
                        modifier = Modifier.padding(vertical = 6.dp),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (reminderTime <= System.currentTimeMillis()) {
                    error = "请选择未来的时间。"
                } else {
                    onConfirm(reminderTime)
                }
            }) { Text("保存提醒") }
        },
        dismissButton = {
            Row {
                if (initialReminderAt != null) {
                    TextButton(onClick = onClear) { Text("清除") }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}
