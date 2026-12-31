package com.marea.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.marea.data.MareaPersistedState
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Programa los tres avisos para que lleguen sin abrir la app.
 *
 * Si Diego concedió el permiso de alarmas exactas, cada aviso se dispara
 * con AlarmManager a su hora exacta (realme no puede dormirlo). Sin ese
 * permiso, WorkManager re-encadena un OneTimeWorkRequest diario como
 * respaldo. Al arrancar el teléfono o actualizar la app, el receptor de
 * arranque vuelve a registrar todo.
 */
object MareaNotificationScheduler {

    private const val WORK_BILLS = "marea_work_bill_reminders"
    private const val WORK_DAILY = "marea_work_daily_log"
    private const val WORK_TIPS = "marea_work_finance_tips"

    const val EXTRA_ALARM_TYPE = "marea_alarm_type"
    const val ALARM_BILLS = "bills"
    const val ALARM_DAILY = "daily"
    const val ALARM_TIPS = "tips"

    private const val REQUEST_BILLS = 9101
    private const val REQUEST_DAILY = 9102
    private const val REQUEST_TIPS = 9103

    private val BILLS_TIME: LocalTime = LocalTime.of(9, 0)
    private val TIPS_TIME: LocalTime = LocalTime.of(14, 0)
    private const val TIPS_INTERVAL_MS = 48L * 60L * 60L * 1000L

