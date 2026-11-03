# 文件关系图

图示主要源码职责与依赖方向。UI 分为导航、列表、编辑、共享组件、弹窗、图片工具与 AI 面板，数据模型和 Room v3 表结构保持兼容。

```mermaid
flowchart TD
    Activity["MainActivity.kt / 系统栏与通知权限"] --> Theme["theme/Theme.kt / 配色、字体、形状"]
    Activity --> App["MemoApp.kt / 页面过渡与返回"]
    App --> List["NoteListScreen.kt"]
    App --> Editor["NoteEditorScreen.kt"]
    List --> Components["MemoComponents.kt"]
    Editor --> Components
    Editor --> Dialogs["MemoDialogs.kt / 标签与提醒"]
    List --> Images["NoteImages.kt / 时间与图片工具"]
    Editor --> Images
    Components --> Images
    Dialogs --> Images
    Editor --> AIUI["AiAssistantSheet.kt / 配置、预览与确认"]
    AIUI --> Client["ai/AiClient.kt / 可取消 HTTPS 请求"]
    AIUI --> Store["ai/AiSettingsStore.kt"]
    AIUI --> Models["ai/AiModels.kt / 输入与结果校验"]
    Client --> Models
    Store --> Models
    Store --> Keystore["Android Keystore / AES-GCM"]
    Store --> NoBackup["noBackupFilesDir / 密文配置"]
    List --> VM["MemoViewModel.kt"]
    Editor --> VM
    VM --> Models
    VM --> Repository["MemoRepository.kt"]
    Repository --> DAO["NoteDao.kt / 原文校验与事务应用"]
    Repository --> Scheduler["AndroidReminderScheduler.kt"]
    DAO --> Data["Note / Todo / Tag / Image 与关联实体"]
    Application["MemoApplication.kt"] --> Database["AppDatabase.kt / Room v3 与迁移"]
    Application --> Repository
    Application --> Scheduler
    Database --> DAO
    Database --> Data
    Scheduler --> Worker["NoteReminderWorker.kt"]
    Worker --> Database
    Worker --> Notification["系统通知"]
    Notification --> Activity
    Images --> LocalImages["files/note_images/"]
    Repository --> LocalImages
    CI[".github/workflows/android.yml"] --> JVM["AiModelsTest / AiClientTest / ReminderSchedulerTest"]
    CI --> Device["AssistantChangesTest / NoteDaoTest / MemoViewModelTest / UiScreenshotTest / CompactLayoutTest"]
    Device --> DAO
    Device --> VM
    Device --> App
    JVM --> Client
    JVM --> Models
```

## 维护规则

- 屏幕、状态管理、AI 传输或存储职责变化时，同步检查图中的对应关系。
- 实体、表结构和 Room 版本变化时，检查数据库迁移；本次仅新增查询与事务方法，无表结构迁移。
- AI 密钥不得进入数据库、普通明文偏好设置、日志、源码或测试夹具；测试仅使用明确的虚拟密钥。
- 原背景与字体资源仍保留在资源目录，主界面不再依赖它们。
