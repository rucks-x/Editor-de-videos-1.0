package com.vagabundogames.editor.renderer

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.vagabundogames.editor.core.model.Project
import java.io.File

sealed interface ExportOutcome {
    data class Success(val file: File, val sizeBytes: Long, val durationMs: Long) : ExportOutcome
    data class Failure(val message: String) : ExportOutcome
    data object Cancelled : ExportOutcome
}

/**
 * Exporta a composição com o Transformer (MediaCodec acelerado por hardware quando disponível).
 * Processa o vídeo em fluxo, sem carregá-lo inteiro na memória. Use na thread principal.
 */
@UnstableApi
class ExportEngine(context: Context) {
    private val appContext = context.applicationContext
    private var transformer: Transformer? = null
    private val progressHolder = ProgressHolder()
    private val handler = Handler(Looper.getMainLooper())
    private var cancelled = false

    fun start(
        project: Project,
        settings: ExportSettings,
        output: File,
        onProgress: (Int) -> Unit,
        onDone: (ExportOutcome) -> Unit,
    ) {
        cancelled = false
        val composition = CompositionFactory.build(
            project,
            RenderTarget(settings.width, settings.height, settings.fps, forPreview = false),
        )
        if (composition == null) {
            onDone(ExportOutcome.Failure("O projeto não tem clipes."))
            return
        }
        start(composition, settings, output, onProgress, onDone)
    }

    fun start(
        composition: Composition,
        settings: ExportSettings,
        output: File,
        onProgress: (Int) -> Unit,
        onDone: (ExportOutcome) -> Unit,
    ) {
        output.parentFile?.mkdirs()
        if (output.exists()) output.delete()
        cancelled = false
        currentOutput = output
        doneCallback = onDone
        val codec = if (DeviceCapabilities.hasEncoder(settings.codec.mime)) settings.codec else VideoCodec.H264
        val encoderFactory = DefaultEncoderFactory.Builder(appContext)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(settings.copy(codec = codec).effectiveVideoBitrate)
                    .setBitrateMode(settings.compression.bitrateMode)
                    .build(),
            )
            .setRequestedAudioEncoderSettings(
                AudioEncoderSettings.Builder().setBitrate(settings.audioBitrate).build(),
            )
            .setEnableFallback(true)
            .build()

        val t = Transformer.Builder(appContext)
            .setVideoMimeType(codec.mime)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    stopPolling()
                    transformer = null
                    takeCallback()?.invoke(ExportOutcome.Success(output, output.length(), exportResult.durationMs))
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    stopPolling()
                    transformer = null
                    output.delete()
                    val cb = takeCallback() ?: return
                    if (cancelled) cb(ExportOutcome.Cancelled) else cb(ExportOutcome.Failure(describe(exportException)))
                }
            })
            .build()
        transformer = t
        try {
            t.start(composition, output.absolutePath)
        } catch (e: Exception) {
            transformer = null
            takeCallback()?.invoke(ExportOutcome.Failure(e.message ?: "Não foi possível iniciar a exportação."))
            return
        }
        poll(onProgress)
    }

    private var pollRunnable: Runnable? = null

    private fun poll(onProgress: (Int) -> Unit) {
        val r = object : Runnable {
            override fun run() {
                val t = transformer ?: return
                if (t.getProgress(progressHolder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(progressHolder.progress)
                }
                handler.postDelayed(this, 500)
            }
        }
        pollRunnable = r
        handler.post(r)
    }

    private fun stopPolling() {
        pollRunnable?.let { handler.removeCallbacks(it) }
        pollRunnable = null
    }

    private var doneCallback: ((ExportOutcome) -> Unit)? = null
    private var currentOutput: File? = null

    private fun takeCallback(): ((ExportOutcome) -> Unit)? {
        val cb = doneCallback
        doneCallback = null
        return cb
    }

    /** Cancela a exportação; o Transformer não chama o listener ao cancelar, então avisamos aqui. */
    fun cancel() {
        cancelled = true
        stopPolling()
        transformer?.cancel()
        transformer = null
        currentOutput?.delete()
        takeCallback()?.invoke(ExportOutcome.Cancelled)
    }

    val isRunning: Boolean get() = transformer != null

    private fun describe(e: ExportException): String {
        val base = when (e.errorCode) {
            ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
            ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED ->
                "O aparelho não suporta essa combinação de codec/resolução. Tente H.264 ou uma resolução menor."
            ExportException.ERROR_CODE_DECODER_INIT_FAILED,
            ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                "Um dos arquivos de mídia não pôde ser decodificado neste aparelho."
            ExportException.ERROR_CODE_IO_FILE_NOT_FOUND,
            ExportException.ERROR_CODE_IO_NO_PERMISSION ->
                "Uma mídia do projeto não está mais acessível. Reimporte o arquivo."
            else -> "Falha na exportação"
        }
        return "$base (${e.errorCodeName})"
    }
}
