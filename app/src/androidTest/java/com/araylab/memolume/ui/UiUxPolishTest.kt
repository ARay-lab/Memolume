package com.araylab.memolume.ui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.araylab.memolume.R
import com.araylab.memolume.data.Account
import com.araylab.memolume.data.Connection
import com.araylab.memolume.data.ConnectionStore
import com.araylab.memolume.data.Draft
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemoVisibility
import com.araylab.memolume.data.QuickCreateAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import kotlin.math.abs

class UiUxPolishTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun issue8_sidebarShowsAvatarTopRightAndSettingsBottomLeft() {
        val state = mutableStateOf(
            MemolumeState(
                server = "https://memos.example.com",
                account = "ARay",
                accountName = "users/1",
            ),
        )
        compose.setContent {
            MemolumeTheme {
                MemolumeScreenContent(state.value, MemolumeActions())
            }
        }

        compose.onNodeWithContentDescription(text(R.string.open_navigation)).performClick()
        compose.waitForIdle()

        val avatar = compose.onNodeWithTag(SIDEBAR_AVATAR_TAG).assertIsDisplayed()
        val settings = compose.onNodeWithTag(SIDEBAR_SETTINGS_TAG).assertIsDisplayed()

        val avatarBounds = avatar.getUnclippedBoundsInRoot()
        val settingsBounds = settings.getUnclippedBoundsInRoot()

        assertTrue("Avatar should be in the upper area of the sidebar", avatarBounds.top < settingsBounds.top)
        assertTrue("Avatar should be right of the bottom-left settings button", avatarBounds.left > settingsBounds.left)

        // Bottom-left settings button should be a circular icon-only button
        val settingsWidth = settingsBounds.right - settingsBounds.left
        val settingsHeight = settingsBounds.bottom - settingsBounds.top
        assertTrue(
            "Settings button should be circular (w=$settingsWidth, h=$settingsHeight)",
            abs((settingsWidth - settingsHeight).value) < 1f,
        )

