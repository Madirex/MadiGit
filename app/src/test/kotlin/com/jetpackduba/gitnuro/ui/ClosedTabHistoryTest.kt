package com.jetpackduba.gitnuro.ui

import com.jetpackduba.gitnuro.ui.components.RepositoryTabs
import com.jetpackduba.gitnuro.ui.components.TabGroup
import com.jetpackduba.gitnuro.ui.components.TabLayout
import com.jetpackduba.gitnuro.ui.components.TabLayoutState
import com.jetpackduba.gitnuro.ui.components.tabId
import org.junit.jupiter.api.io.TempDir
import java.io.File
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
        assertEquals(ClosedTabHistory.Repository("two", 1), history.pop())
        assertEquals(ClosedTabHistory.Repository("one", 3), history.pop())
        assertNull(history.pop())
    }

    @Test
    fun keepsOnlyFiftyMostRecentEntries() {
        val history = ClosedTabHistory()
        repeat(51) { history.record("repo$it", it) }
        repeat(50) { assertEquals(50 - it, (history.pop() as ClosedTabHistory.Repository).index) }
        assertNull(history.pop())
    }

    @Test
    fun groupIsOneEntryBetweenRepositoryClosures() {
        val history = ClosedTabHistory()
        val layout = TabLayout().addGroup("g", TabGroup("Group")).assign(setOf("new:1", "new:2"), "g")
        val group = ClosedGroup.capture(layout, "g", listOf("new:1", "new:2"), "new:2", emptyMap())
        history.record("before", 0)
        history.record(ClosedTabHistory.Group(group))
        history.record("after", 2)
        assertEquals(ClosedTabHistory.Repository("after", 2), history.pop())
        val snapshot = (history.pop() as ClosedTabHistory.Group).snapshot
        val result = snapshot.restore(layout.deleteGroup("g").layout, emptyMap<String, Any>(),
            create = { Any() }, blankId = { tabId(null, it, emptySet()) })
        assertEquals(2, result.tabs.size)
        assertEquals(result.tabs.last(), result.selected)
        assertEquals(2, result.layout.styles.size)
        assertEquals(ClosedTabHistory.Repository("before", 0), history.pop())
        assertNull(history.pop())
    }

    @Test
    fun mixedGroupRestoresOrderSelectionAndAppearanceWithoutDuplicatingRepositories() {
        val ids = listOf("repo:a", "repo:other", "new:1", "repo:b")
        val layout = TabLayout().createGroup(setOf("repo:other"), "Other")
            .createGroup(setOf("repo:a", "new:1", "repo:b"), TabGroup("Work", image = "custom", color = 0x123456))
            .customize("repo:a", "Project", "", "image", true)
            .customize("new:1", "Scratch", "🌱")
        val key = layout.style("repo:a").group!!
        val snapshot = ClosedGroup.capture(layout, key, ids, "new:1", mapOf("repo:a" to "a", "repo:b" to "b"))
        val deleted = layout.deleteGroup(key).layout.customize("repo:other", "Later edit", "")
        val open = linkedMapOf("repo:a" to "A", "repo:other" to "Other", "repo:b" to "B", "repo:c" to "C")
        val restored = snapshot.restore(deleted, open, create = { assertNull(it); "Blank" }, blankId = { "new:2" })
        assertEquals(listOf("A", "Other", "Blank", "B", "C"), restored.tabs)
        assertEquals("Blank", restored.selected)
        assertEquals(layout.groups, restored.layout.groups)
        assertEquals(layout.style("repo:a"), restored.layout.style("repo:a"))
        assertEquals(layout.style("new:1"), restored.layout.style("new:2"))
        assertEquals("Later edit", restored.layout.style("repo:other").name)
    }

    @Test
    fun restoredGroupSurvivesReloadAndUpdatesRepositoryMetadata(@TempDir dir: File) {
        val root = dir.resolve("project")
        root.resolve(".git").mkdirs()
        root.resolve(".git/HEAD").writeText("ref: refs/heads/main")
        val id = "repo:" + root.absolutePath
        val prefs = dir.resolve("tabs.properties")
        val layout = TabLayout().createGroup(setOf(id), TabGroup("Project", icon = "★"))
        layout.save(prefs)
        val state = TabLayoutState(RepositoryTabs(prefs))
        val key = layout.groups.keys.single()
        val snapshot = ClosedGroup.capture(state.saved, key, listOf(id), id, mapOf(id to root.absolutePath))
        state.applyLayout(layout.deleteGroup(key).layout)
        val result = snapshot.restore(state.saved, emptyMap<String, String>(),
            create = { checkNotNull(it) }, blankId = { error("Unexpected blank tab") })
        state.applyLayout(result.layout)
        assertEquals(root.absolutePath, result.selected)
        assertEquals(false, state.saveFailed)
        assertEquals(layout.groups, RepositoryTabs(prefs).load().groups)
        assertEquals(key, RepositoryTabs(prefs).restore(TabLayout(), id, root).style(id).group)
    }
}
