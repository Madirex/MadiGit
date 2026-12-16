package com.jetpackduba.gitnuro.ui.diff

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.skia.Data
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM
import org.jetbrains.skia.svg.SVGLengthUnit
import java.io.File
import kotlin.math.roundToInt

private const val MAX_PREVIEW_BYTES = 16 * 1024 * 1024
private const val MAX_SVG_DIMENSION = 1024f

internal fun decodeDiffImage(file: File, contentType: String): ImageBitmap {
    if (contentType != "image/svg+xml" && !file.extension.equals("svg", ignoreCase = true)) {
        return file.readBytes().decodeToImageBitmap()
    }

    val bytes = file.inputStream().use { it.readNBytes(MAX_PREVIEW_BYTES + 1) }
    require(bytes.size <= MAX_PREVIEW_BYTES)
    return Data.makeFromBytes(bytes).use { data ->
        SVGDOM(data).use { svg ->
            val root = requireNotNull(svg.root)
            val viewBox = root.viewBox
            fun dimension(value: Float?, fallback: Float): Float =
                value?.takeIf { it.isFinite() && it > 0 } ?: fallback

            val width = dimension(
                root.width.value.takeUnless { root.width.unit == SVGLengthUnit.PERCENTAGE },
                dimension(viewBox?.width, 300f)
            )
            val height = dimension(
                root.height.value.takeUnless { root.height.unit == SVGLengthUnit.PERCENTAGE },
                dimension(viewBox?.height, 150f)
            )
            val scale = minOf(1f, MAX_SVG_DIMENSION / maxOf(width, height))
            Surface.makeRasterN32Premul(
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1),
            ).use { surface ->
                svg.setContainerSize(width, height)
                surface.canvas.clear(0)
                surface.canvas.scale(scale, scale)
                svg.render(surface.canvas)
                surface.makeImageSnapshot().use { it.toComposeImageBitmap() }
            }
        }
    }
}
