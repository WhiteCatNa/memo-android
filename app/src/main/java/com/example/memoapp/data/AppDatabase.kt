package com.example.memoapp.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        NoteEntity::class,
        TodoItemEntity::class,
        TagEntity::class,
        NoteTagCrossRef::class,
        NoteImageEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        /**
         * 返回进程级 RoomDatabase 单例，确保 Application 与后台 Worker
         * 共用同一 SQLite 连接池及 InvalidationTracker，避免句柄泄漏与 UI 状态不同步。
         */
        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: buildDatabase(context).also { instance = it }
            }

        fun create(context: Context): AppDatabase = getInstance(context)

        private fun buildDatabase(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "memo.db",
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tags (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        icon TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS note_tags (
                        noteId INTEGER NOT NULL,
                        tagId INTEGER NOT NULL,
                        PRIMARY KEY(noteId, tagId),
                        FOREIGN KEY(noteId) REFERENCES notes(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(tagId) REFERENCES tags(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_note_tags_noteId ON note_tags(noteId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_note_tags_tagId ON note_tags(tagId)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS note_images (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        noteId INTEGER NOT NULL,
                        uri TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        FOREIGN KEY(noteId) REFERENCES notes(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_note_images_noteId ON note_images(noteId)")
            }
        }

        /**
         * 数据库 v3 -> v4：为 notes 表增加 deletedAt 列，支持“最近删除”回收站软删除与一键恢复。
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN deletedAt INTEGER DEFAULT NULL")
            }
        }

        /**
         * 数据库 v4 -> v5：兼容历史安装版本的 v4 表结构（曾使用 isDeleted INTEGER 列），
         * 无损迁移为统一的 deletedAt 时间戳列并保留全部笔记、待办、标签与图片外键关联。
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val columns = buildSet {
                    db.query("PRAGMA table_info(notes)").use { cursor ->
                        val nameIndex = cursor.getColumnIndex("name")
                        if (nameIndex >= 0) {
                            while (cursor.moveToNext()) {
                                add(cursor.getString(nameIndex))
                            }
                        }
                    }
                }
                if ("deletedAt" in columns && "isDeleted" !in columns) {
                    return
                }

                val deletedAtExpr = when {
                    "deletedAt" in columns -> "deletedAt"
                    "isDeleted" in columns -> "CASE WHEN isDeleted != 0 THEN updatedAt ELSE NULL END"
                    else -> "NULL"
                }

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notes_v5` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `body` TEXT NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `reminderAt` INTEGER,
                        `reminderDone` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL DEFAULT 0,
                        `deletedAt` INTEGER DEFAULT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `notes_v5` (
                        `id`, `title`, `body`, `isPinned`, `createdAt`, `updatedAt`,
                        `reminderAt`, `reminderDone`, `isArchived`, `deletedAt`
                    )
                    SELECT
                        `id`, `title`, `body`, `isPinned`, `createdAt`, `updatedAt`,
                        `reminderAt`, `reminderDone`, `isArchived`, $deletedAtExpr
                    FROM `notes`
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE `notes`")
                db.execSQL("ALTER TABLE `notes_v5` RENAME TO `notes`")
            }
        }

        /**
         * 数据库 v5 -> v6：为 notes 表增加 reminderRepeat 列，无损支持每天/工作日/每周重复提醒。
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN reminderRepeat TEXT NOT NULL DEFAULT 'NONE'")
            }
        }
    }
}
