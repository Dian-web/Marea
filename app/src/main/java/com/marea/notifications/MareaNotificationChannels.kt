package com.marea.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * Tres canales independientes para que Diego pueda ajustar cada tipo
 * también desde los Ajustes del sistema.
 */
object MareaNotificationChannels {

    const val BILLS = "marea_channel_bills"
    const val DAILY = "marea_channel_daily"
    const val TIPS = "marea_channel_tips"

    const val DAILY_NOTIFICATION_ID = 2001
    const val TIPS_NOTIFICATION_ID = 3001

    @Volatile
    private var ensured = false

    fun ensure(context: Context) {
        if (ensured) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        manager.createNotificationChannel(
            NotificationChannel(
                BILLS,
                "Fechas de pago",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Recordatorio diario desde 3 días antes de que venza un fijo"
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                DAILY,
                "Registro diario",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Recordatorio para registrar los movimientos del día"
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                TIPS,
                "Consejos financieros",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Un micro-consejo cada 2 días, silencioso"
                setSound(null, null)
                enableVibration(false)
            }
        )
        ensured = true
    }

    fun priorityFor(channelId: String): Int = when (channelId) {
        BILLS -> NotificationCompat.PRIORITY_HIGH
        TIPS -> NotificationCompat.PRIORITY_LOW
        else -> NotificationCompat.PRIORITY_DEFAULT
    }
}
