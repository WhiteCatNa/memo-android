package com.example.memoapp

import com.example.memoapp.data.BackupAppearance
import com.example.memoapp.data.BackupNote
import com.example.memoapp.data.BackupTag
import com.example.memoapp.data.BackupTodo
import com.example.memoapp.data.MemoBackupCodec
import com.example.memoapp.data.MemoBackupDocument
import com.example.memoapp.data.ReminderRepeatRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MemoBackupCodecTest {
    @Test
    fun encodeAndDecodeRoundTripPreservesAllFieldsAndEscapes() {
        val original = MemoBackupDocument(
            schemaVersion = MemoBackupCodec.CURRENT_SCHEMA_VERSION,
            exportedAt = 1_760_000_123_456L,
            tags = listOf(
                BackupTag(
                    name = "工作 & \"计划\"\\备忘",
                    icon = "",
                    createdAt = 1_750_000_000_000L,
                    updatedAt = 1_750_000_100_000L,
                ),
            ),
            notes = listOf(
                BackupNote(
                    title = "第一行\t标题 \"测试\"",
                    body = "正文第一段\n第二段包含反斜杠 \\ 和控制符 \u0007 结束",
                    isPinned = true,
                    isArchived = false,
                    deletedAt = null,
                    createdAt = 1_750_001_000_000L,
                    updatedAt = 1_750_002_000_000L,
                    reminderAt = 1_790_000_000_000L,
                    reminderDone = false,
                    tagNames = listOf("工作 & \"计划\"\\备忘"),
                    todos = listOf(
                        BackupTodo(
                            text = "核对清单 \"A\"",
                            isDone = true,
                            position = 0,
                            createdAt = 1_750_001_100_000L,
                            updatedAt = 1_750_001_200_000L,
                        ),
                    ),
                    reminderRepeat = ReminderRepeatRule.WEEKDAYS.name,
                ),
                BackupNote(
                    title = "",
                    body = "已进入回收站的备忘录",
                    isPinned = false,
                    isArchived = true,
                    deletedAt = 1_755_000_000_000L,
                    createdAt = 1_749_000_000_000L,
                    updatedAt = 1_755_000_000_000L,
                    reminderAt = null,
                    reminderDone = true,
                    tagNames = emptyList(),
                    todos = emptyList(),
                ),
            ),
            appearance = BackupAppearance(
                themeMode = "LIGHT",
                fontScaleMode = "LARGE",
                preset = "ANIME_SEASIDE",
                scrimAlpha = 0.42f,
                animeAccentEnabled = true,
                customAccentArgb = 0xFF3EA5E0.toInt(),
                customSecondaryArgb = 0xFF45C2B8.toInt(),
                customWallpaperArchivePath = "wallpaper/custom.jpg",
            ),
        )

        val encoded = MemoBackupCodec.encode(original)
        val decoded = MemoBackupCodec.decode(encoded)

        assertEquals(original, decoded)
    }

    @Test
    fun decodeRejectsMalformedJsonAndTrailingGarbage() {
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupCodec.decode("")
        }
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupCodec.decode("{\"schemaVersion\": 1,")
        }
        val valid = MemoBackupCodec.encode(
            MemoBackupDocument(exportedAt = 100L, tags = emptyList(), notes = emptyList()),
        )
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupCodec.decode("$valid trailing")
        }
    }

    @Test
    fun decodeRejectsUnsupportedFutureSchemaVersion() {
        val futureJson = """
            {
              "schemaVersion": 99,
              "exportedAt": 1000,
              "tags": [],
              "notes": []
            }
        """.trimIndent()
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupCodec.decode(futureJson)
        }
    }

    @Test
    fun stringListCodecRoundTripsSpecialCharacters() {
        val items = listOf("报价 \"100%\"", "换行\n测试", "路径 C:\\temp", "中文搜索")
        val encoded = MemoBackupCodec.encodeStringList(items)
        val decoded = MemoBackupCodec.decodeStringList(encoded)
        assertEquals(items, decoded)
        assertEquals(emptyList<String>(), MemoBackupCodec.decodeStringList(""))
    }

    @Test
    fun decodeRejectsDeeplyNestedJsonWithoutStackOverflow() {
        val deep = "[".repeat(500) + "]".repeat(500)
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupCodec.parseJsonValue(deep)
        }
    }

    @Test
    fun decodeAcceptsUtf8BomAndMinimalV1NoteFields() {
        val bomV1Json = "\uFEFF" + """
            {
              "schemaVersion": 1,
              "exportedAt": 1760000000000,
              "tags": [],
              "notes": [
                {
                  "title": "旧版最小笔记",
                  "body": "缺少可选布尔和图片字段",
                  "createdAt": 100,
                  "updatedAt": 200,
                  "tagNames": [],
                  "todos": []
                }
              ]
            }
        """.trimIndent()
        val decoded = MemoBackupCodec.decode(bomV1Json)
        assertEquals(1, decoded.schemaVersion)
        assertEquals(1, decoded.notes.size)
        assertEquals("旧版最小笔记", decoded.notes.single().title)
        assertEquals(false, decoded.notes.single().isPinned)
        assertEquals(false, decoded.notes.single().isArchived)
        assertEquals(false, decoded.notes.single().reminderDone)
        assertEquals(ReminderRepeatRule.NONE.name, decoded.notes.single().reminderRepeat)
    }

    @Test
    fun decodeRejectsOverflowFloatAndEncodeSanitizesNonFiniteScrimAlpha() {
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupCodec.parseJsonValue("""{"x": 1e400}""")
        }
        val docWithNaN = MemoBackupDocument(
            exportedAt = 1_000L,
            tags = emptyList(),
            notes = emptyList(),
            appearance = BackupAppearance(
                themeMode = "SYSTEM",
                fontScaleMode = "NORMAL",
                preset = "ANIME_SAKURA",
                scrimAlpha = Float.NaN,
                animeAccentEnabled = true,
            ),
        )
        val encoded = MemoBackupCodec.encode(docWithNaN)
        val decoded = MemoBackupCodec.decode(encoded)
        assertEquals(
            com.example.memoapp.data.BackgroundSettings.DEFAULT_SCRIM_ALPHA,
            decoded.appearance!!.scrimAlpha,
            0.0001f,
        )
    }
}
