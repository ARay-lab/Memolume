package com.araylab.memolume.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.araylab.memolume.data.Draft
import com.araylab.memolume.data.DraftAttachment
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemoLocation
import com.araylab.memolume.data.MemoVisibility
import com.araylab.memolume.data.QuickCreateAction
import java.time.Instant
import java.time.temporal.ChronoUnit

private fun sampleMemos(): List<Memo> {
    val now = Instant.now()
    return listOf(
        Memo(
            name = "memos/m1",
            content = "## 移动端阅读的克制感\n\n把账号与域名收进侧边栏，主屏就只留给文字和光影。\n\n- [x] 卡片采用 22dp 柔和圆角\n- [ ] 接入同实例「发现」公共广场\n\n#设计/UI",
            createdAt = now.minus(18, ChronoUnit.MINUTES),
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = MemoLocation("上海 · 静安", 31.23, 121.45),
            linkedMemos = listOf("memos/m2"),
            creator = "users/1",
            creatorLabel = "ARay",
            pinned = true,
            tags = listOf("设计/UI"),
        ),
        Memo(
            name = "memos/m2",
            content = "> 真正的极简不是删掉功能，而是让每个功能只在被需要的那一秒优雅地出现。\n\n翻完《设计中的设计》，记下这句。#阅读",
            createdAt = now.minus(1, ChronoUnit.DAYS),
            visibility = MemoVisibility.PUBLIC,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
            creator = "users/1",
            creatorLabel = "ARay",
            tags = listOf("阅读"),
        ),
        Memo(
            name = "memos/m3",
            content = "确认一下 Memos 探索广场查询过滤语法：\n\n```kotlin\nval filter = \"visibility == \\\"PUBLIC\\\" && parent == null\"\n```\n\n#开发/Memos",
            createdAt = now.minus(2, ChronoUnit.DAYS),
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
            creator = "users/1",
            creatorLabel = "ARay",
            tags = listOf("开发/Memos"),
        ),
        Memo(
            name = "memos/m4",
            content = "早起散步随想：把热力图结合月历后，每天的创作密度一目了然。#设计",
            createdAt = now.minus(4, ChronoUnit.DAYS),
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
            creator = "users/1",
            creatorLabel = "ARay",
            tags = listOf("设计"),
        ),
        Memo(
            name = "memos/m5",
            content = "# 魔方复原公式（层先法）\n\n## 1. 黄心白色十字\n\n## 2. 做成白心白色十字\n\n对齐固定中点与最下层中点一致，翻转向下 90°，此时白色为底色，置于最下层。\n\n## 3. 复原第一层角块\n\n把白色角块转到目标位置正上方，使用上勾下回公式直到归位。\n\n#笔记",
            createdAt = now.minus(5, ChronoUnit.DAYS),
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
            creator = "users/1",
            creatorLabel = "ARay",
            tags = listOf("笔记"),
        ),
    )
}

