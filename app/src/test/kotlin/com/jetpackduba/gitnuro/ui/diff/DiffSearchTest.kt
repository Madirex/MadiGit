package com.jetpackduba.gitnuro.ui.diff

import com.jetpackduba.gitnuro.domain.models.*
import org.eclipse.jgit.diff.DiffEntry
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class DiffSearchTest {
    private val entry = object : DiffEntry() {}
    private val context = Line("\tTest test\r\n", 0, 0, LineType.CONTEXT)
    private val old = Line("test old", 1, 1, LineType.REMOVED)
    private val new = Line("test new", 1, 1, LineType.ADDED)

    @Test
    fun unifiedIncludesHeadersInScrollOffsets() {
        val diff = DiffResult.Text(entry, listOf(Hunk("", listOf(context)), Hunk("", listOf(old, new))))
        val hits = findInDiff(diff, "TEST")
        assertEquals(listOf(1, 1, 3, 4), hits.map { it.row })
        assertEquals(listOf(4, 9, 0, 0), hits.map { it.start })
        assertTrue(findInDiff(diff, "").isEmpty())
        assertTrue(findInDiff(diff, "absent").isEmpty())
    }

    @Test
    fun splitCountsSharedContextOnceAndSearchesBothSides() {
        val hunk = SplitHunk(Hunk("", listOf(context, old, new)), listOf(context to context, old to new, null to new))
        val hits = findInDiff(DiffResult.TextSplit(entry, listOf(hunk)), "test")
        assertEquals(listOf(1, 1, 2, 2, 3), hits.map { it.row })
        assertEquals(listOf(context, context, old, new, new), hits.map { it.line })
    }
}
