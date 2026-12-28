package com.jetpackduba.gitnuro.domain

import com.jetpackduba.gitnuro.domain.errors.Either
import com.jetpackduba.gitnuro.domain.models.TaskType
import com.jetpackduba.gitnuro.domain.usecases.ResetType
import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.ResetCommand
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.transport.URIish
import org.junit.jupiter.api.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.io.TempDir
import java.io.File

class GitHistoryTest {
    @TempDir lateinit var root: File
    private lateinit var git: Git
    private val history = GitHistory()
    private val file get() = File(root, "work/example.txt")
    private val head get() = git.repository.resolve("HEAD")
    private val path get() = git.repository.directory.absolutePath

    @BeforeEach fun open() {
        git = Git.init().setInitialBranch("main").setDirectory(File(root, "work")).call()
        git.repository.config.apply {
            setString("user", null, "name", "Test")
            setString("user", null, "email", "test@example.com")
            setBoolean("commit", null, "gpgsign", false)
            setBoolean("core", null, "autocrlf", false)
            save()
        }
    }

    @AfterEach fun close() = git.close()

    private fun stage(content: String) {
        file.writeText(content)
        git.add().addFilepattern(".").call()
    }

    private fun commit(content: String): ObjectId {
        stage(content)
        return git.commit().setMessage(content).call().id
    }

    private suspend fun record(task: TaskType, reset: GitHistory.Reset? = null, block: () -> Unit) {
        history.record(path, task, reset) { block(); Either.Ok(Unit) }
        assertFalse(history.action.value!!.redo)
    }

    private suspend fun toggle() {
        val selected = history.action.value!!
        history.apply(selected)
        assertNotEquals(selected.redo, history.action.value!!.redo)
    }

    @Test fun firstCommit() = runBlocking {
        record(TaskType.DoCommit) { commit("first") }
        val id = head
        toggle()
        assertNull(head)
        assertEquals("main", git.repository.branch)
        assertTrue(git.status().call().added.contains(file.name))
        toggle()
        assertEquals(id, head)
    }

    @Test fun commitPreservesLaterEditsAndRestoresExactCommit() = runBlocking {
        val base = commit("base")
        record(TaskType.DoCommit) { commit("change") }
        val next = head
        assertTrue(history.action.value!!.description.contains("change"))
        file.writeText("later edits")
        toggle()
        assertEquals(base, head)
        assertTrue(file.name in git.status().call().changed)
        assertEquals("later edits", file.readText())
        toggle()
        assertEquals(next, head)
        assertEquals("later edits", file.readText())
    }

    @Test fun newActionReplacesRedo() = runBlocking {
        commit("base")
        record(TaskType.DoCommit) { commit("change") }
        toggle()
        val redo = history.action.value!!
        record(TaskType.CreateBranch) { git.checkout().setCreateBranch(true).setName("feature").call() }
        assertTrue(runCatching { history.apply(redo) }.isFailure)
        toggle()
        assertEquals("main", git.repository.branch)
        assertNull(git.repository.resolve("refs/heads/feature"))
        toggle()
        assertEquals("feature", git.repository.branch)
    }

    @Test fun restoreDeletedBranchAndTracking() = runBlocking {
        val id = commit("base")
        git.branchCreate().setName("topic").call()
        git.repository.config.apply {
            setString("branch", "topic", "remote", "upstream")
            save()
        }
        record(TaskType.DeleteBranch) { git.branchDelete().setBranchNames("topic").setForce(true).call() }
        toggle()
        assertEquals(id, git.repository.resolve("topic"))
        assertEquals("upstream", git.repository.config.getString("branch", "topic", "remote"))
        toggle()
        assertNull(git.repository.resolve("topic"))
    }

    @Test fun checkoutBranchAndDetachedHead() = runBlocking {
        val base = commit("base")
        git.branchCreate().setName("topic").call()
        commit("change")
        record(TaskType.CheckoutBranch) { git.checkout().setName("topic").call() }
        toggle()
        assertEquals("change", file.readText())
        toggle()
        assertEquals("topic", git.repository.branch)
        record(TaskType.CheckoutCommit) { git.checkout().setName(base.name).call() }
        toggle()
        assertEquals("topic", git.repository.branch)
        toggle()
        assertEquals(base.name, git.repository.fullBranch)
    }

    @Test fun stagedAndUnstagedDiscard() = runBlocking {
        commit("base")
        stage("staged")
        file.writeText("working")
        record(TaskType.DiscardFile(listOf(file.name))) {
            git.reset().addPath(file.name).call()
            git.checkout().addPath(file.name).call()
        }
        toggle()
        assertEquals("working", file.readText())
        assertTrue(file.name in git.status().call().changed)
        assertTrue(file.name in git.status().call().modified)
        toggle()
        assertEquals("base", file.readText())
        assertTrue(git.status().call().isClean)
    }

    @Test fun untrackedBinaryAndConflictingEdit() = runBlocking {
        commit("base")
        val binary = File(file.parentFile, "icon.png")
        val bytes = byteArrayOf(0, -1, 23)
        binary.writeBytes(bytes)
        record(TaskType.DiscardFile(listOf(binary.name))) { check(binary.delete()) }
        toggle()
        assertArrayEquals(bytes, binary.readBytes())
        toggle()
        assertFalse(binary.exists())
        binary.writeText("new")
        assertTrue(runCatching { toggle() }.isFailure)
        assertEquals("new", binary.readText())
    }

    @Test fun resetHard() = reset(ResetType.HARD)
    @Test fun resetMixed() = reset(ResetType.MIXED)
    @Test fun resetSoft() = reset(ResetType.SOFT)

