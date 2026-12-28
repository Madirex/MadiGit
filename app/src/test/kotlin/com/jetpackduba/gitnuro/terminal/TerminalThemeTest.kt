package com.jetpackduba.gitnuro.terminal

import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.material.darkColors
import androidx.compose.material.lightColors
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import kotlinx.coroutines.*
import kotlinx.coroutines.swing.Swing
import org.eclipse.jgit.api.Git
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.GraphicsEnvironment
import java.awt.image.BufferedImage
import java.io.File

class TerminalThemeTest {
    @Test fun darkStartup(@TempDir temp: File) = verifyTheme(temp, false)
    @Test fun lightStartup(@TempDir temp: File) = verifyTheme(temp, true)

    private fun verifyTheme(temp: File, initialLight: Boolean) = runBlocking {
        assumeFalse(GraphicsEnvironment.isHeadless())
        val path = Git.init().setDirectory(temp).call().use { it.repository.directory.absolutePath }
        val controller = TabTerminal(this, File(temp, "settings"))
        val light = mutableStateOf(initialLight)
        val window = withContext(Dispatchers.Swing) {
            ComposeWindow().apply {
                setSize(960, 620)
                setLocation(-4000, -4000)
                isAutoRequestFocus = false
                setContent {
                    MaterialTheme(colors = if (light.value) lightColors() else darkColors()) {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f).fillMaxWidth())
                            TerminalPanel(controller)
                        }
                    }
                }
                isVisible = true
                controller.toggle(path) {}
            }
        }
        try {
            withTimeout(15000) {
                while (controller.widget?.isShowing != true) delay(3)
            }
            val widget = checkNotNull(controller.widget)
            val image = BufferedImage(1200, 480, BufferedImage.TYPE_INT_RGB)
            val graphics = image.createGraphics()
            try {
                suspend fun checkFrame() = withContext(Dispatchers.Swing) {
                    val expected = terminalBackground(light.value)
                    assertEquals(expected, widget.parent.background.rgb and 0xffffff)
                    widget.printAll(graphics)
                    // Check each text row, including the initial prompt. Glyphs may
                    // contrast with the theme, but an entire inverted row must not.
                    for (y in 12 until widget.height - 8 step 6) {
                        val points = 20 until minOf(widget.width - 18, image.width) step 7
                        val matching = points.count { x -> image.getRGB(x, y) and 0xffffff == expected }
                        assertTrue(matching > points.count() / 2, "Unexpected background at y=$y")
                    }
                }
                repeat(120) {
                    checkFrame()
                    delay(3)
                }
                withContext(Dispatchers.Swing) { controller.hide() }
                withTimeout(5000) { while (widget.isShowing) delay(10) }
                withContext(Dispatchers.Swing) { controller.toggle(path) {} }
                withTimeout(5000) { while (!widget.isShowing) delay(3) }
                checkFrame()
                withContext(Dispatchers.Swing) { light.value = !initialLight }
                withTimeout(5000) {
                    while (widget.background.rgb and 0xffffff != terminalBackground(light.value)) delay(10)
                }
                checkFrame()
                assertSame(widget, controller.widget)
                assertTrue(widget.ttyConnector.isConnected)
            } finally {
                graphics.dispose()
            }
        } finally {
            withContext(Dispatchers.Swing) {
                controller.close()
                window.dispose()
            }
        }
    }
}
