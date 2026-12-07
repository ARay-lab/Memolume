package com.araylab.memolume.ui

import com.araylab.memolume.data.Account
import com.araylab.memolume.data.Failure
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemoPage
import com.araylab.memolume.data.MemoVisibility
import com.araylab.memolume.data.MemosException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PrReviewFixesTest {

    @Test
    fun updatingTokenKeepsTheTagResultWhenTheLatestPageChanges() = runBlocking {
        val zone = ZoneId.of("UTC")
        val date = LocalDate.of(2026, 12, 7)
        val newest = memoOn("memos/newest", date, zone, "Latest note")
        val older = memoOn("memos/older", date.minusDays(1), zone, "Older note")
            .copy(tags = listOf("archive"))
        val added = memoOn("memos/added", date.plusDays(1), zone, "Note added on the web")
        val server = "https://memos.example.com"
        val user = Account("users/1", "Author")
        val firstPage = MemoPage(listOf(newest), "page-2")
        val firstLoad = MemolumeState().withVerifiedConnection(server, user, firstPage, hasDraft = false)
        val filtered = MemoFeedPagination.applyTimelinePage(
            firstLoad, "page-2", MemoPage(listOf(older), "page-3"),
        ).copy(destination = NavDestination.Tag("archive"))

        val requested = mutableListOf<String>()
        val refreshed = MemoFeedPagination.reloadTimelineWindow(
            filtered.memos, MemoPage(listOf(added), "new-page-2"),
        ) { cursor ->
            requested += cursor
            when (cursor) {
                "new-page-2" -> MemoPage(listOf(newest), "new-page-3")
                "new-page-3" -> MemoPage(listOf(older), "new-page-4")
                else -> error("Unexpected cursor: $cursor")
            }
        }
        val updated = filtered.withVerifiedConnection(server, user, refreshed, hasDraft = false)

        assertEquals(listOf("new-page-2", "new-page-3"), requested)
        assertEquals(listOf(added, newest, older), updated.memos)
        assertEquals(listOf(older), MemoFeedPagination.visibleMemos(updated, zone))
        assertEquals("new-page-4", MemoFeedPagination.activeNextPageToken(updated))
    }

    @Test
    fun updatingTokenKeepsTheTagResultWhenTheOldestLoadedMemoIsPinned() = runBlocking {
        val zone = ZoneId.of("UTC")
        val date = LocalDate.of(2026, 12, 7)
        val newest = memoOn("memos/newest", date, zone, "Latest note")
        val tagged = memoOn("memos/tagged", date.minusDays(1), zone, "Tagged note")
            .copy(tags = listOf("archive"))
        val oldest = memoOn("memos/oldest", date.minusDays(2), zone, "Pinned on the web")
        val pinned = oldest.copy(pinned = true)
        val older = memoOn("memos/older", date.minusDays(3), zone, "Beyond the old timeline")
        val server = "https://memos.example.com"
        val user = Account("users/1", "Author")
        val firstLoad = MemolumeState().withVerifiedConnection(
            server, user, MemoPage(listOf(newest), "page-2"), hasDraft = false,
        )
        val filtered = MemoFeedPagination.applyTimelinePage(
            firstLoad, "page-2", MemoPage(listOf(tagged, oldest), "page-3"),
        ).copy(destination = NavDestination.Tag("archive"))

        val refreshed = MemoFeedPagination.reloadTimelineWindow(
            filtered.memos, MemoPage(listOf(pinned, newest), "fresh-page-2"),
        ) { cursor ->
            when (cursor) {
                "fresh-page-2" -> MemoPage(listOf(tagged, older), "fresh-page-3")
                else -> error("Unexpected cursor: $cursor")
            }
        }
        val updated = filtered.withVerifiedConnection(server, user, refreshed, hasDraft = false)

        assertEquals(listOf(pinned, newest, tagged, older), updated.memos)
        assertEquals(listOf(tagged), MemoFeedPagination.visibleMemos(updated, zone))
        assertEquals("fresh-page-3", MemoFeedPagination.activeNextPageToken(updated))
    }

    @Test
    fun updatingTokenKeepsAnUnpinnedTagResultWithoutAdvancingTheCursor() = runBlocking {
        val zone = ZoneId.of("UTC")
        val date = LocalDate.of(2026, 12, 7)
        val newest = memoOn("memos/newest", date, zone, "Still pinned").copy(pinned = true)
        val deleted = memoOn("memos/deleted", date.minusDays(1), zone, "Removed on the web").copy(pinned = true)
        val tagged = memoOn("memos/tagged", date.minusDays(3), zone, "Tagged note")
            .copy(pinned = true, tags = listOf("archive"))
        val unpinned = tagged.copy(pinned = false)
        val replacement = memoOn("memos/replacement", date.minusDays(2), zone, "New first-page entry")
        val server = "https://memos.example.com"
        val user = Account("users/1", "Author")
        val previous = MemolumeState().withVerifiedConnection(
            server, user, MemoPage(listOf(newest, deleted, tagged), "old-page-2"), hasDraft = false,
        ).copy(destination = NavDestination.Tag("archive"))

        val refreshed = MemoFeedPagination.reloadTimelineWindow(
            previous.pagedTimelineMemos, MemoPage(listOf(newest, replacement), "fresh-page-2"),
        ) { cursor ->
            error("The first page already passed the old window; unexpected cursor: $cursor")
        }
        val requested = mutableListOf<String>()
        val retained = MemoFeedPagination.revalidateMissingTimelineMemos(previous.memos, refreshed) { name ->
            requested += name
            if (name == tagged.name) unpinned else null
        }
        val updated = previous.withVerifiedConnection(
            server, user, refreshed, hasDraft = false,
        ).withRetainedTimelineMemos(retained)

        assertEquals(listOf(deleted.name, tagged.name), requested)
        assertEquals(listOf(newest, replacement), updated.pagedTimelineMemos)
        assertEquals(listOf(unpinned), MemoFeedPagination.visibleMemos(updated, zone))
        assertEquals("fresh-page-2", MemoFeedPagination.activeNextPageToken(updated))

        val newestVersion = unpinned.copy(content = "Edited again on the web")
        val loadedMore = MemoFeedPagination.applyTimelinePage(
            updated, "fresh-page-2", MemoPage(listOf(newestVersion), "fresh-page-3"),
        )
        assertTrue(loadedMore.retainedTimelineMemoNames.isEmpty())
        assertEquals(listOf(newestVersion), MemoFeedPagination.visibleMemos(loadedMore, zone))
        assertEquals("fresh-page-3", MemoFeedPagination.activeNextPageToken(loadedMore))
    }

    @Test
    fun failedIndividualLookupDoesNotDiscardOtherVerifiedMemosOrAffectTheCursor() = runBlocking {
        val zone = ZoneId.of("UTC")
        val date = LocalDate.of(2026, 12, 7)
        val first = memoOn("memos/first", date, zone, "First page")
        val unavailable = memoOn("memos/unavailable", date.minusDays(1), zone, "Temporarily unavailable")
        val available = memoOn("memos/available", date.minusDays(2), zone, "Still available")
        val refreshed = MemoPage(listOf(first), "next-cursor")

        val retained = MemoFeedPagination.revalidateMissingTimelineMemos(
            listOf(first, unavailable, available), refreshed,
        ) { name ->
            when (name) {
                unavailable.name -> throw MemosException(Failure.ServerError, 500)
                available.name -> available
                else -> error("The refreshed page already contains $name")
            }
        }
        val state = MemolumeState().withVerifiedConnection(
            "https://memos.example.com", Account("users/1", "Author"), refreshed, hasDraft = false,
        ).withRetainedTimelineMemos(retained)

        assertEquals(listOf(first, available), state.memos)
        assertEquals("next-cursor", state.nextPageToken)
        val nextPage = MemoFeedPagination.applyTimelinePage(
            state, "next-cursor", MemoPage(listOf(unavailable), null),
        )
        assertEquals(listOf(first, unavailable, available), nextPage.memos)
        assertNull(nextPage.nextPageToken)
    }

    @Test
    fun updatingTokenRefreshesTheLatestPageOfAnExhaustedTimeline() = runBlocking {
        val zone = ZoneId.of("UTC")
        val date = LocalDate.of(2026, 12, 7)
        val original = memoOn("memos/original", date, zone, "Already loaded")
        val added = memoOn("memos/added", date.plusDays(1), zone, "Note added on the web")
        val server = "https://memos.example.com"
        val user = Account("users/1", "Author")
        val previous = MemolumeState().withVerifiedConnection(
            server, user, MemoPage(listOf(original), null), hasDraft = false,
        )

        val refreshed = MemoFeedPagination.reloadTimelineWindow(
            previous.memos, MemoPage(listOf(added, original), null),
        ) { cursor ->
            error("The validated page is complete; unexpected cursor: $cursor")
        }
        val updated = previous.withVerifiedConnection(server, user, refreshed, hasDraft = false)

        assertEquals(listOf(added, original), updated.memos)
        assertNull(updated.nextPageToken)
    }

    @Test
    fun reloadingStopsAtTheFirstPagePastADeletedBoundary() = runBlocking {
        val zone = ZoneId.of("UTC")
        val date = LocalDate.of(2026, 12, 7)
        val newest = memoOn("memos/newest", date, zone, "Latest note")
        val deleted = memoOn("memos/deleted", date.minusDays(1), zone, "Deleted on the web")
        val older = memoOn("memos/older", date.minusDays(2), zone, "Older note")

        val refreshed = MemoFeedPagination.reloadTimelineWindow(
            listOf(newest, deleted), MemoPage(listOf(newest), "next"),
        ) { cursor ->
            when (cursor) {
                "next" -> MemoPage(listOf(older), "remaining")
                else -> error("Reload must stop once it passes the old boundary")
            }
        }

        assertEquals(MemoPage(listOf(newest, older), "remaining"), refreshed)
    }

    @Test
    fun failedBackgroundPageKeepsVerifiedFirstPageAndItsRetryCursor() = runBlocking {
        val zone = ZoneId.of("UTC")
        val date = LocalDate.of(2026, 12, 7)
        val first = memoOn("memos/first", date, zone, "Verified first page")
        val older = memoOn("memos/older", date.minusDays(1), zone, "Previously loaded page")
        val server = "https://memos.example.com"
        val user = Account("users/1", "Author")
        val firstPage = MemoPage(listOf(first), "next")
        val connected = MemolumeState().withVerifiedConnection(server, user, firstPage, hasDraft = false)

        val refreshed = MemoFeedPagination.reloadTimelineWindow(listOf(first, older), firstPage) { cursor ->
            assertEquals("next", cursor)
            throw MemosException(Failure.ServerError, 500)
        }
        val afterRefresh = MemoFeedPagination.applyTimelinePage(connected, null, refreshed)
        assertEquals(connected, afterRefresh)

        val retried = MemoFeedPagination.applyTimelinePage(afterRefresh, "next", MemoPage(listOf(older), null))
        assertEquals(listOf(first, older), retried.memos)
        assertNull(retried.nextPageToken)
    }

    @Test
    fun changingAccountsStartsWithOnlyTheNewAccountsFirstPage() {
        val date = LocalDate.of(2026, 12, 7)
        val zone = ZoneId.of("UTC")
        val server = "https://memos.example.com"
        val oldMemo = memoOn("memos/old", date, zone, "Old account note")
        val newMemo = memoOn("memos/new", date, zone, "New account note")
        val connected = MemolumeState(themePreference = ThemePreference.DARK)
            .withVerifiedConnection(server, Account("users/1", "First"), MemoPage(listOf(oldMemo), "old-cursor"), false)
            .copy(destination = NavDestination.Tag("archive"), searchQuery = "old")

        val switched = connected.withVerifiedConnection(
            server, Account("users/2", "Second"), MemoPage(listOf(newMemo), "new-cursor"), hasDraft = true,
        )

        assertEquals(NavDestination.Timeline, switched.destination)
        assertEquals("", switched.searchQuery)
        assertEquals(listOf(newMemo), switched.memos)
        assertEquals("new-cursor", switched.nextPageToken)
        assertEquals(ThemePreference.DARK, switched.themePreference)
        assertTrue(switched.hasDraft)
    }

    @Test
    fun archivingAndRestoringMovesMemoBetweenFeedsAndInvalidatesOldOffsets() {
        val zone = ZoneId.systemDefault()
        val date = LocalDate.of(2026, 12, 7)
        val memo = memoOn("memos/move", date, zone, "Move this memo")
        val other = memoOn("memos/keep", date, zone, "Keep this memo")
        val initial = MemolumeState(
            memos = listOf(memo, other),
            dateMemos = listOf(memo, other),
            exploreMemos = listOf(memo),
            nextPageToken = "active-offset",
            archivedNextPageToken = "archive-offset",
            dateNextPageToken = "date-offset",
            selectedDate = date,
            viewingMemoName = memo.name,
        )

        val archivedMemo = memo.copy(archived = true)
        val archived = initial.moveMemoAfterArchiveChange(archivedMemo)
        assertEquals(listOf(other), archived.memos)
        assertEquals(listOf(other), archived.dateMemos)
        assertEquals(listOf(archivedMemo), archived.archivedMemos)
        assertTrue(archived.exploreMemos.isEmpty())
        assertNull(archived.viewingMemoName)
        assertNull(archived.nextPageToken)
        assertNull(archived.archivedNextPageToken)
        assertNull(archived.dateNextPageToken)

        val restored = archived.moveMemoAfterArchiveChange(memo.copy(pinned = true))
        assertTrue(restored.archivedMemos.isEmpty())
        assertEquals(listOf(memo.copy(pinned = true), other), restored.memos)
        assertEquals(restored.memos, restored.dateMemos)
    }

    @Test
    fun reenteringExploreAfterArchivingRefreshesNonEmptyCacheAndRestoresPagination() {
        val date = LocalDate.of(2026, 12, 7)
        val zone = ZoneId.systemDefault()
        val archivedMemo = memoOn("memos/public", date, zone, "Public memo").copy(visibility = MemoVisibility.PUBLIC)
        val remainingMemo = memoOn("memos/remaining", date, zone, "Remaining memo").copy(visibility = MemoVisibility.PUBLIC)
        val nextMemo = memoOn("memos/next", date, zone, "Next memo").copy(visibility = MemoVisibility.PUBLIC)
        val timeline = MemolumeState(
            memos = listOf(archivedMemo),
            exploreMemos = listOf(archivedMemo, remainingMemo),
            exploreNextPageToken = "old-offset",
        )
        assertFalse(timeline.shouldLoadExploreOnEntry)

        val reopened = timeline.moveMemoAfterArchiveChange(archivedMemo.copy(archived = true))
            .copy(destination = NavDestination.Explore)
        assertEquals(listOf(remainingMemo), reopened.exploreMemos)
        assertNull(MemoFeedPagination.activeNextPageToken(reopened))
        assertTrue(reopened.shouldLoadExploreOnEntry)

        val refreshed = MemoFeedPagination.applyExplorePage(reopened, null, MemoPage(listOf(remainingMemo), "new-offset"))
        assertFalse(refreshed.shouldLoadExploreOnEntry)
        assertEquals("new-offset", MemoFeedPagination.activeNextPageToken(refreshed))

        val paged = MemoFeedPagination.applyExplorePage(refreshed, "new-offset", MemoPage(listOf(nextMemo), null))
        assertEquals(listOf(remainingMemo, nextMemo), paged.exploreMemos)
        assertFalse(MemoFeedPagination.shouldShowLoadMore(paged))
    }

    @Test
    fun togglingSecondDuplicateUncheckedTaskOnlyModifiesSecondLine() {
        val original = """
            购物清单
            - [ ] 买牛奶
            - [ ] 买牛奶
            - [x] 买牛奶
        """.trimIndent()

        val entries = parseChecklistEntries(original)
        assertEquals(3, entries.size)
        assertEquals(1, entries[0].lineIndex)
        assertEquals(2, entries[1].lineIndex)
        assertEquals(3, entries[2].lineIndex)

        val updated = toggleChecklistLineAt(original, entries[1].lineIndex)
        assertEquals(
            """
                购物清单
                - [ ] 买牛奶
                - [x] 买牛奶
                - [x] 买牛奶
            """.trimIndent(),
            updated,
        )
    }

    @Test
    fun togglingDuplicateTaskAfterInlineImageUsesExactBaseLineIndex() {
        val fullContent = """
            ![photo](/file/attachments/abc-123)

            - [ ] 复查接口
            - [ ] 复查接口
        """.trimIndent()
        val imageRegex = Regex("""!\[(?:\\.|[^]])*]\(/file/(attachments/[A-Za-z0-9-]+)\)""")
        val stripped = fullContent.replace(imageRegex, "")
        val leading = stripped.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }
        val baseLine = countLinesBefore(stripped, leading)

        val entries = parseChecklistEntries(stripped.trim(), baseLineIndex = baseLine)
        assertEquals(2, entries.size)
        assertEquals(2, entries[0].lineIndex)
        assertEquals(3, entries[1].lineIndex)

        val updated = toggleChecklistLineAt(fullContent, entries[1].lineIndex)
        assertNotNull(updated)
        assertEquals(
            """
                ![photo](/file/attachments/abc-123)

                - [ ] 复查接口
                - [x] 复查接口
            """.trimIndent(),
            updated,
        )
    }

    @Test
    fun uncheckedTaskWithCheckedMarkerInBodyTogglesLeadingCheckbox() {
        val uncheckedWithBodyMarker = "- [ ] 文档里写着 [x]"
        assertEquals("- [x] 文档里写着 [x]", toggleChecklistLineAt(uncheckedWithBodyMarker, 0))

        val checkedWithBodyMarker = "- [x] 文档里写着 [ ]"
        assertEquals("- [ ] 文档里写着 [ ]", toggleChecklistLineAt(checkedWithBodyMarker, 0))
    }

    @Test
    fun rapidlySelectingTwoDatesUnderDelayedResponseCancelsFirstAndDisplaysSecond() = runBlocking {
        val zone = ZoneId.of("UTC")
        val day1 = LocalDate.of(2026, 12, 1)
        val day2 = LocalDate.of(2026, 12, 2)
        val day1Memo = memoOn("memos/d1", day1, zone, "Day 1 memo")
        val day2Memo = memoOn("memos/d2", day2, zone, "Day 2 memo")

        val day1Gate = CompletableDeferred<Unit>()
        val day1Started = CompletableDeferred<Unit>()
        var day1Cancelled = false
        var state = MemolumeState(memos = emptyList())

        val coordinator = DateSelectionCoordinator(
            scope = this,
            readState = { state },
            writeState = { state = it },
            loadDate = { date, snapshot ->
                when (date) {
                    day1 -> {
                        day1Started.complete(Unit)
                        try {
                            day1Gate.await()
                            DateLoadOutcome(snapshot.memos, snapshot.nextPageToken, listOf(day1Memo), null, true)
                        } catch (error: kotlinx.coroutines.CancellationException) {
                            day1Cancelled = true
                            throw error
                        }
                    }
                    day2 -> DateLoadOutcome(snapshot.memos, snapshot.nextPageToken, listOf(day2Memo), null, true)
                    else -> null
                }
            },
        )

        coordinator.select(day1)
        day1Started.await()
        assertEquals(day1, state.selectedDate)
        assertEquals(Operation.LoadDate, state.operation)

        // Rapidly switch to day 2 before day 1 completes
        coordinator.select(day2)
        day1Gate.complete(Unit)
        yield()
        yield()

        assertTrue(day1Cancelled)
        assertEquals(day2, state.selectedDate)
        assertNull(state.operation)
        assertNull(state.failure)
        assertEquals(listOf(day2Memo), MemoFeedPagination.visibleMemos(state, zone))
    }

    @Test
    fun dateFilterLoadsPage2WhenTargetDateMemoIsOnlyOnPage2() = runBlocking {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 12, 7)
        val targetDate = LocalDate.of(2026, 12, 2)

        val page1Memo = memoOn("memos/p1", today, zone, "Page 1 today note")
        val page2Memo = memoOn("memos/p2", targetDate, zone, "Page 2 target note")
        val fetchedCursors = mutableListOf<String>()

        val outcome = MemoFeedPagination.loadDateWithFallback(
            date = targetDate,
            zone = zone,
            initialTimelineMemos = listOf(page1Memo),
            initialTimelineNextToken = "page-2",
            fetchDatePage = { throw MemosException(Failure.UnsupportedServer, 400) },
            fetchTimelinePage = { cursor ->
                fetchedCursors += cursor
                assertEquals("page-2", cursor)
                MemoPage(listOf(page2Memo), nextPageToken = "page-3")
            },
        )

        assertEquals(listOf("page-2"), fetchedCursors)
        assertFalse(outcome.usedServerQuery)
        assertEquals("page-3", outcome.timelineNextToken)
        assertEquals(listOf(page2Memo), outcome.dateMemos)

        val state = MemolumeState(
            memos = outcome.timelineMemos,
            nextPageToken = outcome.timelineNextToken,
            dateMemos = outcome.dateMemos,
            dateNextPageToken = outcome.dateNextToken,
            dateFilterUsesServerQuery = outcome.usedServerQuery,
            selectedDate = targetDate,
        )
        assertEquals(listOf(page2Memo), MemoFeedPagination.visibleMemos(state, zone))
        assertTrue(MemoFeedPagination.shouldShowLoadMore(state))
    }

    @Test
    fun serverDateQueryPreservesPaginationTokenWhileDateSelected() = runBlocking {
        val zone = ZoneId.of("UTC")
        val targetDate = LocalDate.of(2026, 12, 2)
        val today = LocalDate.of(2026, 12, 7)
        val page1Today = memoOn("memos/p1", today, zone, "Today")
        val dateResult = memoOn("memos/d1", targetDate, zone, "From page 2 on server")

        val outcome = MemoFeedPagination.loadDateWithFallback(
            date = targetDate,
            zone = zone,
            initialTimelineMemos = listOf(page1Today),
            initialTimelineNextToken = "timeline-2",
            fetchDatePage = { MemoPage(listOf(dateResult), nextPageToken = "date-2") },
            fetchTimelinePage = { error("Should not scan timeline pages when server date filter succeeds") },
        )

        assertTrue(outcome.usedServerQuery)
        assertEquals("date-2", outcome.dateNextToken)

        val state = MemolumeState(
            memos = outcome.timelineMemos,
            nextPageToken = outcome.timelineNextToken,
            dateMemos = outcome.dateMemos,
            dateNextPageToken = outcome.dateNextToken,
            dateFilterUsesServerQuery = outcome.usedServerQuery,
            selectedDate = targetDate,
        )
        assertEquals("date-2", MemoFeedPagination.activeNextPageToken(state))
        assertTrue(MemoFeedPagination.shouldShowLoadMore(state))
        assertEquals(listOf(dateResult), MemoFeedPagination.visibleMemos(state, zone))
    }

    @Test
    fun concurrentTimelineLoadMoreFinishingBeforeServerDateQueryPreservesLoadedPageAndToken() = runBlocking {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 12, 7)
        val targetDate = LocalDate.of(2026, 12, 2)
        val page1Memo = memoOn("memos/p1", today, zone, "Page 1")
        val page2Memo = memoOn("memos/p2", today.minusDays(1), zone, "Page 2")
        val dateMemo = memoOn("memos/d1", targetDate, zone, "Target date")

        var state = MemolumeState(
            memos = listOf(page1Memo),
            nextPageToken = "page-2",
        )
        val dateQueryStarted = CompletableDeferred<Unit>()
        val dateQueryGate = CompletableDeferred<Unit>()

        val coordinator = DateSelectionCoordinator(
            scope = this,
            readState = { state },
            writeState = { state = it },
            loadDate = { date, snapshot ->
                MemoFeedPagination.loadDateWithFallback(
                    date = date,
                    zone = zone,
                    initialTimelineMemos = snapshot.memos,
                    initialTimelineNextToken = snapshot.nextPageToken,
                    fetchDatePage = {
                        dateQueryStarted.complete(Unit)
                        dateQueryGate.await()
                        MemoPage(listOf(dateMemo), nextPageToken = "date-2")
                    },
                    fetchTimelinePage = { error("Fallback should not run when server query succeeds") },
                )
            },
        )

        coordinator.select(targetDate)
        dateQueryStarted.await()

        // Concurrent timeline "Load more" finishes before the slower server date query completes.
        state = state.copy(
            memos = (state.memos + page2Memo).distinctBy(Memo::name),
            nextPageToken = "page-3",
        )

        dateQueryGate.complete(Unit)
        yield()
        yield()

        assertTrue(state.dateFilterUsesServerQuery)
        assertEquals(listOf(dateMemo), state.dateMemos)
        assertEquals("date-2", state.dateNextPageToken)
        assertEquals(listOf(page1Memo, page2Memo), state.memos)
        assertEquals("page-3", state.nextPageToken)

        // Deselecting the date restores the full timeline including the concurrently loaded page.
        coordinator.select(null)
        assertEquals(listOf(page1Memo, page2Memo), MemoFeedPagination.visibleMemos(state, zone))
        assertEquals("page-3", MemoFeedPagination.activeNextPageToken(state))
    }

    @Test
    fun concurrentTimelineLoadMoreFinishingBeforeFallbackDateQueryMergesWithoutDroppingPages() = runBlocking {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 12, 7)
        val targetDate = LocalDate.of(2026, 12, 2)
        val page1Memo = memoOn("memos/p1", today, zone, "Page 1")
        val page2Memo = memoOn("memos/p2", targetDate, zone, "Page 2 target")
        val page3Memo = memoOn("memos/p3", targetDate.minusDays(1), zone, "Page 3 older")

        var state = MemolumeState(
            memos = listOf(page1Memo),
            nextPageToken = "page-2",
        )
        val fallbackStarted = CompletableDeferred<Unit>()
        val fallbackGate = CompletableDeferred<Unit>()

        val coordinator = DateSelectionCoordinator(
            scope = this,
            readState = { state },
            writeState = { state = it },
            loadDate = { date, snapshot ->
                MemoFeedPagination.loadDateWithFallback(
                    date = date,
                    zone = zone,
                    initialTimelineMemos = snapshot.memos,
                    initialTimelineNextToken = snapshot.nextPageToken,
                    fetchDatePage = { throw MemosException(Failure.UnsupportedServer, 400) },
                    fetchTimelinePage = { cursor ->
                        assertEquals("page-2", cursor)
                        fallbackStarted.complete(Unit)
                        fallbackGate.await()
                        MemoPage(listOf(page2Memo), nextPageToken = "page-3")
                    },
                )
            },
        )

        coordinator.select(targetDate)
        fallbackStarted.await()

        // Concurrent timeline pagination advances past page 2 and page 3 before fallback returns.
        state = state.copy(
            memos = listOf(page1Memo, page2Memo, page3Memo),
            nextPageToken = "page-4",
        )

        fallbackGate.complete(Unit)
        yield()
        yield()

        assertFalse(state.dateFilterUsesServerQuery)
        assertEquals(listOf(page1Memo, page2Memo, page3Memo), state.memos)
        assertEquals("page-4", state.nextPageToken)
        assertEquals(listOf(page2Memo), state.dateMemos)
    }

    @Test
    fun fallbackDateQueryFinishingBeforeLateTimelinePaginationDoesNotRegressCursor() = runBlocking {
        val zone = ZoneId.of("UTC")
        val day = LocalDate.of(2026, 12, 7)
        val targetDate = LocalDate.of(2026, 12, 2)
        val page1Memo = memoOn("memos/p1", day, zone, "Page 1")
        val page2Memo = memoOn("memos/p2", day.minusDays(1), zone, "Page 2")
        val page3Memo = memoOn("memos/p3", day.minusDays(2), zone, "Page 3")
        val page4Memo = memoOn("memos/p4", targetDate, zone, "Page 4 target")

        var state = MemolumeState(
            memos = listOf(page1Memo),
            nextPageToken = "page-2",
        )

        val loadMoreStarted = CompletableDeferred<Unit>()
        val loadMoreGate = CompletableDeferred<Unit>()

        // 1. User taps "Load more" starting at cursor "page-2" (slow network response).
        val loadMoreJob = launch {
            val requestedCursor = state.nextPageToken
            loadMoreStarted.complete(Unit)
            loadMoreGate.await()
            val latePage = MemoPage(listOf(page2Memo), nextPageToken = "page-3")
            state = MemoFeedPagination.applyTimelinePage(
                current = state,
                requestedCursor = requestedCursor,
                page = latePage,
            )
        }
        loadMoreStarted.await()

        // 2. User selects targetDate; fallback scans pages 2..4 and finishes BEFORE loadMore returns.
        val coordinator = DateSelectionCoordinator(
            scope = this,
            readState = { state },
            writeState = { state = it },
            loadDate = { date, snapshot ->
                MemoFeedPagination.loadDateWithFallback(
                    date = date,
                    zone = zone,
                    initialTimelineMemos = snapshot.memos,
                    initialTimelineNextToken = snapshot.nextPageToken,
                    fetchDatePage = { throw MemosException(Failure.UnsupportedServer, 400) },
                    fetchTimelinePage = { cursor ->
                        when (cursor) {
                            "page-2" -> MemoPage(listOf(page2Memo), nextPageToken = "page-3")
                            "page-3" -> MemoPage(listOf(page3Memo), nextPageToken = "page-4")
                            "page-4" -> MemoPage(listOf(page4Memo), nextPageToken = "page-5")
                            else -> error("Unexpected cursor: $cursor")
                        }
                    },
                )
            },
        )
        coordinator.select(targetDate)
        yield()
        yield()

        assertEquals("page-5", state.nextPageToken)
        assertEquals(listOf(page1Memo, page2Memo, page3Memo, page4Memo), state.memos)

        // 3. Now the stale page-2 response from step 1 finishes; cursor must NOT regress to "page-3".
        loadMoreGate.complete(Unit)
        loadMoreJob.join()

        assertEquals("page-5", state.nextPageToken)
        assertEquals(listOf(page1Memo, page2Memo, page3Memo, page4Memo), state.memos)
        assertEquals(listOf(page4Memo), state.dateMemos)
    }

    @Test
    fun fallbackDateQueryReachingEndBeforeLateTimelinePaginationDoesNotRestoreLoadMore() = runBlocking {
        val zone = ZoneId.of("UTC")
        val day = LocalDate.of(2026, 12, 7)
        val targetDate = LocalDate.of(2026, 12, 2)
        val page1Memo = memoOn("memos/p1", day, zone, "Page 1")
        val page2Memo = memoOn("memos/p2", day.minusDays(1), zone, "Page 2")
        val page3Memo = memoOn("memos/p3", targetDate, zone, "Page 3 final target")

        var state = MemolumeState(
            memos = listOf(page1Memo),
            nextPageToken = "page-2",
        )

        val loadMoreStarted = CompletableDeferred<Unit>()
        val loadMoreGate = CompletableDeferred<Unit>()

        val loadMoreJob = launch {
            val requestedCursor = state.nextPageToken
            loadMoreStarted.complete(Unit)
            loadMoreGate.await()
            val latePage = MemoPage(listOf(page2Memo), nextPageToken = "page-3")
            state = MemoFeedPagination.applyTimelinePage(
                current = state,
                requestedCursor = requestedCursor,
                page = latePage,
            )
        }
        loadMoreStarted.await()

        val coordinator = DateSelectionCoordinator(
            scope = this,
            readState = { state },
            writeState = { state = it },
            loadDate = { date, snapshot ->
                MemoFeedPagination.loadDateWithFallback(
                    date = date,
                    zone = zone,
                    initialTimelineMemos = snapshot.memos,
                    initialTimelineNextToken = snapshot.nextPageToken,
                    fetchDatePage = { throw MemosException(Failure.UnsupportedServer, 400) },
                    fetchTimelinePage = { cursor ->
                        when (cursor) {
                            "page-2" -> MemoPage(listOf(page2Memo), nextPageToken = "page-3")
                            "page-3" -> MemoPage(listOf(page3Memo), nextPageToken = null)
                            else -> error("Unexpected cursor: $cursor")
                        }
                    },
                )
            },
        )
        coordinator.select(targetDate)
        yield()
        yield()

        assertNull(state.nextPageToken)
        assertFalse(MemoFeedPagination.shouldShowLoadMore(state))

        // Late page-2 completion must keep nextPageToken == null so "Load more" stays hidden.
        loadMoreGate.complete(Unit)
        loadMoreJob.join()

        assertNull(state.nextPageToken)
        assertFalse(MemoFeedPagination.shouldShowLoadMore(state))
        assertEquals(listOf(page1Memo, page2Memo, page3Memo), state.memos)
    }

    private fun memoOn(name: String, date: LocalDate, zone: ZoneId, content: String) = Memo(
        name = name,
        content = content,
        createdAt = date.atTime(10, 0).atZone(zone).toInstant(),
        visibility = MemoVisibility.PRIVATE,
        attachments = emptyList(),
        location = null,
        linkedMemos = emptyList(),
    )
}
