package com.jetpackduba.gitnuro.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jetpackduba.gitnuro.ui.components.tooltip.InstantTooltip
import java.awt.Cursor
import javax.swing.SwingUtilities

@Composable
internal fun TerminalPanel(terminal: TabTerminal) {
    if (!terminal.visible) return
    val density = LocalDensity.current
    val widget = terminal.widget
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val limit = maxHeight * 0.75f
        val minimum = minOf(132.dp, limit)
        Column(Modifier.fillMaxWidth().height(terminal.height.coerceIn(minimum, limit)).background(MaterialTheme.colors.surface)) {
            Box(
                Modifier.fillMaxWidth().height(5.dp)
                    .background(MaterialTheme.colors.onSurface.copy(alpha = 0.12f))
                    .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR)))
                    .draggable(rememberDraggableState { delta ->
                        val height = terminal.height.coerceIn(minimum, limit)
                        terminal.height = (height - with(density) { delta.toDp() }).coerceIn(minimum, limit)
                    }, Orientation.Vertical)
            )
            Row(Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Terminal, null, Modifier.size(18.dp), tint = MaterialTheme.colors.primary)
                Spacer(Modifier.width(8.dp))
                Text(widget?.ttyConnector?.name ?: "Terminal", style = MaterialTheme.typography.subtitle2)
                Spacer(Modifier.width(12.dp))
                Text(
                    terminal.status ?: if (widget == null) "Starting…" else "",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (terminal.status != null) {
                    PanelButton("Restart terminal", Icons.Default.Refresh, terminal::restart)
                }
                PanelButton("Open external terminal", Icons.AutoMirrored.Filled.OpenInNew, terminal::openExternal)
                PanelButton("Hide terminal", Icons.Default.KeyboardArrowDown, terminal::hide)
                PanelButton("Close terminal session", Icons.Default.Close, terminal::close)
            }
            if (widget != null) key(widget) {
                SwingPanel(
                    modifier = Modifier.fillMaxSize(),
                    factory = {
                        widget.background = java.awt.Color(0x15181F)
                        SwingUtilities.invokeLater { widget.requestFocusInWindow() }
                        widget
                    },
                )
            }
        }
    }
}

@Composable
private fun PanelButton(label: String, icon: ImageVector, action: () -> Unit) {
    InstantTooltip(text = label) {
        IconButton(onClick = action, modifier = Modifier.size(30.dp)) {
            Icon(icon, label, Modifier.size(18.dp))
        }
    }
}
