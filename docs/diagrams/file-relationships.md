# 文件关系图

本图描述当前安卓备忘录最小可用版的主要文件职责和依赖方向。后续如果新增、删除、移动文件，或改变界面、数据层、提醒层之间的调用关系，需要同步检查并更新本图。

```mermaid
flowchart TD
    Root["项目根目录"]

    Root --> BuildConfig["构建配置"]
    BuildConfig --> Settings["settings.gradle.kts"]
    BuildConfig --> RootBuild["build.gradle.kts"]
    BuildConfig --> AppBuild["app/build.gradle.kts"]
    AppBuild --> Keystore["signing/memo-release.keystore"]
    BuildConfig --> Wrapper["gradlew / gradle-wrapper"]

    Root --> App["app/"]

    App --> Manifest["AndroidManifest.xml"]
    Manifest --> MainActivity["MainActivity.kt"]
    Manifest --> MemoApplication["MemoApplication.kt"]
    App --> Resources["资源文件"]
    Resources --> SampleImage["样例图 memo_background.png"]
    Resources --> Fonts["标题字体 lxgw_wenkai_*.ttf"]
    App --> LocalImages["应用内部图片目录 files/note_images/"]
    Root --> Design["docs/design/figma-m3"]
    Design --> Tokens["tokens.json"]
    Design --> Frames["360x800 画板"]
    Root --> Releases["releases/memoapp-1.4-release.apk"]
    Root --> Audit["docs/audit/v1.2.md"]

    MemoApplication --> Database["AppDatabase.kt"]
    MemoApplication --> Repository["MemoRepository.kt"]
    MemoApplication --> Scheduler["AndroidReminderScheduler.kt"]

    MainActivity --> Theme["Theme.kt / MemoShapes.kt"]
    Theme --> Fonts
    Theme --> Tokens
    MainActivity --> ViewModel["界面状态管理"]
    MainActivity --> UI["MemoApp.kt"]

    UI --> ListScreen["NoteListScreen.kt"]
    UI --> Drawer["侧边抽屉筛选"]
    UI --> EditorScreen["NoteEditorScreen.kt"]
    UI --> Glass["ui/glass 液态玻璃"]
    Glass --> Haze["dev.chrisbanes.haze"]
    ListScreen --> Glass
    EditorScreen --> Glass
    Drawer --> Glass
    EditorScreen --> ShareText["NoteShareText.kt"]
    UI --> ImageSection["ImageComponents.kt"]
    UI --> TagDialog["TagComponents.kt"]
    UI --> ReminderDialog["ReminderComponents.kt"]
    ReminderDialog --> ReminderPresets["ReminderPresets.kt"]
    UI --> TodoRow["待办行"]
    ImageSection --> LocalImages

    ViewModel --> Repository
    ViewModel --> FilterState["当前筛选状态"]
    FilterState --> NoteFilter["NoteFilter.kt"]

    Repository --> Dao["NoteDao.kt"]
    Repository --> Scheduler
    Repository --> NoteFilter
    Repository --> ImageFiles["NoteImageFiles.kt"]
    Repository --> NoteCopy["NoteCopy.kt"]
    Repository --> Restorable["RestorableNote.kt"]
    Repository --> SearchQuery["SearchQuery.kt"]
    ImageFiles --> LocalImages

    Database --> Migration["Room v1 -> v3 迁移"]
    Database --> Dao
    Database --> NoteEntity["NoteEntity.kt"]
    Database --> TodoEntity["TodoItemEntity.kt"]
    Database --> TagEntity["TagEntity.kt"]
    Database --> NoteTag["NoteTagCrossRef.kt"]
    Database --> NoteImage["NoteImageEntity.kt"]
    NoteEntity --> NoteWithTodos["NoteWithTodos.kt"]
    NoteEntity --> NoteWithTags["NoteWithTags.kt"]
    TodoEntity --> NoteWithTodos
    TodoEntity --> NoteWithTags
    NoteImage --> NoteWithTodos
    TagEntity --> NoteWithTodos
    TagEntity --> NoteWithTags
    NoteTag --> NoteWithTodos
    NoteTag --> NoteWithTags

    Scheduler --> WorkManager["后台任务"]
    Scheduler --> Worker["提醒任务"]
    Worker --> MemoApplication
    Worker --> Notification["系统通知"]
    Notification --> MainActivity

    Root --> Tests["测试"]
    Tests --> DaoTest["NoteDaoTest.kt"]
    Tests --> ViewModelTest["MemoViewModelTest.kt"]
    Tests --> SchedulerTest["ReminderSchedulerTest.kt"]
    Tests --> GlassTest["GlassMotionTest.kt"]
    GlassTest --> Glass
    Tests --> FeatureTest["NoteFeaturesTest.kt"]
    FeatureTest --> NoteCopy
    FeatureTest --> ReminderPresets
    Tests --> ShareTest["NoteShareTextTest.kt"]
    ShareTest --> ShareText
    Tests --> AuditTest["ReleaseAuditTest.kt"]
    AuditTest --> SearchQuery
    AuditTest --> ImageFiles
    Tests --> ScreenshotTest["UiScreenshotTest.kt"]
    DaoTest --> Database
    DaoTest --> NoteEntity
    DaoTest --> TodoEntity
    DaoTest --> TagEntity
    DaoTest --> NoteImage
    DaoTest --> Migration
    ViewModelTest --> ViewModel
    ViewModelTest --> Repository
    SchedulerTest --> Scheduler
    ScreenshotTest --> UI
    ScreenshotTest --> Repository
```

## 维护规则

- 修改 `app/src/main/java/com/example/memoapp/ui/` 中屏幕、导航或状态管理关系时，检查界面与状态管理部分。
- 修改 Material 3 颜色、圆角或画板时，同步 `docs/design/figma-m3/tokens.json` 和 `Theme.kt` / `MemoShapes.kt`。
- 修改 `data/` 中实体、DAO、数据库或仓库时，检查 Room 与 Repository 部分。
- 修改标签、筛选、归档或 Room 版本时，检查标签关联表和迁移部分。
- 修改图片添加、删除、存储目录或图片实体时，检查图片区域、内部图片目录和 Room 迁移部分。
- 修改 `reminder/` 中调度、Worker 或通知跳转时，检查提醒链路。
- 新增独立模块、包或测试文件时，将它加入对应分组。
- 文件只改内部实现、不改变职责或依赖方向时，通常不需要更新本图。
