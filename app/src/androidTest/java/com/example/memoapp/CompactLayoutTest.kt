package com.example.memoapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.memoapp.ui.MemoApp
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.MemoViewModelFactory
import com.example.memoapp.ui.theme.MemoAppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompactLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun notesRemainReachableInCompactViewportWithLargeText() {
        val app = ApplicationProvider.getApplicationContext<MemoApplication>()
        runBlocking {
            app.database.clearAllTables()
            val id = app.repository.createNote()
            app.repository.updateNoteContent(id, "小屏也能读到", "两倍字号下仍然可以滚动到笔记。")
        }
        val store = ViewModelStore()
        val viewModel = ViewModelProvider(store, MemoViewModelFactory(app))[MemoViewModel::class.java]
        try {
            compose.setContent {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                    Box(Modifier.requiredSize(320.dp, 320.dp)) {
                        MemoAppTheme {
                            MemoApp(viewModel, initialNoteId = null, onRequestNotificationPermission = {})
                        }
                    }
                }
            }
            compose.waitUntil(5_000) { viewModel.notes.value.isNotEmpty() }
            compose.onNodeWithTag("note-list").performScrollToNode(hasText("小屏也能读到"))
            compose.onNodeWithText("小屏也能读到").assertIsDisplayed()
        } finally {
            compose.runOnIdle { store.clear() }
        }
    }
}
