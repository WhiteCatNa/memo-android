package com.example.memoapp.data

data class BackupAppearance(
    val themeMode: String,
    val fontScaleMode: String,
    val preset: String,
    val scrimAlpha: Float,
    val animeAccentEnabled: Boolean,
    val customAccentArgb: Int? = null,
    val customSecondaryArgb: Int? = null,
    val customWallpaperArchivePath: String? = null,
)

data class MemoBackupDocument(
    val schemaVersion: Int = MemoBackupCodec.CURRENT_SCHEMA_VERSION,
    val exportedAt: Long,
    val tags: List<BackupTag>,
    val notes: List<BackupNote>,
    val appearance: BackupAppearance? = null,
)

data class BackupTag(
    val name: String,
    val icon: String = TagEntity.DEFAULT_ICON,
    val createdAt: Long,
    val updatedAt: Long,
)

data class BackupTodo(
    val text: String,
    val isDone: Boolean,
    val position: Int,
    val createdAt: Long,
    val updatedAt: Long,
)

data class BackupImage(
    val archivePath: String,
    val position: Int,
    val createdAt: Long,
)

data class BackupNote(
    val title: String,
    val body: String,
    val isPinned: Boolean,
    val isArchived: Boolean,
    val deletedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val reminderAt: Long?,
    val reminderDone: Boolean,
    val tagNames: List<String>,
    val todos: List<BackupTodo>,
    val images: List<BackupImage> = emptyList(),
    val reminderRepeat: String = ReminderRepeatRule.NONE.name,
)

data class BackupExportResult(
    val exportedNotes: Int,
    val exportedImages: Int,
    val exportedTags: Int,
)

data class BackupImportResult(
    val importedNotes: Int,
    val skippedDuplicates: Int,
    val createdTags: Int,
    val restoredImages: Int = 0,
    val restoredAppearanceApplied: Boolean = false,
)

/**
 * 纯 Kotlin 零依赖的本地备份 JSON 编解码器（RFC 8259），
 * 支持在无 Android `org.json` 环境的 JVM 单元测试中直接校验完整序列化与反序列化。
 */
object MemoBackupCodec {
    const val CURRENT_SCHEMA_VERSION = 3
    const val MAX_BACKUP_BYTES = 20 * 1024 * 1024
    const val MAX_JSON_DEPTH = 64

    fun parseJsonValue(raw: String): Any? = JsonParser(raw).parseRoot()

    fun encodeJsonString(value: String): String = buildString {
        appendJsonString(this, value)
    }

