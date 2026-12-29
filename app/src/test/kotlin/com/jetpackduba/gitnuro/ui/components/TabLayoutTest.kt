package com.jetpackduba.gitnuro.ui.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class TabLayoutTest {
    private val tabs = listOf("salud", "coding", "fitness")

    @Test
    fun showsOnlyMembersOfActiveGroup() {
        val layout = TabLayout().createGroup(setOf("salud", "fitness"), "Personal")
        val key = layout.groups.keys.single()
        assertEquals(listOf(key), layout.activeGroups(tabs))
        assertEquals(listOf("salud", "fitness"), layout.members(tabs, key))
        assertEquals(listOf("coding"), layout.members(tabs, null))
        assertEquals(tabs, layout.ungroup(key).members(tabs, null))
    }

    @Test
    fun reordersHeadersIndependentlyAndRestoresAppearance(@TempDir dir: File) {
        val layout = TabLayout()
            .createGroup(setOf("salud", "fitness"), TabGroup("Health", icon = "🥕", color = 0x008844))
            .createGroup(setOf("coding"), TabGroup("Dev", image = "custom"))
        val (health, dev) = layout.activeGroups(tabs)
        val moved = layout.moveGroup(tabs, dev, health)
        assertEquals(listOf(dev, health), moved.headers(tabs))
        val withLoose = tabs + "loose"
        assertEquals(listOf(dev, UNGROUPED, health), moved.moveGroup(withLoose, dev, UNGROUPED).headers(withLoose))
        val file = File(dir, "tabs.properties")
        moved.save(file)
        val restored = TabLayout.load(file)
        assertEquals(listOf(dev, health), restored.headers(tabs))
        assertEquals(listOf(dev, health), restored.activeGroups(tabs))
        assertEquals(listOf("salud", "fitness"), restored.members(tabs, health))
        assertEquals("🥕 Health", restored.groups.getValue(health).label)
        assertEquals(0x008844, restored.groups.getValue(health).color)
        assertEquals("custom", restored.groups.getValue(dev).image)
        assertEquals(listOf(health, dev), restored.moveGroup(tabs, dev, health).activeGroups(tabs))
    }

    @Test
    fun tabOptionsPersistIndependently(@TempDir dir: File) {
        val file = dir.resolve("options.properties")
        val defaults = TabPreferences(file)
        assertEquals(true, defaults.groups)
        assertEquals(true, defaults.pending)
        defaults.update(groups = false)
        val flat = TabPreferences(file)
        assertEquals(false, flat.groups)
        assertEquals(true, flat.pending)
        flat.update(pending = false)
        val hidden = TabPreferences(file)
        assertEquals(false, hidden.groups)
        assertEquals(false, hidden.pending)
        hidden.update(groups = true)
        assertEquals(true, TabPreferences(file).groups)
        assertEquals(false, TabPreferences(file).pending)
    }

    @Test
    fun newGroupReceivesOnlyItsBlankTabAndKeepsTheOriginalRepositoryInPlace() {
        val before = TabLayout().createGroup(setOf("repo:original"), "Original")
        val created = before.addGroup("second", TabGroup("Second"))
        assertEquals(before.styles, created.styles)
        val opened = created.inherit("new:1", null, "second")
        assertEquals(before.style("repo:original"), opened.style("repo:original"))
        assertEquals(listOf("new:1"), opened.members(listOf("repo:original", "new:1"), "second"))
        assertEquals(before.headers(listOf("repo:original")) + "second", opened.headers(listOf("repo:original", "new:1")))
        val imported = opened.inherit("repo:another", "new:1", null)
        assertEquals("second", imported.style("repo:another").group)
    }

    @Test
    fun hidesUngroupedOnlyWhenEmpty() {
        val layout = TabLayout().createGroup(tabs.toSet(), "All")
        val key = layout.groups.keys.single()
        assertEquals(listOf(key), layout.headers(tabs))
        assertEquals(listOf(UNGROUPED, key), layout.assign(setOf("coding"), null).headers(tabs))
        assertEquals(listOf(UNGROUPED), layout.ungroup(key).headers(tabs))
        assertEquals(emptyList<String>(), layout.headers(emptyList()))
    }

    @Test
    fun loadsLegacyGroup(@TempDir dir: File) {
        val file = File(dir, "tabs.properties")
        file.writeText("name.salud=\nmember.salud=g\ngroup.g=Health\ncollapsed.g=true\n")
        val layout = TabLayout.load(file)
        assertEquals(TabGroup("Health"), layout.groups["g"])
        assertEquals(listOf("salud"), layout.members(tabs, "g"))
    }

    @Test
    fun movesTabsBetweenGroupsAndRemovesEmptyGroups() {
        val layout = TabLayout().createGroup(setOf("salud"), "A").createGroup(setOf("coding"), "B")
        val key = layout.style("coding").group!!
        val moved = layout.assign(setOf("salud"), key)
        assertEquals(setOf(key), moved.groups.keys)
        assertEquals(listOf("salud", "coding"), moved.members(tabs, key))
        assertEquals(listOf("salud", "fitness"), moved.assign(setOf("salud"), null).members(tabs, null))
    }

    @Test
    fun restoresIconAndGroupAfterRestart(@TempDir dir: File) {
        val layout = TabLayout().customize("salud", "", "🥕").createGroup(setOf("salud"), "Nutrición")
        val file = File(dir, "tabs.properties")
        layout.save(file)
        val restored = TabLayout.load(file)
        assertEquals(layout, restored)
        assertEquals("🥕 salud", restored.style("salud").title("salud"))
        val iconOnly = restored.customize("salud", "", "🥕", iconOnly = true)
        iconOnly.save(file)
        assertEquals("🥕", TabLayout.load(file).style("salud").title("salud"))
        assertEquals("salud", restored.customize("salud", "", "", image = "image").style("salud").title("salud"))
        assertEquals("", restored.customize("salud", "", "", image = "image", iconOnly = true).style("salud").title("salud"))
        assertEquals("salud", restored.customize("salud", "", "", image = "image", iconOnly = true).style("salud").title("salud", imageAvailable = false))
        assertEquals("salud", restored.customize("salud", "", "").style("salud").title("salud"))
    }
}
