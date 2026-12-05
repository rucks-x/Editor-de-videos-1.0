package com.vagabundogames.editor

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentCallbacks2
import com.vagabundogames.editor.renderer.ThumbnailCache

class EditorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(EXPORT_CHANNEL, getString(R.string.export_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Libera miniaturas quando a interface some ou o sistema pede memória.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) ThumbnailCache.trim()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        ThumbnailCache.trim()
    }

    companion object {
        const val EXPORT_CHANNEL = "export"
    }
}
