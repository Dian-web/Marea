package com.marea.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.marea.data.MareaDataStore
import java.time.LocalDate

/**
 * Recordatorios de fechas de pago: corre diario a las 09:00 y avisa por
 * cada fijo no pagado desde 3 días antes hasta el día de vencimiento,
 * sin duplicar el mismo día.
 */
class BillReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dataStore = MareaDataStore(applicationContext)
        val state = dataStore.load()
        if (!state.billRemindersEnabled) return Result.success()

        val today = LocalDate.now()
        val todayKey = today.toString()
        val freeBalance = MareaNotificationRenderer.freeBalanceOf(state)
        val marginRatio = MareaNotificationRenderer.marginRatioOf(state, freeBalance)
        val notified = state.lastBillNotifiedDate.toMutableMap()
        var changed = false

        state.fixedBills.filter { !it.isPaid }.forEach { bill ->
            val daysUntil = MareaNotificationRenderer.daysUntilDue(bill.dueDay, today)
            if (daysUntil in 0..3 && notified[bill.id] != todayKey) {
                MareaNotificationRenderer.showBillReminder(
                    context = applicationContext,
                    bill = bill,
                    daysUntilDue = daysUntil,
                    freeBalance = freeBalance,
                    marginRatio = marginRatio
                )
                notified[bill.id] = todayKey
                changed = true
            }
        }

        if (changed) {
            dataStore.update { current ->
                current.copy(
                    lastBillNotifiedDate = current.lastBillNotifiedDate + notified
                )
            }
        }

        if (MareaNotificationScheduler.canUseExactAlarms(applicationContext)) {
            MareaNotificationScheduler.scheduleExactAlarms(applicationContext, state)
        } else {
            MareaNotificationScheduler.enqueueBills(
                applicationContext,
                appendAfterCurrent = true
            )
        }
        return Result.success()
    }
}

/**
 * Registro diario: corre a la hora configurada (20:30 por defecto) y
 * recuerda registrar los movimientos del día, sin duplicar el mismo día.
 */
class DailyLogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dataStore = MareaDataStore(applicationContext)
        val state = dataStore.load()
        if (!state.dailyLogReminderEnabled) return Result.success()

        val todayKey = LocalDate.now().toString()
        if (state.lastDailyLogNotifiedDate != todayKey) {
            val freeBalance = MareaNotificationRenderer.freeBalanceOf(state)
            MareaNotificationRenderer.showDailyLog(
                context = applicationContext,
                movementsToday = MareaNotificationRenderer.movementsTodayOf(state),
                freeBalance = freeBalance,
                marginRatio = MareaNotificationRenderer.marginRatioOf(state, freeBalance)
            )
            dataStore.update { current ->
                current.copy(lastDailyLogNotifiedDate = todayKey)
            }
        }

        if (MareaNotificationScheduler.canUseExactAlarms(applicationContext)) {
            MareaNotificationScheduler.scheduleExactAlarms(applicationContext, state)
        } else {
            MareaNotificationScheduler.enqueueDaily(
                context = applicationContext,
                hour = state.dailyLogHour,
                minute = state.dailyLogMinute,
                appendAfterCurrent = true
            )
        }
        return Result.success()
    }
}

/**
 * Consejos financieros: opcional, silencioso, un micro-consejo cada 2 días
 * rotando el pool local sin repetir seguidos.
 */
class FinanceTipWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dataStore = MareaDataStore(applicationContext)
        val state = dataStore.load()
        if (!state.financeTipsEnabled) return Result.success()

        val now = System.currentTimeMillis()
        val tips = MareaNotificationTips.tips
        var lastTipSentMillis = state.lastTipSentMillis

        if (now - state.lastTipSentMillis >= TIPS_INTERVAL_MS) {
            val nextIndex = (state.lastTipIndex + 1).mod(tips.size)
            MareaNotificationRenderer.showTip(applicationContext, tips[nextIndex])
            lastTipSentMillis = now
            dataStore.update { current ->
                current.copy(
                    lastTipSentMillis = now,
                    lastTipIndex = nextIndex
                )
            }
        }

        if (MareaNotificationScheduler.canUseExactAlarms(applicationContext)) {
            MareaNotificationScheduler.scheduleExactAlarms(
                applicationContext,
                state.copy(lastTipSentMillis = lastTipSentMillis)
            )
        } else {
            MareaNotificationScheduler.enqueueTips(
                context = applicationContext,
                lastTipSentMillis = lastTipSentMillis,
                appendAfterCurrent = true
            )
        }
        return Result.success()
    }

    private companion object {
        const val TIPS_INTERVAL_MS = 48L * 60L * 60L * 1000L
    }
}
