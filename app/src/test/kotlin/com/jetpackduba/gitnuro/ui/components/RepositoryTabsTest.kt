package com.jetpackduba.gitnuro.ui.components

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files

class RepositoryTabsTest {
    private fun repo(root: File, url: String? = null): File {
        val dir = root.resolve(".git")
        dir.mkdirs()
        dir.resolve("HEAD").writeText("ref: refs/heads/main")
        if (url != null) dir.resolve("config").writeText("[remote \"origin\"]\n url = $url\n")
        return root
    }

    @Test
    fun deletingOnlyBlankTabsLeavesOtherGroupsAndNoUngroupedHeader() {
        val layout = TabLayout().createGroup(setOf("repo:other"), "Keep")
            .createGroup(setOf("new:1", "new:2"), "Remove")
            .customize("new:1", "Placeholder", "")
        val keep = layout.style("repo:other").group!!
        val deletion = layout.deleteGroup(layout.style("new:1").group!!)
        assertEquals(setOf("new:1", "new:2"), deletion.emptyTabs)
        assertEquals(setOf("repo:other"), deletion.layout.styles.keys)
        assertEquals(listOf(keep), deletion.layout.headers(listOf("repo:other")))
    }

    @Test
    fun deletingLastBlankGroupDoesNotPutWelcomePageInUngrouped() {
        val layout = TabLayout().createGroup(setOf("new:1"), "Remove")
        val deletion = layout.deleteGroup(layout.groups.keys.single())
        assertEquals(setOf("new:1"), deletion.emptyTabs)
        assertTrue(deletion.layout.groups.isEmpty())
        assertTrue(deletion.layout.headers(listOf("new:welcome")).isEmpty())
        assertEquals(listOf(UNGROUPED), deletion.layout.headers(listOf("repo:opened")))
    }

    @Test
    fun deleteGroupPreservesTabsAndClearsSavedMembership(@TempDir dir: File) {
        val roots = listOf("first", "second", "other").map { repo(dir.resolve(it)) }
        val ids = roots.map { "repo:" + it.absolutePath }
        val prefs = dir.resolve("tabs.properties")
        val store = RepositoryTabs(prefs)
        val grouped = TabLayout().customize(ids.first(), "Custom", "", "image", true)
            .createGroup(ids.take(2).toSet() + "new:1", "Remove")
            .createGroup(setOf(ids.last()), "Keep")
        grouped.save(prefs)
        store.load()
        assertTrue(store.save(TabLayout(), grouped, ids.toSet()))
        val key = grouped.style(ids.first()).group!!
        val (result, closed) = grouped.deleteGroup(key)
        assertEquals(setOf("new:1"), closed)
        assertFalse(key in result.groups)
        assertEquals(ids.take(2), result.members(ids, null))
        assertEquals(grouped.style(ids.last()), result.style(ids.last()))
        assertTrue(store.save(grouped, result))
        val reopened = RepositoryTabs(prefs).load()
        assertFalse(key in reopened.groups)
        assertEquals(grouped.style(ids.first()).copy(group = null), reopened.style(ids.first()))
        roots.take(2).forEachIndexed { index, root ->
            val restored = RepositoryTabs(prefs).restore(TabLayout(), ids[index], root)
            assertNull(restored.style(ids[index]).group)
        }
    }

    @Test
    fun keepsNewTabInGroupUntilRepositoryOpens() {
        val layout = TabLayout().createGroup(setOf("old"), "Work")
        val key = layout.groups.keys.single()
        val pending = layout.inherit("new:1", null, key)
        assertEquals(key, pending.style("new:1").group)
        val opened = pending.inherit("repo:new", "new:1", key)
        assertEquals(key, opened.style("repo:new").group)
        assertFalse("new:1" in opened.styles)
        assertEquals(key, opened.inherit("second", null, key).style("second").group)
        val other = opened.createGroup(setOf("repo:new"), "Other")
        assertNotEquals(key, other.inherit("repo:new", null, key).style("repo:new").group)
    }

    @Test
    fun restoresMovedFolderOnNewComputer(@TempDir dir: File) {
        val old = repo(dir.resolve("old"))
        val id = "repo:" + old.absolutePath
        val prefs = dir.resolve("prefs")
        val original = TabLayout().customize(id, "Health", "", "thumbnail")
            .createGroup(setOf(id), TabGroup("Personal", icon = "🥕", color = 0x112233))
        original.save(prefs)
        val store = RepositoryTabs(prefs)
        val migrated = store.load()
        assertTrue(store.save(original, migrated, setOf(id)))
        val moved = Files.move(old.toPath(), dir.resolve("other").toPath()).toFile()
        val copy = moved.resolve(".git/madigit-tab.properties")
        assertFalse(copy.readText().contains("repo:"))
        val second = RepositoryTabs(dir.resolve("other-prefs"))
        val restored = second.restore(TabLayout(), "new-path", moved)
        assertEquals(original.style(id), restored.style("new-path"))
        assertEquals(original.groups, restored.groups)
        val reset = restored.assign(setOf("new-path"), null).customize("new-path", "", "")
        assertTrue(second.save(restored, reset))
        assertEquals(TabStyle(), second.restore(TabLayout(), "third", moved).style("third"))
    }

    @Test
    fun duplicateTabCannotOverwritePortableIcon(@TempDir dir: File) {
        val root = repo(dir.resolve("salud"))
        val store = RepositoryTabs(dir.resolve("central"))
        val initial = store.restore(TabLayout(), "primary", root).customize("primary", "", "🥕")
        val duplicate = store.restore(initial, "duplicate", root)
        assertTrue(store.save(TabLayout(), duplicate, setOf("primary", "duplicate")))
        val copy = RepositoryTabs(dir.resolve("other")).restore(TabLayout(), "new-path", root)
        assertEquals("🥕", copy.style("new-path").icon)
    }

    @Test
    fun recognizesFreshCloneWithoutStoringCredentials(@TempDir dir: File) {
        val original = repo(dir.resolve("one"), "https://alice:secret@example.com/user/project.git")
        val prefs = dir.resolve("central")
        val store = RepositoryTabs(prefs)
        val layout = store.restore(TabLayout(), "a", original).customize("a", "Project", "⭐")
        assertTrue(store.save(TabLayout(), layout))
        assertFalse(prefs.readText().contains("secret"))
        val clone = repo(dir.resolve("two"), "git@example.com:user/project.git")
        val restored = store.restore(store.load(), "b", clone)
        assertEquals(layout.style("a"), restored.style("b"))
        val unrelated = repo(dir.resolve("other/two"), "https://example.com/other/project.git")
        assertEquals(TabStyle(), store.restore(restored, "c", unrelated).style("c"))
    }
}
