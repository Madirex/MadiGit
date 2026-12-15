package com.jetpackduba.gitnuro.ui.components

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.File
import java.util.Base64
import javax.imageio.ImageIO

class TabImageTest {
    @Test
    fun storesTransparentThumbnailIndependentOfOriginal(@TempDir dir: File) {
        val source = File(dir, "my icon.png")
        val image = BufferedImage(80, 40, BufferedImage.TYPE_INT_ARGB)
        for (x in 20..79) for (y in 0..39) image.setRGB(x, y, -1)
        ImageIO.write(image, "png", source)
        val icon = importTabImage(source)
        val settings = File(dir, "tabs.properties")
        TabLayout().customize("a", "", "🥕", icon).save(settings)
        source.delete()
        val restored = TabLayout.load(settings).style("a")
        assertEquals("", restored.icon)
        assertEquals(64, decodeTabImage(restored.image)?.width)
        val png = ImageIO.read(Base64.getDecoder().decode(restored.image).inputStream())
        assertEquals(0, png.getRGB(32, 1))
        assertEquals(0, png.getRGB(5, 32))
        assertEquals(-1, png.getRGB(32, 32))
        assertNull(TabLayout.load(settings).customize("a", "", "🥕").style("a").image)
    }

    @Test
    fun rejectsInvalidImage(@TempDir dir: File) {
        val invalid = File(dir, "bad.png").apply { writeText("invalid") }
        assertThrows(Exception::class.java) { importTabImage(invalid) }
        assertNull(decodeTabImage("invalid"))
    }
}
