package com.jetpackduba.gitnuro.updates

import com.jetpackduba.gitnuro.common.AppConstants

internal const val MADIGIT_RELEASES = "https://github.com/Madirex/MadiGit/releases"

private val stableTag = Regex("""[vV]?(\d{1,9})\.(\d{1,9})\.(\d{1,9})""")

internal fun releaseNumber(tag: String): List<Int>? =
    stableTag.matchEntire(tag)?.groupValues?.drop(1)?.map(String::toInt)

internal fun newer(tag: String, reference: String): Boolean {
    val candidate = releaseNumber(tag) ?: return false
    val current = releaseNumber(reference) ?: return false
    for (i in candidate.indices) {
        if (candidate[i] != current[i]) return candidate[i] > current[i]
    }
    return false
}

data class Update(
    val appVersion: String,
    val gitnuroVersion: String?,
) {
    val downloadUrl get() = "$MADIGIT_RELEASES/tag/$appVersion"
    val updateAvailable get() = newer(appVersion, AppConstants.APP_VERSION)
    val upstreamAhead get() = gitnuroVersion != null && newer(gitnuroVersion, appVersion)
}
