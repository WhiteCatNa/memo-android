package com.example.memoapp.ui.preview

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import com.example.memoapp.ui.components.MinimalSearchBar
import com.example.memoapp.ui.components.NoteRow
import com.example.memoapp.ui.components.ReminderSummary
import com.example.memoapp.ui.components.TodoRow
import com.example.memoapp.ui.theme.MemoAppTheme

@Preview(name = "Light - Minimal Note Card", showBackground = true)
@Preview(name = "Dark - Minimal Note Card", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun NoteRowPreview() {
    MemoAppTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MinimalSearchBar(
                query = "",
                onQueryChange = {},
            )
            NoteRow(
                noteWithTags = NoteWithTags(
                    note = NoteEntity(
                        id = 1L,
                        title = "今日灵感与待办",
                        body = "把零散想法写下来，晚上再慢慢整理成计划。",
                        isPinned = true,
                        updatedAt = 1_760_000_000_000L,
                        reminderAt = 1_760_003_600_000L,
                        reminderDone = false,
                    ),
                    tags = listOf(
                        TagEntity(id = 1L, name = "灵感"),
                        TagEntity(id = 2L, name = "工作"),
                    ),
                    todos = listOf(
                        TodoItemEntity(id = 1L, noteId = 1L, text = "整理周报", isDone = true),
                        TodoItemEntity(id = 2L, noteId = 1L, text = "同步设计稿", isDone = false),
                    ),
                    images = listOf(
                        NoteImageEntity(id = 1L, noteId = 1L, uri = "file:///preview.image"),
                    ),
                ),
                highlightQuery = "设计",
                selectionMode = true,
                selected = true,
                onClick = {},
            )
            ReminderSummary(
                reminderAt = 1_760_003_600_000L,
                reminderDone = false,
                onClick = {},
            )
            TodoRow(
                todo = TodoItemEntity(id = 1L, noteId = 1L, text = "已完成待办示例", isDone = true),
                onTextChange = {},
                onCheckedChange = {},
                onDelete = {},
            )
            TodoRow(
                todo = TodoItemEntity(id = 2L, noteId = 1L, text = "未完成待办示例", isDone = false),
                onTextChange = {},
                onCheckedChange = {},
                onDelete = {},
            )
        }
    }
}
