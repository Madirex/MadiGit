package com.jetpackduba.gitnuro.ui.dialogs.settings

import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import com.jetpackduba.gitnuro.ui.components.TabPreferences

@Composable
internal fun TabSettings() {
    val tabs = TabPreferences.shared
    val spanish = java.util.Locale.getDefault().language == "es"
    SettingToggle(
        title = if (spanish) "Grupos de pestañas" else "Tab groups",
        subtitle = if (spanish) "Desactiva para ver todas las pestañas en una fila sin perder tus grupos."
            else "Turn off to show all tabs in one row and keep your saved groups.",
        value = tabs.groups,
        onValueChanged = { tabs.update(groups = it) },
    )
    SettingToggle(
        title = if (spanish) "Mostrar el botón Check pending" else "Show Check pending button",
        subtitle = if (spanish) "Comprueba los cambios y commits pendientes en los repositorios con remoto."
            else "Check for changes and unpublished commits in repositories with a remote.",
        value = tabs.pending,
        onValueChanged = { tabs.update(pending = it) },
    )
    if (tabs.saveFailed) Text(if (spanish) "No se pudieron guardar los ajustes." else "Could not save tab settings.",
        color = MaterialTheme.colors.error)
}
