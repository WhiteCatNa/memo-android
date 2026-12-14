# =====================================================================
# 白猫手帐 (MemoApp) R8 / ProGuard 混淆与保留规则
# =====================================================================

# 保留注解、泛型签名、内部类信息与崩溃堆栈行号
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Kotlin 元数据、@Keep 注解与 Enum 反射方法
-keep class kotlin.Metadata { *; }
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# BuildConfig（包含版本号与本地开发配置字段）
-keep class com.example.memoapp.BuildConfig { *; }

# Room 数据库、实体、DAO 与 KSP 生成的 *_Impl 反射实例化类
-keep class * extends androidx.room.RoomDatabase {
    public <init>();
}
-keep @androidx.room.Database class * { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class com.example.memoapp.data.AppDatabase { *; }
-keep class com.example.memoapp.data.AppDatabase_* { *; }
-keep class com.example.memoapp.data.NoteDao* { *; }
-keep class com.example.memoapp.data.*Entity { *; }
-keep class com.example.memoapp.data.NoteTagCrossRef { *; }
-keep class com.example.memoapp.data.NoteWithTags { *; }
-keep class com.example.memoapp.data.NoteWithTodos { *; }
-keep class com.example.memoapp.data.NoteCounts { *; }
-keep class com.example.memoapp.data.TagWithCount { *; }

# 备份模型、阅读大纲/搜索高亮模型、外观设置与加密凭据存储
-keep class com.example.memoapp.data.Backup* { *; }
-keep class com.example.memoapp.data.MemoBackupDocument { *; }
-keep class com.example.memoapp.data.MemoBackupCodec { *; }
-keep class com.example.memoapp.data.MemoBackupArchive { *; }
-keep class com.example.memoapp.data.MarkdownHeadingItem { *; }
-keep class com.example.memoapp.data.NoteReadingStats { *; }
-keep class com.example.memoapp.data.SearchHighlightHelper { *; }
-keep class com.example.memoapp.data.ReminderRepeatRule { *; }
-keep class com.example.memoapp.data.BackgroundSettings { *; }
-keep class com.example.memoapp.data.BackgroundPreset { *; }
-keep class com.example.memoapp.data.ThemeMode { *; }
-keep class com.example.memoapp.data.FontScaleMode { *; }
-keep class com.example.memoapp.data.SecretStringCipher { *; }
-keep class com.example.memoapp.data.SecretEnvelopeCodec { *; }
-keep class com.example.memoapp.data.AesGcmSecretCipher { *; }
-keep class com.example.memoapp.data.KeystoreKeyRecoveryManager { *; }
-keep class com.example.memoapp.data.AndroidKeystoreKeyProvider { *; }
-keep class com.example.memoapp.data.NoteSortOrder { *; }
-keep class com.example.memoapp.data.NoteLayoutMode { *; }
-keep class com.example.memoapp.data.WorkspaceUndoSnapshot { *; }
-keep class com.example.memoapp.data.WorkspaceAiActionExecutor* { *; }
-keep class com.example.memoapp.data.AiDraftSaveResult { *; }

# AI 服务、提示词构建、响应解析、JSON 清洗、上下文预算与网络客户端（含内部类 RetryableHttpException）
-keep class com.example.memoapp.ai.** { *; }

# ViewModel 协调器、长图分享卡片渲染与阅读大纲组件
-keep class com.example.memoapp.ui.MemoWorkspaceCoordinator* { *; }
-keep class com.example.memoapp.ui.MemoBackupAndMediaCoordinator* { *; }
-keep class com.example.memoapp.ui.MemoNoteAiCoordinator* { *; }
-keep class com.example.memoapp.ui.components.NoteShareCardRenderer* { *; }
-keep class com.example.memoapp.ui.components.NoteShareCardPalette { *; }
-keep class com.example.memoapp.ui.components.NoteReadingOutlineDialog* { *; }

# 应用入口、桌面小组件、提醒广播接收器与 WorkManager 后台 Worker
-keep class com.example.memoapp.MemoApplication { *; }
-keep class com.example.memoapp.MainActivity { *; }
-keep class * extends android.appwidget.AppWidgetProvider { *; }
-keep class * extends android.content.BroadcastReceiver { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.example.memoapp.widget.** { *; }
-keep class com.example.memoapp.reminder.** { *; }

# AndroidX ExifInterface 与 Room 核心运行时保护（禁止通配 androidx.room.**，避免误保留依赖未引入 androidx.paging 的 LimitOffsetDataSource）
-keep class androidx.exifinterface.media.ExifInterface { *; }
-keep class androidx.room.RoomDatabase { *; }
-keep class androidx.room.RoomOpenHelper { *; }
-keep class androidx.room.RoomOpenHelper$Delegate { *; }
