# 备忘录安卓最小可用版

一个本地优先的安卓备忘录最小可用版本，使用 Kotlin、Jetpack Compose、Room 和 WorkManager。

## 功能

- 新建、编辑、复制、软删除备忘录（内置“最近删除”回收站，支持撤销、一键恢复与彻底清空）
- 标题和正文自动保存，无边框沉浸式极简纸面写作体验
- 搜索标题、正文或待办内容
- 置顶笔记，支持最近编辑 / 最近创建 / 按标题排序
- 单列列表与双列瀑布流卡片视图一键切换，并记忆用户偏好
- 侧边抽屉筛选：全部、已置顶、有提醒、未分类、已归档、最近删除与纯文字标签（全矢量图标，无 Emoji）
- 多标签管理，纯文字极简 `# 标签` 样式
- 归档和取消归档备忘录
- 每条笔记可添加和删除图片，图片会复制到应用本地图片目录
- 每条笔记内置待办清单，支持排序与清除已完成
- 单次提醒通知，通知点击回到对应笔记
- 跟随系统深色模式（浅色素笺暖白 / 深色玄墨深灰）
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
