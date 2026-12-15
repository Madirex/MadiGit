package com.jetpackduba.gitnuro.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ClosedTabHistoryTest {
    @Test
    fun returnsRepositoriesInReverseOrderAndKeepsPosition() {
        val history = ClosedTabHistory()
        history.record("one", 3)
        history.record("two", 1)
        history.record(null, 0)
        assertEquals(ClosedTabHistory.Entry("two", 1), history.pop())
        assertEquals(ClosedTabHistory.Entry("one", 3), history.pop())
        assertNull(history.pop())
    }

    @Test
    fun keepsOnlyFiftyMostRecentEntries() {
        val history = ClosedTabHistory()
        repeat(51) { history.record("repo$it", it) }
        repeat(50) { assertEquals(50 - it, history.pop()?.index) }
        assertNull(history.pop())
    }
}
