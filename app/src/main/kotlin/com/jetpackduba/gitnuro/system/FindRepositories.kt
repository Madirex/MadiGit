package com.jetpackduba.gitnuro.system

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

internal suspend fun findRepositories(root: Path): List<Path> = withContext(Dispatchers.IO) {
    val repositories = mutableListOf<Path>()
    Files.walkFileTree(root.toAbsolutePath().normalize(), object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
            ensureActive()
            if (dir.fileName?.toString() == ".git") {
                if (Files.isRegularFile(dir.resolve("HEAD"))) repositories.add(dir.parent)
                return FileVisitResult.SKIP_SUBTREE
            }
            return FileVisitResult.CONTINUE
        }

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            ensureActive()
            if (attrs.isRegularFile && file.fileName.toString() == ".git" && attrs.size() <= 65536) {
                // Worktrees and submodules point to their metadata with a gitfile.
                try {
                    val line = Files.newBufferedReader(file).use { it.readLine() }
                    if (line != null && line.startsWith("gitdir: ") && line.length > 8) {
                        val target = file.resolveSibling(line.removePrefix("gitdir: "))
                        if (Files.isRegularFile(target.resolve("HEAD"))) repositories.add(file.parent)
                    }
                } catch (_: IOException) {
                    // Ignore unreadable gitfiles.
                } catch (_: java.nio.file.InvalidPathException) {
                    // Ignore invalid gitdir pointers.
                }
            }
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE
        override fun postVisitDirectory(dir: Path, exc: IOException?) = FileVisitResult.CONTINUE
    })
    repositories.sorted()
}
