package com.example.memoapp.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.memoapp.reminder.ReminderTimeValidator
import com.example.memoapp.reminder.ReminderValidationResult
import com.example.memoapp.ui.components.MemoCompactInputShape
import com.example.memoapp.ui.components.MemoDialogShape
import java.util.Calendar

@Composable
fun ReminderDialog(
    initialReminderAt: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    onClear: () -> Unit,
) {
    val initialCalendar = remember(initialReminderAt) {
        Calendar.getInstance().apply {
            timeInMillis = initialReminderAt ?: ReminderTimeValidator.plusMinutes(60)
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
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun applyPreset(targetMillis: Long) {
        val cal = Calendar.getInstance().apply { timeInMillis = targetMillis }
        year = cal.get(Calendar.YEAR).toString()
        month = (cal.get(Calendar.MONTH) + 1).toString()
        day = cal.get(Calendar.DAY_OF_MONTH).toString()
        hour = cal.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
        minute = cal.get(Calendar.MINUTE).toString().padStart(2, '0')
        errorMessage = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MemoDialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("提醒时间") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "选择快捷时间，或手动设定日期与时刻",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PresetPill("15 分钟后") {
                        applyPreset(ReminderTimeValidator.plusMinutes(15))
                    }
                    PresetPill("1 小时后") {
                        applyPreset(ReminderTimeValidator.plusMinutes(60))
                    }
                    PresetPill("明天 09:00") {
                        applyPreset(ReminderTimeValidator.tomorrowAt(hour = 9, minute = 0))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        value = year,
                        onValueChange = {
                            year = it.onlyDigits(4)
                            errorMessage = null
                        },
                        label = "年",
                        modifier = Modifier.weight(1.3f),
                    )
                    NumberField(
                        value = month,
                        onValueChange = {
                            month = it.onlyDigits(2)
                            errorMessage = null
                        },
                        label = "月",
                        modifier = Modifier.weight(1f),
                    )
                    NumberField(
                        value = day,
                        onValueChange = {
                            day = it.onlyDigits(2)
                            errorMessage = null
                        },
                        label = "日",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        value = hour,
                        onValueChange = {
                            hour = it.onlyDigits(2)
                            errorMessage = null
                        },
                        label = "时",
                        modifier = Modifier.weight(1f),
                    )
                    NumberField(
                        value = minute,
                        onValueChange = {
                            minute = it.onlyDigits(2)
                            errorMessage = null
                        },
                        label = "分",
                        modifier = Modifier.weight(1f),
                    )
                }
                errorMessage?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when (
                        val result = ReminderTimeValidator.parseAndValidate(
                            yearText = year,
                            monthText = month,
                            dayText = day,
                            hourText = hour,
                            minuteText = minute,
                        )
                    ) {
                        is ReminderValidationResult.Valid -> {
                            errorMessage = null
                            onConfirm(result.timeMillis)
                        }
                        is ReminderValidationResult.Invalid -> {
                            errorMessage = result.message
                        }
                    }
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            Row {
                if (initialReminderAt != null) {
                    TextButton(onClick = onClear) {
                        Text("清除", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
    )
}

@Composable
private fun PresetPill(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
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
        shape = MemoCompactInputShape,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        label = { Text(label) },
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

private fun String.onlyDigits(maxLength: Int): String =
    filter { it.isDigit() }.take(maxLength)
