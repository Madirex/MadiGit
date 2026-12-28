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
import com.jetpackduba.gitnuro.updates.MADIGIT_RELEASES
import com.jetpackduba.gitnuro.ui.components.tooltip.InstantTooltip
import org.jetbrains.compose.resources.stringResource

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
            SecondaryButton(
                text = stringResource(Res.string.bottom_info_bar_update_available, newUpdate.appVersion),
                onClick = { onOpenUrlInBrowser(newUpdate.downloadUrl) },
                backgroundButton = MaterialTheme.colors.primary,
                modifier = Modifier.padding(end = 16.dp)
            )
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
