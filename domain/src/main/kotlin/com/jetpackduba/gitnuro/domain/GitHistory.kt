package com.jetpackduba.gitnuro.domain

import com.jetpackduba.gitnuro.domain.errors.Either
import com.jetpackduba.gitnuro.domain.models.TaskType
import com.jetpackduba.gitnuro.domain.repositories.CompletedTask
import com.jetpackduba.gitnuro.domain.usecases.ResetType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.*
import org.eclipse.jgit.revwalk.RevWalk
import java.io.File
import java.util.WeakHashMap

/** One reversible operation per open tab. Never persists discarded content to disk. */
class GitHistory {
    companion object {
        // The executor and the toolbar share this stable, tab-scoped flow, even in the portable build.
        private val tabs = WeakHashMap<StateFlow<List<CompletedTask>>, GitHistory>()

        @Synchronized
        fun forTab(tasks: StateFlow<List<CompletedTask>>) = tabs.getOrPut(tasks) { GitHistory() }
    }

    // Two consecutive actions can have identical labels but different snapshots.
    class Action(val description: String, val redo: Boolean = false)
    data class Reset(val hash: String, val mode: ResetType)

    private val mutex = Mutex()
    private val current = MutableStateFlow<Action?>(null)
    val action: StateFlow<Action?> = current
    private var entry: Entry? = null

    suspend fun clear() = mutex.withLock { forget() }

    private fun forget() {
        entry = null
        current.value = null
    }

    suspend fun <T, E> record(
        path: String, task: TaskType, reset: Reset? = null, block: suspend () -> Either<T, E>,
    ): Either<T, E> {
        when (task) {
            TaskType.DoCommit, TaskType.CreateBranch, TaskType.DeleteBranch, TaskType.CheckoutBranch,
            TaskType.CheckoutCommit, TaskType.CheckoutRemoteBranch, TaskType.CheckoutTag,
            TaskType.DeleteRemote, TaskType.RebaseBranch, TaskType.CherryPickCommit, TaskType.RevertCommit,
            is TaskType.DiscardFile, is TaskType.DeleteFile -> Unit
            TaskType.ResetToCommit -> if (reset == null) return block() // Wrapped with target by ResetBranchUseCase
            is TaskType.Push, is TaskType.Pull, TaskType.MergeBranch, TaskType.RenameBranch,
            TaskType.Stash, TaskType.ApplyStash, TaskType.PopStash, TaskType.RebaseInteractive,
            TaskType.ContinueRebase, TaskType.SkipRebase, TaskType.AbortRebase, TaskType.DeleteRemoteBranch,
            TaskType.AddRemote, TaskType.UpdateRemote, TaskType.ChangeBranchUpstream,
            TaskType.StageAllFiles, TaskType.StageHunk, TaskType.StageLine, is TaskType.StageFile,
            is TaskType.StageDir, TaskType.UnstageAllFiles, TaskType.UnstageLine, TaskType.UnstageHunk,
            is TaskType.UnstageFile, is TaskType.UnstageDir -> return mutex.withLock {
                forget()
                block()
            }
            else -> return block()
        }

        return mutex.withLock {
            forget()
            // Failure to take a backup must neither repeat nor change the result of the Git command.
            val before = capture(path) { git ->
                val paths = affectedFiles(git, task, reset)
                Snapshot.read(git, task, paths)
            }
            val result = block()
            if (result is Either.Ok && before != null) {
                entry = capture(path) { git ->
                    val after = Snapshot.read(git, task, before.files.keys)
                    if (before == after) return@capture null
                    checkTransition(task, before, after)
                    val description = describe(git, task, before, after, reset)
                    Entry(path, task, before, after, description)
                }
                current.value = entry?.let { Action(it.description) }
            }
            result
        }
    }

    private suspend fun <T> capture(path: String, read: (Git) -> T): T? = withContext(Dispatchers.IO) {
        try {
            Git.open(File(path)).use(read)
        } catch (_: Exception) {
            null // Unsupported repository state or snapshot over the memory limit.
        }
    }

