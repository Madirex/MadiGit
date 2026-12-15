package com.jetpackduba.gitnuro.ui.components

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.io.File
import java.util.Base64

private const val ICON_SIZE = 64
private const val MAX_BYTES = 10 * 1024 * 1024

// Store only the thumbnail in the tab settings, independent of the original path.
internal fun importTabImage(file: File): String {
    require(file.isFile && file.length() in 1L..MAX_BYTES.toLong())
    val bytes = file.inputStream().use { it.readNBytes(MAX_BYTES + 1) }
    require(bytes.size <= MAX_BYTES)
    return Image.makeFromEncoded(bytes).use { image ->
        require(image.width in 1..4096 && image.height in 1..4096)
        val scale = ICON_SIZE.toFloat() / maxOf(image.width, image.height)
        val width = image.width * scale
        val height = image.height * scale
        val bounds = Rect.makeXYWH((ICON_SIZE - width) / 2, (ICON_SIZE - height) / 2, width, height)
        Surface.makeRasterN32Premul(ICON_SIZE, ICON_SIZE).use { surface ->
            surface.canvas.clear(0)
            surface.canvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
                bounds, SamplingMode.LINEAR, null, true)
            surface.makeImageSnapshot().use { snapshot ->
                checkNotNull(snapshot.encodeToData(EncodedImageFormat.PNG)).use {
                    Base64.getEncoder().encodeToString(it.bytes)
                }
            }
        }
    }
}

internal fun decodeTabImage(encoded: String?): ImageBitmap? {
    if (encoded == null) return null
    return runCatching {
        Image.makeFromEncoded(Base64.getDecoder().decode(encoded)).use {
            require(it.width == ICON_SIZE && it.height == ICON_SIZE)
            it.toComposeImageBitmap()
        }
    }.getOrNull()
}
