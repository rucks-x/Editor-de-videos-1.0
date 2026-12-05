package com.vagabundogames.editor.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import com.vagabundogames.editor.renderer.ExportSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val progress: Int, val projectName: String) : ExportState
    data class Done(val uri: Uri?, val location: String, val sizeBytes: Long) : ExportState
    data class Failed(val message: String) : ExportState
    data object Cancelled : ExportState
}

data class ExportRequest(val projectId: String, val settings: ExportSettings)

/** Ponte entre a tela de exportação e o serviço em primeiro plano. */
object ExportManager {
    internal val mutableState = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = mutableState.asStateFlow()

    @Volatile
    internal var pending: ExportRequest? = null

    fun start(context: Context, request: ExportRequest) {
        pending = request
        mutableState.value = ExportState.Running(0, "")
        val intent = Intent(context, ExportService::class.java).setAction(ExportService.ACTION_START)
        ContextCompat.startForegroundService(context, intent)
    }

    fun cancel(context: Context) {
        context.startService(Intent(context, ExportService::class.java).setAction(ExportService.ACTION_CANCEL))
    }

    fun reset() {
        if (mutableState.value !is ExportState.Running) mutableState.value = ExportState.Idle
    }
}
