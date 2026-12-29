package com.jetpackduba.gitnuro.ui.dialogs.settings

import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import com.jetpackduba.gitnuro.ui.components.TabPreferences

@Composable
internal fun TabSettings() {
    val tabs = TabPreferences.shared
    SettingToggle(
        title = "Tab groups",
        subtitle = "Turn off to show all tabs in one row and keep your saved groups.",
        value = tabs.groups,
        onValueChanged = { tabs.update(groups = it) },
    )
    SettingToggle(
        title = "Show Check pending button",
        subtitle = "Check for changes and unpublished commits in repositories with a remote.",
        value = tabs.pending,
        onValueChanged = { tabs.update(pending = it) },
    )
    if (tabs.saveFailed) Text("Could not save tab settings.", color = MaterialTheme.colors.error)
}
