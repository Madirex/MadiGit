package com.jetpackduba.gitnuro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jetpackduba.gitnuro.common.AppConstants
import com.jetpackduba.gitnuro.app.generated.resources.Res
import com.jetpackduba.gitnuro.app.generated.resources.bottom_info_bar_app_version
import com.jetpackduba.gitnuro.app.generated.resources.bottom_info_bar_update_available
import com.jetpackduba.gitnuro.extensions.handMouseClickable
import com.jetpackduba.gitnuro.updates.Update
import com.jetpackduba.gitnuro.updates.PortableUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import com.jetpackduba.gitnuro.updates.MADIGIT_RELEASES
import com.jetpackduba.gitnuro.ui.components.tooltip.InstantTooltip
import org.jetbrains.compose.resources.stringResource

internal val LocalCloseForUpdate = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun BottomInfoBar(
    newUpdate: Update?,
    onOpenUrlInBrowser: (String) -> Unit,
    leadingContent: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .background(MaterialTheme.colors.surface)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingContent?.invoke()

        Spacer(Modifier.weight(1f, true))

        if (newUpdate?.updateAvailable == true) {
            val close = LocalCloseForUpdate.current
            var confirm by remember { mutableStateOf(false) }
            SecondaryButton(
                text = stringResource(Res.string.bottom_info_bar_update_available, newUpdate.appVersion),
                onClick = {
                    if (close != null && PortableUpdater.installation != null) confirm = true
                    else onOpenUrlInBrowser(newUpdate.downloadUrl)
                },
                backgroundButton = MaterialTheme.colors.primary,
                modifier = Modifier.padding(end = 16.dp)
            )
            if (confirm && close != null) {
                UpdateDialog(newUpdate, close, { confirm = false }, onOpenUrlInBrowser)
            }
        }

        Text(
            stringResource(Res.string.bottom_info_bar_app_version, AppConstants.APP_VERSION),
            style = MaterialTheme.typography.body2,
            maxLines = 1,
            modifier = Modifier.handMouseClickable {
                onOpenUrlInBrowser(MADIGIT_RELEASES)
            }
        )
        if (newUpdate?.upstreamAhead == true) {
            var showVersions by remember { mutableStateOf(false) }
            InstantTooltip(text = "Gitnuro ${newUpdate.gitnuroVersion} is ahead of MadiGit") {
                IconButton(onClick = { showVersions = true }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.Info, "Compare versions", Modifier.size(18.dp), tint = MaterialTheme.colors.primary)
                }
            }
            if (showVersions) {
                AlertDialog(
                    onDismissRequest = { showVersions = false },
                    title = { Text("New Gitnuro release") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("MadiGit · installed   ${AppConstants.APP_VERSION}")
                            Text("MadiGit · published   ${newUpdate.appVersion}")
                            Text("Gitnuro · published   ${newUpdate.gitnuroVersion}")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { onOpenUrlInBrowser("https://github.com/JetpackDuba/Gitnuro/releases/latest") }) {
                            Text("Gitnuro release notes")
                        }
                    },
                    confirmButton = { TextButton(onClick = { showVersions = false }) { Text("Close") } },
                )
            }
        }
    }
}

@Composable
private fun UpdateDialog(update: Update, close: () -> Unit, dismiss: () -> Unit, openUrl: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val spanish = Locale.getDefault().language == "es"
    fun label(es: String, en: String) = if (spanish) es else en
    AlertDialog(
        onDismissRequest = { if (!working) dismiss() },
        title = { Text("MadiGit ${update.appVersion}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    working -> {
                        Text(label("Descargando y verificando la actualización…", "Downloading and verifying the update…"))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    failure != null -> {
                        Text(label("No se pudo actualizar. Tu instalación sigue intacta.", "Update failed. Your installation is unchanged."))
                        Text(failure.orEmpty(), style = MaterialTheme.typography.caption)
                        TextButton(onClick = { openUrl(update.downloadUrl) }) { Text(label("Descarga manual", "Manual download")) }
                    }
                    else -> Text(label(
                        "MadiGit se reiniciará y conservará tus preferencias, grupos y pestañas. Termina las operaciones de Git y los comandos de la terminal antes de continuar.",
                        "MadiGit will restart and keep your settings, groups and tabs. Finish any Git operations and terminal commands before continuing."
                    ))
                }
            }
        },
        dismissButton = { if (!working) TextButton(onClick = dismiss) { Text(label("Cancelar", "Cancel")) } },
        confirmButton = {
            if (!working) TextButton(onClick = {
                working = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { PortableUpdater.install(update.appVersion) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failure = e.message ?: e.javaClass.simpleName
                        working = false
                        return@launch
                    }
                    close()
                }
            }) { Text(label("Actualizar y reiniciar", "Update and restart")) }
        },
    )
}