    suspend fun apply(selected: Action) = withContext(Dispatchers.IO) {
        mutex.withLock {
            check(selected === current.value) { "The last action has changed." }
            val change = checkNotNull(entry)
            Git.open(File(change.path)).use { git ->
                change.restore(git, selected.redo)
            }
            current.value = Action(selected.description, redo = !selected.redo)
        }
    }
}

// Never adopt an unrelated branch update that happened while Git was running.
private fun checkTransition(task: TaskType, a: Snapshot, b: Snapshot) {
    val changed = (a.refs.keys + b.refs.keys).filter { a.refs[it] != b.refs[it] }
    val settings = (a.config.keys + b.config.keys).filter { a.config[it] != b.config[it] }
    when (task) {
        TaskType.CreateBranch, TaskType.CheckoutBranch, TaskType.CheckoutCommit,
        TaskType.CheckoutRemoteBranch, TaskType.CheckoutTag -> {
            require(changed.all { it == b.branch && it !in a.refs })
            require(settings.all { Constants.R_HEADS + it.second in changed })
            require(a.head != null && b.head != null)
        }
        TaskType.DeleteBranch -> {
            require(a.branch == b.branch && a.head == b.head)
            require(changed.all { it !in b.refs })
            require(settings.all { Constants.R_HEADS + it.second in changed })
        }
        TaskType.DeleteRemote -> {
            require(a.branch == b.branch && a.head == b.head)
            val removed = settings.single()
            require(removed.first == "remote" && removed !in b.config)
            require(changed.all { it.startsWith(Constants.R_REMOTES + removed.second + "/") && it !in b.refs })
        }
        else -> {
            require(a.branch == b.branch && changed.all { it == a.branch } && settings.isEmpty())
            if (task is TaskType.DiscardFile || task is TaskType.DeleteFile) require(a.head == b.head)
        }
    }
}

private data class Entry(
    val path: String, val task: TaskType, val before: Snapshot, val after: Snapshot, val description: String,
) {
    fun restore(git: Git, redo: Boolean) {
        val repo = git.repository
        val from = if (redo) before else after
        val to = if (redo) after else before
        check(Snapshot.read(git, task, from.files.keys) == from) {
            "Repository changed. Check the branch, staged changes and affected files first."
        }
        if (!redo && task in listOf(TaskType.DoCommit, TaskType.CherryPickCommit, TaskType.RevertCommit, TaskType.RebaseBranch)) {
            RevWalk(repo).use { walk ->
                val commit = walk.parseCommit(from.head)
                check(repo.refDatabase.getRefsByPrefix(Constants.R_REMOTES).none {
                    it.objectId != null && walk.isMergedInto(commit, walk.parseCommit(it.objectId))
                }) { "Commit already published. Use Revert Commit." }
            }
        }
        to.head?.let { repo.open(it, Constants.OBJ_COMMIT) }
        val changedRefs = (from.refs.keys + to.refs.keys).filter { from.refs[it] != to.refs[it] }
        changedRefs.forEach { name -> to.refs[name]?.let { repo.open(it, Constants.OBJ_COMMIT) } }

        when (task) {
            TaskType.DoCommit, TaskType.ResetToCommit, is TaskType.DiscardFile, is TaskType.DeleteFile -> {
                restoreWorkspace(repo, from, to)
            }
            TaskType.RebaseBranch, TaskType.CherryPickCommit, TaskType.RevertCommit -> {
                check(git.status().call().isClean) { "Stash changes before changing the working tree." }
                // A normal checkout detects conflicts instead of forcing a hard reset.
                git.checkout().setName(to.head!!.name).call()
                if (to.branch != null) {
                    try {
                        repo.changeRef(to.branch, from.head, to.head)
                    } catch (failure: Exception) {
                        runCatching { git.checkout().setName(from.branch).call() }.onFailure(failure::addSuppressed)
                        throw failure
                    }
                    repo.attach(to.branch)
                }
            }
            else -> {
                // A newly created branch must exist before checkout and be inactive before deletion.
                changedRefs.filter { to.refs[it] != null }.forEach { repo.changeRef(it, from.refs[it], to.refs[it]) }
                if (from.branch != to.branch || from.head != to.head) {
                    try {
                        git.checkout().setName(to.branch ?: to.head!!.name).call()
                    } catch (failure: Exception) {
                        changedRefs.filter { from.refs[it] == null }.forEach {
                            runCatching { repo.changeRef(it, to.refs[it], null) }.onFailure(failure::addSuppressed)
                        }
                        throw failure
                    }
                }
                changedRefs.filter { to.refs[it] == null }.forEach { repo.changeRef(it, from.refs[it], null) }
                if (from.config != to.config) {
                    val config = repo.config
                    for (key in from.config.keys + to.config.keys) {
                        if (from.config[key] == to.config[key]) continue
                        config.unsetSection(key.first, key.second)
                        to.config[key]?.forEach { (name, values) ->
                            config.setStringList(key.first, key.second, name, values)
                        }
                    }
                    config.save()
                }
            }
        }
    }
}