    @Test fun hardResetWithDeletedAndAddedPathsAndLaterChanges() = runBlocking {
        val base = commit("base")
        git.rm().addFilepattern(file.name).call()
        val added = File(file.parentFile, "new.txt")
        added.writeText("added")
        git.add().addFilepattern(".").call()
        val latest = git.commit().setMessage("replace").call().id
        record(TaskType.ResetToCommit, GitHistory.Reset(base.name, ResetType.HARD)) {
            git.reset().setRef(base.name).setMode(ResetCommand.ResetType.HARD).call()
        }
        added.writeText("later")
        assertTrue(runCatching { toggle() }.isFailure)
        assertEquals("later", added.readText())
        assertEquals(base, head)
        assertTrue(added.delete())
        toggle()
        assertEquals(latest, head)
        assertEquals("added", added.readText())
        assertFalse(file.exists())
        toggle()
        assertEquals("base", file.readText())
        assertFalse(added.exists())
    }

    @Test fun amendRestoresPreviousCommit() = runBlocking {
        val original = commit("original")
        stage("amended")
        record(TaskType.DoCommit) { git.commit().setMessage("edit").setAmend(true).call() }
        val amended = head
        toggle()
        assertEquals(original, head)
        assertEquals("amended", file.readText())
        toggle()
        assertEquals(amended, head)
    }

    @Test fun anotherBranchChangedDuringCheckoutIsNeverDeleted() = runBlocking {
        commit("base")
        history.record(path, TaskType.CreateBranch) {
            git.checkout().setCreateBranch(true).setName("one").call()
            git.branchCreate().setName("other").call()
            Either.Ok(Unit)
        }
        assertNull(history.action.value)
        assertEquals(head, git.repository.resolve("other"))
    }

    private fun reset(mode: ResetType) = runBlocking {
        val base = commit("base")
        val latest = commit("latest")
        stage("staged")
        val index = git.repository.readDirCache().getEntry(file.name).objectId
        file.writeText("working")
        record(TaskType.ResetToCommit, GitHistory.Reset(base.name, mode)) {
            git.reset().setRef(base.name).setMode(ResetCommand.ResetType.valueOf(mode.name)).call()
        }
        val post = file.readText()
        val postIndex = git.repository.readDirCache().getEntry(file.name).objectId
        toggle()
        assertEquals(latest, head)
        assertEquals(index, git.repository.readDirCache().getEntry(file.name).objectId)
        assertEquals("working", file.readText())
        toggle()
        assertEquals(base, head)
        assertEquals(postIndex, git.repository.readDirCache().getEntry(file.name).objectId)
        assertEquals(post, file.readText())
    }

    @Test fun changedHeadAndFailedOperation() = runBlocking {
        commit("base")
        record(TaskType.DoCommit) { commit("change") }
        val external = commit("external")
        assertTrue(runCatching { toggle() }.isFailure)
        assertEquals(external, head)
        history.record(path, TaskType.DoCommit) { Either.Err("failed") }
        assertNull(history.action.value)
    }

    @Test fun publishedCommitAndPushAreProtected() = runBlocking {
        commit("base")
        val remote = File(root, "remote.git")
        Git.init().setBare(true).setDirectory(remote).call().close()
        git.remoteAdd().setName("origin").setUri(URIish(remote.toURI().toString())).call()
        record(TaskType.DoCommit) { commit("publish") }
        val published = head
        git.push().setRemote("origin").add("main").call()
        assertTrue(runCatching { toggle() }.isFailure)
        assertEquals(published, head)
        history.record(path, TaskType.Push(null)) { git.push().add("main").call(); Either.Ok(Unit) }
        assertNull(history.action.value)
        Git.open(remote).use { assertEquals(published, it.repository.resolve("refs/heads/main")) }
    }

    @Test fun remoteConfiguration() = runBlocking {
        commit("base")
        git.remoteAdd().setName("origin").setUri(URIish("https://example.com/a.git")).call()
        record(TaskType.DeleteRemote) { git.remoteRemove().setRemoteName("origin").call() }
        toggle()
        assertEquals("https://example.com/a.git", git.repository.config.getString("remote", "origin", "url"))
        toggle()
        assertFalse("origin" in git.repository.remoteNames)
    }

    @Test fun cherryPickAndRevert() = runBlocking {
        val base = commit("base")
        git.checkout().setCreateBranch(true).setName("source").call()
        val source = commit("feature")
        git.checkout().setName("main").call()
        record(TaskType.CherryPickCommit) { git.cherryPick().include(source).call() }
        val picked = head
        toggle()
        assertEquals(base, head)
        assertEquals("base", file.readText())
        toggle()
        assertEquals(picked, head)
        record(TaskType.RevertCommit) { git.revert().include(picked).call() }
        val reverted = head
        toggle()
        assertEquals(picked, head)
        assertEquals("feature", file.readText())
        toggle()
        assertEquals(reverted, head)
        assertEquals("base", file.readText())
    }

    @Test fun cleanRebase() = runBlocking {
        commit("base")
        git.checkout().setCreateBranch(true).setName("topic").call()
        val topic = commit("topic")
        git.checkout().setName("main").call()
        File(file.parentFile, "other").writeText("main")
        commit("base")
        git.checkout().setName("topic").call()
        record(TaskType.RebaseBranch) { check(git.rebase().setUpstream("main").call().status.isSuccessful) }
        val rebased = head
        toggle()
        assertEquals(topic, head)
        assertFalse(File(file.parentFile, "other").exists())
        toggle()
        assertEquals(rebased, head)
        assertEquals("topic", git.repository.branch)
    }
}
