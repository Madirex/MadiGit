package com.jetpackduba.gitnuro.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.jediterm.core.util.TermSize
import com.jediterm.terminal.ProcessTtyConnector
import com.jediterm.terminal.TerminalColor
import com.jediterm.terminal.ui.JediTermWidget
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider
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
        fun start(repository: String): RepositoryShell {
            val root = Git.open(File(repository)).use { it.repository.workTree }
            val windows = File.separatorChar == '\\'
            val command = if (windows) {
                val system = System.getenv("SystemRoot") ?: "C:\\Windows"
                arrayOf(File(system, "System32/WindowsPowerShell/v1.0/powershell.exe").path, "-NoLogo")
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
internal class TabTerminal(private val scope: CoroutineScope) {
    var height by mutableStateOf(268.dp)
    var visible by mutableStateOf(false)
        private set
    var widget by mutableStateOf<JediTermWidget?>(null)
        private set
    var status by mutableStateOf<String?>(null)
        private set

    private var session: Job? = null
    private var directory = ""
    private var external: (() -> Unit)? = null

    fun toggle(path: String, openExternal: () -> Unit) {
        if (path != directory) close()
        directory = path
        external = openExternal
        if (session == null) restart() else visible = !visible
    }

    fun hide() { visible = false }
    fun openExternal() { external?.invoke() }

    fun restart() {
        session?.cancel()
        widget = null
        status = null
        visible = true
        val path = directory
        session = scope.launch(Dispatchers.Swing) {
            var shell: RepositoryShell? = null
            var terminal: JediTermWidget? = null
            try {
                withContext(Dispatchers.IO) { shell = RepositoryShell.start(path) }
                val connector = checkNotNull(shell)
                terminal = JediTermWidget(100, 16, object : DefaultSettingsProvider() {
                    override fun getTerminalFontSize() = 14f
                    override fun getDefaultBackground() = TerminalColor.rgb(21, 24, 31)
                    override fun getDefaultForeground() = TerminalColor.rgb(223, 229, 239)
                })
                terminal.ttyConnector = connector
                terminal.start()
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
        session?.cancel()
        session = null
        external = null
        widget = null
        status = null
        visible = false
    }
}