    fun encode(document: MemoBackupDocument): String {
        val sb = StringBuilder()
        appendIndent(sb, 0)
        sb.append("{\n")
        appendField(sb, 1, "schemaVersion")
        sb.append(document.schemaVersion)
        sb.append(",\n")

        appendField(sb, 1, "exportedAt")
        sb.append(document.exportedAt)
        sb.append(",\n")

        document.appearance?.let { app ->
            appendField(sb, 1, "appearance")
            sb.append("{\n")
            appendField(sb, 2, "themeMode"); appendJsonString(sb, app.themeMode); sb.append(",\n")
            appendField(sb, 2, "fontScaleMode"); appendJsonString(sb, app.fontScaleMode); sb.append(",\n")
            appendField(sb, 2, "preset"); appendJsonString(sb, app.preset); sb.append(",\n")
            appendField(sb, 2, "scrimAlpha"); sb.append(
                if (app.scrimAlpha.isFinite()) {
                    app.scrimAlpha.coerceIn(BackgroundSettings.MIN_SCRIM_ALPHA, BackgroundSettings.MAX_SCRIM_ALPHA)
                } else {
                    BackgroundSettings.DEFAULT_SCRIM_ALPHA
                },
            ); sb.append(",\n")
            appendField(sb, 2, "animeAccentEnabled"); sb.append(app.animeAccentEnabled); sb.append(",\n")
            appendField(sb, 2, "customAccentArgb"); sb.append(app.customAccentArgb?.toString() ?: "null"); sb.append(",\n")
            appendField(sb, 2, "customSecondaryArgb"); sb.append(app.customSecondaryArgb?.toString() ?: "null"); sb.append(",\n")
            appendField(sb, 2, "customWallpaperArchivePath")
            if (app.customWallpaperArchivePath != null) {
                appendJsonString(sb, app.customWallpaperArchivePath)
            } else {
                sb.append("null")
            }
            sb.append('\n')
            appendIndent(sb, 1)
            sb.append("},\n")
        }

        appendField(sb, 1, "tags")
        if (document.tags.isEmpty()) {
            sb.append("[]")
        } else {
            sb.append("[\n")
            document.tags.forEachIndexed { index, tag ->
                appendIndent(sb, 2)
                sb.append("{\n")
                appendField(sb, 3, "name"); appendJsonString(sb, tag.name); sb.append(",\n")
                appendField(sb, 3, "icon"); appendJsonString(sb, tag.icon); sb.append(",\n")
                appendField(sb, 3, "createdAt"); sb.append(tag.createdAt); sb.append(",\n")
                appendField(sb, 3, "updatedAt"); sb.append(tag.updatedAt); sb.append("\n")
                appendIndent(sb, 2)
                sb.append('}')
                if (index < document.tags.lastIndex) sb.append(',')
                sb.append('\n')
            }
            appendIndent(sb, 1)
            sb.append(']')
        }
        sb.append(",\n")

        appendField(sb, 1, "notes")
        if (document.notes.isEmpty()) {
            sb.append("[]\n")
        } else {
            sb.append("[\n")
            document.notes.forEachIndexed { noteIndex, note ->
                appendIndent(sb, 2)
                sb.append("{\n")
                appendField(sb, 3, "title"); appendJsonString(sb, note.title); sb.append(",\n")
                appendField(sb, 3, "body"); appendJsonString(sb, note.body); sb.append(",\n")
                appendField(sb, 3, "isPinned"); sb.append(note.isPinned); sb.append(",\n")
                appendField(sb, 3, "isArchived"); sb.append(note.isArchived); sb.append(",\n")
                appendField(sb, 3, "deletedAt"); sb.append(note.deletedAt?.toString() ?: "null"); sb.append(",\n")
                appendField(sb, 3, "createdAt"); sb.append(note.createdAt); sb.append(",\n")
                appendField(sb, 3, "updatedAt"); sb.append(note.updatedAt); sb.append(",\n")
                appendField(sb, 3, "reminderAt"); sb.append(note.reminderAt?.toString() ?: "null"); sb.append(",\n")
                appendField(sb, 3, "reminderDone"); sb.append(note.reminderDone); sb.append(",\n")
                appendField(sb, 3, "reminderRepeat"); appendJsonString(sb, note.reminderRepeat); sb.append(",\n")

                appendField(sb, 3, "tagNames")
                if (note.tagNames.isEmpty()) {
                    sb.append("[]")
                } else {
                    sb.append('[')
                    note.tagNames.forEachIndexed { tagIndex, tagName ->
                        if (tagIndex > 0) sb.append(", ")
                        appendJsonString(sb, tagName)
                    }
                    sb.append(']')
                }
                sb.append(",\n")

                appendField(sb, 3, "todos")
                if (note.todos.isEmpty()) {
                    sb.append("[]")
                } else {
                    sb.append("[\n")
                    note.todos.forEachIndexed { todoIndex, todo ->
                        appendIndent(sb, 4)
                        sb.append("{\n")
                        appendField(sb, 5, "text"); appendJsonString(sb, todo.text); sb.append(",\n")
                        appendField(sb, 5, "isDone"); sb.append(todo.isDone); sb.append(",\n")
                        appendField(sb, 5, "position"); sb.append(todo.position); sb.append(",\n")
                        appendField(sb, 5, "createdAt"); sb.append(todo.createdAt); sb.append(",\n")
                        appendField(sb, 5, "updatedAt"); sb.append(todo.updatedAt); sb.append("\n")
                        appendIndent(sb, 4)
                        sb.append('}')
                        if (todoIndex < note.todos.lastIndex) sb.append(',')
                        sb.append('\n')
                    }
                    appendIndent(sb, 3)
                    sb.append(']')
                }
                sb.append(",\n")

                appendField(sb, 3, "images")
                if (note.images.isEmpty()) {
                    sb.append("[]\n")
                } else {
                    sb.append("[\n")
                    note.images.forEachIndexed { imageIndex, image ->
                        appendIndent(sb, 4)
                        sb.append("{\n")
                        appendField(sb, 5, "archivePath"); appendJsonString(sb, image.archivePath); sb.append(",\n")
                        appendField(sb, 5, "position"); sb.append(image.position); sb.append(",\n")
                        appendField(sb, 5, "createdAt"); sb.append(image.createdAt); sb.append("\n")
                        appendIndent(sb, 4)
                        sb.append('}')
                        if (imageIndex < note.images.lastIndex) sb.append(',')
                        sb.append('\n')
                    }
                    appendIndent(sb, 3)
                    sb.append("]\n")
                }

                appendIndent(sb, 2)
                sb.append('}')
                if (noteIndex < document.notes.lastIndex) sb.append(',')
                sb.append('\n')
            }
            appendIndent(sb, 1)
            sb.append("]\n")
        }

        sb.append('}')
        return sb.toString()
    }

