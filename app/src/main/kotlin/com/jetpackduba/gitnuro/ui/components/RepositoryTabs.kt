package com.jetpackduba.gitnuro.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.eclipse.jgit.lib.Config
import org.eclipse.jgit.transport.URIish
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import java.util.UUID

private const val LOCAL_TAB = "tab"
private const val SETTINGS = "madigit-tab.properties"

internal fun tabRoot(path: String?): File? {
    val file = path?.let { File(it).normalize() } ?: return null
    return if (file.name == ".git") file.parentFile else file
}

internal fun tabId(root: File?, tab: Any, used: Set<String>): String {
    val base = root?.let { "repo:" + it.absolutePath } ?: "new:" + System.identityHashCode(tab)
    var id = base
    var n = 1
    while (id in used) id = "$base#${++n}"
    return id
}

internal class TabLayoutState(val store: RepositoryTabs) {
    var saved by mutableStateOf(runCatching { store.load() }.getOrDefault(TabLayout()))
        private set
    var saveFailed by mutableStateOf(false)
        private set

    fun applyLayout(next: TabLayout, initialize: Set<String> = emptySet()) {
        val before = saved
        saved = next
        saveFailed = !runCatching { store.save(before, next, initialize) }.getOrDefault(false)
    }
}

internal class RepositoryTabs(private val file: File) {
    private val locations = mutableMapOf<String, File>()

    fun load(): TabLayout {
        val saved = TabLayout.load(file)
        var result = saved.copy(styles = saved.styles.filterKeys { !it.startsWith("new:") })
        // Also migrate customized repositories which are closed at startup.
        for (id in result.styles.keys) {
            if (!id.startsWith("repo:")) continue
            val root = File(id.removePrefix("repo:"))
            if (root.isAbsolute && root.isDirectory) {
                result = runCatching { restore(result, id, root) }.getOrDefault(result)
            }
        }
        return result
    }

    // Only use a Git metadata directory. A gitfile may point at a linked worktree or submodule.
    private fun metadata(root: File): File? {
        val marker = root.resolve(".git")
        if (Files.isSymbolicLink(marker.toPath())) return null
        val dir = when {
            marker.isDirectory -> marker
            marker.isFile && marker.length() <= 65536 -> {
                val line = marker.bufferedReader().use { it.readLine() } ?: return null
                if (!line.startsWith("gitdir: ")) return null
                val pointed = root.resolve(line.substring(8)).canonicalFile
                if (pointed.resolve("gitdir").isFile) {
                    if (File(pointed.resolve("gitdir").readText().trim()).canonicalFile != marker.canonicalFile) return null
                } else if (!pointed.invariantSeparatorsPath.contains("/.git/modules/")) return null
                pointed
            }
            else -> return null
        }
        return dir.takeIf { Files.isRegularFile(it.resolve("HEAD").toPath(), NOFOLLOW_LINKS) }
    }

    // A fresh clone lacks the local file. Index its origin without retaining credentials or the URL.
    private fun origin(dir: File): String? = runCatching {
        val config = dir.resolve("config")
        if (!config.isFile || config.length() > 1024 * 1024) return null
        val url = Config().apply { fromText(config.readText()) }.getString("remote", "origin", "url") ?: return null
        val uri = URIish(url)
        val host = uri.host?.lowercase() ?: return null
        val path = uri.path?.substringBefore('?')?.substringBefore('#')?.trim('/')?.removeSuffix(".git") ?: return null
        if (path.isBlank()) return null
        val identity = "$host:${uri.port}/$path"
        MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).toHexString()
    }.getOrNull()

    private fun register(id: String, root: File): TabLayout? {
        val dir = metadata(root) ?: return null
        val local = dir.resolve(SETTINGS)
        // A second tab for the same checkout must never overwrite its portable settings.
        if (locations.containsValue(local)) return null
        locations[id] = local
        if (!Files.isRegularFile(local.toPath(), NOFOLLOW_LINKS) || local.length() > 128 * 1024) return null
        val saved = runCatching { TabLayout.load(local) }.getOrNull() ?: return null
        val style = saved.styles[LOCAL_TAB] ?: return null
        val key = style.group?.takeIf { it in saved.groups && runCatching { UUID.fromString(it) }.isSuccess }
        return TabLayout(mapOf(id to style.copy(group = key)), saved.groups.filterKeys { it == key }, saved.ungroupedOrder)
    }

    fun restore(layout: TabLayout, id: String, root: File): TabLayout {
        locations.remove(id)
        val local = register(id, root)
        val dir = locations[id]?.parentFile ?: return layout
        val hash = origin(dir)
        val prior = hash?.let { value ->
            layout.origins.filterValues { it == value }.keys.mapNotNull { layout.styles[it] }.distinct().singleOrNull()
        }
        val matchingPath = layout.styles[id]?.takeIf { id !in layout.origins || layout.origins[id] == hash }
        val style = matchingPath ?: local?.styles?.get(id) ?: prior
        val groups = local?.groups.orEmpty() + layout.groups
        return layout.copy(
            styles = if (style == null) layout.styles - id else layout.styles + (id to style),
            groups = groups,
            ungroupedOrder = if (layout.groups.isEmpty()) local?.ungroupedOrder ?: layout.ungroupedOrder else layout.ungroupedOrder,
            origins = if (hash == null) layout.origins - id else layout.origins + (id to hash),
        )
    }

    fun save(before: TabLayout, next: TabLayout, initialize: Set<String> = emptySet()): Boolean {
        val persistent = next.copy(styles = next.styles.filterKeys { !it.startsWith("new:") })
        persistent.save(file)
        var success = true
        for ((id, local) in locations) {
            if (!local.parentFile.isDirectory) continue
            val style = next.style(id)
            val group = style.group
            if (id !in initialize && before.style(id) == style &&
                before.groups[group] == next.groups[group] && before.ungroupedOrder == next.ungroupedOrder) continue
            if (style == TabStyle() && !local.exists()) continue
            runCatching {
                val snapshot = TabLayout(mapOf(LOCAL_TAB to style), next.groups.filterKeys { it == group }, next.ungroupedOrder)
                if (local.exists()) {
                    require(Files.isRegularFile(local.toPath(), NOFOLLOW_LINKS) && local.length() <= 128 * 1024)
                    val previous = TabLayout.load(local)
                    require(LOCAL_TAB in previous.styles)
                    if (previous == snapshot) return@runCatching
                }
                snapshot.save(local)
            }.onFailure { success = false }
        }
        return success
    }
}
