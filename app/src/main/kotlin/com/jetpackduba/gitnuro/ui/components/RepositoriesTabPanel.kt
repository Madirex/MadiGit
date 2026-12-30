@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.jetpackduba.gitnuro.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material.icons.filled.InsertEmoticon
import com.jetpackduba.gitnuro.common.currentOs
import com.jetpackduba.gitnuro.common.OS
import java.awt.Robot
import java.awt.event.KeyEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jetpackduba.gitnuro.app.generated.resources.Res
import com.jetpackduba.gitnuro.app.generated.resources.close
import com.jetpackduba.gitnuro.ui.ClosedGroup
import com.jetpackduba.gitnuro.extensions.handMouseClickable
import com.jetpackduba.gitnuro.domain.extensions.openFileInFolder
import com.jetpackduba.gitnuro.extensions.handOnHover
import com.jetpackduba.gitnuro.extensions.onMiddleMouseButtonClick
import com.jetpackduba.gitnuro.ui.components.tooltip.InstantTooltip
import com.jetpackduba.gitnuro.viewmodels.RepositoryTabViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.KeyboardFocusManager
import org.jetbrains.compose.resources.painterResource
import java.io.File
import java.util.UUID

private typealias RepoTab = TabInformation<RepositoryTabViewModel>
@Composable
private fun RevealItem(state: LazyListState, keys: List<String>, key: String?) {
    LaunchedEffect(key, keys) {
        val index = keys.indexOf(key)
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none {
                it.index == index && it.offset >= 0 && it.offset + it.size <= state.layoutInfo.viewportEndOffset
            }) state.scrollToItem(index)
    }
}

private enum class Edit { TAB, CREATE, NEW_GROUP, GROUP }

private val groupColors = listOf(DEFAULT_GROUP_COLOR, 0x8655E8, 0xD74693, 0xE04C4C, 0xF58A32, 0xE2B72C, 0x26AA69, 0x16A5AE)
private fun groupColor(rgb: Int) = Color(rgb or 0xFF000000.toInt())
private fun Color.contrastingText() = if (luminance() > .179f) Color.Black else Color.White
private data class Editor(val mode: Edit, val key: String, val selection: Set<String>)

