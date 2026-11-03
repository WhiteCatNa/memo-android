package com.example.memoapp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

@Composable
fun MemoApp(
    viewModel: MemoViewModel,
    initialNoteId: Long?,
    onRequestNotificationPermission: () -> Unit,
) {
    var selectedNoteId by rememberSaveable { mutableStateOf(initialNoteId) }
    val currentNoteId = selectedNoteId

    BackHandler(enabled = currentNoteId != null) { selectedNoteId = null }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        AnimatedContent(
            targetState = currentNoteId,
            label = "note-navigation",
            transitionSpec = {
                val direction = if (targetState == null) -1 else 1
                (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { it / 16 * direction })
                    .togetherWith(fadeOut(tween(100)))
            },
        ) { displayedNoteId ->
            if (displayedNoteId == null) {
                NoteListScreen(
                    viewModel = viewModel,
                    onOpenNote = { selectedNoteId = it },
                )
            } else {
                NoteEditorScreen(
                    viewModel = viewModel,
                    noteId = displayedNoteId,
                    onBack = { selectedNoteId = null },
                    onRequestNotificationPermission = onRequestNotificationPermission,
                )
            }
        }
    }
}
