package com.jetpackduba.gitnuro.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jetpackduba.gitnuro.domain.AppFilesManager
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

internal class TabPreferences(private val file: File) {
    private val values = Properties().apply {
        if (file.isFile) runCatching { file.inputStream().use { load(it) } }
    }
    var groups by mutableStateOf(values.getProperty("groups")?.toBooleanStrictOrNull() ?: true)
        private set
    var pending by mutableStateOf(values.getProperty("pending")?.toBooleanStrictOrNull() ?: true)
        private set
    var saveFailed by mutableStateOf(false)
        private set

    fun update(groups: Boolean = this.groups, pending: Boolean = this.pending) {
        this.groups = groups
        this.pending = pending
        values.setProperty("groups", groups.toString())
        values.setProperty("pending", pending.toString())
        saveFailed = runCatching {
            val temp = Files.createTempFile(file.parentFile.toPath(), "tab-options", ".tmp")
            try {
                Files.newOutputStream(temp).use { values.store(it, "MadiGit") }
                Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temp)
            }
        }.isFailure
    }

    companion object {
        val shared by lazy { TabPreferences(AppFilesManager().getAppFolder().resolve("madigit-tab-options.properties")) }
    }
}
