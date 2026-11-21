# 文件关系图

本图描述当前安卓备忘录的主要文件职责和依赖方向。后续如果新增、删除、移动文件，或改变界面、数据层、提醒层之间的调用关系，需要同步检查并更新本图。

```mermaid
flowchart TD
    Root["项目根目录"]

    Root --> CI["docs/ci/android-ci.yml (CI 模板)"]
    Root --> BuildConfig["构建配置"]
    BuildConfig --> Settings["settings.gradle.kts"]
    BuildConfig --> RootBuild["build.gradle.kts"]
    BuildConfig --> AppBuild["app/build.gradle.kts"]
    BuildConfig --> Wrapper["gradlew / gradle-wrapper"]

    Root --> App["app/"]

    App --> Manifest["AndroidManifest.xml"]
    Manifest --> MainActivity["MainActivity.kt"]
    Manifest --> MemoApplication["MemoApplication.kt"]
    App --> Resources["资源文件"]
    Resources --> Background["背景图 memo_background.png"]
    Resources --> Fonts["手写字体 lxgw_wenkai_*.ttf"]
    Resources --> BackupRules["备份规则 backup_rules / data_extraction_rules"]
    App --> LocalImages["应用内部图片目录 files/note_images/"]

    MemoApplication --> Database["AppDatabase.kt (单例)"]
    MemoApplication --> Repository["MemoRepository.kt"]
    MemoApplication --> Scheduler["AndroidReminderScheduler.kt"]
    MemoApplication --> ImageStorage["NoteImageStorage.kt"]
    MemoApplication --> Preferences["MemoPreferences.kt (排序/视图持久化)"]

    MainActivity --> Theme["ui/theme/Theme.kt"]
    Theme --> Fonts
    MainActivity --> ViewModel["ui/MemoViewModel.kt"]
    MainActivity --> MemoAppRoot["ui/MemoApp.kt"]

    MemoAppRoot --> ListScreen["ui/screen/NoteListScreen.kt"]
    MemoAppRoot --> EditorScreen["ui/screen/NoteEditorScreen.kt"]
    ListScreen --> Components["ui/components/NoteComponents.kt"]
    ListScreen --> Shapes["ui/components/CartesianShape.kt"]
    EditorScreen --> Components
    EditorScreen --> Shapes
    EditorScreen --> TagDialog["ui/dialogs/TagDialogs.kt"]
    EditorScreen --> ReminderDialog["ui/dialogs/ReminderDialog.kt"]
    EditorScreen --> MarkdownFormatter["data/NoteMarkdownFormatter.kt"]
    ReminderDialog --> TimeValidator["reminder/ReminderTimeValidator.kt"]
    Previews["ui/preview/NotePreviews.kt"] --> Components
    Previews --> Theme

    ViewModel --> Repository
    ViewModel --> Preferences
    ViewModel --> FilterState["筛选、排序、视图与分类计数状态"]
    FilterState --> NoteFilter["data/NoteFilter.kt"]
    FilterState --> NoteSortOrder["data/NoteSortOrder.kt"]
    FilterState --> NoteLayoutMode["data/NoteLayoutMode.kt"]
    FilterState --> NoteCounts["data/NoteCounts.kt"]

    Repository --> Dao["data/NoteDao.kt"]
    Repository --> Scheduler
    Repository --> NoteFilter
    Repository --> ImageStorage
    ImageStorage --> LocalImages

    Database --> Migration["Room v1 -> v4 迁移 (含最近删除)"]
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
    NoteImage --> NoteWithTags
    TagEntity --> NoteWithTodos
    TagEntity --> NoteWithTags
    NoteTag --> NoteWithTodos
    NoteTag --> NoteWithTags

    Scheduler --> WorkManager["后台任务"]
    Scheduler --> Worker["reminder/NoteReminderWorker.kt"]
    Worker --> Database
    Worker --> Notification["系统通知"]
    Notification --> MainActivity

    Root --> Tests["测试"]
    Tests --> UnitTests["JVM 单元测试 (src/test)"]
    UnitTests --> SchedulerTest["ReminderSchedulerTest.kt"]
    UnitTests --> ValidatorTest["ReminderTimeValidatorTest.kt"]
    UnitTests --> RepoTest["MemoRepositoryTest.kt"]
    UnitTests --> VmUnitTest["MemoViewModelUnitTest.kt"]
    UnitTests --> SortTest["NoteSortOrderTest.kt"]
    UnitTests --> MarkdownTest["NoteMarkdownFormatterTest.kt"]
    Tests --> AndroidTests["仪器测试 (src/androidTest)"]
    AndroidTests --> DaoTest["NoteDaoTest.kt"]
    AndroidTests --> ViewModelTest["MemoViewModelTest.kt"]
    AndroidTests --> ScreenshotTest["UiScreenshotTest.kt"]
```

## 维护规则

- 修改 `app/src/main/java/com/example/memoapp/ui/` 中屏幕、弹窗、组件或状态管理关系时，检查界面与状态管理部分。
- 修改 `data/` 中实体、DAO、数据库、图片存储或仓库时，检查 Room 与 Repository 部分。
- 修改标签、筛选、归档或 Room 版本时，检查标签关联表和迁移部分。
- 修改图片添加、删除、存储目录或图片实体时，检查 `NoteImageStorage`、内部图片目录、备份规则和 Room 迁移部分。
- 修改 `reminder/` 中调度、校验、Worker 或通知跳转时，检查提醒链路。
- 新增独立模块、包或测试文件时，将它加入对应分组。
- 文件只改内部实现、不改变职责或依赖方向时，通常不需要更新本图。