@Preview(name = "Timeline Light", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
internal fun TimelineLightPreview() {
    val state = MemolumeState(
        server = "https://memos.example.com",
        account = "ARay",
        accountName = "users/1",
        memos = sampleMemos(),
        themePreference = ThemePreference.LIGHT,
    )
    MemolumeTheme(ThemePreference.LIGHT) {
        MemolumeScreenContent(state, MemolumeActions())
    }
}

@Preview(name = "Timeline Dark", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
internal fun TimelineDarkPreview() {
    val state = MemolumeState(
        server = "https://memos.example.com",
        account = "ARay",
        accountName = "users/1",
        memos = sampleMemos(),
        themePreference = ThemePreference.DARK,
    )
    MemolumeTheme(ThemePreference.DARK) {
        MemolumeScreenContent(state, MemolumeActions())
    }
}

@Preview(name = "Sidebar Calendar", showBackground = true, widthDp = 340, heightDp = 844)
@Composable
internal fun SidebarCalendarPreview() {
    val now = Instant.now()
    val extra = List(5) { idx ->
        Memo(
            name = "memos/x$idx",
            content = "日历热力示例 $idx #阅读",
            createdAt = now.minus((idx % 3).toLong(), ChronoUnit.DAYS),
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
            tags = listOf("阅读"),
        )
    }
    val state = MemolumeState(
        server = "https://memos.example.com",
        account = "ARay",
        accountName = "users/1",
        memos = sampleMemos() + extra,
        themePreference = ThemePreference.LIGHT,
    )
    MemolumeTheme(ThemePreference.LIGHT) {
        Box(Modifier.fillMaxSize().background(LocalMemolumePalette.current.canvas)) {
            MemolumeSidebarSheet(
                state = state,
                onSelectDestination = {},
                onSelectDate = {},
                onOpenConnection = {},
                onCycleTheme = {},
            )
        }
    }
}

@Preview(name = "Quick Capture Sheet", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
internal fun QuickCaptureSheetPreview() {
    val draft = Draft(
        content = "# 随手记\n\n首页点击底部输入框直接弹出 3/4 轻便卡片，长文可点右上角全屏展开。\n\n#设计/UI",
        location = MemoLocation("静安寺", 31.22, 121.44),
    )
    val state = MemolumeState(
        server = "https://memos.example.com",
        account = "ARay",
        accountName = "users/1",
        memos = sampleMemos(),
        editor = draft,
        themePreference = ThemePreference.LIGHT,
    )
    MemolumeTheme(ThemePreference.LIGHT) {
        MemolumeScreenContent(state, MemolumeActions())
    }
}

@Preview(name = "Live Markdown Editor", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
internal fun LiveEditorPreview() {
    val draft = Draft(
        content = "# 移动端沉浸创作体验\n\n输入井号和空格后，上一行直接呈标题排版，**加粗**与`行内代码`同步生效。\n\n> 好用与好看并不冲突，留白让思绪呼吸。\n\n- [ ] 支持块级引文左竖线\n- [x] 键盘上方悬浮拇指工具条\n\n#设计/UI",
        attachments = listOf(DraftAttachment("a1", "手绘草图.png", "image/png", local = false)),
        location = MemoLocation("静安寺", 31.22, 121.44),
    )
    val state = MemolumeState(
        server = "https://memos.example.com",
        account = "ARay",
        accountName = "users/1",
        memos = sampleMemos(),
        editor = draft,
        themePreference = ThemePreference.LIGHT,
    )
    MemolumeTheme(ThemePreference.LIGHT) {
        MemoEditor(draft, state, MemolumeActions(), isFullScreen = true)
    }
}

@Preview(name = "Memo Detail", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
internal fun MemoDetailPreview() {
    val state = MemolumeState(
        server = "https://memos.example.com",
        account = "ARay",
        accountName = "users/1",
        memos = sampleMemos(),
        viewingMemoName = "memos/m1",
        themePreference = ThemePreference.LIGHT,
    )
    MemolumeTheme(ThemePreference.LIGHT) {
        MemolumeScreenContent(state, MemolumeActions())
    }
}

@Preview(name = "Quick Capture Radial Light", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
internal fun QuickCaptureRadialLightPreview() {
    val state = MemolumeState(
        server = "https://memos.example.com",
        account = "ARay",
        accountName = "users/1",
        memos = sampleMemos(),
        themePreference = ThemePreference.LIGHT,
    )
    MemolumeTheme(ThemePreference.LIGHT) {
        Box(Modifier.fillMaxSize()) {
            MemolumeScreenContent(state, MemolumeActions())
            QuickCaptureFabOverlay(
                actions = QuickCreateAction.defaultSelection,
                hasDraft = false,
                enabled = true,
                palette = LocalMemolumePalette.current,
                onOpenEditor = {},
                onSelectQuickAction = {},
                initialMenuOpen = true,
                initialHoveredAction = QuickCreateAction.IMAGE,
            )
        }
    }
}

@Preview(name = "Quick Capture Radial Dark", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
internal fun QuickCaptureRadialDarkPreview() {
    val state = MemolumeState(
        server = "https://memos.example.com",
        account = "ARay",
        accountName = "users/1",
        memos = sampleMemos(),
        themePreference = ThemePreference.DARK,
    )
    MemolumeTheme(ThemePreference.DARK) {
        Box(Modifier.fillMaxSize()) {
            MemolumeScreenContent(state, MemolumeActions())
            QuickCaptureFabOverlay(
                actions = QuickCreateAction.defaultSelection,
                hasDraft = false,
                enabled = true,
                palette = LocalMemolumePalette.current,
                onOpenEditor = {},
                onSelectQuickAction = {},
                initialMenuOpen = true,
                initialHoveredAction = QuickCreateAction.IMAGE,
            )
        }
    }
}
