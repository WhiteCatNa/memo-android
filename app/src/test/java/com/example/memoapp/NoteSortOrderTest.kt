package com.example.memoapp

import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteSortOrder
import com.example.memoapp.data.NoteWithTags
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteSortOrderTest {
    private fun item(
        id: Long,
        title: String,
        isPinned: Boolean = false,
        createdAt: Long,
        updatedAt: Long,
    ): NoteWithTags = NoteWithTags(
        note = NoteEntity(
            id = id,
            title = title,
            isPinned = isPinned,
            createdAt = createdAt,
            updatedAt = updatedAt,
        ),
        tags = emptyList(),
    )

    @Test
    fun alwaysKeepsPinnedNotesFirstAcrossAllSortModes() {
        val items = listOf(
            item(id = 1, title = "Banana", createdAt = 300, updatedAt = 300),
            item(id = 2, title = "Zebra", isPinned = true, createdAt = 100, updatedAt = 100),
            item(id = 3, title = "Apple", createdAt = 200, updatedAt = 400),
        )

        assertEquals(listOf(2L, 3L, 1L), NoteSortOrder.UPDATED_DESC.sort(items).map { it.note.id })
        assertEquals(listOf(2L, 1L, 3L), NoteSortOrder.CREATED_DESC.sort(items).map { it.note.id })
        assertEquals(listOf(2L, 3L, 1L), NoteSortOrder.TITLE_ASC.sort(items).map { it.note.id })
    }

    @Test
    fun titleSortPlacesBlankTitlesAfterNamedNotes() {
        val items = listOf(
            item(id = 1, title = "", createdAt = 100, updatedAt = 300),
            item(id = 2, title = "Beta", createdAt = 100, updatedAt = 200),
            item(id = 3, title = "alpha", createdAt = 100, updatedAt = 100),
        )

        assertEquals(listOf(3L, 2L, 1L), NoteSortOrder.TITLE_ASC.sort(items).map { it.note.id })
    }
}