    fun decode(json: String): MemoBackupDocument {
        val byteSize = json.encodeToByteArray().size
        require(byteSize <= MAX_BACKUP_BYTES) { "备份文件超过 20MB 上限，无法导入" }

        val parsed = JsonParser(json).parseRoot()
        val root = parsed as? Map<*, *> ?: throw IllegalArgumentException("备份格式无效：根节点必须是 JSON 对象")

        val schemaVersion = root.requireInt("schemaVersion")
        require(schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
            "不支持的备份版本（v$schemaVersion），请升级应用后再试"
        }

        val exportedAt = root.requireLong("exportedAt")
        val rawTags = root.requireArray("tags")
        val tags = rawTags.mapIndexed { index, element ->
            val obj = element as? Map<*, *>
                ?: throw IllegalArgumentException("备份格式无效：tags[$index] 必须是对象")
            BackupTag(
                name = obj.requireString("name"),
                icon = obj.optionalString("icon") ?: TagEntity.DEFAULT_ICON,
                createdAt = obj.requireLong("createdAt"),
                updatedAt = obj.requireLong("updatedAt"),
            )
        }

        val rawNotes = root.requireArray("notes")
        val notes = rawNotes.mapIndexed { noteIndex, element ->
            val obj = element as? Map<*, *>
                ?: throw IllegalArgumentException("备份格式无效：notes[$noteIndex] 必须是对象")
            val tagNames = obj.requireArray("tagNames").mapIndexed { tagIdx, tagElement ->
                tagElement as? String
                    ?: throw IllegalArgumentException("备份格式无效：notes[$noteIndex].tagNames[$tagIdx] 必须是字符串")
            }
            val todos = obj.requireArray("todos").mapIndexed { todoIdx, todoElement ->
                val todoObj = todoElement as? Map<*, *>
                    ?: throw IllegalArgumentException("备份格式无效：notes[$noteIndex].todos[$todoIdx] 必须是对象")
                BackupTodo(
                    text = todoObj.requireString("text"),
                    isDone = todoObj.requireBoolean("isDone"),
                    position = todoObj.requireInt("position"),
                    createdAt = todoObj.requireLong("createdAt"),
                    updatedAt = todoObj.requireLong("updatedAt"),
                )
            }
            val images = obj.optionalArray("images").mapIndexed { imageIdx, imageElement ->
                val imageObj = imageElement as? Map<*, *>
                    ?: throw IllegalArgumentException("备份格式无效：notes[$noteIndex].images[$imageIdx] 必须是对象")
                BackupImage(
                    archivePath = imageObj.requireString("archivePath"),
                    position = imageObj.requireInt("position"),
                    createdAt = imageObj.requireLong("createdAt"),
                )
            }
            BackupNote(
                title = obj.requireString("title"),
                body = obj.requireString("body"),
                isPinned = obj.optionalBoolean("isPinned") ?: false,
                isArchived = obj.optionalBoolean("isArchived") ?: false,
                deletedAt = obj.optionalLong("deletedAt"),
                createdAt = obj.requireLong("createdAt"),
                updatedAt = obj.requireLong("updatedAt"),
                reminderAt = obj.optionalLong("reminderAt"),
                reminderDone = obj.optionalBoolean("reminderDone") ?: false,
                tagNames = tagNames,
                todos = todos,
                images = images,
                reminderRepeat = ReminderRepeatRule.fromName(obj.optionalString("reminderRepeat")).name,
            )
        }

        val appearance = (root["appearance"] as? Map<*, *>)?.let { appObj ->
            val rawScrim = (appObj["scrimAlpha"] as? Number)?.toFloat()
            val scrim = if (rawScrim != null && rawScrim.isFinite()) rawScrim else BackgroundSettings.DEFAULT_SCRIM_ALPHA
            BackupAppearance(
                themeMode = appObj.optionalString("themeMode") ?: ThemeMode.SYSTEM.name,
                fontScaleMode = appObj.optionalString("fontScaleMode") ?: FontScaleMode.NORMAL.name,
                preset = appObj.optionalString("preset") ?: BackgroundPreset.DEFAULT.name,
                scrimAlpha = scrim.coerceIn(BackgroundSettings.MIN_SCRIM_ALPHA, BackgroundSettings.MAX_SCRIM_ALPHA),
                animeAccentEnabled = appObj["animeAccentEnabled"] as? Boolean ?: true,
                customAccentArgb = (appObj["customAccentArgb"] as? Number)?.toInt(),
                customSecondaryArgb = (appObj["customSecondaryArgb"] as? Number)?.toInt(),
                customWallpaperArchivePath = appObj.optionalString("customWallpaperArchivePath"),
            )
        }

        return MemoBackupDocument(
            schemaVersion = schemaVersion,
            exportedAt = exportedAt,
            tags = tags,
            notes = notes,
            appearance = appearance,
        )
    }