internal fun Repository.moveHead(from: Snapshot, to: Snapshot) {
    if (from.head == to.head) return
    check(from.branch == to.branch)
    check(fullBranch == (from.branch ?: from.head?.name)) { "HEAD changed." }
    if (to.head == null) {
        // Undoing the very first commit returns HEAD to an unborn branch.
        val name = checkNotNull(from.branch)
        changeRef(Constants.HEAD, from.head, from.head, detach = true)
        try {
            changeRef(name, from.head, null)
        } finally {
            attach(name)
        }
    } else {
        changeRef(from.branch ?: Constants.HEAD, from.head, to.head)
    }
}

private fun Repository.attach(name: String) {
    check(updateRef(Constants.HEAD).link(name) in accepted) { "Could not attach HEAD to $name" }
}

private val accepted = setOf(RefUpdate.Result.NEW, RefUpdate.Result.FAST_FORWARD, RefUpdate.Result.FORCED, RefUpdate.Result.NO_CHANGE)

private fun Repository.changeRef(name: String, old: ObjectId?, new: ObjectId?, detach: Boolean = false) {
    val update = updateRef(name, detach)
    update.setExpectedOldObjectId(old ?: ObjectId.zeroId())
    update.setRefLogMessage("MadiGit undo/redo", false)
    update.isForceUpdate = true
    val result = if (new == null) update.delete() else {
        update.setNewObjectId(new)
        update.update()
    }
    check(result in accepted) { "Could not update $name ($result)" }
}

private fun describe(git: Git, task: TaskType, a: Snapshot, b: Snapshot, reset: GitHistory.Reset?): String {
    val branch = b.branch?.removePrefix(Constants.R_HEADS) ?: b.head?.name?.take(8)
    return when (task) {
        TaskType.DoCommit -> "commit “${RevWalk(git.repository).use { it.parseCommit(b.head).shortMessage.take(80) }}”"
        TaskType.ResetToCommit -> "reset (${reset!!.mode.name.lowercase()}) to ${reset.hash.take(8)}"
        TaskType.CreateBranch -> "create branch $branch"
        TaskType.DeleteBranch -> "delete branch " + (a.refs.keys - b.refs.keys).joinToString { it.removePrefix(Constants.R_HEADS) }
        TaskType.DeleteRemote -> "remove remote " + (a.config.keys - b.config.keys).joinToString { it.second }
        TaskType.RebaseBranch -> "rebase $branch"
        TaskType.CherryPickCommit -> "cherry-pick ${b.head?.name?.take(8)}"
        TaskType.RevertCommit -> "revert ${b.head?.name?.take(8)}"
        is TaskType.DiscardFile, is TaskType.DeleteFile -> "discard " + a.files.keys.joinToString(limit = 3)
        else -> "checkout $branch"
    }
}
