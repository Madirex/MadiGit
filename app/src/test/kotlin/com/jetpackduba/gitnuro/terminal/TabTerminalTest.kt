package com.jetpackduba.gitnuro.terminal

import com.jediterm.core.util.TermSize
import kotlinx.coroutines.*
import kotlinx.coroutines.swing.Swing
import org.eclipse.jgit.api.Git
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class TabTerminalTest {
    @Test
    fun shellRunsInWorktreeAndSurvivesHiding(@TempDir temp: File) = runBlocking {
        val root = File(temp, "repo con espacios")
        val path = Git.init().setDirectory(root).setInitialBranch("terminal-test").call().use {
            it.repository.directory.absolutePath
        }
        val terminal = TabTerminal(this, File(temp, "settings"))
        try {
            withContext(Dispatchers.Swing) { terminal.toggle(path) { error("External terminal opened") } }
            withTimeout(15000) {
                while (terminal.widget == null) {
                    terminal.status?.let { error(it) }
                    delay(50)
                }
            }
            val widget = checkNotNull(terminal.widget)
            val shell = widget.ttyConnector as RepositoryShell
            shell.resize(TermSize(110, 22))
            shell.write("git symbolic-ref --short HEAD\r")
            withTimeout(20000) {
                while ("terminal-test" !in widget.terminalTextBuffer.getScreenLines()) delay(100)
            }
            withContext(Dispatchers.Swing) {
                terminal.hide()
                assertFalse(terminal.visible)
                terminal.toggle(path) {}
                assertSame(widget, terminal.widget)
                assertTrue(terminal.visible)
            }
            shell.write("exit\r")
            withTimeout(10000) {
                while (terminal.status == null) delay(100)
            }
            assertFalse(shell.process.isAlive)
            withContext(Dispatchers.Swing) { terminal.restart() }
            withTimeout(15000) {
                while (terminal.widget == null) delay(100)
            }
            val second = terminal.widget!!.ttyConnector as RepositoryShell
            assertNotSame(shell, second)
            withContext(Dispatchers.Swing) { terminal.close() }
            withTimeout(10000) { while (second.process.isAlive) delay(50) }
            assertFalse(terminal.visible)
        } finally {
            withContext(Dispatchers.Swing) { terminal.close() }
        }
    }

    @Test
    fun restoresVisibilityAfterShutdownButNotAfterClosingOrHiding(@TempDir temp: File) = runBlocking {
        val settings = File(temp, "preferences")
        val path = Git.init().setDirectory(File(temp, "first")).call().use { it.repository.directory.absolutePath }
        withContext(Dispatchers.Swing) {
            val terminal = TabTerminal(this, settings)
            terminal.toggle(path) {}
            terminal.dispose()
            val restored = TabTerminal(this, settings)
            restored.restore(path) {}
            assertTrue(restored.visible)
            restored.hide()
            restored.dispose()
            restored.restore(path) {}
            assertFalse(restored.visible)
            restored.toggle(path) {}
            restored.dispose()
            restored.restore(File(temp, "another").path) {}
            assertFalse(restored.visible)
            restored.restore(path) {}
            restored.close()
            restored.restore(path) {}
            assertFalse(restored.visible)
        }
    }
}
