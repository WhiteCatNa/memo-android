package com.example.memoapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Calendar

@Composable
fun ReminderSummary(
    reminderAt: Long?,
    reminderDone: Boolean,
    onClick: () -> Unit,
) {
    MetadataRow(
        label = "提醒",
        value = when {
            reminderAt == null -> "未设置"
            reminderDone -> "已提醒：${formatFullTime(reminderAt)}"
            else -> formatFullTime(reminderAt)
        },
        onClick = onClick,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderDialog(
    initialReminderAt: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    onClear: () -> Unit,
) {
    val initialCalendar = remember(initialReminderAt) {
        Calendar.getInstance().apply {
            timeInMillis = initialReminderAt ?: (System.currentTimeMillis() + 60 * 60 * 1000)
        }
    }
    var year by rememberSaveable(initialReminderAt) {
        mutableStateOf(initialCalendar.get(Calendar.YEAR).toString())
    }
    var month by rememberSaveable(initialReminderAt) {
        mutableStateOf((initialCalendar.get(Calendar.MONTH) + 1).toString())
    }
    var day by rememberSaveable(initialReminderAt) {
        mutableStateOf(initialCalendar.get(Calendar.DAY_OF_MONTH).toString())
    }
    var hour by rememberSaveable(initialReminderAt) {
        mutableStateOf(initialCalendar.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0'))
    }
    var minute by rememberSaveable(initialReminderAt) {
        mutableStateOf(initialCalendar.get(Calendar.MINUTE).toString().padStart(2, '0'))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MemoDialogShape,
        title = { Text("设置提醒时间") },
        text = {
            val now = remember { Calendar.getInstance() }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "选一个时间，或自己填写",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { onConfirm(ReminderPresets.oneHourLater(System.currentTimeMillis())) },
                        label = { Text("一小时后") },
                    )
                    AssistChip(
                        onClick = { onConfirm(ReminderPresets.nextEvening(Calendar.getInstance())) },
                        label = { Text(ReminderPresets.eveningLabel(now)) },
                    )
                    AssistChip(
                        onClick = { onConfirm(ReminderPresets.tomorrowMorning(Calendar.getInstance())) },
                        label = { Text("明天 09:00") },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        value = year,
                        onValueChange = { year = it.onlyDigits(4) },
                        label = "年",
                        modifier = Modifier.weight(1.25f),
                    )
                    NumberField(
                        value = month,
                        onValueChange = { month = it.onlyDigits(2) },
                        label = "月",
                        modifier = Modifier.weight(1f),
                    )
                    NumberField(
                        value = day,
                        onValueChange = { day = it.onlyDigits(2) },
                        label = "日",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        value = hour,
                        onValueChange = { hour = it.onlyDigits(2) },
                        label = "时",
                        modifier = Modifier.weight(1f),
                    )
                    NumberField(
                        value = minute,
                        onValueChange = { minute = it.onlyDigits(2) },
                        label = "分",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val calendar = Calendar.getInstance().apply {
                        set(Calendar.YEAR, year.toIntOrNull() ?: get(Calendar.YEAR))
                        set(Calendar.MONTH, ((month.toIntOrNull() ?: (get(Calendar.MONTH) + 1)) - 1).coerceIn(0, 11))
                        set(Calendar.DAY_OF_MONTH, (day.toIntOrNull() ?: get(Calendar.DAY_OF_MONTH)).coerceIn(1, 31))
                        set(Calendar.HOUR_OF_DAY, (hour.toIntOrNull() ?: get(Calendar.HOUR_OF_DAY)).coerceIn(0, 23))
                        set(Calendar.MINUTE, (minute.toIntOrNull() ?: get(Calendar.MINUTE)).coerceIn(0, 59))
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    onConfirm(calendar.timeInMillis)
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onClear) {
                    Text("清除")
                }
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        },
    )
}

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = true,
        shape = MemoInputShape,
        label = { Text(label) },
    )
}

private fun String.onlyDigits(maxLength: Int): String =
    filter { it.isDigit() }.take(maxLength)
