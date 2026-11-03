# memo · 安卓笔记本

一个本地优先、界面简洁的安卓笔记本，使用 Kotlin、Jetpack Compose、Room 和 WorkManager。

## 笔记与整理

- 新建、编辑、删除笔记，标题和正文自动保存
- 搜索标题或正文；按置顶、提醒、未分类、归档和标签筛选
- 标签支持名称与 Emoji；笔记支持图片附件、待办和单次提醒
- 系统返回键回到列表；编辑工具栏提供常用入口
- 提醒支持日期与时间选择，以及“一小时后”“明早 9 点”
- 米白与低饱和绿的浅色界面，跟随系统的深色模式
- 页面使用短暂淡入与轻微位移，列表使用原生条目动画；遵循系统动画时长设置

## AI 助手

在笔记编辑页点击右上角“AI 助手”，进入设置填写支持 **Chat Completions** 的 HTTPS 基础地址、模型名称和自己的 API 密钥。默认服务地址为用户指定的 `https://mxzzz.xyz/v1`；模型名称仍需按服务实际支持情况配置，不提供内置密钥。

- 生成摘要：预览后追加到正文
- 润色文字：预览后替换标题与正文
- 提取待办、建议标签：勾选需要的条目后批量添加
- 复制结果、取消生成；摘要和润色应用后可从提示条撤销
- 请求仅在点击具体 AI 功能后发出，仅包含本篇标题和正文，不发送图片
- 应用前在数据库事务内核对原文，防止过期结果覆盖新内容；撤销同样核对当前内容
- 密钥通过 Android Keystore 的 AES-GCM 加密，保存在 no-backup 目录，不进入笔记数据库或设备备份
- HTTPS 校验、禁用重定向、超时、取消与响应大小限制；错误提示不会展示服务端原始错误正文

AI 需要联网和有效的服务配置，服务可能收费。单次最多处理 20,000 字；模型结果仍需用户核对。未配置时，所有本地笔记功能均可使用。

## 构建与验证

需要 JDK 17 和 Android SDK 35。通过 Android Studio 配置 SDK，或在本地忽略的 `local.properties` 中填写：

```properties
sdk.dir=/path/to/Android/sdk
```

```sh
./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest
./gradlew connectedDebugAndroidTest
```

GitHub Actions 配置在 [.github/workflows/android.yml](.github/workflows/android.yml)。构建任务运行 JVM 测试并编译应用及测试 APK；模拟器任务运行 Room、ViewModel、AI 数据应用与界面导航测试，产出浅色/深色截图和测试报告。真实 AI 服务调用需另外用自己的配置验证，自动测试不使用真实密钥。

## 资源与维护

- 图片附件复制到应用内部的 `files/note_images/`，不依赖原相册的长期访问权限。
- 原背景图和 LXGW WenKai 字体资源保留，新的主界面使用纯色背景与系统无衬线字体。
- 文件职责和调用关系见 [文件关系图](docs/diagrams/file-relationships.md)；代码审查记录见 [五轮审查](docs/reviews/2026-11-03-redesign.md)。
