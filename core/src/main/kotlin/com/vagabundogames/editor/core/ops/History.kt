package com.vagabundogames.editor.core.ops

/** Histórico imutável de desfazer/refazer. */
data class History<T>(
    val past: List<T> = emptyList(),
    val future: List<T> = emptyList(),
    val limit: Int = 100,
) {
    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    /** Registra [previous] como estado anterior a uma nova alteração. */
    fun record(previous: T): History<T> = copy(past = (past + previous).takeLast(limit), future = emptyList())

    fun undo(current: T): Pair<History<T>, T>? {
        if (past.isEmpty()) return null
        val prev = past.last()
        return Pair(copy(past = past.dropLast(1), future = listOf(current) + future), prev)
    }

    fun redo(current: T): Pair<History<T>, T>? {
        if (future.isEmpty()) return null
        val next = future.first()
        return Pair(copy(past = (past + current).takeLast(limit), future = future.drop(1)), next)
    }
}
