package com.bateriadoctor.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.bateriadoctor.MainActivity
import com.bateriadoctor.R
import com.bateriadoctor.data.AppState

/** Cria os canais e envia a notificação fixa do serviço e os alertas. */
class Notifier(private val context: Context) {

    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            // Importância mínima: a notificação fixa não faz barulho nem aparece como pop-up.
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_MONITOR, context.getString(R.string.canal_monitor), NotificationManager.IMPORTANCE_MIN)
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.canal_alertas), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun monitorNotification(text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openAppIntent())
            .build()

    fun updateMonitor(text: String) {
        manager.notify(MONITOR_ID, monitorNotification(text))
    }

    /** Mostra o alerta na tela do app e, se a permissão existir, também como notificação. */
    fun alert(id: Int, title: String, text: String) {
        AppState.pushAlert(title, text)
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        val n = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        manager.notify(id, n)
    }

    companion object {
        const val CHANNEL_MONITOR = "monitor"
        const val CHANNEL_ALERTS = "alertas"
        const val MONITOR_ID = 1
        const val ALERT_TEMP = 10
        const val ALERT_HIGH = 11
        const val ALERT_LOW = 12
        const val ALERT_CABLE = 13
    }
}