    fun encodeStringList(items: List<String>): String {
        val sb = StringBuilder()
        sb.append('[')
        items.forEachIndexed { index, item ->
            if (index > 0) sb.append(',')
            appendJsonString(sb, item)
        }
        sb.append(']')
        return sb.toString()
    }

    fun decodeStringList(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val parsed = JsonParser(raw).parseRoot()
        val array = parsed as? List<*> ?: throw IllegalArgumentException("字符串列表格式无效")
        return array.map { element ->
            element as? String ?: throw IllegalArgumentException("字符串列表元素必须是字符串")
        }
    }

    private fun appendIndent(sb: StringBuilder, depth: Int) {
        repeat(depth * 2) { sb.append(' ') }
    }

    private fun appendField(sb: StringBuilder, depth: Int, name: String) {
        appendIndent(sb, depth)
        appendJsonString(sb, name)
        sb.append(": ")
    }

    private fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u")
                    sb.append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private fun Map<*, *>.requireString(key: String): String {
        if (!containsKey(key)) throw IllegalArgumentException("备份缺少必要字段：$key")
        return this[key] as? String ?: throw IllegalArgumentException("备份字段类型错误：$key 应为字符串")
    }

    private fun Map<*, *>.optionalString(key: String): String? {
        val value = this[key] ?: return null
        return value as? String ?: throw IllegalArgumentException("备份字段类型错误：$key 应为字符串或 null")
    }

    private fun Map<*, *>.requireBoolean(key: String): Boolean {
        if (!containsKey(key)) throw IllegalArgumentException("备份缺少必要字段：$key")
        return this[key] as? Boolean ?: throw IllegalArgumentException("备份字段类型错误：$key 应为布尔值")
    }

    private fun Map<*, *>.optionalBoolean(key: String): Boolean? {
        val value = this[key] ?: return null
        return value as? Boolean ?: throw IllegalArgumentException("备份字段类型错误：$key 应为布尔值或 null")
    }

    private fun Map<*, *>.requireLong(key: String): Long {
        if (!containsKey(key)) throw IllegalArgumentException("备份缺少必要字段：$key")
        return (this[key] as? Number)?.toLong()
            ?: throw IllegalArgumentException("备份字段类型错误：$key 应为数字")
    }

    private fun Map<*, *>.optionalLong(key: String): Long? {
        val value = this[key] ?: return null
        return (value as? Number)?.toLong()
            ?: throw IllegalArgumentException("备份字段类型错误：$key 应为数字或 null")
    }

    private fun Map<*, *>.requireInt(key: String): Int {
        if (!containsKey(key)) throw IllegalArgumentException("备份缺少必要字段：$key")
        val number = this[key] as? Number
            ?: throw IllegalArgumentException("备份字段类型错误：$key 应为整数")
        return number.toInt()
    }

    private fun Map<*, *>.requireArray(key: String): List<*> {
        if (!containsKey(key)) throw IllegalArgumentException("备份缺少必要字段：$key")
        return this[key] as? List<*>
            ?: throw IllegalArgumentException("备份字段类型错误：$key 应为数组")
    }

    private fun Map<*, *>.optionalArray(key: String): List<*> {
        val value = this[key] ?: return emptyList<Any?>()
        return value as? List<*>
            ?: throw IllegalArgumentException("备份字段类型错误：$key 应为数组")
    }

    private class JsonParser(private val input: String) {
        private var pos = 0
        private var depth = 0

