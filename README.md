<div align="center">

# 白猫手帐（WhiteCat Note）

**把日常备忘，过成一本会对话的小手帐**

[![Release](https://img.shields.io/badge/Version-v1.3.0-e07a5f?style=flat-square)](#安装与下载)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-3d5a80?style=flat-square)](#技术栈与架构)
[![Stack](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-52796f?style=flat-square)](#技术栈与架构)
[![License](https://img.shields.io/badge/License-MIT-6b705c?style=flat-square)](./LICENSE)

<img src="docs/promo/banner_hero.png" alt="白猫手帐 WhiteCat Note 宣传主图" width="100%" />

</div>

---

## 这是什么？

**白猫手帐（WhiteCat Note）** 是一款专为 Android 打造的**本地优先（Local-First）、高颜值手帐风 AI 备忘录**：

- **数据完全握在自己手里**：所有笔记、待办、原图、录音与修改历史全量保存在本机 Room SQLite 与应用私有目录，无强制账号、无后台统计、不上传云端。
- **把「阅读」与「编辑」彻底分开**：列表点进去默认是沉浸阅读页，划清单、放录音、看大图都不会误弹键盘；想改文字再点一下切换编辑模式。
- **有温度的手帐美学**：内置开源字体「霞鹜文楷（LXGW WenKai）」、7 种便签底色、双列瀑布流与 4 套二次元治愈系主题壁纸，也支持用相册照片做自定义背景。
- **自带密钥的全链路 AI（BYOK）**：支持填入你自己的 DeepSeek 或任意 OpenAI 兼容接口 Key，实现「语音速记 → AI 指挥官跨笔记整理 → 拍照/相册识图建笔记」。

<div align="center">
<img src="docs/promo/showcase_grid.png" alt="白猫手帐四景功能展示" width="100%" />
</div>

---

## 核心特性一览

| 模块 | 能力说明 |
|---|---|
| **手帐双列流与阅读/编辑分离** | 首页彩色便签双列瀑布流，支持置顶、标签筛选、归档、回收站；点进默认纯阅读模式，支持实时勾选复选框待办与版本历史快照对比回退 |
| **首页 AI 指挥官（全笔记操作）** | 首页底部常驻自然语言指令栏 + AI 工作台：一句话搜索/总结多条笔记、重命名标签、批量置顶/整理待办、创建或改写任意备忘录；修改前自动生成版本快照，支持一键撤回 |
| **AI 语音速记 & 识图建笔记** | 按住/点按录制语音，经 Whisper 兼容转写 + DeepSeek 整理成标题、正文、待办与标签草稿；支持拍照或从相册识图提取黑板板书、会议白板、纸质单据生成结构化笔记 |
| **手帐外观与字体系统** | 内置「霞鹜文楷」、4 套手帐风格预设背景（暖灯猫窗 / 樱花漫步 / 盛夏海风 / 星空夜读）及相册自定义壁纸，支持遮罩浓度与字体缩放调节 |
| **完整本地备份与定时提醒** | 一键导出/导入 `.zip` 完整备份包（含数据库 JSON 与图片/录音附件）；集成 WorkManager 精确本地提醒与每日固定提醒 |
| **关于页面与轻量设置** | 首页右上角「关于白猫手帐」可快速查看版本号、开源协议、仓库地址并一键复制 |

---

## 安装与下载

### 方式一：直接安装 Release APK

1. 前往本仓库 [Releases](https://github.com/WhiteCatNa/memo-android/releases) 页面下载最新正式签名包 `whitecat-note-v1.3.0-release.apk`。
2. 支持系统：Android 8.0（API 26）及以上（目标适配 Android 15 / API 35）。
3. **升级提醒**：如果你此前曾自行编译安装过 `Debug` 测试包，切换安装 `Release` 正式签名包前，请先在旧版右上角菜单使用 **「导出完整备份 (.zip)」** 保存数据，卸载旧包后再安装新版并导入恢复。

### 方式二：自己动手配置 Release 签名并编译

```bash
git clone https://github.com/WhiteCatNa/memo-android.git
cd memo-android
```

如需构建自己的正式签名 Release APK，在仓库根目录 `local.properties`（已被 `.gitignore` 忽略，切勿提交）中加入签名信息：

```properties
memo.release.storeFile=/绝对路径/your-release.jks
memo.release.storePassword=你的仓库密码
memo.release.keyAlias=你的别名
memo.release.keyPassword=你的密钥密码
```

然后执行：

```bash
./gradlew testDebugUnitTest lintDebug assembleRelease
```

---

## BYOK AI 配置指引（自带密钥）

白猫手帐采用 **BYOK（Bring Your Own Key）** 设计：**正式发行包 `app-release.apk` 内部零内置任何开发者 API Key**，所有 AI 请求均由你的手机直接发往你配置的服务端。

1. 打开 App 右上角菜单 `⋮` → **「AI 语音与 DeepSeek 设置」**。
2. 填入任意兼容 OpenAI Chat Completions 格式的接口：
   - **文本模型（DeepSeek / OpenAI 兼容）**：例如 Base URL 填 `https://api.deepseek.com/v1`，Model 填 `deepseek-chat`，粘贴你自己的 `sk-...` Key。
   - **语音转写（可选）**：填写支持 `/audio/transcriptions` 的 Base URL、Model 与 Key；也可使用系统语音输入后交由文本模型结构化。
   - **视觉识图（可选）**：填写支持图像理解的多模态模型（如兼容 `image_url` 的 Vision 接口）用于拍照/相册识图建笔记。
3. 点击保存即可使用首页 AI 指挥官、语音建笔记、多条总结与笔记内 AI 润色。

---

## 隐私与安全承诺

- **本地优先存储**：笔记正文、标签、待办、图片与语音文件全部存在手机本地，不建云账号、不设遥测埋点。
- **密钥仅留本机**：你在应用内填入的 API Key 仅存储在本地 `SharedPreferences` / DataStore，不会被打包进任何安装文件，也不会随分享文本外传。
- **发行包可审计**：仓库宣传图与演示文案均采用虚构演示数据制作，Release 构建关闭了本地测试密钥注入逻辑（`LOCAL_DEEPSEEK_API_KEY` / `LOCAL_VISION_API_KEY` 默认为空字符串）。

---

## 技术栈与架构

- **开发语言 & 构建**：Kotlin 2.0+、Gradle KTS、JDK 17、Compile/Target SDK 35（Min SDK 26）
- **UI 层**：Jetpack Compose + Material 3 + 自定义手帐调色板与字体排版（`LXGW WenKai`）
- **数据层**：Room SQLite（全文检索、标签多对多关联、版本历史快照）+ 应用私有文件管理
- **并发与后台**：Kotlin Coroutines / Flow、WorkManager 提醒调度
- **网络与 AI 客户端**：OkHttp + OpenAI-compatible REST 解析 + `MemoAiCommander` 跨笔记工具执行引擎
- **开源许可**：源代码采用 [MIT License](./LICENSE)；内置字体「霞鹜文楷（LXGW WenKai）」及其他第三方依赖许可详见 [THIRD_PARTY_LICENSES.md](./THIRD_PARTY_LICENSES.md)
