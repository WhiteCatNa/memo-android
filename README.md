# 白猫手帐（WhiteCat Note）

一个本地优先的轻二次元风安卓手帐与 AI 备忘录应用，使用 Kotlin、Jetpack Compose、Room、AlarmManager 和 WorkManager 构建。

## 功能

- 新建、编辑、复制、软删除备忘录（内置“最近删除”回收站，支持撤销、一键恢复与彻底清空）
- 列表多选批量操作（批量置顶/取消置顶、批量打标签、批量归档/取消归档、批量移入回收站、批量恢复与永久删除）
- 本地完整 `.zip` 备份导出与导入恢复（打包正文、待办、标签、状态及本地图片附件，兼容旧版纯 `.json` 备份，支持重复去重与未来提醒重调度）
- 内置极简写作模板（会议纪要、每日计划、读书笔记、旅行清单），支持一键从模板新建
- 支持系统其他应用通过文本分享（`ACTION_SEND`）直接保存为备忘录
- 浏览 / 编辑模式分离：点击已有备忘录默认进入纯净浏览模式（支持 Markdown 标题/引用/列表/代码块排版与文字选区复制、全屏看图、勾选待办），点击右上角“编辑”按钮进入编辑模式，写完点击“完成”收起键盘回到阅读视图
- AI 语音速记（DeepSeek 整理）：支持直接用输入法（豆包/搜狗）语音输入，或配置兼容转写接口（如硅基流动 SenseVoice）App 内录音转文字；由 DeepSeek 自动提炼标题、正文、待办事项、标签与提醒时间，预览确认后保存
- 全应用 AI 能力接入（DeepSeek SSE 流式输出 + 可中断 + OpenAI 兼容多模态）：单篇笔记支持一键润色排版、智能总结、提取待办、优化标题、推荐标签、识别提醒、扩写续写、自定义指令及图片 AI 识图（OCR）；主页支持跨笔记全局问答（附引用跳转）与今日行动简报；多选模式支持多篇 AI 汇总成新笔记与 AI 批量自动打标签；设置页支持一键测试 DeepSeek 连通性
- 标题和正文自动保存，无边框沉浸式极简纸面写作体验，内置写作工具条（标题/列表/引用/分割线/时间/待办/图片）、字数与约略阅读时长统计、防抖合并撤销/重做与一键复制 Markdown
- 搜索标题、正文或待办内容，支持搜索关键词高亮、待办命中摘要与最近搜索历史记录
- 置顶笔记，支持最近编辑 / 最近创建 / 按标题排序
- 单列列表与双列瀑布流卡片视图一键切换，并记忆用户偏好
- 侧边抽屉筛选：全部、已置顶、有提醒、未分类、已归档、最近删除与纯文字标签（全矢量图标，无 Emoji），支持抽屉内直接管理标签与重复标签拦截
- 多标签管理，纯文字极简 `# 标签` 样式
- 归档和取消归档备忘录
- 每条笔记可添加和删除图片，图片会复制到应用本地图片目录
- 每条笔记内置待办清单，支持排序、一键全部完成/重置与清除已完成
- 单次提醒通知（支持快捷时间预设、提前唤醒重调度与列表过期提醒标识），通知点击回到对应笔记
- 支持切换配色模式（跟随系统 / 浅色素笺 / 深色玄墨）与阅读字号（紧凑 / 标准 / 舒适大字）
- 内置中文文楷字体（LXGW WenKai）

## 构建

本项目需要 JDK 17 和 Android SDK。当前目录已经包含 Gradle 包装脚本：

```sh
./gradlew assembleDebug
```

如果本机 SDK 路径不是 `/Users/jiangzhiwei/Library/Android/sdk`，请在本地 `local.properties` 中调整：

```properties
sdk.dir=/path/to/Android/sdk
```

## 测试

```sh
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest
```

`UiScreenshotTest` 会在模拟器中生成界面截图，输出路径为应用外部文件目录下的 `Pictures/screenshots/`。

当前项目路径包含中文字符时，`connectedDebugAndroidTest` 可能被 Android Gradle Plugin 的安装器误判测试 APK 路径。可以先构建测试包，再用 `adb install` 和 `am instrument` 手动运行。

## 资源说明

- 背景图位于 `app/src/main/res/drawable-nodpi/memo_background.png`。
- 手写字体位于 `app/src/main/res/font/lxgw_wenkai_regular.ttf`，来源为开源字体 LXGW WenKai。
- 用户添加到笔记里的图片会复制到应用内部的 `files/note_images/` 目录，不依赖原相册文件权限。

## 项目图

文件关系图放在 [docs/diagrams/file-relationships.md](docs/diagrams/file-relationships.md)。后续任何文件职责、目录结构或调用关系变化，都要检查这张图是否需要同步更新。
