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
