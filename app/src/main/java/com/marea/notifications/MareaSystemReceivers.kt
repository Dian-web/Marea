package com.marea.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.marea.backup.MareaDriveBackup
import com.marea.data.MareaDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * Reprograma todo al arrancar el teléfono y al actualizar la app: las
 * alarmas exactas no sobreviven a un reinicio y realme puede matar los
 * trabajos si nadie los vuelve a registrar. Si ya pasó la hora de un aviso
 * y aún no se envió hoy, lo recupera en el momento (los workers deduplican
 * por fecha, así que nunca llega doble).
 */
class MareaBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val state = MareaDataStore(appContext).load()
                MareaNotificationScheduler.sync(appContext, state, force = true)
                if (state.driveBackupConnected) {
                    MareaDriveBackup.ensureScheduled(appContext)
                }
                val now = LocalTime.now()
                val workManager = WorkManager.getInstance(appContext)
                if (state.billRemindersEnabled && !now.isBefore(LocalTime.of(9, 0))) {
                    workManager.enqueueUniqueWork(
                        "marea_catchup_bills",
                        ExistingWorkPolicy.REPLACE,
                        OneTimeWorkRequestBuilder<BillReminderWorker>().build()
                    )
                }
                if (state.dailyLogReminderEnabled &&
                    !now.isBefore(
                        LocalTime.of(
                            state.dailyLogHour.coerceIn(0, 23),
                            state.dailyLogMinute.coerceIn(0, 59)
                        )
                    )
                ) {
                    workManager.enqueueUniqueWork(
                        "marea_catchup_daily",
                        ExistingWorkPolicy.REPLACE,
                        OneTimeWorkRequestBuilder<DailyLogWorker>().build()
                    )
                }
                if (state.financeTipsEnabled && !now.isBefore(LocalTime.of(14, 0))) {
                    workManager.enqueueUniqueWork(
                        "marea_catchup_tips",
                        ExistingWorkPolicy.REPLACE,
                        OneTimeWorkRequestBuilder<FinanceTipWorker>().build()
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Disparo de la alarma exacta (solo si Diego concedió el permiso): encola
 * el worker correspondiente de inmediato. El worker deduplica por fecha y
 * reprograma la siguiente alarma; WorkManager queda como respaldo cuando
 * no hay permiso de alarma exacta.
 */
class MareaAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val type = intent?.getStringExtra(MareaNotificationScheduler.EXTRA_ALARM_TYPE)
            ?: return
        val appContext = context.applicationContext
        val request = when (type) {
            MareaNotificationScheduler.ALARM_BILLS ->
                OneTimeWorkRequestBuilder<BillReminderWorker>().build()
            MareaNotificationScheduler.ALARM_DAILY ->
                OneTimeWorkRequestBuilder<DailyLogWorker>().build()
            MareaNotificationScheduler.ALARM_TIPS ->
                OneTimeWorkRequestBuilder<FinanceTipWorker>().build()
            else -> return
        }
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            "marea_alarm_run_$type",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}
