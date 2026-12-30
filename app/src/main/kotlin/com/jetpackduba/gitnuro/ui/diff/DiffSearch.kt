package com.jetpackduba.gitnuro.ui.diff

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.jetpackduba.gitnuro.domain.extensions.removeLineDelimiters
import com.jetpackduba.gitnuro.domain.extensions.replaceTabs
import com.jetpackduba.gitnuro.domain.models.DiffResult
import com.jetpackduba.gitnuro.domain.models.Line
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val LocalDiffSearch = staticCompositionLocalOf { DiffSearchController() }
internal val LocalHighlights = compositionLocalOf<Highlights?> { null }

internal class DiffSearchController {
    var available = false
    var visible by mutableStateOf(false)
    var request by mutableIntStateOf(0)

    fun open() {
        visible = true
        request++
    }

    fun handle(event: KeyEvent): Boolean {
        if (!available || event.type != KeyEventType.KeyDown) return false
        when {
            event.key == Key.F && (event.isCtrlPressed || event.isMetaPressed) &&
                !event.isShiftPressed && !event.isAltPressed -> open()
            event.key == Key.Escape && visible -> visible = false
            else -> return false
        }
        return true
    }
}

internal data class Hit(val row: Int, val line: Line, val start: Int, val end: Int)

internal fun findInDiff(diff: DiffResult.TextDiff, query: String): List<Hit> = buildList {
    if (query.isEmpty()) return@buildList
    // Each hunk starts with one header item in the lazy list.
    var row = 0
    fun scan(line: Line) {
        val text = line.text.replaceTabs().removeLineDelimiters()
        var start = text.indexOf(query, ignoreCase = true)
        while (start >= 0) {
            val end = start + query.length
            add(Hit(row, line, start, end))
            start = text.indexOf(query, end, ignoreCase = true)
        }
    }
    when (diff) {
        is DiffResult.Text -> for (hunk in diff.hunks) {
            row++
            for (line in hunk.lines) {
                scan(line)
                row++
            }
        }
        is DiffResult.TextSplit -> for (hunk in diff.hunks) {
            row++
            for ((left, right) in hunk.lines) {
                if (left != null) scan(left)
                if (right != null && right != left) scan(right)
                row++
            }
        }
    }
}

internal class Highlights(private val hits: Map<Line, List<Hit>>, private val active: Hit) {
    fun applyTo(line: Line, text: AnnotatedString): AnnotatedString {
        val ranges = hits[line] ?: return text
        return AnnotatedString.Builder(text).apply {
            for (hit in ranges) {
                val background = if (hit == active) Color(0xFFFFA534) else Color(0xFFFFE898)
                if (hit.end <= text.length) addStyle(SpanStyle(Color.Black, background = background), hit.start, hit.end)
            }
        }.toAnnotatedString()
    }
}

@Composable
internal fun DiffSearchBar(diff: DiffResult.TextDiff, state: LazyListState): Highlights? {
    val search = LocalDiffSearch.current
    DisposableEffect(search) {
        search.available = true
        onDispose {
            search.available = false
            search.visible = false
        }
    }
    if (!search.visible) return null
    val focus = remember { FocusRequester() }
    var field by remember { mutableStateOf(TextFieldValue()) }
    val query = field.text
    LaunchedEffect(search.request) {
        focus.requestFocus()
        field = field.copy(selection = TextRange(0, query.length))
    }
    var hits by remember(diff, query) { mutableStateOf(emptyList<Hit>()) }
    var index by remember(diff, query) { mutableIntStateOf(0) }
    LaunchedEffect(diff, query) {
        hits = withContext(Dispatchers.Default) { findInDiff(diff, query) }
    }
    fun move(delta: Int) {
        if (hits.isNotEmpty()) index = (index + delta).mod(hits.size)
    }
    val active = hits.getOrNull(index)
    LaunchedEffect(state, active) {
        if (active != null) state.scrollToItem(active.row, -state.layoutInfo.viewportSize.height / 3)
    }
    val color = MaterialTheme.colors.onBackground
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicTextField(
            value = field, onValueChange = { field = it }, singleLine = true,
            modifier = Modifier.weight(1f).background(color.copy(alpha = 0.08f), RoundedCornerShape(5.dp))
                .padding(8.dp).focusRequester(focus).onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                        move(if (it.isShiftPressed) -1 else 1)
                        true
                    } else false
                },
            textStyle = MaterialTheme.typography.body2.copy(color = color),
            cursorBrush = SolidColor(MaterialTheme.colors.primary),
            decorationBox = { input ->
                Box {
                    if (query.isEmpty()) Text("Find in diff", color = color.copy(alpha = 0.65f), style = MaterialTheme.typography.body2)
                    input()
                }
            }
        )
        if (query.isNotEmpty()) Text(if (active == null) "No matches" else "${index + 1} / ${hits.size}", color = color)
        IconButton({ move(-1) }, Modifier.size(28.dp), enabled = active != null) {
            Icon(Icons.Default.KeyboardArrowUp, "Previous match (Shift+Enter)", tint = color)
        }
        IconButton({ move(1) }, Modifier.size(28.dp), enabled = active != null) {
            Icon(Icons.Default.KeyboardArrowDown, "Next match (Enter)", tint = color)
        }
        IconButton({ search.visible = false }, Modifier.size(28.dp)) {
            Icon(Icons.Default.Close, "Close search (Esc)", tint = color)
        }
    }
    val byLine = remember(hits) { hits.groupBy { it.line } }
    return active?.let { Highlights(byLine, it) }
}
