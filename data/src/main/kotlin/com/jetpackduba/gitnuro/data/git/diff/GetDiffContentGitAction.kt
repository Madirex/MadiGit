package com.jetpackduba.gitnuro.data.git.diff

import com.jetpackduba.gitnuro.domain.extensions.filePath
import com.jetpackduba.gitnuro.domain.models.EntryContent
import com.jetpackduba.gitnuro.data.git.RawFileManager
import com.jetpackduba.gitnuro.domain.interfaces.IGetDiffContentGitAction
import com.jetpackduba.gitnuro.domain.models.DiffContent
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.diff.DiffAlgorithm
import org.eclipse.jgit.diff.RawText
import org.eclipse.jgit.diff.RawTextComparator
import org.eclipse.jgit.patch.FileHeader
import org.eclipse.jgit.treewalk.FileTreeIterator
import org.eclipse.jgit.treewalk.TreeWalk
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.treewalk.AbstractTreeIterator
import org.eclipse.jgit.treewalk.filter.PathFilter
import java.io.ByteArrayOutputStream
import java.io.InvalidObjectException
import javax.inject.Inject

class GetDiffContentGitAction @Inject constructor(
    private val rawFileManager: RawFileManager,
) : IGetDiffContentGitAction {
    override operator fun invoke(
        repository: Repository,
        diffEntry: DiffEntry,
        oldTreeIterator: AbstractTreeIterator?,
        newTreeIterator: AbstractTreeIterator?,
    ): DiffContent {
        val outputStream = ByteArrayOutputStream() // Dummy output stream used for the diff formatter
        DiffFormatter(outputStream).use { diffFormatter ->
            diffFormatter.apply {
                setRepository(repository)
                pathFilter = PathFilter.create(diffEntry.filePath)
            }

            if (oldTreeIterator != null && newTreeIterator != null) {
                diffFormatter.scan(oldTreeIterator, newTreeIterator)
            }

            val fileHeader = diffFormatter.toFileHeader(diffEntry)

            val rawOld = rawFileManager.getRawContent(
                repository,
                DiffEntry.Side.OLD,
                diffEntry,
                oldTreeIterator,
                newTreeIterator
            )
            val rawNew = rawFileManager.getRawContent(
                repository,
                DiffEntry.Side.NEW,
                diffEntry,
                oldTreeIterator,
                newTreeIterator
            )

            if (rawOld == EntryContent.InvalidObjectBlob || rawNew == EntryContent.InvalidObjectBlob)
                throw InvalidObjectException("Invalid object in diff format")

            if (newTreeIterator is FileTreeIterator && rawOld is EntryContent.Text && rawNew is EntryContent.Text &&
                fileHeader.patchType == FileHeader.PatchType.UNIFIED) {
                val worktree = unfilteredText(repository, diffEntry.newPath, rawOld.rawText, rawNew.rawText)
                if (worktree != null) {
                    val edits = DiffAlgorithm.getAlgorithm(DiffAlgorithm.SupportedAlgorithm.HISTOGRAM)
                        .diff(RawTextComparator.DEFAULT, rawOld.rawText, worktree)
                    return DiffContent(FileHeader(fileHeader.buffer, edits, fileHeader.patchType), rawOld, EntryContent.Text(worktree))
                }
            }
            return DiffContent(fileHeader, rawOld, rawNew)
        }
    }

    // Git's automatic CRLF conversion leaves existing CRLF index entries alone.
    // JGit's working-tree content source can strip CR even for these entries.
    private fun unfilteredText(repo: Repository, path: String, old: RawText, filtered: RawText): RawText? {
        val bytes = filtered.rawContent
        if (!RawText.isCrLfText(old.rawContent) || RawText.isCrLfText(bytes)) return null
        val file = repo.workTree.toPath().resolve(path)
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS) || Files.size(file) !in (bytes.size + 1L)..(bytes.size + filtered.size().toLong())) return null
        TreeWalk(repo).use { walk ->
            walk.addTree(FileTreeIterator(repo))
            walk.isRecursive = true
            walk.filter = PathFilter.create(path)
            if (!walk.next()) return null
            val attrs = walk.attributes
            if (attrs.isSet("text") || attrs.containsKey("eol") || attrs.containsKey("filter")) return null
        }
        val original = Files.readAllBytes(file)
        var index = 0
        for (i in original.indices) {
            if (original[i] == 13.toByte() && original.getOrNull(i + 1) == 10.toByte()) continue
            if (index >= bytes.size || original[i] != bytes[index++]) return null
        }
        return if (index == bytes.size) RawText(original) else null
    }
}
