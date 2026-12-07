// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Mientras yt-dlp descarga de YouTube (o se pone al día), un servicio en
 * primer plano con su notificación: sin él, Android corta la red de la app
 * en cuanto deja de verse (se vuelve a la app de YouTube, se bloquea la
 * pantalla) y la descarga falla. El trabajo mismo lo hace el hilo de
 * MainActivity; el servicio solo mantiene la app en primer plano y muestra
 * cuánto va.
 */
package io.github.nivaca.slowdown

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Empezado con startForegroundService, pasa enseguida al primer plano
        startForeground(ID, notification(this, intent?.getStringExtra(TEXT) ?: getString(R.string.downloading_youtube), -1),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        return START_NOT_STICKY
    }

    // Android 15 limits a data-sync service to some hours a day; past that, it just ends
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    companion object {
        private const val ID = 2  // (1 es la de la reproducción)
        private const val CHANNEL = "downloads"
        private const val TEXT = "text"

        // The notification: TEXT, and the share done in thousandths (−1: not known yet)
        private fun notification(context: Context, text: String, share: Int): Notification {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.downloads_channel),
                NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.youtube_title))
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(1000, maxOf(share, 0), share < 0)
                .build()
        }

        /** Keep the app in the foreground while yt-dlp works, with TEXT in the notification. */
        fun start(context: Context, text: String) {
            context.startForegroundService(Intent(context, DownloadService::class.java).putExtra(TEXT, text))
        }

        /** What the notification says now: TEXT, and SHARE done (0 to 1), or null if not known. */
        fun update(context: Context, text: String, share: Double?) {
            val thousandths = share?.let { (it * 1000).toInt().coerceIn(0, 1000) } ?: -1
            context.getSystemService(NotificationManager::class.java).notify(ID, notification(context, text, thousandths))
        }

        /** yt-dlp is done: the notification goes. */
        fun stop(context: Context) {
            context.stopService(Intent(context, DownloadService::class.java))
        }
    }
}
