package com.jetpackduba.gitnuro.ui.dialogs.settings

import com.jetpackduba.gitnuro.app.generated.resources.Res
import com.jetpackduba.gitnuro.app.generated.resources.settings_entry_layout

// The pinned Windows base exposes its settings as a fixed-size list. Replace only
// the Layout entry before the first window opens, preserving the original controls.
internal fun installPortableTabSettings() {
    val index = settings.indexOfFirst { it is SettingsEntry.Entry && it.name == Res.string.settings_entry_layout }
    val layout = settings[index] as SettingsEntry.Entry
    val entries = settings as MutableList<SettingsEntry>
    entries[index] = layout.copy(content = { state, onAction ->
        TabSettings()
        layout.content(state, onAction)
    })
}