@Composable
internal fun TabsRow(
    tabs: List<RepoTab>,
    defaultTabName: String,
    currentTab: RepoTab?,
    onTabSelected: (RepoTab) -> Unit,
    onTabClosed: (RepoTab) -> Unit,
    layoutState: TabLayoutState,
    onGroupDeleted: (ClosedGroup, Set<RepoTab>) -> Unit,
    onMoveTab: (Int, Int) -> Unit,
    onAddNewTab: () -> Unit,
) {
    val store = layoutState.store
    val saved = layoutState.saved
    val initialized = remember { mutableSetOf<String>() }
    val migrate = remember { saved.styles.keys.toMutableSet() }
    val roots = mutableMapOf<String, File>()
    val byId = linkedMapOf<String, RepoTab>()
    for (tab in tabs) {
        val state by tab.data.repositorySelectionState.collectAsState()
        val root = remember(tab, state) { tabRoot(tab.data.tabPath) }
        val id = tabId(root, tab, byId.keys)
        byId[id] = tab
        if (root != null) roots[id] = root
    }
    val ids = byId.keys.toList()
    val tabScope = rememberCoroutineScope()
    val groupsEnabled = TabPreferences.shared.groups
    val pendingEnabled = TabPreferences.shared.pending
    val repositories = roots.values.toSet()
    var showPending by remember(pendingEnabled, repositories.isEmpty()) { mutableStateOf(false) }
    val results = remember(showPending, repositories) { mutableStateMapOf<File, PendingWork?>() }
    if (showPending) {
        for ((id, root) in roots.entries.distinctBy { it.value }) {
            val tab = byId.getValue(id)
            key(root) {
                LaunchedEffect(tab, repositories) {
                    observePendingWork(root, tab.data.pendingRefreshes).collect { results[root] = it }
                }
            }
        }
    }
    val checked = results.mapNotNull { (root, report) -> report?.let { root to it } }.toMap()
    val fresh = ids.filterNot { it in initialized }.toSet()
    val layout = remember(ids, saved) {
        var next = saved
        for (id in fresh) {
            val tab = byId.getValue(id)
            val root = roots[id]
            if (root != null) next = runCatching { store.restore(next, id, root) }.getOrDefault(next)
            val pending = if (root != null) "new:" + System.identityHashCode(tab) else null
            next = next.inherit(id, pending, tab.data.initialGroup)
        }
        next.copy(styles = next.styles.filterKeys { !it.startsWith("new:") || it in byId })
    }
    fun applyLayout(next: TabLayout, initialize: Set<String> = emptySet()) {
        layoutState.applyLayout(next, initialize)
    }
    SideEffect {
        initialized.retainAll(ids.toSet())
        initialized.addAll(fresh)
        if (layout != saved || migrate.isNotEmpty() || fresh.any { it in layout.styles }) {
            applyLayout(layout, fresh + migrate)
            migrate.clear()
        }
        for ((id, tab) in byId) {
            if (id.startsWith("new:")) tab.data.initialGroup = layout.style(id).group
        }
    }
    val current = byId.entries.firstOrNull { it.value == currentTab }?.key
    val currentGroup = if (groupsEnabled) current?.let { layout.style(it).group } else null
    val activeGroups = if (groupsEnabled) layout.activeGroups(ids) else emptyList()
    val visible = if (groupsEnabled) layout.members(ids, currentGroup) else ids
    val ungrouped = layout.members(ids, null)
    val headers = if (groupsEnabled) layout.headers(ids) else emptyList()
    val groupState = rememberLazyListState()
    val tabState = rememberLazyListState()
    val lastVisited = remember { mutableMapOf<String, String>() }
    var selected by remember(groupsEnabled) { mutableStateOf(emptySet<String>()) }
    var menu by remember { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<Editor?>(null) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var grabX by remember { mutableFloatStateOf(0f) }
    var dragWidth by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf<String?>(null) }
    var edge by remember { mutableIntStateOf(0) }
    var overGroups by remember { mutableStateOf(false) }
    val activeHeader = currentGroup ?: UNGROUPED

    LaunchedEffect(current, currentGroup) {
        if (current != null) lastVisited[activeHeader] = current
    }
    LaunchedEffect(visible) { selected = selected.intersect(visible.toSet()) }
    RevealItem(groupState, headers, activeHeader)
    RevealItem(tabState, visible, current)
    LaunchedEffect(edge, overGroups) {
        val state = if (overGroups) groupState else tabState
        while (edge != 0) {
            state.scrollBy(edge * 12f)
            delay(16)
        }
    }

    fun selectHeader(id: String) {
        selected = emptySet()
        val members = layout.members(ids, id.takeUnless { it == UNGROUPED })
        val next = lastVisited[id]?.takeIf { it in members } ?: members.firstOrNull()
        if (next != null) onTabSelected(byId.getValue(next))

    }

    fun drop(id: String, onto: String?) {
        if (id == onto || onto == null) return
        when {
            id in headers -> applyLayout(layout.moveGroup(ids, id, onto))
            onto in headers -> {
                val moving = if (id in selected) selected else setOf(id)
                applyLayout(layout.assign(moving, onto.takeUnless { it == UNGROUPED }))
            }
            else -> {
                val from = ids.indexOf(id)
                val to = ids.indexOf(onto)
                if (from >= 0 && to >= 0) onMoveTab(from, to)
            }
        }
        selected = emptySet()
    }

    fun Modifier.dragRow(top: Boolean) = pointerInput(ids, layout, currentGroup, selected, top, groupsEnabled) {
        fun hit(groups: Boolean, x: Float): String? {
            val state = if (groups) groupState else tabState
            return state.layoutInfo.visibleItemsInfo.firstOrNull {
                x >= it.offset && x < it.offset + it.size
            }?.key as? String
        }
        awaitEachGesture {
            val down = awaitFirstDown(false, PointerEventPass.Initial)
            val id = hit(top, down.position.x) ?: return@awaitEachGesture
            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            if (top) {
                val item = groupState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id } ?: return@awaitEachGesture
                grabX = down.position.x - item.offset
                dragWidth = item.size
            }
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.first()
                    val pos = change.position
                    if (dragging == null && (pos - down.position).getDistance() > viewConfiguration.touchSlop) {
                        dragging = id
                    }
                    if (dragging != null) {
                        change.consume()
                        dragX = pos.x
                        overGroups = top || (headers.isNotEmpty() && pos.y < 0)
                        val row = if (overGroups) groupState else tabState
                        val end = row.layoutInfo.viewportEndOffset
                        target = hit(overGroups, pos.x) ?: when {
                            pos.x < 0 -> if (overGroups) headers.firstOrNull() else visible.firstOrNull()
                            top && pos.x >= (row.layoutInfo.visibleItemsInfo.lastOrNull()?.offset ?: end) -> headers.lastOrNull()
                            pos.x >= end -> if (overGroups) headers.lastOrNull() else visible.lastOrNull()
                            else -> null
                        }
                        edge = when {
                            pos.x < 20 -> -1
                            pos.x > end - 20 -> 1
                            else -> 0
                        }
                    }
                    if (!change.pressed) {
                        if (dragging != null) drop(id, target)
                        break
                    }
                }
            } finally {
                dragging = null
                target = null
                edge = 0
            }
        }
    }

    @Composable
    fun PendingButton() {
        val checking = showPending && results.size < repositories.size
        val hint = if (showPending) "Hide pending results"
            else "Check open repositories with a remote for changes and unpublished commits"
        InstantTooltip(hint) {
            TextButton(
                onClick = { showPending = !showPending },
                enabled = repositories.isNotEmpty(),
                modifier = Modifier.height(36.dp),
                colors = ButtonDefaults.textButtonColors(
                    backgroundColor = if (showPending) MaterialTheme.colors.primary.copy(alpha = .14f)
                        else Color.Transparent,
                ),
            ) {
                if (checking) CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.Schedule, null, Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text(when {
                    !showPending -> "Check pending"
                    checking -> "Checking…"
                    checked.isEmpty() -> "No remotes"
                    else -> checked.values.summary()
                })
            }
        }
    }

    Column {
        if (groupsEnabled && ids.isNotEmpty()) {
            if (groupState.canScrollBackward || groupState.canScrollForward) {
                HorizontalScrollbar(rememberScrollbarAdapter(groupState), Modifier.fillMaxWidth())
            }
            val from = headers.indexOf(dragging)
            val to = headers.indexOf(target)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    LazyRow(state = groupState, modifier = Modifier.height(42.dp).weight(1f, false).dragRow(true)) {
                        items(headers, key = { it }) { id ->
                            val group = layout.groups[id]
                            val active = activeHeader == id
                            val color = group?.let { groupColor(it.color) } ?: MaterialTheme.colors.primaryVariant
                            val ink = if (active) color.contrastingText() else MaterialTheme.colors.onBackground
                            val image = remember(group?.image) { decodeTabImage(group?.image) }
                            val members = if (group == null) ungrouped else layout.members(ids, id)
                            val reports = members.mapNotNull { roots[it] }.distinct().mapNotNull { checked[it] }
                            val lifted = dragging == id
                            val index = headers.indexOf(id)
                            val shift = when {
                                from < 0 || to < 0 -> 0
                                index > from && index <= to -> -dragWidth
                                index < from && index >= to -> dragWidth
                                else -> 0
                            }
                            val offset by animateFloatAsState(shift.toFloat(), tween(if (from < 0) 0 else 145))
                            Box(Modifier.zIndex(if (lifted) 1f else 0f).padding(vertical = 3.dp).fillMaxHeight()
                                .graphicsLayer {
                                    val left = groupState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }?.offset ?: 0
                                    translationX = if (lifted) dragX - grabX - left else offset
                                    translationY = if (lifted) -1.dp.toPx() else 0f
                                    shadowElevation = if (lifted) 8.dp.toPx() else 0f
                                    shape = RoundedCornerShape(if (lifted) 8.dp else 4.dp)
                                    clip = true
                                }.onPointerEvent(PointerEventType.Press) {
                                if (group != null && it.buttons.isSecondaryPressed) menu = id
                            }) {
                                Row(
                                    Modifier.fillMaxHeight().widthIn(max = 230.dp)
                                        .background(MaterialTheme.colors.surface)
                                        .background(if (active) color else color.copy(alpha = if (lifted) .30f else .12f))
                                        .handMouseClickable { selectHeader(id) }
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    if (image != null) Image(image, group?.name, Modifier.size(20.dp))
                                    val label = group?.label ?: "Ungrouped"
                                    if (label.isNotBlank()) Text(label, Modifier.weight(1f, false), color = ink,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.body2)
                                    Text(members.size.toString(), color = ink, style = MaterialTheme.typography.caption)
                                    if (reports.any { it.pending || it.failed }) {
                                        GroupPendingIcon(reports.any { it.failed }, reports.summary(), ink)
                                    }
                                }
                                Box(Modifier.matchParentSize().drawBehind {
                                    drawRect(color, size = androidx.compose.ui.geometry.Size(size.width, 3.dp.toPx()))
                                })
                                if (id == target && from < 0) Box(Modifier.matchParentSize().border(2.dp, ink, RoundedCornerShape(4.dp)))
                                if (group != null && menu == id) {
                                    DropdownMenu(expanded = true, onDismissRequest = { menu = null }) {
                                        DropdownMenuItem({ menu = null; editor = Editor(Edit.GROUP, id, emptySet()) }) {
                                            Text("Customize group")
                                        }
                                        DropdownMenuItem({
                                            menu = null
                                            val snapshot = ClosedGroup.capture(layout, id, ids,
                                                current?.takeIf { it in members } ?: lastVisited[id],
                                                roots.mapValues { it.value.absolutePath })
                                            val deletion = layout.deleteGroup(id)
                                            applyLayout(deletion.layout)
                                            if (current in deletion.emptyTabs) {
                                                members.firstOrNull { it in roots }?.let { onTabSelected(byId.getValue(it)) }
                                            }
                                            onGroupDeleted(snapshot, deletion.emptyTabs.mapNotNull { byId[it] }.toSet())
                                            lastVisited.remove(id)
                                            selected = emptySet()
                                        }) { Text("Delete Group") }
                                    }
                                }
                            }
                        }
                    }
                    InstantTooltip("Create a group with a new tab") {
                        IconButton(
                            onClick = { editor = Editor(Edit.NEW_GROUP, UUID.randomUUID().toString(), emptySet()) },
                            enabled = currentTab != null,
                            modifier = Modifier.size(36.dp).handOnHover(),
                        ) {
                            Icon(Icons.Default.Add, "Create group", tint = MaterialTheme.colors.primaryVariant)
                        }
                    }
                }
                if (pendingEnabled) PendingButton()
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            LazyRow(
                state = tabState,
                modifier = Modifier.height(36.dp).weight(1f, false).dragRow(false),
            ) {
                items(visible, key = { it }) { id ->
                    val tab = byId.getValue(id)
                    val style = layout.style(id)
                    var ctrl by remember { mutableStateOf(false) }
                    Box(Modifier.fillMaxHeight().onPointerEvent(PointerEventType.Press) {
                        ctrl = groupsEnabled && it.keyboardModifiers.isCtrlPressed
                        if (it.buttons.isSecondaryPressed) {
                            if (id !in selected) selected = emptySet()
                            menu = id
                        }
                    }) {
                        val name by tab.name.collectAsState()
                        val path by tab.extraInfo.collectAsState()
                        val image = remember(style.image) { decodeTabImage(style.image) }
                        val report = checked[roots[id]]
                        val tooltip = listOfNotNull(path?.ifBlank { null } ?: name, report?.description).joinToString("\n")
                        InstantTooltip(tooltip, enabled = id in roots && tooltip.isNotBlank()) {
                            Tab(
                                modifier = Modifier.alpha(if (dragging == id) .5f else 1f),
                                title = style.title(name ?: defaultTabName, image != null),
                                image = image,
                                report = report,
                                compact = style.iconOnly && (image != null || style.icon.isNotBlank()),
                                isSelected = currentTab == tab,
                                onClick = {
                                    if (ctrl) selected = if (id in selected) selected - id else selected + id
                                    else {
                                        selected = emptySet()
                                        onTabSelected(tab)
                                    }
                                },
                                onCloseTab = {
                                    if (currentTab == tab && visible.size > 1) {
                                        val index = visible.indexOf(id)
                                        val neighbor = visible[if (index > 0) index - 1 else 1]
                                        onTabSelected(byId.getValue(neighbor))
                                    }
                                    onTabClosed(tab)
                                }
                            )
                        }
                        if (id in selected || id == target) {
                            val highlight = MaterialTheme.colors.onBackground
                            Box(Modifier.matchParentSize().background(highlight.copy(alpha = .14f)).border(2.dp, highlight))
                        }
                        if (menu == id) {
                            val selection = if (id in selected) selected else setOf(id)
                            TabMenu(selection.size, activeGroups.filterNot { it == currentGroup }.associateWith {
                                layout.groups.getValue(it).label.ifBlank { "Group " + (activeGroups.indexOf(it) + 1) }
                            }, currentGroup != null, groupsEnabled,
                                openDirectory = roots[id]?.let { root ->
                                    { tabScope.launch(Dispatchers.IO) { root.openFileInFolder() }; Unit }
                                },
                                onDismiss = { menu = null },
                                edit = { editor = Editor(it, id, selection) },
                                assign = { applyLayout(layout.assign(selection, it)); selected = emptySet() })
                        }
                    }
                }
            }
            IconButton(onClick = {
                if (currentGroup != null && currentTab != null) currentTab.data.addTabInGroup(currentGroup)
                else onAddNewTab()
            }, modifier = Modifier.size(36.dp).handOnHover()) {
                Icon(Icons.Default.Add, "New tab", tint = MaterialTheme.colors.primaryVariant)
            }
            if (!groupsEnabled && pendingEnabled) PendingButton()
        }
        if (tabState.canScrollBackward || tabState.canScrollForward) {
            HorizontalScrollbar(rememberScrollbarAdapter(tabState), Modifier.fillMaxWidth())
        }
        if (layoutState.saveFailed) Text("Could not save tab settings", color = MaterialTheme.colors.error)
    }
    editor?.let { edit ->
        TabEditor(edit.mode, layout.style(edit.key), layout.groups[edit.key],
            onDismiss = { editor = null },
            save = { name, icon, image, color, iconOnly ->
                val group = TabGroup(name, layout.groups[edit.key]?.order ?: 0, icon, image, color)
                applyLayout(when (edit.mode) {
                    Edit.TAB -> layout.customize(edit.key, name, icon, image, iconOnly)
                    Edit.CREATE -> layout.createGroup(edit.selection, group)
                    Edit.NEW_GROUP -> layout.addGroup(edit.key, group)
                    Edit.GROUP -> layout.updateGroup(edit.key, group)
                })
                if (edit.mode == Edit.NEW_GROUP) {
                    currentTab?.data?.addTabInGroup(edit.key)
                } else if (edit.mode == Edit.CREATE && current !in edit.selection) {
                    edit.selection.firstNotNullOfOrNull { byId[it] }?.let(onTabSelected)
                }
                selected = emptySet()
                editor = null
            })
    }
}

