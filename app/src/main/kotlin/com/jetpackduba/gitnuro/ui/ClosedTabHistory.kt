package com.jetpackduba.gitnuro.ui

internal class ClosedTabHistory {
    data class Entry(val path: String, val index: Int)

    private val entries = ArrayDeque<Entry>()

    fun record(path: String?, index: Int) {
        if (path == null) return
        if (entries.size == 50) entries.removeFirst()
        entries.addLast(Entry(path, index))
    }

    fun pop(): Entry? = entries.removeLastOrNull()
}
