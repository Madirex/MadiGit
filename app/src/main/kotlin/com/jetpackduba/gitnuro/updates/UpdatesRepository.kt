package com.jetpackduba.gitnuro.updates

import com.jetpackduba.gitnuro.common.AppConstants
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdatesRepository @Inject constructor() {
    // The dependency graph shipped in the portable base calls this constructor.
    constructor(@Suppress("UNUSED_PARAMETER") client: io.ktor.client.HttpClient) : this()

    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()

    private fun latest(endpoint: String): String? {
        val request = HttpRequest.newBuilder(URI.create(endpoint))
            .timeout(Duration.ofSeconds(12))
            .header("User-Agent", "MadiGit/${AppConstants.APP_VERSION}")
            .header("Accept", "application/vnd.github+json")
            .build()
        return try {
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() != 200) return null
            val release = Json.parseToJsonElement(response.body()).jsonObject
            release["tag_name"]?.jsonPrimitive?.content?.takeIf { releaseNumber(it) != null }
        } catch (_: java.io.IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    // Share one pair of requests across all open repositories.
    val hasUpdatesFlow: Flow<Update?> = flow {
        while (currentCoroutineContext().isActive) {
            val published = latest(AppConstants.VERSION_CHECK_URL)
            val upstream = latest("https://api.github.com/repos/JetpackDuba/Gitnuro/releases/latest")
            emit(published?.let { Update(it, upstream) })
            delay(Duration.ofMinutes(15).toMillis())
        }
    }.shareIn(CoroutineScope(SupervisorJob() + Dispatchers.IO), SharingStarted.Lazily, replay = 1)
}
