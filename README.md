# 备忘录安卓最小可用版

一个本地优先的安卓备忘录最小可用版本，使用 Kotlin、Jetpack Compose、Room 和 WorkManager。界面按 Material 3 设计稿实现，设计源在 [docs/design/figma-m3](docs/design/figma-m3)。

## 功能

- 新建、编辑、删除备忘录
- 标题和正文自动保存
- 搜索标题、正文或待办
- 置顶笔记，列表按置顶和最近编辑排序
- 侧边抽屉筛选：全部、已置顶、有提醒、未分类、已归档和标签
- 多标签管理，标签支持名称和 Emoji 图标
- 归档和取消归档备忘录
- 每条笔记可添加和删除图片，图片会复制到应用本地图片目录
- 每条笔记内置待办清单
- 单次提醒通知，通知点击回到对应笔记
- 把备忘录分享成纯文本
- 复制备忘录，副本包含正文、待办、标签和图片
- 删除后可以在列表里撤销
- 提醒可以选一小时后、今晚或明天早上
- 跟随系统深色模式
- 标题使用霞鹜文楷，正文使用系统无衬线字体
- 顶栏、搜索、按钮、抽屉和临时面板使用液态玻璃；笔记卡片和正文保持实底

## 下载

当前版本 1.4。可直接安装的正式版 APK：

- [memoapp-1.4-release.apk](releases/memoapp-1.4-release.apk)

下载后在手机里打开即可安装。若系统提示“禁止未知来源”，在设置里允许该文件管理器安装应用。已经安装仓库里的 1.0 时，需要先卸载再安装：那份包的签名和后续版本不同，系统不会直接覆盖。1.1 及之后使用仓库里的 `signing/memo-release.keystore`，1.4 可以直接覆盖 1.1 到 1.3。

1.4 把顶栏、搜索、新建按钮、撤销条、分类抽屉、溢出菜单和删除/提醒/标签面板做成液态玻璃。正文、待办和笔记卡片仍是实底。Android 12 及以上能看到背后内容的折射，更早版本用半透明底和亮边。打开笔记时，点中的卡片会展开成编辑页。1.3 的复制、撤销和快捷提醒都还在。1.2 的分享和审计记录在 [docs/audit/v1.2.md](docs/audit/v1.2.md)。

## 构建

本项目需要 JDK 17 和 Android SDK。当前目录已经包含 Gradle 包装脚本：

```sh
./gradlew assembleDebug
./gradlew assembleRelease
```

正式版 APK 会生成到 `app/build/outputs/apk/release/`，仓库里也放了一份供下载：`releases/memoapp-1.4-release.apk`。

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

- Material 3 颜色、圆角和画板在 [docs/design/figma-m3](docs/design/figma-m3)。
- 手写字体位于 `app/src/main/res/font/lxgw_wenkai_regular.ttf`，来源为开源字体 LXGW WenKai，用于标题。
- `memo_background.png` 仍可作为笔记图片样例，不再作为应用全屏背景。
- 用户添加到笔记里的图片会复制到应用内部的 `files/note_images/` 目录，不依赖原相册文件权限。

## 项目图

文件关系图放在 [docs/diagrams/file-relationships.md](docs/diagrams/file-relationships.md)。后续任何文件职责、目录结构或调用关系变化，都要检查这张图是否需要同步更新。
