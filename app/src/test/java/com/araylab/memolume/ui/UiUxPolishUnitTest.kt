package com.araylab.memolume.ui

import androidx.compose.ui.geometry.Offset
import com.araylab.memolume.data.Account
import com.araylab.memolume.data.Connection
import com.araylab.memolume.data.ConnectionFileIo
import com.araylab.memolume.data.ConnectionPayloadCodec
import com.araylab.memolume.data.ConnectionStore
import com.araylab.memolume.data.Draft
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemoPage
import com.araylab.memolume.data.MemoVisibility
import com.araylab.memolume.data.QuickCreateAction
import com.araylab.memolume.data.SavedConnection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.GeneralSecurityException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
            persistAccount = { refreshed ->
                if (refreshed != cachedWithoutAvatar && stillConnected()) {
                    savedAccounts += refreshed
                    true
                } else {
                    false
                }
            },
            onApplied = { refreshed ->
                currentAccount = refreshed
                state = state.copy(
                    account = refreshed.label,
                    accountName = refreshed.name,
                    accountAvatarUrl = refreshed.avatarUrl.ifBlank { null },
                )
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
            persistAccount = { refreshed ->
                if (stillOnA()) {
                    savedAccounts += refreshed
                    true
                } else {
                    false
                }
            },
            onApplied = { refreshed ->
                state = state.copy(accountAvatarUrl = refreshed.avatarUrl.ifBlank { null })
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

    @Test
    fun persistedConnectionIsNotOverwrittenWhenOldRefreshPausedBeforeWriteDuringSwitchOrDisconnect() = runBlocking {
        val tempDir = Files.createTempDirectory("memolume-conn-store-test").toFile()
        try {
            val connFile = File(tempDir, "memos-connection")
            val codec = PlainTextConnectionCodec()
            val store = ConnectionStore(TempConnectionFileIo(connFile), codec)

            val connA = Connection("https://a.memos.example", "token-a")
            val accA = Account("users/1", "UserA", "")
            val refreshedA = Account("users/1", "UserA", "/file/avatars/a.png")
            val connB = Connection("https://b.memos.example", "token-b")
            val accB = Account("users/2", "UserB", "/file/avatars/b.png")

            // Case 0: Matching active connection persists the refreshed avatar cleanly.
            store.save(connA, accA)
            assertTrue(store.updateAccountIfMatches(connA, accA, refreshedA))
            val updatedA = store.load()
            assertNotNull(updatedA)
            assertEquals(connA.server, updatedA?.connection?.server)
            assertEquals(connA.token, updatedA?.connection?.token)
            assertEquals(refreshedA, updatedA?.account)

            // Case 1: Old refresh pauses right before writing to disk while user switches to server B.
            store.save(connA, accA)
            val beforeSwitchWrite = CompletableDeferred<Unit>()
            val releaseSwitchWrite = CompletableDeferred<Unit>()
            val switchJob = launch {
                beforeSwitchWrite.complete(Unit)
                releaseSwitchWrite.await()
                assertFalse(
                    store.updateAccountIfMatches(
                        expectedConnection = connA,
                        expectedAccount = accA,
                        updatedAccount = refreshedA,
                    ),
                )
            }
            beforeSwitchWrite.await()
            store.save(connB, accB)
            releaseSwitchWrite.complete(Unit)
            switchJob.join()
            val afterSwitch = store.load()
            assertNotNull(afterSwitch)
            assertEquals(connB.server, afterSwitch?.connection?.server)
            assertEquals(connB.token, afterSwitch?.connection?.token)
            assertEquals(accB, afterSwitch?.account)

            // Case 2: Old refresh pauses right before writing to disk while user disconnects (clears store).
            store.save(connA, accA)
            val beforeDisconnectWrite = CompletableDeferred<Unit>()
            val releaseDisconnectWrite = CompletableDeferred<Unit>()
            val disconnectJob = launch {
                beforeDisconnectWrite.complete(Unit)
                releaseDisconnectWrite.await()
                assertFalse(
                    store.updateAccountIfMatches(
                        expectedConnection = connA,
                        expectedAccount = accA,
                        updatedAccount = refreshedA,
                    ),
                )
            }
            beforeDisconnectWrite.await()
            store.clear()
            releaseDisconnectWrite.complete(Unit)
            disconnectJob.join()
            assertNull(store.load())

            // Case 3: Old refresh already inside IO critical section when disconnect arrives — serialized clear still wins.
            val enteredWrite = CountDownLatch(1)
            val allowWriteToFinish = CountDownLatch(1)
            var active = true
            val gatedStore = ConnectionStore(
                fileIo = TempConnectionFileIo(connFile),
                codec = object : ConnectionPayloadCodec by codec {
                    override fun encode(connection: Connection, account: Account): ByteArray {
                        if (account == refreshedA) {
                            enteredWrite.countDown()
                            assertTrue(allowWriteToFinish.await(5, TimeUnit.SECONDS))
                        }
                        return codec.encode(connection, account)
                    }
                },
            )
            gatedStore.save(connA, accA)
            val inFlightRefresh = launch(Dispatchers.Default) {
                gatedStore.updateAccountIfMatches(
                    expectedConnection = connA,
                    expectedAccount = accA,
                    updatedAccount = refreshedA,
                    isStillActive = { active },
                )
            }
            assertTrue(enteredWrite.await(5, TimeUnit.SECONDS))
            val clearJob = launch(Dispatchers.Default) {
                active = false
                gatedStore.clear()
            }
            delay(30)
            allowWriteToFinish.countDown()
            inFlightRefresh.join()
            clearJob.join()
            assertNull(gatedStore.load())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun backgroundProfileRefreshStorageFailureIsRecoverableAndLeavesTimelineAndEditorUsable() = runBlocking {
        val memo = Memo(
            name = "memos/1",
            content = "Timeline stays usable",
            createdAt = null,
            visibility = MemoVisibility.PRIVATE,
            attachments = emptyList(),
            location = null,
            linkedMemos = emptyList(),
        )
        var state = MemolumeState(
            server = "https://memos.example.com",
            account = "ARay",
            accountName = "users/1",
            accountAvatarUrl = null,
            memos = listOf(memo),
        )
        val refresher = AccountProfileRefreshCoordinator(this)
        val saveAttempted = CompletableDeferred<Unit>()
        var applied = false

        refresher.schedule(
            isStillActive = { true },
            fetchAccount = { Account("users/1", "ARay", "/file/avatars/aray.png") },
            persistAccount = {
                saveAttempted.complete(Unit)
                throw GeneralSecurityException("Simulated keystore failure")
            },
            onApplied = { applied = true },
        )
        saveAttempted.await()
        yield()
        yield()

        // Failure is swallowed cleanly as recoverable; timeline and editor remain usable.
        assertFalse(applied)
        assertNull(state.operation)
        assertNull(state.failure)
        assertEquals(listOf(memo), state.memos)

        state = state.copy(editor = Draft(content = "Still able to compose after background save failure"))
        assertNotNull(state.editor)
        assertEquals("Still able to compose after background save failure", state.editor?.content)

        // IOException is also handled cleanly without crashing the scope.
        val ioAttempted = CompletableDeferred<Unit>()
        refresher.schedule(
            isStillActive = { true },
            fetchAccount = { Account("users/1", "ARay", "/file/avatars/aray.png") },
            persistAccount = {
                ioAttempted.complete(Unit)
                throw IOException("Simulated disk write failure")
            },
            onApplied = { applied = true },
        )
        ioAttempted.await()
        yield()
        yield()
        assertFalse(applied)
        assertNull(state.failure)
    }

    @Test
    fun separateConnectionStoreInstancesShareLockAcrossSwitchAndDisconnect() = runBlocking {
        val tempDir = Files.createTempDirectory("memolume-multi-store-test").toFile()
        try {
            val connFile = File(tempDir, "memos-connection")
            val codec = PlainTextConnectionCodec()
            val connA = Connection("https://a.memos.example", "token-a")
            val accA = Account("users/1", "UserA", "")
            val refreshedA = Account("users/1", "UserA", "/file/avatars/a.png")
            val connB = Connection("https://b.memos.example", "token-b")
            val accB = Account("users/2", "UserB", "/file/avatars/b.png")

            // Sub-case 1: Store 1 reads and verifies A, then pauses before writing; Store 2 switches to B.
            run {
                val enteredEncodeAfterVerify = CountDownLatch(1)
                val releaseStore1 = CountDownLatch(1)
                val store1 = ConnectionStore(
                    fileIo = TempConnectionFileIo(connFile),
                    codec = object : ConnectionPayloadCodec by codec {
                        override fun encode(connection: Connection, account: Account): ByteArray {
                            if (account == refreshedA) {
                                enteredEncodeAfterVerify.countDown()
                                assertTrue(releaseStore1.await(5, TimeUnit.SECONDS))
                            }
                            return codec.encode(connection, account)
                        }
                    },
                )
                val store2 = ConnectionStore(TempConnectionFileIo(connFile), codec)
                store1.save(connA, accA)

                val refreshJob = launch(Dispatchers.Default) {
                    store1.updateAccountIfMatches(connA, accA, refreshedA)
                }
                assertTrue(enteredEncodeAfterVerify.await(5, TimeUnit.SECONDS))

                val switchJob = launch(Dispatchers.Default) {
                    store2.save(connB, accB)
                }
                // Give Store 2 time to contend on the shared file lock before releasing Store 1.
                delay(40)
                assertFalse("Store 2 must wait on the shared file lock", switchJob.isCompleted)

                releaseStore1.countDown()
                refreshJob.join()
                switchJob.join()

                val reopened = ConnectionStore(TempConnectionFileIo(connFile), codec).load()
                assertNotNull(reopened)
                assertEquals(connB.server, reopened?.connection?.server)
                assertEquals(connB.token, reopened?.connection?.token)
                assertEquals(accB, reopened?.account)
            }

            // Sub-case 2: Store 1 reads and verifies A, then pauses before writing; Store 2 disconnects (clears file).
            run {
                val enteredEncodeAfterVerify = CountDownLatch(1)
                val releaseStore1 = CountDownLatch(1)
                val store1 = ConnectionStore(
                    fileIo = TempConnectionFileIo(connFile),
                    codec = object : ConnectionPayloadCodec by codec {
                        override fun encode(connection: Connection, account: Account): ByteArray {
                            if (account == refreshedA) {
                                enteredEncodeAfterVerify.countDown()
                                assertTrue(releaseStore1.await(5, TimeUnit.SECONDS))
                            }
                            return codec.encode(connection, account)
                        }
                    },
                )
                val store2 = ConnectionStore(TempConnectionFileIo(connFile), codec)
                store1.save(connA, accA)

                val refreshJob = launch(Dispatchers.Default) {
                    store1.updateAccountIfMatches(connA, accA, refreshedA)
                }
                assertTrue(enteredEncodeAfterVerify.await(5, TimeUnit.SECONDS))

                val clearJob = launch(Dispatchers.Default) {
                    store2.clear()
                }
                delay(40)
                assertFalse("Store 2 clear must wait on the shared file lock", clearJob.isCompleted)

                releaseStore1.countDown()
                refreshJob.join()
                clearJob.join()

                val reopened = ConnectionStore(TempConnectionFileIo(connFile), codec).load()
                assertNull(reopened)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private class TempConnectionFileIo(private val file: File) : ConnectionFileIo {
        override val lockKey: String = runCatching { file.canonicalFile.path }
            .getOrElse { file.absoluteFile.path }

        override fun read(): ByteArray? = if (file.exists()) file.readBytes() else null

        override fun write(bytes: ByteArray) {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }

        override fun delete() {
            if (file.exists() && !file.delete()) throw IOException("Could not delete ${file.absolutePath}")
        }
    }

    private class PlainTextConnectionCodec : ConnectionPayloadCodec {
        override fun encode(connection: Connection, account: Account): ByteArray =
            listOf(connection.server, connection.token, account.name, account.label, account.avatarUrl)
                .joinToString("\n")
                .encodeToByteArray()

        override fun decode(bytes: ByteArray): SavedConnection {
            val parts = bytes.decodeToString().split("\n")
            return SavedConnection(
                connection = Connection(parts[0], parts[1]),
                account = Account(parts[2], parts[3], parts.getOrElse(4) { "" }),
            )
        }
    }
}
