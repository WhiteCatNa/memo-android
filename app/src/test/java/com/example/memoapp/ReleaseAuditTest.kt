package com.example.memoapp

import com.example.memoapp.data.NoteImageFiles
import com.example.memoapp.data.SearchQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReleaseAuditTest {
    @Test
    fun searchEscapesLikeWildcards() {
        assertEquals("100\\%\\_off", SearchQuery.escape("  100%_off  "))
        assertEquals("\\\\path", SearchQuery.escape("\\path"))
    }

    @Test
    fun deletingFileUriRemovesTheLocalImage() {
        val file = File.createTempFile("memo-audit", ".image")
        file.writeText("image")
        assertTrue(file.exists())

        NoteImageFiles.delete(file.toURI().toString())

        assertFalse(file.exists())
    }

    @Test
    fun nonFileUrisAreLeftAlone() {
        NoteImageFiles.delete("content://media/external/images/1")
        NoteImageFiles.delete("not a uri")
    }
}