        // Tapping top-right avatar opens the Account & Memos backend settings screen
        avatar.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.account_settings)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.memos_connection)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.edit_connection)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.go_back)).performClick()
        compose.waitForIdle()

        // Tapping bottom-left circular settings icon opens App settings (without Memos connection)
        compose.onNodeWithContentDescription(text(R.string.open_navigation)).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(SIDEBAR_SETTINGS_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.client_settings)).assertIsDisplayed()
    }

    @Test
    fun issue6_fabTapOpensEditorAndLongPressDragSelectsQuickAction() {
        var lastOpenedQuickAction: QuickAction? = null
        val state = mutableStateOf(
            MemolumeState(
                server = "https://memos.example.com",
                account = "ARay",
                accountName = "users/1",
                quickCreateActions = QuickCreateAction.defaultSelection,
            ),
        )
        compose.setContent {
            MemolumeTheme {
                MemolumeScreenContent(
                    state.value,
                    MemolumeActions(
                        onOpenEditor = { _, quickAction ->
                            lastOpenedQuickAction = quickAction
                        },
                    ),
                )
            }
        }

        val fab = compose.onNodeWithTag(QUICK_CAPTURE_FAB_TAG).assertIsDisplayed()
        fab.performClick()
        compose.runOnIdle {
            assertEquals(QuickAction.NONE, lastOpenedQuickAction)
        }

        // Long-press and slide onto LOCATION satellite (last default item, positioned straight up above FAB)
        lastOpenedQuickAction = null
        val layouts = computeRadialActionLayouts(QuickCreateAction.defaultSelection)
        val locationLayout = layouts.first { it.action == QuickCreateAction.LOCATION }
        val density = compose.density
        val dxPx = with(density) { locationLayout.dxDp.dp.toPx() }
        val dyPx = with(density) { locationLayout.dyDp.dp.toPx() }

        fab.performTouchInput {
            down(center)
            advanceEventTime(600)
            moveTo(Offset(center.x + dxPx, center.y + dyPx))
            advanceEventTime(100)
            up()
        }
        compose.runOnIdle {
            assertEquals(QuickAction.LOCATION, lastOpenedQuickAction)
        }
    }

    @Test
    fun issue6_customizingQuickActionsInSettingsUpdatesRadialMenu() {
        val state = mutableStateOf(
            MemolumeState(
                server = "https://memos.example.com",
                account = "ARay",
                accountName = "users/1",
                quickCreateActions = QuickCreateAction.defaultSelection,
            ),
        )
        compose.setContent {
            MemolumeTheme {
                MemolumeScreenContent(
                    state.value,
                    MemolumeActions(
                        onToggleQuickCreateAction = { target ->
                            state.value = state.value.copy(
                                quickCreateActions = QuickCreateAction.toggle(state.value.quickCreateActions, target),
                            )
                        },
                    ),
                )
            }
        }

        // Open sidebar -> Settings -> enable MARKUP and disable ATTACHMENT
        compose.onNodeWithContentDescription(text(R.string.open_navigation)).performClick()
        compose.onNodeWithTag(SIDEBAR_SETTINGS_TAG).performClick()
        compose.onNodeWithTag("settings_quick_action_MARKUP").performClick()
        compose.onNodeWithTag("settings_quick_action_ATTACHMENT").performClick()
        compose.onNodeWithContentDescription(text(R.string.go_back)).performClick()
        compose.waitForIdle()

        // Hold FAB open and verify MARKUP appears while ATTACHMENT does not
        val fab = compose.onNodeWithTag(QUICK_CAPTURE_FAB_TAG)
        fab.performTouchInput {
            down(center)
            advanceEventTime(600)
            moveTo(center)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("quick_action_MARKUP").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("quick_action_ATTACHMENT").fetchSemanticsNodes().size)
        fab.performTouchInput {
            up()
        }
    }

    @Test
    fun issue6_radialMenuHasNonOverlappingSatellitesAndDynamicStatusPill() {
        val now = Instant.now()
        val theme = mutableStateOf(ThemePreference.LIGHT)
        val longMemo = Memo(
            name = "memos/long-radial",
            content = (1..14).joinToString(" ") { "这是一段较长的连续正文，用于验证长按快捷新建菜单展开时底层正文与查看全文按钮是否能柔和退后第${it}句。" },
            createdAt = now,
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
        )
        val state = mutableStateOf(
            MemolumeState(
                server = "https://memos.example.com",
                account = "ARay",
                accountName = "users/1",
                memos = listOf(longMemo, longMemo.copy(name = "memos/long-radial-2", createdAt = now.minusSeconds(60))),
                quickCreateActions = QuickCreateAction.defaultSelection,
            ),
        )
        compose.setContent {
            MemolumeTheme(theme.value) {
                MemolumeScreenContent(state.value, MemolumeActions())
            }
        }

        val fab = compose.onNodeWithTag(QUICK_CAPTURE_FAB_TAG).assertIsDisplayed()
        val layouts = computeRadialActionLayouts(QuickCreateAction.defaultSelection)
        val imageLayout = layouts.first { it.action == QuickCreateAction.IMAGE }
        val density = compose.density
        val dxPx = with(density) { imageLayout.dxDp.dp.toPx() }
        val dyPx = with(density) { imageLayout.dyDp.dp.toPx() }

        // Open radial menu (idle state)
        fab.performTouchInput {
            down(center)
            advanceEventTime(600)
            moveTo(center)
        }
        compose.waitForIdle()
        compose.onNodeWithTag(QUICK_CAPTURE_STATUS_PILL_TAG).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.quick_actions_drag_hint)).assertIsDisplayed()

        // Verify no rendered circular satellites overlap each other or the status pill
        val pillBounds = compose.onNodeWithTag(QUICK_CAPTURE_STATUS_PILL_TAG).getUnclippedBoundsInRoot()
        val satBounds = QuickCreateAction.defaultSelection.map { action ->
            action to compose.onNodeWithTag("quick_action_${action.name}").getUnclippedBoundsInRoot()
        }
        for ((action, b) in satBounds) {
            assertTrue(
                "Status pill must sit cleanly above $action (pill.bottom=${pillBounds.bottom}, sat.top=${b.top})",
                pillBounds.bottom <= b.top - 16.dp,
            )
        }
        for (i in satBounds.indices) {
            for (j in i + 1 until satBounds.size) {
                val (a1, b1) = satBounds[i]
                val (a2, b2) = satBounds[j]
                val c1x = ((b1.left + b1.right) / 2f).value
                val c1y = ((b1.top + b1.bottom) / 2f).value
                val c2x = ((b2.left + b2.right) / 2f).value
                val c2y = ((b2.top + b2.bottom) / 2f).value
                val r1 = ((b1.right - b1.left) / 2f).value
                val r2 = ((b2.right - b2.left) / 2f).value
                val dist = kotlin.math.hypot((c1x - c2x).toDouble(), (c1y - c2y).toDouble())
                assertTrue(
                    "Circular satellites $a1 and $a2 must maintain >= 12dp clearance (dist=$dist, r1+r2=${r1 + r2})",
                    dist >= (r1 + r2) + 12.0,
                )
            }
        }

        // Hover IMAGE satellite and verify status pill switches to Image
        fab.performTouchInput {
            moveTo(Offset(center.x + dxPx, center.y + dyPx))
            advanceEventTime(160)
        }
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.quick_action_image)).assertIsDisplayed()

        // Verify dark mode renders the active status pill cleanly as well
        theme.value = ThemePreference.DARK
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.quick_action_image)).assertIsDisplayed()

        fab.performTouchInput {
            moveTo(center)
            up()
        }
    }

    @Test
    fun issue12_compactEditorAdaptsToKeyboardSpaceAndRestoresDraft() {
        val imeBottomDp = mutableStateOf(0.dp)
        var persistedDraft: Draft? = null
        val state = mutableStateOf(
            MemolumeState(
                server = "https://memos.example.com",
                account = "ARay",
                accountName = "users/1",
            ),
        )
        compose.setContent {
            MemolumeTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("editor_test_window")
                        .consumeWindowInsets(WindowInsets.ime)
                        .padding(bottom = imeBottomDp.value),
                ) {
                    // Drive the available space with test insets instead of opening the system IME.
                    CompositionLocalProvider(LocalSoftwareKeyboardController provides null) {
                        MemolumeScreenContent(
                            state.value,
                            MemolumeActions(
                                onOpenEditor = { _, _ ->
                                    state.value = state.value.copy(
                                        editor = persistedDraft ?: Draft(),
                                    )
                                },
                                onUpdateDraft = { content ->
                                    val current = state.value.editor ?: return@MemolumeActions
                                    state.value = state.value.copy(editor = current.copy(content = content))
                                },
                                onCloseEditor = {
                                    val current = state.value.editor
                                    persistedDraft = current?.takeIf { it.shouldKeep }
                                    state.value = state.value.copy(
                                        editor = null,
                                        hasDraft = persistedDraft != null,
                                    )
                                },
                            ),
                        )
                    }
                }
            }
        }

        // Open compact editor
        compose.onNodeWithTag(QUICK_CAPTURE_FAB_TAG).performClick()
        compose.waitForIdle()

        val editorContainer = compose.onNodeWithTag(COMPACT_EDITOR_CONTAINER_TAG).assertIsDisplayed()
        val heightClosed = editorContainer.getUnclippedBoundsInRoot().let { it.bottom - it.top }

        // Simulate an inset that still leaves room for the full compact editor.
        val windowHeight = compose.onNodeWithTag("editor_test_window").getUnclippedBoundsInRoot()
            .let { it.bottom - it.top }
        imeBottomDp.value = (windowHeight - 350.dp).coerceAtLeast(0.dp)
        compose.waitForIdle()
        val heightOpen = editorContainer.getUnclippedBoundsInRoot().let { it.bottom - it.top }

        assertTrue(
            "Compact editor height should stay fixed across keyboard toggle (closed=$heightClosed, open=$heightOpen)",
            abs((heightClosed - heightOpen).value) < 1f,
        )
        assertTrue("Compact editor should remain compact (<= 300dp), was $heightClosed", heightClosed <= 300.dp)

        // The small space above a landscape keyboard still leaves room to write.
        imeBottomDp.value = windowHeight - 150.dp
        val editorField = compose.onNodeWithTag(EDITOR_TEXT_FIELD_TAG).assertIsDisplayed()
        val visibleTextHeight = with(compose.density) { editorField.fetchSemanticsNode().boundsInRoot.height.toDp() }
        assertTrue("Writing area should remain usable, was $visibleTextHeight", visibleTextHeight >= 40.dp)
        compose.onNodeWithContentDescription(text(R.string.insert_image)).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.expand_editor)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.save_memo)).assertIsDisplayed()
        editorField.performTextInput("Draft survives close")

        imeBottomDp.value = 0.dp
        compose.onNodeWithContentDescription(text(R.string.insert_image)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.close)).performClick()
        compose.waitForIdle()

        // Draft badge shows on FAB, reopening restores draft text
        compose.onNodeWithTag("fab_draft_badge").assertIsDisplayed()
        compose.onNodeWithTag(QUICK_CAPTURE_FAB_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Draft survives close").assertIsDisplayed()
    }

    @Test
    fun issue13_shortCardHasNoTruncationPromptLongCardShowsItAndOpensFullContent() {
        val now = Instant.now()
        val shortMemo = Memo(
            name = "memos/short",
            content = "短笔记内容，完整显示。",
            createdAt = now,
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
        )
        val longMultiBlockMemo = Memo(
            name = "memos/long-multi",
            content = """
                # 魔方复原公式（层先法）

                ## 1. 黄心白色十字

                ## 2. 做成白心白色十字

                对齐固定中点与最下层中点一致，翻转向下 90°，此时白色为底色，置于最下层。

                ## 3. 复原第一层角块

                完整结尾标记_UNIQUE_TAIL_MULTI
            """.trimIndent(),
            createdAt = now.minusSeconds(60),
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
        )
        val longParagraphMemo = Memo(
            name = "memos/long-para",
            content = (1..14).joinToString(" ") { "这是一段较长的连续正文用于验证单段落视觉截断提示效果第${it}句。" },
            createdAt = now.minusSeconds(120),
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
        )

        val state = mutableStateOf(
            MemolumeState(
                server = "https://memos.example.com",
                account = "ARay",
                accountName = "users/1",
                memos = listOf(shortMemo, longMultiBlockMemo, longParagraphMemo),
            ),
        )
        compose.setContent {
            MemolumeTheme {
                MemolumeScreenContent(
                    state.value,
                    MemolumeActions(
                        onOpenDetail = { memoName ->
                            state.value = state.value.copy(viewingMemoName = memoName)
                        },
                    ),
                )
            }
        }
        compose.waitForIdle()

        // Short memo must NOT show truncation indicator
        assertEquals(
            0,
            compose.onAllNodesWithTag("memo_card_truncated_memos/short").fetchSemanticsNodes().size,
        )

        // Long multi-block memo MUST show truncation indicator
        val multiIndicator = compose.onNodeWithTag("memo_card_truncated_memos/long-multi").assertIsDisplayed()

        // Long single-paragraph memo MUST show truncation indicator
        compose.onNodeWithTag("memo_card_truncated_memos/long-para").assertIsDisplayed()

        // Clicking opens full detail screen where tail content is reachable
        multiIndicator.performClick()
        compose.waitForIdle()
        compose.onNodeWithText("完整结尾标记_UNIQUE_TAIL_MULTI").assertIsDisplayed()
    }

    @Test
    fun issue6_accessibilityActionsTriggerVoiceImageAndCustomQuickActions() {
        var lastOpenedQuickAction: QuickAction? = null
        val customActions = listOf(
            QuickCreateAction.LINK,
            QuickCreateAction.AUDIO,
            QuickCreateAction.IMAGE,
            QuickCreateAction.MARKUP,
        )
        val state = mutableStateOf(
            MemolumeState(
                server = "https://memos.example.com",
                account = "ARay",
                accountName = "users/1",
                quickCreateActions = customActions,
            ),
        )
        compose.setContent {
            MemolumeTheme {
                MemolumeScreenContent(
                    state.value,
                    MemolumeActions(
                        onOpenEditor = { _, quickAction ->
                            lastOpenedQuickAction = quickAction
                        },
                    ),
                )
            }
        }

        val fab = compose.onNodeWithTag(QUICK_CAPTURE_FAB_TAG).assertIsDisplayed()

        // 1. Direct semantic CustomActions on FAB trigger Voice, Image, and custom actions without dragging.
        fun invokeCustomAction(label: String) {
            val actions = fab.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            val target = actions.firstOrNull { it.label == label }
            assertTrue("Expected custom accessibility action '$label' on FAB", target != null)
            compose.runOnIdle { assertTrue(target!!.action()) }
            compose.waitForIdle()
        }

        invokeCustomAction(text(R.string.quick_action_audio))
        assertEquals(QuickAction.AUDIO, lastOpenedQuickAction)

        invokeCustomAction(text(R.string.quick_action_image))
        assertEquals(QuickAction.IMAGE, lastOpenedQuickAction)

        invokeCustomAction(text(R.string.quick_action_link))
        assertEquals(QuickAction.LINK, lastOpenedQuickAction)

        // 2. Opening radial menu via semantic OnLongClick makes every enabled satellite independently clickable.
        for ((action, expected) in listOf(
            QuickCreateAction.AUDIO to QuickAction.AUDIO,
            QuickCreateAction.IMAGE to QuickAction.IMAGE,
            QuickCreateAction.MARKUP to QuickAction.MARKUP,
        )) {
            lastOpenedQuickAction = null
            fab.performSemanticsAction(SemanticsActions.OnLongClick)
            compose.waitForIdle()
            compose.onNodeWithTag(QUICK_CAPTURE_MENU_TAG).assertIsDisplayed()
            compose.onNodeWithTag("quick_action_${action.name}").assertIsDisplayed().performClick()
            compose.waitForIdle()
            assertEquals(expected, lastOpenedQuickAction)
        }
    }

    @Test
    fun issue8_switchingServersWithSameRelativeAvatarPathUpdatesAccountAndSidebarAvatars() {
        val sharedRelativePath = "/file/avatars/me.png"
        val redBitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.RED)
        }
        val blueBitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.BLUE)
        }
        val avatarCache = AccountAvatarCache<Bitmap>()
        val tokenA = Any()
        val tokenB = Any()
        var activeToken: Any = tokenA
        avatarCache.reset(tokenA)

        val state = mutableStateOf(
            MemolumeState(
                server = "https://a.memos.example",
                account = "UserA",
                accountName = "users/1",
                accountAvatarUrl = sharedRelativePath,
            ),
        )
        compose.setContent {
            MemolumeTheme {
                MemolumeScreenContent(
                    state.value,
                    MemolumeActions(
                        onAccountAvatar = { url ->
                            val current = state.value
                            val key = AvatarCacheKey(
                                server = current.server.orEmpty(),
                                accountName = current.accountName.orEmpty(),
                                avatarUrl = url,
                            )
                            val token = activeToken
                            avatarCache.getOrLoad(token, key) {
                                if (current.server == "https://a.memos.example") redBitmap else blueBitmap
                            }
                        },
                    ),
                )
            }
        }

        fun awaitAvatarColor(tag: String, expectBlue: Boolean) {
            compose.waitUntil(timeoutMillis = 3_000) {
                val bmp = compose.onNodeWithTag(tag).assertIsDisplayed().captureToImage().asAndroidBitmap()
                val px = bmp.getPixel(bmp.width / 2, bmp.height / 2)
                val r = AndroidColor.red(px)
                val g = AndroidColor.green(px)
                val b = AndroidColor.blue(px)
                if (expectBlue) b > 200 && r < 40 && g < 40 else r > 200 && b < 40 && g < 40
            }
        }

        // Server A shows RED avatar in sidebar and account settings screen.
        compose.onNodeWithContentDescription(text(R.string.open_navigation)).performClick()
        compose.waitForIdle()
        awaitAvatarColor(SIDEBAR_AVATAR_TAG, expectBlue = false)

        compose.onNodeWithTag(SIDEBAR_AVATAR_TAG).performClick()
        compose.waitForIdle()
        awaitAvatarColor(ACCOUNT_SCREEN_AVATAR_TAG, expectBlue = false)

        // Directly switch server to Server B returning the exact same relative avatar path.
        activeToken = tokenB
        avatarCache.reset(tokenB)
        state.value = state.value.copy(
            server = "https://b.memos.example",
            account = "UserB",
            accountName = "users/1",
            accountAvatarUrl = sharedRelativePath,
        )
        compose.waitForIdle()

        // Account screen immediately updates to Server B's BLUE avatar.
        awaitAvatarColor(ACCOUNT_SCREEN_AVATAR_TAG, expectBlue = true)

        // Returning to timeline and opening sidebar also displays Server B's BLUE avatar.
        compose.onNodeWithContentDescription(text(R.string.go_back)).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(text(R.string.open_navigation)).performClick()
        compose.waitForIdle()
        awaitAvatarColor(SIDEBAR_AVATAR_TAG, expectBlue = true)
    }

    @Test
    fun realConnectionStoreIgnoresStaleProfileRefreshAfterSwitchOrDisconnect() = runBlocking {
        val appContext = compose.activity.applicationContext
        val store1 = ConnectionStore(appContext)
        val store2 = ConnectionStore(appContext)
        val connA = Connection("https://a.memos.example", "token-a")
        val accA = Account("users/1", "UserA", "")
        val refreshedA = Account("users/1", "UserA", "/file/avatars/a.png")
        val connB = Connection("https://b.memos.example", "token-b")
        val accB = Account("users/2", "UserB", "/file/avatars/b.png")

        try {
            // 0. Matching active connection updates the persisted encrypted account cleanly.
            store1.save(connA, accA)
            assertTrue(store1.updateAccountIfMatches(connA, accA, refreshedA))
            val updatedA = ConnectionStore(appContext).load()
            assertNotNull(updatedA)
            assertEquals(connA.server, updatedA?.connection?.server)
            assertEquals(connA.token, updatedA?.connection?.token)
            assertEquals(refreshedA, updatedA?.account)

            // 1. Two separate ConnectionStore instances on the same encrypted AtomicFile: switch wins over stale refresh.
            store1.save(connA, accA)
            val beforeSwitchWrite = CompletableDeferred<Unit>()
            val releaseSwitchWrite = CompletableDeferred<Unit>()
            val staleSwitchJob = launch {
                beforeSwitchWrite.complete(Unit)
                releaseSwitchWrite.await()
                assertFalse(store1.updateAccountIfMatches(connA, accA, refreshedA))
            }
            beforeSwitchWrite.await()
            store2.save(connB, accB)
            releaseSwitchWrite.complete(Unit)
            staleSwitchJob.join()
            val afterSwitch = ConnectionStore(appContext).load()
            assertNotNull(afterSwitch)
            assertEquals(connB.server, afterSwitch?.connection?.server)
            assertEquals(connB.token, afterSwitch?.connection?.token)
            assertEquals(accB, afterSwitch?.account)

            // 2. Two separate ConnectionStore instances on the same encrypted AtomicFile: disconnect wins over stale refresh.
            store1.save(connA, accA)
            val beforeClearWrite = CompletableDeferred<Unit>()
            val releaseClearWrite = CompletableDeferred<Unit>()
            val staleClearJob = launch {
                beforeClearWrite.complete(Unit)
                releaseClearWrite.await()
                assertFalse(store1.updateAccountIfMatches(connA, accA, refreshedA))
            }
            beforeClearWrite.await()
            store2.clear()
            releaseClearWrite.complete(Unit)
            staleClearJob.join()
            assertNull(ConnectionStore(appContext).load())
        } finally {
            store2.clear()
        }
    }

    private fun text(@StringRes id: Int) = compose.activity.getString(id)
}