        fun parseRoot(): Any? {
            if (pos < input.length && input[pos] == '\uFEFF') {
                pos++
            }
            skipWhitespace()
            if (pos >= input.length) {
                throw IllegalArgumentException("备份文件内容为空或格式无效")
            }
            val value = parseValue()
            skipWhitespace()
            if (pos != input.length) {
                throw IllegalArgumentException("备份文件包含无效尾部内容（位置 $pos）")
            }
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= input.length) {
                throw IllegalArgumentException("JSON 在位置 $pos 意外结束")
            }
            return when (val ch = input[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("JSON 语法错误：位置 $pos 遇到非法字符 '$ch'")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            enterContainer()
            try {
                expect('{')
                skipWhitespace()
                val map = linkedMapOf<String, Any?>()
                if (peek('}')) {
                    pos++
                    return map
                }
                while (true) {
                    skipWhitespace()
                    if (!peek('"')) {
                        throw IllegalArgumentException("JSON 对象键名必须是字符串（位置 $pos）")
                    }
                    val key = parseString()
                    skipWhitespace()
                    expect(':')
                    val value = parseValue()
                    map[key] = value
                    skipWhitespace()
                    when {
                        peek(',') -> pos++
                        peek('}') -> {
                            pos++
                            return map
                        }
                        else -> throw IllegalArgumentException("JSON 对象缺少 ',' 或 '}'（位置 $pos）")
                    }
                }
            } finally {
                depth--
            }
        }

        private fun parseArray(): List<Any?> {
            enterContainer()
            try {
                expect('[')
                skipWhitespace()
                val list = mutableListOf<Any?>()
                if (peek(']')) {
                    pos++
                    return list
                }
                while (true) {
                    list += parseValue()
                    skipWhitespace()
                    when {
                        peek(',') -> pos++
                        peek(']') -> {
                            pos++
                            return list
                        }
                        else -> throw IllegalArgumentException("JSON 数组缺少 ',' 或 ']'（位置 $pos）")
                    }
                }
            } finally {
                depth--
            }
        }

        private fun enterContainer() {
            depth++
            if (depth > MAX_JSON_DEPTH) {
                throw IllegalArgumentException("JSON 嵌套层级超过安全上限（$MAX_JSON_DEPTH）")
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) {
                            throw IllegalArgumentException("JSON 字符串转义未闭合")
                        }
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > input.length) {
                                    throw IllegalArgumentException("JSON Unicode 转义不完整")
                                }
                                val hex = input.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("JSON Unicode 转义无效：\\u$hex")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("JSON 非法转义字符：\\$esc")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) {
                            throw IllegalArgumentException("JSON 字符串包含未转义控制字符")
                        }
                        sb.append(ch)
                    }
                }
            }
            throw IllegalArgumentException("JSON 字符串未闭合")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek('-')) pos++
            if (pos >= input.length) throw IllegalArgumentException("JSON 数字格式无效")
            if (input[pos] == '0') {
                pos++
                if (pos < input.length && input[pos] in '0'..'9') {
                    throw IllegalArgumentException("JSON 数字包含非法前导零")
                }
            } else if (input[pos] in '1'..'9') {
                while (pos < input.length && input[pos] in '0'..'9') pos++
            } else {
                throw IllegalArgumentException("JSON 数字格式无效（位置 $pos）")
            }

            var isFloating = false
            if (pos < input.length && input[pos] == '.') {
                isFloating = true
                pos++
                if (pos >= input.length || input[pos] !in '0'..'9') {
                    throw IllegalArgumentException("JSON 小数部分格式无效")
                }
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }
            if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
                isFloating = true
                pos++
                if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
                if (pos >= input.length || input[pos] !in '0'..'9') {
                    throw IllegalArgumentException("JSON 指数部分格式无效")
                }
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }

            val raw = input.substring(start, pos)
            return if (isFloating) {
                val parsed = raw.toDoubleOrNull()
                if (parsed == null || !parsed.isFinite()) {
                    throw IllegalArgumentException("JSON 浮点数超出范围：$raw")
                }
                parsed
            } else {
                raw.toLongOrNull() ?: run {
                    val parsed = raw.toDoubleOrNull()
                    if (parsed == null || !parsed.isFinite()) {
                        throw IllegalArgumentException("JSON 整数超出范围：$raw")
                    }
                    parsed
                }
            }
        }

        private fun <T> parseLiteral(literal: String, value: T): T {
            if (!input.startsWith(literal, pos)) {
                throw IllegalArgumentException("JSON 字面量无效（位置 $pos）")
            }
            pos += literal.length
            return value
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos] in charArrayOf(' ', '\t', '\n', '\r')) {
                pos++
            }
        }

        private fun peek(expected: Char): Boolean = pos < input.length && input[pos] == expected

        private fun expect(expected: Char) {
            if (pos >= input.length || input[pos] != expected) {
                throw IllegalArgumentException("JSON 语法错误：位置 $pos 期望 '$expected'")
            }
            pos++
        }
    }
}
