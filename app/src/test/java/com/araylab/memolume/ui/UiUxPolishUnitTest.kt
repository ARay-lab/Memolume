package com.araylab.memolume.ui

import androidx.compose.ui.geometry.Offset
import com.araylab.memolume.data.Account
import com.araylab.memolume.data.Draft
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemoPage
import com.araylab.memolume.data.MemoVisibility
import com.araylab.memolume.data.QuickCreateAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class UiUxPolishUnitTest {

    @Test
    fun quickCreateActionTogglePreservesOrderAndKeepsAtLeastOne() {
        val initial = QuickCreateAction.defaultSelection
        assertEquals(
            listOf(
                QuickCreateAction.AUDIO,
                QuickCreateAction.IMAGE,
                QuickCreateAction.ATTACHMENT,
                QuickCreateAction.LOCATION,
            ),
            initial,
        )

        val withMarkup = QuickCreateAction.toggle(initial, QuickCreateAction.MARKUP)
        assertEquals(
            listOf(
                QuickCreateAction.AUDIO,
                QuickCreateAction.IMAGE,
                QuickCreateAction.ATTACHMENT,
                QuickCreateAction.MARKUP,
                QuickCreateAction.LOCATION,
            ),
            withMarkup,
        )

        val single = listOf(QuickCreateAction.AUDIO)
        assertEquals(single, QuickCreateAction.toggle(single, QuickCreateAction.AUDIO))
    }

    @Test
    fun quickCreateActionSerializationRoundTripsAndHandlesInvalidValues() {
        val custom = listOf(QuickCreateAction.LINK, QuickCreateAction.AUDIO, QuickCreateAction.LOCATION)
        val encoded = QuickCreateAction.serialize(custom)
        assertEquals("AUDIO,LINK,LOCATION", encoded)
        assertEquals(
            listOf(QuickCreateAction.AUDIO, QuickCreateAction.LINK, QuickCreateAction.LOCATION),
            QuickCreateAction.deserialize(encoded),
        )
        assertEquals(QuickCreateAction.defaultSelection, QuickCreateAction.deserialize(null))
        assertEquals(QuickCreateAction.defaultSelection, QuickCreateAction.deserialize("INVALID,UNKNOWN"))
    }

    @Test
    fun radialActionLayoutsStayInUpperLeftQuadrantAndNeverOverlap() {
        for (count in 1..QuickCreateAction.entries.size) {
            val actions = QuickCreateAction.entries.take(count)
            val layouts = computeRadialActionLayouts(actions)
            assertEquals(count, layouts.size)

            for (item in layouts) {
                assertTrue("dx must stay left of FAB for count=$count", item.dxDp <= 1f)
                assertTrue("dy must stay above FAB for count=$count", item.dyDp <= 1f)
            }

            for (i in layouts.indices) {
                for (j in i + 1 until layouts.size) {
                    val distance = hypot(
                        (layouts[i].dxDp - layouts[j].dxDp).toDouble(),
                        (layouts[i].dyDp - layouts[j].dyDp).toDouble(),
                    )
                    assertTrue(
                        "Satellites $i and $j overlap for count=$count (distance=$distance dp)",
                        distance >= 66.0,
                    )
                }
            }
        }
    }

    @Test
    fun findHoveredRadialActionCancelsNearCenterAndMatchesTargetItem() {
        val layouts = computeRadialActionLayouts(QuickCreateAction.defaultSelection)
        val layoutsPx = layouts.map { it.action to Offset(it.dxDp * 2f, it.dyDp * 2f) }

        assertNull(findHoveredRadialAction(Offset(0f, 0f), layoutsPx, cancelRadiusPx = 68f, hitRadiusPx = 80f))
        assertNull(findHoveredRadialAction(Offset(-20f, -20f), layoutsPx, cancelRadiusPx = 68f, hitRadiusPx = 80f))

        for ((action, pos) in layoutsPx) {
            assertEquals(
                action,
                findHoveredRadialAction(pos, layoutsPx, cancelRadiusPx = 68f, hitRadiusPx = 80f),
            )
        }
    }

    @Test
    fun compactPreviewDetectsTruncationForLongContentAndNotForShortContent() {
        val shortMemo = "早起散步随想：把热力图结合月历后，每天的创作密度一目了然。#设计"
        val shortSummary = analyzeCompactPreview(shortMemo)
        assertFalse(shortSummary.hasStructuralTruncation)

        val mediumMemo = """
            ## 标题

            简短正文内容。

            - [x] 第一项
            - [ ] 第二项
        """.trimIndent()
        assertFalse(analyzeCompactPreview(mediumMemo).hasStructuralTruncation)

        val multiBlockMemo = """
            # 魔方复原公式（层先法）

            ## 1. 黄心白色十字

            ## 2. 做成白心白色十字

            对齐固定中点与最下层中点一致，翻转向下 90°，此时白色为底色，置于最下层。

            ## 3. 复原第一层角块

            把白色角块转到目标位置正上方。
        """.trimIndent()
        val multiSummary = analyzeCompactPreview(multiBlockMemo)
        assertTrue(multiSummary.hasDroppedBlocks)
        assertTrue(multiSummary.hasStructuralTruncation)

        val longListMemo = """
            - 第一条
            - 第二条
            - 第三条
            - 第四条
            - 第五条
            - 第六条
        """.trimIndent()
        val listSummary = analyzeCompactPreview(longListMemo)
        assertTrue(listSummary.hasDroppedListItems)
        assertTrue(listSummary.hasStructuralTruncation)

        val longCodeMemo = """
            ```kotlin
            val a = 1
            val b = 2
            val c = 3
            val d = 4
            val e = 5
            val f = 6
            ```
        """.trimIndent()
        val codeSummary = analyzeCompactPreview(longCodeMemo)
        assertTrue(codeSummary.hasTruncatedCodeBlock)
        assertTrue(codeSummary.hasStructuralTruncation)
    }

    @Test
    fun verifiedConnectionStoresAvatarAndPreservesCustomQuickCreateActions() {
        val customActions = listOf(QuickCreateAction.MARKUP, QuickCreateAction.LINK)
        val initial = MemolumeState(quickCreateActions = customActions)
        val memo = Memo(
            name = "memos/1",
            content = "Hello",
            createdAt = null,
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
        )
        val connected = initial.withVerifiedConnection(
            server = "https://memos.example.com",
            account = Account("users/1", "ARay", "/file/avatars/aray.png"),
            timeline = MemoPage(listOf(memo), null),
            hasDraft = false,
        )

        assertEquals("/file/avatars/aray.png", connected.accountAvatarUrl)
        assertEquals(customActions, connected.quickCreateActions)
    }

    @Test
    fun restoreCompletesTimelineAndAllowsOpeningEditorWhileProfileRefreshSuspends() = runBlocking {
        val server = "https://memos.example.com"
        val cachedWithoutAvatar = Account(name = "users/1", label = "ARay", avatarUrl = "")
        val refreshedWithAvatar = Account(name = "users/1", label = "ARay", avatarUrl = "/file/avatars/aray.png")
        val memo = Memo(
            name = "memos/1",
            content = "Restored memo",
            createdAt = null,
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
        )

        var activeToken: Any = Any()
        var currentAccount = cachedWithoutAvatar
        var state = MemolumeState(
            server = server,
            account = cachedWithoutAvatar.label,
            accountName = cachedWithoutAvatar.name,
            accountAvatarUrl = null,
            operation = Operation.Restore,
        )
        val savedAccounts = mutableListOf<Account>()
        val refreshStarted = CompletableDeferred<Unit>()
        val refreshGate = CompletableDeferred<Account>()
        val refresher = AccountProfileRefreshCoordinator(this)

        // Simulate Operation.Restore finishing timeline load and scheduling background profile refresh.
        val restoreToken = activeToken
        state = state.copy(memos = listOf(memo))
        val stillConnected = {
            activeToken === restoreToken &&
                currentAccount == cachedWithoutAvatar &&
                state.matchesConnection(server, cachedWithoutAvatar)
        }
        refresher.schedule(
            isStillActive = stillConnected,
            fetchAccount = {
                refreshStarted.complete(Unit)
                refreshGate.await()
            },
            onRefreshed = { refreshed ->
                if (refreshed != cachedWithoutAvatar && stillConnected()) {
                    savedAccounts += refreshed
                    currentAccount = refreshed
                    state = state.copy(
                        account = refreshed.label,
                        accountName = refreshed.name,
                        accountAvatarUrl = refreshed.avatarUrl.ifBlank { null },
                    )
                }
            },
        )
        state = state.copy(operation = null)

        // Even while the profile request is still hanging, restore is not busy and editor can open immediately.
        refreshStarted.await()
        assertNull(state.operation)
        assertEquals(listOf(memo), state.memos)

        state = state.copy(editor = Draft(content = "Writing while profile refreshes"))
        assertNotNull(state.editor)

        // When profile refresh later finishes on the same connection, avatar updates without disturbing the editor.
        refreshGate.complete(refreshedWithAvatar)
        yield()
        yield()
        assertEquals("/file/avatars/aray.png", state.accountAvatarUrl)
        assertEquals(listOf(refreshedWithAvatar), savedAccounts)
        assertEquals("Writing while profile refreshes", state.editor?.content)
    }

    @Test
    fun staleProfileRefreshDoesNotOverwriteSwitchedConnection() = runBlocking {
        val serverA = "https://a.memos.example"
        val serverB = "https://b.memos.example"
        val accountA = Account(name = "users/1", label = "UserA", avatarUrl = "")
        val accountB = Account(name = "users/2", label = "UserB", avatarUrl = "/file/avatars/b.png")
        var activeToken: Any = Any()
        val tokenA = activeToken
        var currentAccount = accountA
        var state = MemolumeState(
            server = serverA,
            account = accountA.label,
            accountName = accountA.name,
            accountAvatarUrl = null,
        )
        val savedAccounts = mutableListOf<Account>()
        val refreshStarted = CompletableDeferred<Unit>()
        val refreshGate = CompletableDeferred<Account>()
        val refresher = AccountProfileRefreshCoordinator(this)

        val stillOnA = {
            activeToken === tokenA &&
                currentAccount == accountA &&
                state.matchesConnection(serverA, accountA)
        }
        refresher.schedule(
            isStillActive = stillOnA,
            fetchAccount = {
                refreshStarted.complete(Unit)
                refreshGate.await()
            },
            onRefreshed = { refreshed ->
                if (stillOnA()) {
                    savedAccounts += refreshed
                    state = state.copy(accountAvatarUrl = refreshed.avatarUrl.ifBlank { null })
                }
            },
        )
        refreshStarted.await()

        // Switch connection to server B before server A's profile refresh completes.
        activeToken = Any()
        currentAccount = accountB
        state = state.copy(
            server = serverB,
            account = accountB.label,
            accountName = accountB.name,
            accountAvatarUrl = accountB.avatarUrl,
        )

        refreshGate.complete(Account(name = "users/1", label = "UserA", avatarUrl = "/file/avatars/a.png"))
        yield()
        yield()

        assertTrue(savedAccounts.isEmpty())
        assertEquals(serverB, state.server)
        assertEquals("/file/avatars/b.png", state.accountAvatarUrl)
    }

    @Test
    fun avatarCacheIsolatesSameRelativePathAcrossServersAndDiscardsInFlightOldResponse() = runBlocking {
        val sharedPath = "/file/avatars/me.png"
        val cache = AccountAvatarCache<String>()
        val tokenA = Any()
        val tokenB = Any()
        val keyA = AvatarCacheKey("https://a.memos.example", "users/1", sharedPath)
        val keyB = AvatarCacheKey("https://b.memos.example", "users/1", sharedPath)

        // Initial load on server A caches A's avatar.
        cache.reset(tokenA)
        var loadsA = 0
        assertEquals("avatar-A", cache.getOrLoad(tokenA, keyA) { loadsA++; "avatar-A" })
        assertEquals("avatar-A", cache.getOrLoad(tokenA, keyA) { loadsA++; "avatar-A-again" })
        assertEquals(1, loadsA)

        // Start a slow in-flight load for another account on server A, then switch directly to server B.
        val slowKeyA2 = AvatarCacheKey("https://a.memos.example", "users/2", sharedPath)
        val slowStarted = CompletableDeferred<Unit>()
        val slowGate = CompletableDeferred<String>()
        val inFlightOld = async {
            cache.getOrLoad(tokenA, slowKeyA2) {
                slowStarted.complete(Unit)
                slowGate.await()
            }
        }
        slowStarted.await()

        // Switch directly to server B which returns the exact same relative path.
        cache.reset(tokenB)
        var loadsB = 0
        assertEquals("avatar-B", cache.getOrLoad(tokenB, keyB) { loadsB++; "avatar-B" })
        assertEquals(1, loadsB)

        // Old in-flight response finishing late must be discarded and must not overwrite server B's cache.
        slowGate.complete("stale-avatar-A2")
        assertNull(inFlightOld.await())
        assertEquals("avatar-B", cache.getOrLoad(tokenB, keyB) { loadsB++; "should-not-reload" })
        assertEquals(1, loadsB)
    }
}
