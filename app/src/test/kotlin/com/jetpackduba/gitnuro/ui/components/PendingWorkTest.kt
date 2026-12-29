package com.jetpackduba.gitnuro.ui.components

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.URIish
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PendingWorkTest {
    @Test
    fun liveResultsClearAfterPushAndDiscard(@TempDir dir: File) = runBlocking {
        val remote = dir.resolve("remote.git")
        Git.init().setBare(true).setDirectory(remote).call().close()
        val root = dir.resolve("work")
        Git.init().setDirectory(root).setInitialBranch("main").call().use { git ->
            git.remoteAdd().setName("origin").setUri(URIish(remote.toURI().toString())).call()
            val file = root.resolve("file.txt")
            file.writeText("one")
            git.add().addFilepattern(".").call()
            git.commit().setMessage("first").setAuthor("Test", "test@example.org")
                .setCommitter("Test", "test@example.org").call()
            val changes = Channel<Unit>(Channel.CONFLATED)
            val reports = observePendingWork(root, changes.receiveAsFlow()).produceIn(this)
            suspend fun expect(expected: PendingWork) {
                assertEquals(expected, withTimeout(10000) { reports.receive() })
            }
            try {
                expect(PendingWork(unpushed = true))
                git.push().setRemote("origin").setRefSpecs(RefSpec("refs/heads/main:refs/heads/main")).call()
                changes.send(Unit)
                expect(PendingWork())
                file.appendText(" updated")
                changes.send(Unit)
                expect(PendingWork(unstaged = true))
                git.add().addFilepattern(".").call()
                changes.send(Unit)
                expect(PendingWork(staged = true))
                git.checkout().setStartPoint("HEAD").addPath("file.txt").call()
                changes.send(Unit)
                expect(PendingWork())
            } finally {
                reports.cancel()
                changes.close()
            }
        }
    }

    @Test
    fun changesBeforeFirstCommitAndAfterPush(@TempDir root: File) {
        Git.init().setDirectory(root).setInitialBranch("main").call().use { git ->
            git.repository.config.apply {
                setString("remote", "origin", "url", "https://example.org/repository.git")
                save()
            }
            assertEquals(PendingWork(), checkPendingWork(root))
            val file = root.resolve("file.txt")
            file.writeText("one")
            assertEquals(PendingWork(unstaged = true), checkPendingWork(root))
            git.add().addFilepattern(".").call()
            assertEquals(PendingWork(staged = true), checkPendingWork(root))
            file.writeText("two lines\n")
            assertEquals(PendingWork(staged = true, unstaged = true), checkPendingWork(root))
            val commit = git.commit().setMessage("first").setAuthor("Test", "test@example.org")
                .setCommitter("Test", "test@example.org").call()
            assertEquals(PendingWork(unstaged = true, unpushed = true), checkPendingWork(root))
            git.repository.updateRef("refs/remotes/origin/main").apply { setNewObjectId(commit) }.update()
            git.checkout().addPath("file.txt").call()
            assertEquals(PendingWork(), checkPendingWork(root))

            git.checkout().setCreateBranch(true).setName("feature").call()
            git.commit().setAllowEmpty(true).setMessage("local").setAuthor("Test", "test@example.org")
                .setCommitter("Test", "test@example.org").call()
            git.checkout().setName("main").call()
            assertEquals(PendingWork(unpushed = true), checkPendingWork(root))
        }
    }

    @Test
    fun localOnlyRepositoryIsSkippedEvenWithCommitsAndChanges(@TempDir root: File) {
        Git.init().setDirectory(root).call().use { git ->
            git.commit().setAllowEmpty(true).setMessage("local").setAuthor("Test", "test@example.org")
                .setCommitter("Test", "test@example.org").call()
            root.resolve("file.txt").writeText("local")
            assertNull(checkPendingWork(root))
        }
    }

    @Test
    fun missingRepositoryIsNotClean(@TempDir root: File) {
        assertEquals(PendingWork(failed = true), checkPendingWork(root))
    }
}
