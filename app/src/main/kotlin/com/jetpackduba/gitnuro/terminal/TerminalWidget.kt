package com.jetpackduba.gitnuro.terminal

import com.jediterm.core.Color
import com.jediterm.terminal.TerminalColor
import com.jediterm.terminal.TextStyle
import com.jediterm.terminal.emulator.ColorPalette
import com.jediterm.terminal.ui.JediTermWidget
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider
import java.awt.Dimension
import java.awt.Font
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JScrollBar
import javax.swing.plaf.basic.BasicScrollBarUI

private const val BACKGROUND = 0x141820
private val palette = object : ColorPalette() {
    private val colors = listOf(
        BACKGROUND, 0xFF8186, 0x77DDA5, 0xF5CC77, 0x70ABFF, 0xC6A0FF, 0x64D8DB, 0xDCE4EF,
        0x788699, 0xFFA0A3, 0xA2EDBF, 0xFFE1A8, 0x9CC8FF, 0xDCC2FF, 0x99F1F1, 0xFFFFFF,
    ).map { Color(it) }

    override fun getForegroundByColorIndex(index: Int) = colors[index]
    override fun getBackgroundByColorIndex(index: Int) = colors[index]
}

private class TerminalSettings : DefaultSettingsProvider() {
    override fun getTerminalColorPalette() = palette
    override fun getTerminalFontSize() = 14f
    override fun getTerminalFont() = when {
        java.io.File.separatorChar == '\\' -> Font("Consolas", Font.PLAIN, 14)
        else -> Font(Font.MONOSPACED, Font.PLAIN, 14)
    }
    override fun getLineSpacing() = 1.22f
    override fun getDefaultBackground() = TerminalColor.index(0)
    override fun getDefaultForeground() = TerminalColor.index(7)
    override fun useInverseSelectionColor() = false
    override fun getSelectionColor() = TextStyle(TerminalColor.WHITE, TerminalColor.rgb(49, 78, 118))
}

internal class TerminalWidget : JediTermWidget(100, 16, TerminalSettings()) {
    init {
        background = java.awt.Color(BACKGROUND)
        border = BorderFactory.createEmptyBorder(10, 12, 8, 5)
    }

    override fun createScrollBar(): JScrollBar = super.createScrollBar().apply {
        preferredSize = Dimension(7, 0)
        setUI(object : BasicScrollBarUI() {
            override fun configureScrollBarColors() {
                trackColor = java.awt.Color(BACKGROUND)
                thumbColor = java.awt.Color(0x465366)
            }
            override fun createIncreaseButton(orientation: Int) = JButton().apply { preferredSize = Dimension(0, 0) }
            override fun createDecreaseButton(orientation: Int) = createIncreaseButton(orientation)
        })
    }
}
