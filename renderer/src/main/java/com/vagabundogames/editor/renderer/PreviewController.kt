package com.vagabundogames.editor.renderer

import android.content.Context
import android.view.SurfaceView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Reprodução em tempo real do projeto com [CompositionPlayer], que usa o mesmo grafo de efeitos
 * da exportação (a prévia corresponde ao resultado exportado). Deve ser usado na thread principal.
 */
@UnstableApi
class PreviewController(context: Context) {
    private val appContext = context.applicationContext
    private var player: CompositionPlayer? = null
    private var surfaceView: SurfaceView? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
        }

        override fun onPlayerError(error: PlaybackException) {
            _error.value = "Falha na prévia: ${error.errorCodeName}"
            _isPlaying.value = false
        }
    }

    fun attachSurface(view: SurfaceView) {
        surfaceView = view
        player?.setVideoSurfaceView(view)
    }

    fun detachSurface(view: SurfaceView) {
        if (surfaceView === view) {
            player?.clearVideoSurfaceView(view)
            surfaceView = null
        }
    }

    /** O CompositionPlayer aceita uma composição só uma vez: recria o player a cada alteração. */
    fun setComposition(composition: Composition?, startUs: Long, playWhenReady: Boolean) {
        releasePlayer()
        _error.value = null
        if (composition == null) return
        runCatching {
            val p = CompositionPlayer.Builder(appContext).build()
            p.addListener(listener)
            p.setComposition(composition)
            surfaceView?.let { p.setVideoSurfaceView(it) }
            p.seekTo(startUs / 1000)
            p.playWhenReady = playWhenReady
            p.prepare()
            player = p
        }.onFailure { _error.value = "Falha na prévia: ${it.message}" }
    }

    fun play() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
        p.play()
    }

    fun pause() {
        player?.pause()
    }

    fun seekTo(positionUs: Long) {
        player?.seekTo((positionUs / 1000).coerceAtLeast(0))
    }

    val positionUs: Long get() = (player?.currentPosition ?: 0L) * 1000

    val isEnded: Boolean get() = player?.playbackState == Player.STATE_ENDED

    private fun releasePlayer() {
        player?.let {
            it.removeListener(listener)
            surfaceView?.let { sv -> it.clearVideoSurfaceView(sv) }
            it.release()
        }
        player = null
        _isPlaying.value = false
    }

    fun release() {
        releasePlayer()
        surfaceView = null
    }
}
