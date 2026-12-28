package com.jetpackduba.gitnuro.data

import com.jetpackduba.gitnuro.data.repositories.InMemoryRepositoryDataRepository
import com.jetpackduba.gitnuro.data.repositories.InMemoryRepositoryStateRepository
import com.jetpackduba.gitnuro.domain.GitHistory
import com.jetpackduba.gitnuro.domain.TabCoroutineScope
import com.jetpackduba.gitnuro.domain.UseCaseExecutor
import com.jetpackduba.gitnuro.domain.errors.Either
import com.jetpackduba.gitnuro.domain.models.RepositorySelectionState
import com.jetpackduba.gitnuro.domain.models.TaskType
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.api.Git
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class UndoExecutorTest {
    @Test fun commitThroughTabExecutor(@TempDir directory: File) = runBlocking {
        Git.init().setDirectory(directory).call().use { git ->
            val scope = TabCoroutineScope()
            try {
                val state = InMemoryRepositoryStateRepository()
                val data = InMemoryRepositoryDataRepository()
                data.setRepositorySelectionState(RepositorySelectionState.Open(git.repository.directory.absolutePath))
                val executor = UseCaseExecutor(data, state, { error("No refresh requested") }, scope)
                val result = executor.executeLaunchAsync(TaskType.DoCommit, emptyArray()) { path ->
                    assertEquals(git.repository.directory.absolutePath, path)
                    File(directory, "readme").writeText("one")
                    git.add().addFilepattern(".").call()
                    Either.Ok(git.commit().setMessage("test").setSign(false)
                        .setAuthor("Test", "test@example.com").setCommitter("Test", "test@example.com").call().id)
                }.await()
                assertTrue(result is Either.Ok)
                val history = GitHistory.forTab(state.completedTasks)
                assertNull(GitHistory.forTab(InMemoryRepositoryStateRepository().completedTasks).action.value)
                history.apply(history.action.value!!)
                assertNull(git.repository.resolve("HEAD"))
                history.apply(history.action.value!!)
                assertEquals((result as Either.Ok).value, git.repository.resolve("HEAD"))
            } finally {
                scope.cancel()
            }
        }
    }
}
