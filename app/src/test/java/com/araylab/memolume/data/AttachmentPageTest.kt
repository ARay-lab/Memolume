package com.araylab.memolume.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AttachmentPageTest {
    private val first = MemoAttachment("attachments/first", "first.png", "image/png")
    private val second = MemoAttachment("attachments/second", "second.ogg", "audio/ogg")

    @Test
    fun appendKeepsOrderAndDeduplicatesOverlappingPages() {
        val initial = AttachmentPage(listOf(first), "page-2")
        val appended = initial.append(AttachmentPage(listOf(first, second), "page-3"))

        assertEquals(listOf(first, second), appended.attachments)
        assertEquals("page-3", appended.nextPageToken)
    }

    @Test
    fun appendStopsAtTheLastPageOrARepeatedCursor() {
        val initial = AttachmentPage(listOf(first), "page-2")

        for (responseCursor in listOf(null, "page-2")) {
            val appended = initial.append(AttachmentPage(listOf(second), responseCursor))
            assertEquals(listOf(first, second), appended.attachments)
            assertNull(appended.nextPageToken)
        }
    }
}
