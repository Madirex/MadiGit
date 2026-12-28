package com.jetpackduba.gitnuro.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.jediterm.core.util.TermSize
import com.jediterm.terminal.ProcessTtyConnector
import com.jetpackduba.gitnuro.domain.AppFilesManager
import java.security.MessageDigest
import com.jediterm.terminal.model.TerminalApplicationTitleListener
import com.pty4j.PtyProcess
import com.pty4j.PtyProcessBuilder
import com.pty4j.WinSize
import kotlinx.coroutines.*
import kotlinx.coroutines.swing.Swing
import org.eclipse.jgit.api.Git
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

internal class RepositoryShell(private val pty: PtyProcess, private val title: String) :
    ProcessTtyConnector(pty, Charsets.UTF_8) {
    private val closed = AtomicBoolean()

    // Both JediTerm and the tab can finish the session.
    override fun close() {
        if (closed.compareAndSet(false, true)) super.close()
    }

    override fun getName() = title

    override fun resize(termSize: TermSize) {
        if (pty.isAlive && termSize.columns > 0 && termSize.rows > 0) {
            pty.winSize = WinSize(termSize.columns, termSize.rows)
        }
    }

    companion object {
        const val READY_TITLE = "MadiGit PowerShell"

        fun start(repository: String): RepositoryShell {
            val root = Git.open(File(repository)).use { it.repository.workTree }
            val windows = File.separatorChar == '\\'
            val command = if (windows) {
                val system = System.getenv("SystemRoot") ?: "C:\\Windows"
                arrayOf(
                    File(system, "System32/WindowsPowerShell/v1.0/powershell.exe").path,
                    "-NoLogo", "-NoExit", "-Command",
                    "[Console]::BackgroundColor='Black'; [Console]::ForegroundColor='Gray'; " +
                        "Clear-Host; [Console]::Title='$READY_TITLE'"
                )
            } else {
                val shell = System.getenv("SHELL")?.takeIf { File(it).isAbsolute && File(it).canExecute() }
                arrayOf(shell ?: "/bin/sh", "-i")
            }
            val environment = System.getenv().toMutableMap()
            environment["TERM"] = "xterm-256color"
            environment["COLORTERM"] = "truecolor"
            environment["PWD"] = root.absolutePath
            val process = PtyProcessBuilder(command)
                .setDirectory(root.absolutePath)
                .setEnvironment(environment)
                .setInitialColumns(100)
                .setInitialRows(16)
                .setUseWinConPty(windows)
                .start()
            return RepositoryShell(process, if (windows) "PowerShell" else File(command[0]).name)
        }
    }
}

/** Owned by the repository tab, not by the visible Compose panel. */
internal class TabTerminal(
    private val scope: CoroutineScope,
    private val preferences: File = File(AppFilesManager().getAppFolder(), "madigit-terminals"),
) {
    var height by mutableStateOf(268.dp)
    var visible by mutableStateOf(false)
        private set
    var widget by mutableStateOf<TerminalWidget?>(null)
        private set
    var status by mutableStateOf<String?>(null)
        private set

    private var session: Job? = null
    private var directory = ""
    private var external: (() -> Unit)? = null

    // Keep auto-open decisions in local application data, never in a cloned repository.
    private fun preference(path: String): File {
        val key = File(path).absoluteFile.normalize().path
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).toHexString()
        return preferences.resolve("$hash.open")
    }

    private fun rememberVisibility() {
        if (directory.isBlank()) return
        runCatching {
            val marker = preference(directory)
            if (visible) {
                preferences.mkdirs()
                marker.createNewFile()
            } else {
                marker.delete()
            }
        }
    }

    fun restore(path: String, openExternal: () -> Unit) {
        external = openExternal
        if (path == directory) return
        dispose()
        directory = path
        external = openExternal
        if (preference(path).isFile) restart()
    }

    fun toggle(path: String, openExternal: () -> Unit) {
        if (path != directory) dispose()
        directory = path
        external = openExternal
        if (session == null) restart() else visible = !visible
        rememberVisibility()
    }

    fun hide() {
        visible = false
        rememberVisibility()
    }
    fun openExternal() { external?.invoke() }

    fun restart() {
        session?.cancel()
        widget = null
        status = null
        visible = true
        val path = directory
        session = scope.launch(Dispatchers.Swing) {
            var shell: RepositoryShell? = null
            var terminal: TerminalWidget? = null
            try {
                withContext(Dispatchers.IO) { shell = RepositoryShell.start(path) }
                val connector = checkNotNull(shell)
                terminal = TerminalWidget()
                terminal.ttyConnector = connector
                // ConPTY can send a light buffer before the PowerShell startup command runs.
                // Let JediTerm consume the clear and color changes before mounting the panel.
                if (File.separatorChar == '\\') {
                    val ready = CompletableDeferred<Unit>()
                    val listener = TerminalApplicationTitleListener { title ->
                        if (title == RepositoryShell.READY_TITLE) ready.complete(Unit)
                    }
                    terminal.terminal.addApplicationTitleListener(listener)
                    try {
                        terminal.start()
                        // A profile may ask for input or override the title.
                        withTimeoutOrNull(5000) { ready.await() }
                    } finally {
                        terminal.terminal.removeApplicationTitleListener(listener)
                    }
                } else {
                    terminal.start()
                }
                widget = terminal
                while (connector.process.isAlive) delay(400)
                status = "Exited (${connector.process.exitValue()})"
                // Keep the output readable until the user restarts or closes the session.
                awaitCancellation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isActive) status = e.message ?: "Could not start terminal"
            } catch (e: LinkageError) {
                if (isActive) status = e.message ?: "Terminal library unavailable"
            } finally {
                terminal?.close()
                withContext(NonCancellable + Dispatchers.IO) {
                    shell?.close()
                }
            }
        }
    }

    fun close() {
        hide()
        dispose()
    }

    fun dispose() {
        session?.cancel()
        session = null
        directory = ""
        external = null
        widget = null
        status = null
        visible = false
    }
}
