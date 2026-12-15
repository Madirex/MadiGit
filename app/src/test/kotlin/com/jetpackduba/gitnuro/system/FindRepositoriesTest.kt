package com.jetpackduba.gitnuro.system

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class FindRepositoriesTest {
    @Test
    fun findsRootNestedAndLinkedWorktrees(@TempDir root: Path) = runBlocking {
        val nested = root.resolve("group/nested repo")
        val linked = root.resolve("module")
        val metadata = root.resolve(".git/modules/module")
        for (dir in listOf(root.resolve(".git"), nested.resolve(".git"), metadata, metadata.resolve(".git"))) {
            Files.writeString(Files.createDirectories(dir).resolve("HEAD"), "ref: refs/heads/main")
        }
        Files.writeString(Files.createDirectory(linked).resolve(".git"), "gitdir: ../.git/modules/module\n")

        assertEquals(listOf(root, nested, linked).sorted(), findRepositories(root))
    }

    @Test
    fun skipsInvalidMarkers(@TempDir root: Path) = runBlocking {
        Files.createDirectories(root.resolve("empty/.git"))
        Files.writeString(root.resolve(".git"), "not a gitfile")
        Files.writeString(root.resolve("empty/other.git"), "gitdir: missing")
        assertEquals(emptyList<Path>(), findRepositories(root))
    }
}
