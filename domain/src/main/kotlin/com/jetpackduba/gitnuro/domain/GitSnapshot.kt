package com.jetpackduba.gitnuro.domain

import com.jetpackduba.gitnuro.domain.models.TaskType
import com.jetpackduba.gitnuro.domain.usecases.ResetType
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.dircache.DirCacheEntry
import org.eclipse.jgit.dircache.DirCacheIterator
import org.eclipse.jgit.lib.*
import org.eclipse.jgit.treewalk.TreeWalk
import org.eclipse.jgit.treewalk.filter.TreeFilter
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.*

private const val MAX_BYTES = 32 * 1024 * 1024
private const val MAX_PATHS = 10000

internal fun affectedFiles(git: Git, task: TaskType, reset: GitHistory.Reset?): Set<String> {
    val repo = git.repository
    return when {
        task is TaskType.DiscardFile -> task.paths.toSet().also { require(it.isNotEmpty()) }
        task is TaskType.DeleteFile -> task.paths.toSet().also { require(it.isNotEmpty()) }
        reset?.mode == ResetType.HARD -> {
            // Include unstaged edits even when both commits have the same version of the file.
            val status = git.status().call()
            val paths = (status.modified + status.missing).toMutableSet()
            TreeWalk(repo).use { walk ->
                walk.addTree(DirCacheIterator(repo.readDirCache()))
                walk.addTree(repo.resolve(reset.hash + "^{tree}"))
                walk.isRecursive = true
                walk.filter = TreeFilter.ANY_DIFF
                while (walk.next()) {
                    paths.add(walk.pathString)
                    require(paths.size <= MAX_PATHS)
                }
            }
            paths
        }
        else -> emptySet()
    }
}

internal data class IndexItem(val path: String, val mode: Int, val id: ObjectId)

private fun Repository.indexItems(): List<IndexItem> {
    val cache = readDirCache()
    require(!cache.hasUnmergedPaths() && cache.entryCount <= 250000)
    return List(cache.entryCount) { i ->
        val entry = cache.getEntry(i)
        require(!entry.isSkipWorkTree && !entry.isIntentToAdd && !entry.isAssumeValid)
        IndexItem(entry.pathString, entry.rawMode, entry.objectId)
    }
}

internal data class Snapshot(
    val branch: String?,
    val head: ObjectId?,
    val refs: Map<String, ObjectId>,
    val config: Map<Pair<String, String>, Map<String, List<String>>>,
    val index: List<IndexItem>?,
    val files: Map<String, SavedFile?>,
) {
    companion object {
        fun read(git: Git, task: TaskType, paths: Set<String>): Snapshot {
            val repo = git.repository
            check(repo.repositoryState == RepositoryState.SAFE) { "Finish the current Git operation first." }
            val refs = repo.refDatabase.getRefsByPrefix(Constants.R_HEADS).toMutableList()
            val sections = mutableListOf("branch")
            if (task == TaskType.DeleteRemote) {
                refs.addAll(repo.refDatabase.getRefsByPrefix(Constants.R_REMOTES))
                sections.add("remote")
            }
            val config = repo.config
            val settings = sections.flatMap { section ->
                config.getSubsections(section).map { name ->
                    (section to name) to config.getNames(section, name).associateWith {
                        config.getStringList(section, name, it).toList()
                    }
                }
            }.toMap()
            val index = when (task) {
                is TaskType.DiscardFile, is TaskType.DeleteFile, TaskType.ResetToCommit -> repo.indexItems()
                else -> null
            }
            require(paths.size <= MAX_PATHS)
            var remaining = MAX_BYTES
            val files = paths.associateWith { name ->
                val path = repo.checkedPath(name)
                if (Files.notExists(path, NOFOLLOW_LINKS)) null else {
                    require(Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) <= remaining)
                    val content = Files.newInputStream(path, NOFOLLOW_LINKS).use { it.readNBytes(remaining + 1) }
                    remaining -= content.size
                    require(remaining >= 0)
                    SavedFile(content, Files.isExecutable(path))
                }
            }
            return Snapshot(
                repo.fullBranch?.takeIf { it.startsWith(Constants.R_HEADS) }, repo.resolve(Constants.HEAD),
                refs.filterNot { it.isSymbolic }.associate { it.name to it.objectId }, settings, index, files,
            )
        }
    }
}

internal class SavedFile(val bytes: ByteArray, val executable: Boolean) {
    override fun equals(other: Any?) =
        other is SavedFile && executable == other.executable && bytes.contentEquals(other.bytes)

    override fun hashCode() = bytes.contentHashCode()
}

private fun Repository.checkedPath(name: String): Path {
    val root = workTree.toPath().toRealPath()
    val path = root.resolve(name).normalize()
    require(path.startsWith(root) && path != root)
    var current = root
    for (part in root.relativize(path)) {
        current = current.resolve(part)
        require(!part.toString().equals(".git", ignoreCase = true) && !Files.isSymbolicLink(current))
        if (Files.exists(current, NOFOLLOW_LINKS)) require(current.toRealPath() == current)
    }
    return path
}

private fun Path.restore(file: SavedFile?) {
    if (file == null) {
        Files.deleteIfExists(this)
        return
    }
    Files.createDirectories(parent)
    val tmp = Files.createTempFile(parent, ".madigit-", ".tmp")
    try {
        Files.write(tmp, file.bytes)
        if (file.executable && !Files.isExecutable(tmp)) tmp.toFile().setExecutable(true)
        Files.move(tmp, this, ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        Files.deleteIfExists(tmp)
    }
}

internal fun restoreWorkspace(repo: Repository, from: Snapshot, to: Snapshot) {
    if (from.index == to.index && from.files == to.files) return repo.moveHead(from, to)
    val cache = repo.lockDirCache()
    val restored = mutableListOf<String>()
    try {
        check(repo.indexItems() == from.index) { "Staged changes have changed." }
        val updateIndex = from.index != to.index
        if (updateIndex) cache.builder().apply {
            for (item in checkNotNull(to.index)) {
                val old = cache.getEntry(item.path)
                if (old != null && old.rawMode == item.mode && old.objectId == item.id && item.path !in to.files) {
                    add(old)
                    continue
                }
                if (item.mode != FileMode.GITLINK.bits) check(repo.objectDatabase.has(item.id))
                add(DirCacheEntry(item.path).apply {
                    fileMode = FileMode.fromBits(item.mode)
                    setObjectId(item.id)
                })
            }
            finish()
            cache.write()
        }
        for ((name, file) in to.files) {
            if (file == from.files[name]) continue
            val path = repo.checkedPath(name)
            val expected = from.files[name]
            check(if (expected == null) Files.notExists(path, NOFOLLOW_LINKS) else {
                Files.newInputStream(path, NOFOLLOW_LINKS).use {
                    expected.bytes.contentEquals(it.readNBytes(expected.bytes.size + 1))
                }
            }) { "File changed: $name" }
            path.restore(file)
            restored.add(name)
        }
        repo.moveHead(from, to)
        if (updateIndex) try {
            check(cache.commit()) { "Could not save the index." }
        } catch (failure: Exception) {
            if (from.head != to.head) runCatching { repo.moveHead(to, from) }.onFailure(failure::addSuppressed)
            throw failure
        }
    } catch (failure: Exception) {
        for (name in restored.asReversed()) {
            runCatching { repo.checkedPath(name).restore(from.files[name]) }.onFailure(failure::addSuppressed)
        }
        throw failure
    } finally {
        cache.unlock()
    }
}