@Composable
private fun TabMenu(
    count: Int, groups: Map<String, String>, grouped: Boolean, groupsEnabled: Boolean,
    openDirectory: (() -> Unit)?, onDismiss: () -> Unit,
    edit: (Edit) -> Unit, assign: (String?) -> Unit,
) {
    var choosing by remember { mutableStateOf(false) }
    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        if (choosing) {
            DropdownMenuItem({ choosing = false }) { Text("← Back") }
            Divider()
            groups.forEach { (id, name) ->
                DropdownMenuItem({ onDismiss(); assign(id) }) { Text(name) }
            }
        } else {
            DropdownMenuItem({ onDismiss(); edit(Edit.TAB) }) { Text("Customize tab") }
            if (openDirectory != null) DropdownMenuItem({ onDismiss(); openDirectory() }) { Text("Open directory") }
            if (groupsEnabled) DropdownMenuItem({ onDismiss(); edit(Edit.CREATE) }) { Text("Create group ($count)") }
            if (groups.isNotEmpty()) DropdownMenuItem({ choosing = true }) { Text("Move to another group…") }
            if (grouped) DropdownMenuItem({ onDismiss(); assign(null) }) { Text("Remove from group") }
        }
    }
}

private fun openWindowsEmojiPicker(): Boolean = runCatching {
    val robot = Robot()
    robot.keyPress(KeyEvent.VK_WINDOWS)
    try {
        robot.keyPress(KeyEvent.VK_PERIOD)
        robot.keyRelease(KeyEvent.VK_PERIOD)
    } finally {
        robot.keyRelease(KeyEvent.VK_WINDOWS)
    }
}.isSuccess

