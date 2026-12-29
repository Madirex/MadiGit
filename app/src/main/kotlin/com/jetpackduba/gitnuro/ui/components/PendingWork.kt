package com.jetpackduba.gitnuro.ui.components

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevWalk
import java.io.File

internal data class PendingWork(
    val staged: Boolean = false,
    val unstaged: Boolean = false,
    val unpushed: Boolean = false,
    val failed: Boolean = false,
) {
    val pending get() = staged || unstaged || unpushed
    val description get() = buildList {
        if (staged) add("Staged")
        if (unstaged) add("Unstaged")
        if (unpushed) add("Unpushed commits")
        if (failed) add("Could not check repository")
    }.joinToString(" · ").ifEmpty { "Clean" }
}

private val pendingIO = Dispatchers.IO.limitedParallelism(4)

// Keep one check in flight per repository and coalesce bursts of file and Git events.
internal fun observePendingWork(root: File, refreshes: Flow<Unit>): Flow<PendingWork?> =
    refreshes.onStart { emit(Unit) }.conflate().map {
        delay(150)
        withContext(pendingIO) { checkPendingWork(root) }
    }.distinctUntilChanged()

// A local-only repository has no publication target. Skip it even if stale remote refs remain.
internal fun checkPendingWork(root: File): PendingWork? = try {
    Git.open(root).use { git ->
        if (git.remoteList().call().none { it.getURIs().isNotEmpty() || it.getPushURIs().isNotEmpty() }) return null
        val status = git.status().call()
        PendingWork(
            staged = status.added.isNotEmpty() || status.changed.isNotEmpty() || status.removed.isNotEmpty(),
            unstaged = status.modified.isNotEmpty() || status.missing.isNotEmpty() ||
                status.untracked.isNotEmpty() || status.conflicting.isNotEmpty(),
            unpushed = git.repository.hasLocalCommits(),
        )
    }
} catch (_: Exception) {
    PendingWork(failed = true)
}

// Equivalent to git rev-list --max-count=1 --branches HEAD --not --remotes.
// Include detached HEAD and unpublished branches, without contacting any remote.
private fun Repository.hasLocalCommits(): Boolean = RevWalk(this).use { walk ->
    val refs = refDatabase
    val local = refs.getRefsByPrefix(Constants.R_HEADS).mapNotNull { it.objectId }.toMutableSet()
    resolve(Constants.HEAD)?.let { local.add(it) }
    if (local.isEmpty()) return false
    val remote = refs.getRefsByPrefix(Constants.R_REMOTES).mapNotNull { it.objectId }.toSet()
    local.removeAll(remote)
    if (local.isEmpty()) return false
    local.forEach { walk.markStart(walk.parseCommit(it)) }
    remote.forEach { walk.markUninteresting(walk.parseCommit(it)) }
    walk.next() != null
}
