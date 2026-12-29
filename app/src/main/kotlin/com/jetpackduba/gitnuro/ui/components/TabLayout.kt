package com.jetpackduba.gitnuro.ui.components

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.UUID

internal data class TabStyle(
    val name: String = "",
    val icon: String = "",
    val group: String? = null,
    val image: String? = null,
    val iconOnly: Boolean = false,
) {
    fun title(default: String, imageAvailable: Boolean = image != null): String {
        val visibleIcon = if (imageAvailable) "" else icon
        val hideName = iconOnly && (imageAvailable || visibleIcon.isNotBlank())
        val visibleName = if (hideName) "" else name.ifBlank { default }
        return listOf(visibleIcon, visibleName).filter { it.isNotBlank() }.joinToString(" ")
    }
}

internal const val UNGROUPED = "ungrouped"
internal const val DEFAULT_GROUP_COLOR = 0x4285E8

internal data class TabGroup(
    val name: String,
    val order: Int = 0,
    val icon: String = "",
    val image: String? = null,
    val color: Int = DEFAULT_GROUP_COLOR,
) {
    val label get() = listOf(icon, name).filter { it.isNotBlank() }.joinToString(" ")
}

internal data class GroupDeletion(val layout: TabLayout, val emptyTabs: Set<String>)

internal data class TabLayout(
    val styles: Map<String, TabStyle> = emptyMap(),
    val groups: Map<String, TabGroup> = emptyMap(),
    val ungroupedOrder: Int = -1,
    val origins: Map<String, String> = emptyMap(),
) {
    fun style(id: String) = styles[id] ?: TabStyle()

    fun inherit(id: String, pending: String?, group: String?): TabLayout {
        val temp = pending?.let { styles[it] }
        val original = styles[id] ?: temp ?: TabStyle()
        val destination = original.group ?: temp?.group ?: group?.takeIf { it in groups }
        val updated = if (pending == null) styles else styles - pending
        val style = original.copy(group = destination)
        return copy(styles = if (style == TabStyle()) updated else updated + (id to style))
    }

    fun customize(id: String, name: String, icon: String, image: String? = null, iconOnly: Boolean = false) =
        copy(styles = styles + (id to style(id).copy(
            name = name.trim(), icon = if (image == null) icon.trim() else "", image = image,
            iconOnly = iconOnly && (image != null || icon.isNotBlank()),
        )))

    fun createGroup(ids: Set<String>, name: String) = createGroup(ids, TabGroup(name))

    fun createGroup(ids: Set<String>, group: TabGroup): TabLayout {
        val key = UUID.randomUUID().toString()
        return addGroup(key, group).assign(ids, key)
    }

    // Keep the new group until the empty tab arrives with its initial group ID.
    fun addGroup(key: String, group: TabGroup): TabLayout {
        val order = maxOf(ungroupedOrder, groups.values.maxOfOrNull { it.order } ?: -1) + 1
        return copy(groups = groups + (key to group.copy(order = order)))
    }

    fun assign(ids: Set<String>, group: String?): TabLayout {
        val updated = styles + ids.associateWith { style(it).copy(group = group) }
        val used = updated.values.mapNotNull { it.group }.toSet()
        return copy(styles = updated.filterValues { it != TabStyle() }, groups = groups.filterKeys { it in used })
    }

    fun ungroup(group: String) = assign(styles.filterValues { it.group == group }.keys, null)

    fun deleteGroup(group: String): GroupDeletion {
        val emptyTabs = styles.filter { (id, style) -> id.startsWith("new:") && style.group == group }.keys
        val remaining = copy(styles = styles - emptyTabs).ungroup(group)
        return GroupDeletion(remaining, emptyTabs)
    }

    fun updateGroup(id: String, group: TabGroup) = copy(groups = groups + (id to group))

    fun activeGroups(ids: List<String>) = ids.mapNotNull { style(it).group }
        .distinct().filter { it in groups }.sortedBy { groups.getValue(it).order }

    fun headers(ids: List<String>): List<String> {
        val active = activeGroups(ids)
        // A standalone welcome page is not an ungrouped repository.
        if (active.isEmpty() && ids.singleOrNull()?.startsWith("new:") == true) return emptyList()
        if (ids.none { style(it).group == null }) return active
        return (listOf(UNGROUPED) + active).sortedBy { groups[it]?.order ?: ungroupedOrder }
    }

    fun members(ids: List<String>, group: String?) = ids.filter { style(it).group == group }

    fun moveGroup(ids: List<String>, group: String, target: String): TabLayout {
        val order = headers(ids).toMutableList()
        val index = order.indexOf(target)
        if (group == target || index < 0 || !order.remove(group)) return this
        order.add(index, group)
        val ranks = order.withIndex().associate { it.value to it.index }
        return copy(ungroupedOrder = ranks[UNGROUPED] ?: ungroupedOrder, groups = groups.mapValues { (id, value) ->
            value.copy(order = ranks[id] ?: value.order)
        })
    }

    fun save(file: File) {
        val props = Properties()
        props["ungroupedOrder"] = ungroupedOrder.toString()
        styles.forEach { (id, style) ->
            origins[id]?.let { props["origin.$id"] = it }
            props["name.$id"] = style.name
            props["icon.$id"] = style.icon
            props["iconOnly.$id"] = style.iconOnly.toString()
            style.image?.let { props["image.$id"] = it }
            style.group?.let { props["member.$id"] = it }
        }
        groups.forEach { (id, group) ->
            props["group.$id"] = group.name
            props["groupIcon.$id"] = group.icon
            group.image?.let { props["groupImage.$id"] = it }
            props["groupColor.$id"] = group.color.toString()
            props["order.$id"] = group.order.toString()
        }
        val temp = Files.createTempFile(file.parentFile.toPath(), "tabs", ".tmp")
        try {
            Files.newOutputStream(temp).use { props.store(it, "MadiGit tabs") }
            Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    companion object {
        fun load(file: File): TabLayout {
            if (!file.isFile) return TabLayout()
            val props = Properties()
            file.inputStream().use { props.load(it) }
            fun keys(prefix: String) = props.stringPropertyNames().filter { it.startsWith(prefix) }
                .map { it.removePrefix(prefix) }
            return TabLayout(
                keys("name.").associateWith {
                    TabStyle(props.getProperty("name.$it"), props.getProperty("icon.$it", ""), props.getProperty("member.$it"),
                        props.getProperty("image.$it"), props.getProperty("iconOnly.$it")?.toBoolean() ?: false)
                },
                keys("group.").associateWith {
                    TabGroup(
                        name = props.getProperty("group.$it"),
                        order = props.getProperty("order.$it")?.toIntOrNull() ?: 0,
                        icon = props.getProperty("groupIcon.$it", ""),
                        image = props.getProperty("groupImage.$it"),
                        color = props.getProperty("groupColor.$it")?.toIntOrNull()
                            ?.takeIf { rgb -> rgb in 0..0xFFFFFF } ?: DEFAULT_GROUP_COLOR,
                    )
                },
                origins = keys("origin.").associateWith { props.getProperty("origin.$it") },
                ungroupedOrder = props.getProperty("ungroupedOrder")?.toIntOrNull() ?: -1,
            )
        }
    }
}