@Composable
private fun TabEditor(
    mode: Edit, style: TabStyle, group: TabGroup?, onDismiss: () -> Unit, save: (String, String, String?, Int, Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(if (mode == Edit.TAB) style.name else group?.name.orEmpty()) }
    var icon by remember { mutableStateOf(if (mode == Edit.TAB) style.icon else group?.icon.orEmpty()) }
    var image by remember { mutableStateOf(if (mode == Edit.TAB) style.image else group?.image) }
    var iconOnly by remember { mutableStateOf(style.iconOnly) }
    var hex by remember { mutableStateOf("%06X".format(group?.color ?: DEFAULT_GROUP_COLOR)) }
    val color = hex.takeIf { it.length == 6 }?.toIntOrNull(16)
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val emojiFocus = remember { FocusRequester() }
    var emojiField by remember { mutableStateOf(TextFieldValue(icon)) }
    var pickerFailed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (mode) {
            Edit.TAB -> "Customize tab"
            Edit.CREATE, Edit.NEW_GROUP -> "Create group"
            Edit.GROUP -> "Customize group"
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true,
                    enabled = mode != Edit.TAB || !iconOnly || (icon.isBlank() && image == null),
                    label = { Text(if (mode == Edit.TAB) "Custom name (optional)" else "Group name") })
                if (mode != Edit.TAB) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        groupColors.forEach { rgb ->
                            val swatch = groupColor(rgb)
                            Box(Modifier.size(28.dp).background(swatch, CircleShape)
                                .handMouseClickable { hex = "%06X".format(rgb) }, contentAlignment = Alignment.Center) {
                                if (rgb == color) Text("✓", color = swatch.contrastingText())
                            }
                        }
                    }
                    OutlinedTextField(hex, { input ->
                        hex = input.removePrefix("#").uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                    }, singleLine = true, label = { Text("Group color · #RRGGBB") }, isError = color == null,
                        leadingIcon = { Box(Modifier.size(18.dp).background(groupColor(color ?: DEFAULT_GROUP_COLOR), CircleShape)) })
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val preview = remember(image) { decodeTabImage(image) }
                    if (preview != null) Image(preview, "Custom icon", Modifier.size(36.dp))
                    OutlinedButton(enabled = !loading, onClick = {
                        val dialog = FileDialog(KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
                            as? java.awt.Frame, "Choose icon", FileDialog.LOAD)
                        val file = try {
                            dialog.isVisible = true
                            dialog.files.firstOrNull()
                        } finally {
                            dialog.dispose()
                        }
                        if (file != null) {
                            loading = true
                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) { runCatching { importTabImage(file) } }
                                    failed = result.isFailure
                                    result.getOrNull()?.let { image = it; icon = ""; emojiField = TextFieldValue() }
                                } finally {
                                    loading = false
                                }
                            }
                        }
                    }) { Text(if (image == null) "Choose image…" else "Change image…") }
                    if (image != null) TextButton(onClick = { image = null; failed = false }) { Text("Remove") }
                }
                Text(if (failed) "Cannot read this image. Try PNG or JPG (up to 10 MB, 4096 × 4096)."
                    else "PNG, JPG, WebP or ICO · Up to 10 MB, 4096 × 4096",
                    color = if (failed) MaterialTheme.colors.error else MaterialTheme.colors.onSurface,
                    style = MaterialTheme.typography.caption)
                OutlinedTextField(
                    value = emojiField,
                    onValueChange = { value ->
                        if (value.text.length <= 32) {
                            if (value.text != emojiField.text) {
                                image = null
                                icon = value.text
                                failed = false
                                pickerFailed = false
                            }
                            emojiField = value
                        }
                    },
                    modifier = Modifier.focusRequester(emojiFocus),
                    singleLine = true,
                    label = { Text("Or use an emoji") },
                    trailingIcon = if (currentOs == OS.WINDOWS) {
                        {
                            IconButton(onClick = {
                                emojiFocus.requestFocus()
                                emojiField = emojiField.copy(selection = TextRange(0, emojiField.text.length))
                                val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
                                scope.launch {
                                    withFrameNanos { }
                                    if (owner?.isActive == true) pickerFailed = !openWindowsEmojiPicker()
                                }
                            }) {
                                Icon(Icons.Default.InsertEmoticon, "Open Windows emoji picker")
                            }
                        }
                    } else null,
                )
                if (pickerFailed) Text("Press Win + . to choose an emoji.", style = MaterialTheme.typography.caption)
                if (mode == Edit.TAB) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = iconOnly && (icon.isNotBlank() || image != null),
                            onCheckedChange = { iconOnly = it },
                            enabled = icon.isNotBlank() || image != null,
                        )
                        Text("Show icon only")
                    }
                    Text("Leave the custom name blank to use the repository name.", style = MaterialTheme.typography.caption)
                } else {
                    Text("Use a name, an icon, or both.", style = MaterialTheme.typography.caption)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { save(name.trim(), icon.trim(), image, color ?: DEFAULT_GROUP_COLOR, iconOnly) },
                enabled = !loading && color != null && (mode == Edit.TAB || name.isNotBlank() || icon.isNotBlank() || image != null),
            ) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
