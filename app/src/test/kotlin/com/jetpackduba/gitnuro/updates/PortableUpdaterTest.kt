package com.jetpackduba.gitnuro.updates

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PortableUpdaterTest {
    @TempDir lateinit var dir: Path

    private fun extract(version: String = "2.3.1", extra: String? = null, corrupt: Boolean = false) {
        val zip = dir.resolve("release.zip")
        ZipOutputStream(Files.newOutputStream(zip)).use { out ->
            val files = listOfNotNull("MadiGit.exe", "app/madigit.jar", "app/MadiGit.cfg", "runtime/bin/server/jvm.dll", "LICENSE", extra)
            for (file in files) {
                out.putNextEntry(ZipEntry("MadiGit-2.3.1-portable/$file"))
                if (file.endsWith(".cfg")) out.write("java-options=-Djpackage.app-version=$version".toByteArray())
                out.closeEntry()
            }
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(zip))
        val digest = if (corrupt) "bad" else HexFormat.of().formatHex(hash)
        PortableUpdater.verifyAndExtract(zip, "sha256:$digest", "2.3.1", dir.resolve("new"))
    }

    @Test fun stageValidPackage() {
        extract()
        assertTrue(Files.exists(dir.resolve("new/app/madigit.jar")))
    }

    @Test fun rejectCorruptionBeforeWriting() {
        assertThrows(IllegalStateException::class.java) { extract(corrupt = true) }
        assertFalse(Files.exists(dir.resolve("new")))
    }

    @Test fun rejectUnexpectedVersion() {
        assertThrows(IllegalStateException::class.java) { extract(version = "2.3.0") }
    }

    @Test fun rejectEscapingEntry() {
        assertThrows(IllegalArgumentException::class.java) { extract(extra = "../outside") }
        assertFalse(Files.exists(dir.resolve("outside")))
    }

    @Test fun rejectDowngradesAndInvalidTags() {
        for (tag in listOf("1.0.0", "latest", "../2.3.4")) {
            assertThrows(IllegalArgumentException::class.java) { PortableUpdater.install(tag) }
        }
    }
}
