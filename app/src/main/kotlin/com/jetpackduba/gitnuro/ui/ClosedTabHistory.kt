package com.jetpackduba.gitnuro.ui

import com.jetpackduba.gitnuro.ui.components.TabGroup
import com.jetpackduba.gitnuro.ui.components.TabLayout
import com.jetpackduba.gitnuro.ui.components.TabStyle

// Keep only the deleted group's data, never view models, terminals or unrelated tabs.
internal class ClosedGroup private constructor(
    val key: String,
    private val group: TabGroup,
    private val styles: Map<String, TabStyle>,
    private val members: List<IndexedValue<String>>,
    private val selected: String,
    private val paths: Map<String, String>,
) {
    data class Restored<T>(val layout: TabLayout, val tabs: List<T>, val selected: T)

    fun <T : Any> restore(
        layout: TabLayout,
        open: Map<String, T>,
        create: (String?) -> T,
        blankId: (T) -> String,
    ): Restored<T> {
        val ordered = open.toMutableMap()
        val recovered = members.associate { (_, id) -> id to (ordered.remove(id) ?: create(paths[id])) }
        val tabs = ordered.values.toMutableList()
        for ((index, id) in members) tabs.add(index.coerceAtMost(tabs.size), recovered.getValue(id))
        val restoredStyles = styles.mapKeys { (id, _) ->
            if (id.startsWith("new:")) blankId(recovered.getValue(id)) else id
        }
        val next = layout.copy(styles = layout.styles + restoredStyles, groups = layout.groups + (key to group))
        return Restored(next, tabs, recovered.getValue(selected))
    }

    companion object {
        fun capture(layout: TabLayout, key: String, ids: List<String>, active: String?, paths: Map<String, String>): ClosedGroup {
            val members = ids.withIndex().filter { layout.style(it.value).group == key }
            val styles = layout.styles.filter { (id, style) ->
                style.group == key && (!id.startsWith("new:") || id in ids)
            }
            return ClosedGroup(key, layout.groups.getValue(key), styles, members,
                active?.takeIf { id -> members.any { it.value == id } } ?: members.first().value,
                paths.filterKeys { it in styles })
        }
    }
}

internal class ClosedTabHistory {
    sealed interface Entry
    data class Repository(val path: String, val index: Int) : Entry
    data class Group(val snapshot: ClosedGroup) : Entry

    private val entries = ArrayDeque<Entry>()

    fun record(path: String?, index: Int) {
        if (path == null) return
        record(Repository(path, index))
    }

    fun record(entry: Entry) {
        if (entries.size == 50) entries.removeFirst()
        entries.addLast(entry)
    }

    fun pop(): Entry? = entries.removeLastOrNull()
}
