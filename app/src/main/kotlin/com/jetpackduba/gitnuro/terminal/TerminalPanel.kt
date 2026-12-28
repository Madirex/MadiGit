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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.sp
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
    val light = MaterialTheme.colors.isLight
    val surface = Color(terminalBackground(light) or 0xFF000000.toInt())
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val limit = maxHeight * 0.75f
        val minimum = minOf(132.dp, limit)
        Column(Modifier.fillMaxWidth().height(terminal.height.coerceIn(minimum, limit)).background(surface)) {
            Box(
                Modifier.fillMaxWidth().height(5.dp)
                    .background(if (light) Color(0xFFD8DFE9) else Color(0xFF303A49))
                    .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR)))
                    .draggable(rememberDraggableState { delta ->
                        val height = terminal.height.coerceIn(minimum, limit)
                        terminal.height = (height - with(density) { delta.toDp() }).coerceIn(minimum, limit)
                    }, Orientation.Vertical)
            )
            Row(
                Modifier.fillMaxWidth().height(38.dp)
                    .background(if (light) Color(0xFFF2F5FA) else Color(0xFF1C222D))
                    .padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Terminal, null, Modifier.size(19.dp),
                    tint = if (light) Color(0xFF0067A6) else Color(0xFF72CFFF))
                Spacer(Modifier.width(8.dp))
                Text(widget?.ttyConnector?.name ?: "Terminal", color = if (light) Color(0xFF202938) else Color(0xFFF0F4FA),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (widget != null && terminal.status == null) {
                    Spacer(Modifier.width(9.dp))
                    Box(Modifier.size(6.dp).background(if (light) Color(0xFF158353) else Color(0xFF63D8A9), CircleShape))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    terminal.status ?: if (widget == null) "Starting…" else "",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.caption,
                    color = if (light) Color(0xFF48586B) else Color(0xFFBAC9DB),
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
                        widget.applyTheme(light)
                        SwingUtilities.invokeLater { widget.requestFocusInWindow() }
                        widget
                    },
                    update = { it.applyTheme(light) },
                )
            }
        }
    }
}

@Composable
private fun PanelButton(label: String, icon: ImageVector, action: () -> Unit) {
    InstantTooltip(text = label) {
        IconButton(onClick = action, modifier = Modifier.size(34.dp)) {
            Icon(icon, label, Modifier.size(19.dp),
                tint = if (MaterialTheme.colors.isLight) Color(0xFF364457) else Color(0xFFDCE6F5))
        }
    }
}
