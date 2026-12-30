package com.jetpackduba.gitnuro.data.git.diff

import com.jetpackduba.gitnuro.data.git.RawFileManager
import com.jetpackduba.gitnuro.domain.AppFilesManager
import com.jetpackduba.gitnuro.domain.TempFilesManager
import com.jetpackduba.gitnuro.domain.models.EntryContent
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.dircache.DirCacheIterator
import org.eclipse.jgit.treewalk.FileTreeIterator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class GetDiffContentTest {
    @Test
    fun crlfIndexKeepsRealChangesWithAutoConversion(@TempDir dir: File) {
        Git.init().setDirectory(dir).call().use { git ->
            val repo = git.repository
            val file = File(dir, "test.txt")
            repo.config.setBoolean("core", null, "autocrlf", false)
            file.writeText("one\r\ntwo\r\nthree\r\n")
            git.add().addFilepattern(file.name).call()
            repo.config.setBoolean("core", null, "autocrlf", true)
            val read = GetDiffContentGitAction(RawFileManager(TempFilesManager(AppFilesManager())))
            fun verify(text: String, changed: Int) {
                file.writeText(text)
                val entry = git.diff().call().single()
                val diff = read(repo, entry, DirCacheIterator(repo.readDirCache()), FileTreeIterator(repo))
                val edit = diff.fileHeader.toEditList().single()
                assertEquals(changed, edit.beginA)
                assertEquals(1, edit.lengthA)
                assertEquals(1, edit.lengthB)
                assertEquals(text, String((diff.rawNew as EntryContent.Text).rawText.rawContent))
            }
            verify("one\r\nchanged\r\nthree\r\n", 1)
            verify("one \r\ntwo\r\nthree\r\n", 0)
            verify("one\r\ntwo\r\nthree", 2)
        }
    }
}
