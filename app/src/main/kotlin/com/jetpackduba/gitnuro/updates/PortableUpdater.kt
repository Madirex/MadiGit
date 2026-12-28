package com.jetpackduba.gitnuro.updates

import com.jetpackduba.gitnuro.common.AppConstants
import kotlinx.serialization.json.*
import java.net.URI
import java.net.http.*
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Duration
import java.util.Base64
import java.util.HexFormat
import java.util.zip.ZipInputStream

internal object PortableUpdater {
    val installation: Path? by lazy {
        val exe = ProcessHandle.current().info().command().orElse(null)?.let { Path.of(it) }
        exe?.parent?.takeIf {
            exe.fileName.toString().equals("MadiGit.exe", true) &&
                Files.isRegularFile(it.resolve("app/madigit.jar")) &&
                Files.isRegularFile(it.resolve("runtime/bin/server/jvm.dll"))
        }
    }

    private val http by lazy {
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL).build()
    }

    private fun <T> get(url: String, handler: HttpResponse.BodyHandler<T>): T {
        val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(10))
            .header("User-Agent", "MadiGit/${AppConstants.APP_VERSION}").build()
        val response = http.send(request, handler)
        check(response.statusCode() == 200) { "GitHub HTTP ${response.statusCode()}" }
        return response.body()
    }

    fun install(tag: String) {
        require(newer(tag, AppConstants.APP_VERSION))
        val root = checkNotNull(installation)
        val stage = Files.createTempDirectory(root, ".madigit-update-")
        try {
            download(tag, stage)
            launchHelper(root, stage)
        } catch (e: Exception) {
            stage.toFile().deleteRecursively()
            throw e
        }
    }

    internal fun download(tag: String, stage: Path) {
        require(releaseNumber(tag) != null)
        val version = tag.trimStart('v', 'V')
        val name = "MadiGit-Windows-x64-$version.zip"
        val api = "https://api.github.com/repos/Madirex/MadiGit/releases/tags/$tag"
        val release = Json.parseToJsonElement(get(api, HttpResponse.BodyHandlers.ofString())).jsonObject
        check(release["tag_name"]?.jsonPrimitive?.content == tag)
        val asset = release.getValue("assets").jsonArray.map { it.jsonObject }
            .single { it["name"]?.jsonPrimitive?.content == name }
        val digest = asset.getValue("digest").jsonPrimitive.content
        val archive = get("$MADIGIT_RELEASES/download/$tag/$name", HttpResponse.BodyHandlers.ofFile(stage.resolve(name)))
        verifyAndExtract(archive, digest, version, stage.resolve("new"))
        Files.delete(archive)
    }

    internal fun verifyAndExtract(archive: Path, expected: String, version: String, target: Path) {
        val hash = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(archive).use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
        }
        check("sha256:" + HexFormat.of().formatHex(hash.digest()) == expected) { "Invalid SHA-256" }
        val prefix = "MadiGit-$version-portable/"
        ZipInputStream(Files.newInputStream(archive).buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(entry.name.startsWith(prefix))
                val relative = entry.name.removePrefix(prefix)
                require('\\' !in relative && ':' !in relative && ".." !in relative.split('/'))
                val file = target.resolve(relative).normalize()
                require(file.startsWith(target))
                if (entry.isDirectory) Files.createDirectories(file)
                else {
                    Files.createDirectories(file.parent)
                    Files.copy(zip, file)
                }
            }
        }
        for (name in listOf("MadiGit.exe", "app/madigit.jar", "runtime/bin/server/jvm.dll", "LICENSE")) {
            check(Files.isRegularFile(target.resolve(name))) { "Missing $name" }
        }
        check("java-options=-Djpackage.app-version=$version" in Files.readAllLines(target.resolve("app/MadiGit.cfg")))
    }

    internal fun launchHelper(root: Path, stage: Path): Process {
        val script = checkNotNull(javaClass.getResourceAsStream("/Update-MadiGit.ps1"))
            .bufferedReader().use { it.readText() }
        val shell = Path.of(System.getenv("SystemRoot"), "System32/WindowsPowerShell/v1.0/powershell.exe")
        val process = ProcessBuilder(shell.toString(), "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
            "-EncodedCommand", Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE)))
            .directory(root.toFile())
            .apply {
                environment()["MADIGIT_STAGE"] = stage.fileName.toString()
                environment()["MADIGIT_PID"] = ProcessHandle.current().pid().toString()
            }.redirectError(stage.resolve("helper.log").toFile()).start()
        // Only close the application once PowerShell is actually waiting for this process.
        repeat(150) {
            if (Files.exists(stage.resolve("ready"))) return process
            check(process.isAlive) { "Updater failed to start" }
            Thread.sleep(100)
        }
        process.destroyForcibly()
        error("Updater timeout")
    }
}
