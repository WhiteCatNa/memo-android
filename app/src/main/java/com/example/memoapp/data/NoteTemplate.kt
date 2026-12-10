package com.example.memoapp.data

data class NoteTemplate(
    val id: String,
    val name: String,
    val description: String,
    val title: String,
    val body: String,
    val todos: List<String>,
)

/**
 * 内置极简写作模板，一键生成预设结构与起始待办项。
 */
object NoteTemplates {
    val builtIn: List<NoteTemplate> = listOf(
        NoteTemplate(
            id = "meeting",
            name = "会议纪要",
            description = "议题背景、讨论结论与会后行动项",
            title = "会议纪要",
            body = "时间：\n参与人：\n\n## 核心议题\n- \n\n## 讨论结论\n- ",
            todos = listOf("整理会议要点并同步给相关人员", "跟进核心行动项截止时间"),
        ),
        NoteTemplate(
            id = "daily",
            name = "每日计划",
            description = "今日重点三件事与晚间复盘",
            title = "今日计划",
            body = "## 今日重点\n- \n\n## 晚间复盘\n- ",
            todos = listOf("优先完成今日最重要的 1 件事", "晚间花 5 分钟复盘进度"),
        ),
        NoteTemplate(
            id = "reading",
            name = "读书笔记",
            description = "摘录金句、核心观点与个人思考",
            title = "读书笔记",
            body = "书名 / 作者：\n\n## 精彩摘录\n> \n\n## 我的启发\n- ",
            todos = listOf("整理本章核心概念卡片"),
        ),
        NoteTemplate(
            id = "travel",
            name = "旅行清单",
            description = "行程备忘与出发前必带物品检查",
            title = "旅行清单",
            body = "目的地：\n出发日期：\n\n## 行程备忘\n- ",
            todos = listOf("身份证 / 护照与车票确认", "充电器、移动电源与常用药品", "出发前关闭家中水电气门窗"),
        ),
    )
}
