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

internal fun terminalBackground(light: Boolean) = if (light) 0xFFFFFF else 0x141820

private class TerminalPalette : ColorPalette() {
    var light = false
    private val darkColors = listOf(
        terminalBackground(false), 0xFF8186, 0x77DDA5, 0xF5CC77, 0x70ABFF, 0xC6A0FF, 0x64D8DB, 0xDCE4EF,
        0x788699, 0xFFA0A3, 0xA2EDBF, 0xFFE1A8, 0x9CC8FF, 0xDCC2FF, 0x99F1F1, 0xFFFFFF,
    ).map { Color(it) }
    private val lightColors = listOf(
        terminalBackground(true), 0xB52032, 0x156B39, 0x855300, 0x174CA8, 0x7738A9, 0x006970, 0x202938,
        0x596777, 0xC2233B, 0x187748, 0x926100, 0x205AC0, 0x8744B3, 0x007881, 0x101622,
    ).map { Color(it) }
    private val colors get() = if (light) lightColors else darkColors

    override fun getForegroundByColorIndex(index: Int) = colors[index]
    override fun getBackgroundByColorIndex(index: Int) = colors[index]
}

private class TerminalSettings : DefaultSettingsProvider() {
    val palette = TerminalPalette()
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
    override fun getSelectionColor() = TextStyle(TerminalColor.rgb(255, 255, 255), TerminalColor.rgb(49, 78, 118))
}

internal class TerminalWidget private constructor(private val settings: TerminalSettings) :
    JediTermWidget(100, 16, settings) {
    constructor() : this(TerminalSettings())

    init {
        isOpaque = true
        background = java.awt.Color(terminalBackground(false))
        border = BorderFactory.createEmptyBorder(10, 12, 8, 5)
    }

    override fun addNotify() {
        // SwingPanel creates a new host on every mount, including after a tab switch.
        parent?.background = background
        super.addNotify()
    }

    fun applyTheme(light: Boolean) {
        if (settings.palette.light == light) return
        settings.palette.light = light
        background = java.awt.Color(terminalBackground(light))
        parent?.background = background
        components.filterIsInstance<JScrollBar>().forEach { it.setUI(scrollBarUI(light)) }
        repaint()
    }

    override fun createScrollBar(): JScrollBar = super.createScrollBar().apply {
        preferredSize = Dimension(7, 0)
        setUI(scrollBarUI(false))
    }

    private fun scrollBarUI(light: Boolean) = object : BasicScrollBarUI() {
        override fun configureScrollBarColors() {
            trackColor = java.awt.Color(terminalBackground(light))
            thumbColor = java.awt.Color(if (light) 0xB6C2D3 else 0x465366)
        }
        override fun createIncreaseButton(orientation: Int) = JButton().apply { preferredSize = Dimension(0, 0) }
        override fun createDecreaseButton(orientation: Int) = createIncreaseButton(orientation)
    }
}
