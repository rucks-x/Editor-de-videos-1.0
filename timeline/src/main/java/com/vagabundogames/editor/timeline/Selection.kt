package com.vagabundogames.editor.timeline

sealed interface Selection {
    data object None : Selection
    data class Clip(val id: String) : Selection
    data class Text(val id: String) : Selection
    data class Music(val id: String) : Selection
    /** Transição após o clipe de índice [afterIndex]. */
    data class TransitionAt(val afterIndex: Int) : Selection
}

enum class Edge { START, END }

/** Callbacks da linha do tempo. Os deslocamentos são acumulados desde o início do gesto (µs de saída). */
class TimelineCallbacks(
    val onScrub: (newPositionUs: Long) -> Unit,
    val onScrubEnd: () -> Unit,
    val onZoom: (factor: Float) -> Unit,
    val onSelect: (Selection) -> Unit,
    val onGestureBegin: () -> Unit,
    val onGestureEnd: () -> Unit,
    val onTrimClip: (index: Int, edge: Edge, deltaUs: Long) -> Unit,
    val onMoveClip: (from: Int, to: Int) -> Unit,
    val onTrimText: (id: String, edge: Edge, deltaUs: Long) -> Unit,
    val onMoveText: (id: String, deltaUs: Long) -> Unit,
)
