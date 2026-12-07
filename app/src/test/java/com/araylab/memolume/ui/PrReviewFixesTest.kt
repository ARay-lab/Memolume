package com.araylab.memolume.ui

import com.araylab.memolume.data.Failure
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemoPage
import com.araylab.memolume.data.MemoVisibility
import com.araylab.memolume.data.MemosException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PrReviewFixesTest {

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