    // La sincronización toca WorkManager (BD) y jamás debe correr en el
    // hilo principal ni repetirse si las preferencias no cambiaron.
    private val syncExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "marea-notif-sync").apply { isDaemon = true }
    }

    @Volatile
    private var lastSyncSignature: String? = null

    /** ¿Diego ya concedió el permiso de alarmas exactas? */
    fun canUseExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        return alarmManager?.canScheduleExactAlarms() == true
    }

    /** Sincroniza los trabajos con las preferencias actuales. */
    fun sync(context: Context, state: MareaPersistedState, force: Boolean = false) {
        val signature = listOf(
            state.billRemindersEnabled,
            state.dailyLogReminderEnabled,
            state.dailyLogHour,
            state.dailyLogMinute,
            state.financeTipsEnabled,
            state.lastTipSentMillis,
            // Si Diego concede la alarma exacta en Ajustes y vuelve, la
            // firma cambia y todo se reprograma sin tocar interruptores.
            canUseExactAlarms(context)
        ).joinToString("|")
        if (!force && signature == lastSyncSignature) return
        lastSyncSignature = signature
        val appContext = context.applicationContext
        syncExecutor.execute { syncNow(appContext, state) }
    }

    private fun syncNow(context: Context, state: MareaPersistedState) {
        MareaNotificationChannels.ensure(context)
        val workManager = WorkManager.getInstance(context.applicationContext)

        if (canUseExactAlarms(context)) {
            // Alarma exacta manda; WorkManager se apaga para no duplicar.
            workManager.cancelUniqueWork(WORK_BILLS)
            workManager.cancelUniqueWork(WORK_DAILY)
            workManager.cancelUniqueWork(WORK_TIPS)
            scheduleExactAlarms(context, state)
            return
        }

        cancelExactAlarms(context)
        if (state.billRemindersEnabled) {
            enqueueBills(context)
        } else {
            workManager.cancelUniqueWork(WORK_BILLS)
        }

        if (state.dailyLogReminderEnabled) {
            enqueueDaily(context, state.dailyLogHour, state.dailyLogMinute)
        } else {
            workManager.cancelUniqueWork(WORK_DAILY)
        }

        if (state.financeTipsEnabled) {
            enqueueTips(context, state.lastTipSentMillis)
        } else {
            workManager.cancelUniqueWork(WORK_TIPS)
        }
    }

    /**
     * Registra (o cancela) la alarma exacta de cada aviso según las
     * preferencias. Lo llaman la sincronización y cada worker al terminar,
     * para encadenar el siguiente día sin abrir la app.
     */
    fun scheduleExactAlarms(context: Context, state: MareaPersistedState) {
        if (!canUseExactAlarms(context)) return
        val appContext = context.applicationContext
        val alarmManager =
            appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                ?: return

        fun apply(enabled: Boolean, type: String, requestCode: Int, delayMs: Long) {
            val pending = alarmPendingIntent(appContext, type, requestCode)
            if (!enabled) {
                alarmManager.cancel(pending)
                return
            }
            val triggerAt = System.currentTimeMillis() + delayMs.coerceAtLeast(0L)
            runCatching {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pending
                )
            }.onFailure {
                runCatching {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAt,
                        pending
                    )
                }
            }
        }

        apply(
            state.billRemindersEnabled,
            ALARM_BILLS,
            REQUEST_BILLS,
            delayUntilNext(BILLS_TIME)
        )
        apply(
            state.dailyLogReminderEnabled,
            ALARM_DAILY,
            REQUEST_DAILY,
            delayUntilNext(
                LocalTime.of(
                    state.dailyLogHour.coerceIn(0, 23),
                    state.dailyLogMinute.coerceIn(0, 59)
                )
            )
        )
        apply(
            state.financeTipsEnabled,
            ALARM_TIPS,
            REQUEST_TIPS,
            delayForNextTip(state.lastTipSentMillis)
        )
    }

    private fun cancelExactAlarms(context: Context) {
        val appContext = context.applicationContext
        val alarmManager =
            appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                ?: return
        alarmManager.cancel(alarmPendingIntent(appContext, ALARM_BILLS, REQUEST_BILLS))
        alarmManager.cancel(alarmPendingIntent(appContext, ALARM_DAILY, REQUEST_DAILY))
        alarmManager.cancel(alarmPendingIntent(appContext, ALARM_TIPS, REQUEST_TIPS))
    }

    private fun alarmPendingIntent(
        context: Context,
        type: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MareaAlarmReceiver::class.java)
            .putExtra(EXTRA_ALARM_TYPE, type)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun enqueueBills(context: Context, appendAfterCurrent: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<BillReminderWorker>()
            .setInitialDelay(delayUntilNext(BILLS_TIME), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            WORK_BILLS,
            if (appendAfterCurrent) ExistingWorkPolicy.APPEND_OR_REPLACE
            else ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun enqueueDaily(
        context: Context,
        hour: Int,
        minute: Int,
        appendAfterCurrent: Boolean = false
    ) {
        val time = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        val request = OneTimeWorkRequestBuilder<DailyLogWorker>()
            .setInitialDelay(delayUntilNext(time), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            WORK_DAILY,
            if (appendAfterCurrent) ExistingWorkPolicy.APPEND_OR_REPLACE
            else ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun enqueueTips(
        context: Context,
        lastTipSentMillis: Long,
        appendAfterCurrent: Boolean = false
    ) {
        val request = OneTimeWorkRequestBuilder<FinanceTipWorker>()
            .setInitialDelay(delayForNextTip(lastTipSentMillis), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            WORK_TIPS,
            if (appendAfterCurrent) ExistingWorkPolicy.APPEND_OR_REPLACE
            else ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelTips(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_TIPS)
    }

    /** Milisegundos hasta la próxima ocurrencia de [time] hora local. */
    private fun delayUntilNext(time: LocalTime): Long {
        val now = LocalDateTime.now()
        var target = now.toLocalDate().atTime(time)
        if (!target.isAfter(now)) target = target.plusDays(1)
        return Duration.between(now, target).toMillis().coerceAtLeast(0L)
    }

    /**
     * Próximo consejo: a las 14:00 local, respetando mínimo 48 h desde el
     * último envío.
     */
    private fun delayForNextTip(lastTipSentMillis: Long): Long {
        val now = LocalDateTime.now()
        var target = now.toLocalDate().atTime(TIPS_TIME)
        if (!target.isAfter(now)) target = target.plusDays(1)
        if (lastTipSentMillis > 0L) {
            val earliest = java.time.Instant.ofEpochMilli(lastTipSentMillis + TIPS_INTERVAL_MS)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalDateTime()
            while (target.isBefore(earliest)) {
                target = target.plusDays(1)
            }
        }
        return Duration.between(now, target).toMillis().coerceAtLeast(0L)
    }
}