@Composable
internal fun GroupPendingIcon(failed: Boolean, description: String, ink: Color) {
    // Keep the popup's layout node out of the parent Row's spacedBy calculation.
    Box(Modifier.size(16.dp)) {
        InstantTooltip(description) {
            WorkIcon(failed, description, ink)
        }
    }
}

@Composable
private fun WorkIcon(failed: Boolean, description: String, ink: Color) {
    Icon(if (failed) Icons.Default.ErrorOutline else Icons.Default.Schedule, description,
        Modifier.size(16.dp), tint = ink)
}

private fun Collection<PendingWork>.summary(): String {
    if (none { it.pending || it.failed }) return "Clean"
    val failures = count { it.failed }
    return "${count { it.pending }} pending" + if (failures > 0) " · $failures failed" else ""
}

@Composable
private fun Tab(
    modifier: Modifier,
    report: PendingWork?,
    title: String,
    image: ImageBitmap?,
    compact: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onCloseTab: () -> Unit,
) {
    val backgroundColor = if (isSelected) MaterialTheme.colors.surface else MaterialTheme.colors.background
    val ink = MaterialTheme.colors.onBackground

    val hoverInteraction = remember { MutableInteractionSource() }
    val isHovered by hoverInteraction.collectIsHoveredAsState()

    Box(
        modifier = modifier
            .widthIn(min = if (compact) 62.dp else 110.dp, max = 240.dp)
            .width(IntrinsicSize.Max)
            .fillMaxHeight()
            .hoverable(hoverInteraction)
            .handMouseClickable { onClick() }
            .onMiddleMouseButtonClick {
                onCloseTab()
            }
            .background(backgroundColor),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (image != null) {
                Image(image, "Tab icon", Modifier.padding(start = 10.dp).size(20.dp))
            }
            if (title.isNotEmpty()) Text(
                text = title,
                modifier = Modifier
                    .padding(start = 10.dp)
                    .weight(1f)
                    .widthIn(max = 720.dp),
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.body2,
                fontWeight = FontWeight.Medium,
                color = ink,
                maxLines = 1,
                softWrap = false,
            )

            if (report != null && (report.pending || report.failed)) {
                Spacer(Modifier.width(6.dp))
                WorkIcon(report.failed, report.description, if (report.failed) MaterialTheme.colors.error
                    else if (backgroundColor.luminance() > .4f) Color(0xFF935000) else Color(0xFFFFBD52))
            }
            IconButton(
                onClick = onCloseTab,
                enabled = isHovered || isSelected,
                modifier = Modifier
                    .alpha(if (isHovered || isSelected) 1f else 0f)
                    .padding(horizontal = 8.dp)
                    .size(14.dp)
            ) {
                Icon(
                    painterResource(Res.drawable.close),
                    contentDescription = null,
                    tint = ink
                )
            }
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(MaterialTheme.colors.primaryVariant)
            )
        }
    }
}
