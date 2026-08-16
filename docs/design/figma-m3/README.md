# 备忘录 Material 3 设计稿

Figma MCP 在当前 Cloud Agent 环境不可用，也无法在 Figma 里远程建文件。本目录是设计源：360×800 画板 + Material 3 Variables，Compose 按这些 token 和画板 1:1 落地。

把 [`index.html`](index.html) 在浏览器打开即可预览全部画板。截图输出在 [`frames/`](frames/)。

## 接入真正的 Figma（可选）

1. Cursor Settings → MCP → 添加 [Figma MCP](https://developers.figma.com/docs/figma-mcp-server/)
2. 新建文件 `备忘录 UI / Material 3`，画板 360×800
3. 按 [`tokens.json`](tokens.json) 建 Variables（Light / Dark）
4. 对照 HTML 画板描界面，把 frame 链接发回：`https://www.figma.com/design/:fileKey/:name?node-id=1-2`

## 画板

| id | 名称 |
|---|---|
| foundations | 颜色、圆角、字体 |
| list-empty | 列表空状态 |
| list-notes | 有笔记列表 |
| list-search | 搜索无结果 |
| drawer | 侧边筛选 |
| editor-empty | 空编辑页 |
| editor-filled | 完整编辑页 |
| dialog-tags | 标签管理 |
| dialog-delete | 删除确认 |
| list-notes-dark | 列表深色 |
| editor-filled-dark | 编辑深色 |

## 映射到代码

- 颜色 / 字体 → `app/src/main/java/com/example/memoapp/ui/theme/Theme.kt`
- 圆角 → `app/src/main/java/com/example/memoapp/ui/MemoShapes.kt`
- 列表 / 抽屉 → `NoteListScreen.kt`
- 编辑 / 对话框 → `NoteEditorScreen.kt`、`TagComponents.kt`、`ReminderComponents.kt`、`ImageComponents.kt`
