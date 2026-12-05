package com.vagabundogames.editor.export

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.util.UnstableApi
import com.vagabundogames.editor.EditorApp
import com.vagabundogames.editor.MainActivity
import com.vagabundogames.editor.R
import com.vagabundogames.editor.renderer.Destination
import com.vagabundogames.editor.renderer.ExportEngine
import com.vagabundogames.editor.renderer.ExportOutcome
import com.vagabundogames.editor.renderer.OutputSaver
import com.vagabundogames.editor.storage.ProjectRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Serviço em primeiro plano que executa a exportação com notificação de progresso,
 * ação de cancelar e tratamento de falhas. Continua mesmo com o app em segundo plano.
 */
@UnstableApi
class ExportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var engine: ExportEngine? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastNotified = -1
    private var projectName = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                goForeground(buildProgress(0))
                val req = ExportManager.pending
                ExportManager.pending = null
                if (req == null || engine != null) {
                    if (engine == null) finish()
                } else {
                    run(req)
                }
            }
            ACTION_CANCEL -> {
                val e = engine
                if (e != null) e.cancel() else finish()
            }
        }
        return START_NOT_STICKY
    }

    private fun run(req: ExportRequest) {
        acquireWakeLock()
        scope.launch {
            val project = ProjectRepository.get(this@ExportService).load(req.projectId)
            if (project == null) {
                fail("Projeto não encontrado.")
                return@launch
            }
            projectName = project.name
            ExportManager.mutableState.value = ExportState.Running(0, projectName)
            val s = req.settings
            val safeName = s.fileName.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_").ifBlank { "video" }
            val tmp = File(File(cacheDir, "export"), "$safeName.${s.format.extension}")
            val e = ExportEngine(this@ExportService)
            engine = e
            e.start(
                project, s, tmp,
                onProgress = { p ->
                    ExportManager.mutableState.value = ExportState.Running(p, projectName)
                    if (p != lastNotified) {
                        lastNotified = p
                        notifyManager().notify(NOTIF_PROGRESS, buildProgress(p))
                    }
                },
                onDone = { outcome ->
                    engine = null
                    when (outcome) {
                        is ExportOutcome.Success -> scope.launch { deliver(outcome.file, req, "$safeName.${s.format.extension}") }
                        is ExportOutcome.Failure -> fail(outcome.message)
                        ExportOutcome.Cancelled -> {
                            ExportManager.mutableState.value = ExportState.Cancelled
                            finish()
                        }
                    }
                },
            )
        }
    }

    private suspend fun deliver(file: File, req: ExportRequest, displayName: String) {
        val s = req.settings
        val result: Pair<Uri?, String> = withContext(Dispatchers.IO) {
            if (s.destination == Destination.CUSTOM && s.customUri != null) {
                val target = Uri.parse(s.customUri)
                if (OutputSaver.saveToUri(this@ExportService, file, target)) Pair(target, "Local escolhido") else Pair(null, "")
            } else {
                val uri = OutputSaver.saveToGallery(this@ExportService, file, displayName, s.format.mime)
                Pair(uri, "Galeria › Filmes › ${OutputSaver.ALBUM}")
            }
        }
        val size = file.length()
        file.delete()
        val uri = result.first
        if (uri == null) {
            fail("Vídeo gerado, mas não foi possível salvá-lo no destino.")
            return
        }
        ExportManager.mutableState.value = ExportState.Done(uri, result.second, size)
        notifyManager().notify(NOTIF_RESULT, buildResult("Vídeo exportado", "$displayName salvo em ${result.second}", uri))
        finish()
    }

    private fun fail(message: String) {
        ExportManager.mutableState.value = ExportState.Failed(message)
        notifyManager().notify(NOTIF_RESULT, buildResult("Falha na exportação", message, null))
        finish()
    }

    private fun finish() {
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun goForeground(notification: Notification) {
        val type = when {
            Build.VERSION.SDK_INT >= 35 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        ServiceCompat.startForeground(this, NOTIF_PROGRESS, notification, type)
    }

    private fun notifyManager() = getSystemService(NotificationManager::class.java)

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildProgress(progress: Int): Notification {
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, ExportService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, EditorApp.EXPORT_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_export)
            .setContentTitle(if (projectName.isBlank()) "Exportando vídeo" else "Exportando \"$projectName\"")
            .setContentText("$progress%")
            .setProgress(100, progress, progress == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .addAction(0, "Cancelar", cancel)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun buildResult(title: String, text: String, uri: Uri?): Notification {
        val intent = if (uri != null) {
            PendingIntent.getActivity(
                this, 2,
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        } else openAppIntent()
        return NotificationCompat.Builder(this, EditorApp.EXPORT_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_export)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(intent)
            .build()
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VagabundoEditor:export").apply {
            setReferenceCounted(false)
            acquire(3 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        engine?.cancel()
        engine = null
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "export.START"
        const val ACTION_CANCEL = "export.CANCEL"
        private const val NOTIF_PROGRESS = 1001
        private const val NOTIF_RESULT = 1002
    }
}
