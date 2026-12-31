package com.marea.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.marea.data.MareaDataStore
import com.marea.data.TransactionEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Acciones de los botones pill de las notificaciones: marcar un fijo como
 * pagado (igual que en la app, con su gasto ligado) y desactivar consejos.
 */
class MareaNotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        when (intent.action) {
            ACTION_MARK_BILL_PAID -> {
                val billId = intent.getStringExtra(EXTRA_BILL_ID) ?: return
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        markBillPaid(context.applicationContext, billId)
                        if (notificationId >= 0) {
                            MareaNotificationRenderer.cancel(context, notificationId)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
            ACTION_DISABLE_TIPS -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        MareaDataStore(context.applicationContext).update { current ->
                            current.copy(financeTipsEnabled = false)
                        }
                        MareaNotificationScheduler.cancelTips(context.applicationContext)
                        if (notificationId >= 0) {
                            MareaNotificationRenderer.cancel(context, notificationId)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    private suspend fun markBillPaid(context: Context, billId: String) {
        val shortDate = LocalDate.now()
            .format(DateTimeFormatter.ofPattern("d MMM", Locale("es", "MX")))
        MareaDataStore(context).update { current ->
            val bill = current.fixedBills.firstOrNull { it.id == billId }
            if (bill == null || bill.isPaid) {
                current
            } else {
                val payment = TransactionEntity(
                    id = UUID.randomUUID().toString(),
                    label = bill.name,
                    category = "Fijos",
                    amount = bill.amount,
                    isIncome = false,
                    formattedDate = shortDate,
                    timestamp = System.currentTimeMillis(),
                    linkedBillId = bill.id
                )
                current.copy(
                    fixedBills = current.fixedBills.map { existing ->
                        if (existing.id == billId) existing.copy(isPaid = true) else existing
                    },
                    transactions = listOf(payment) + current.transactions,
                    lastDeletedTransaction = null
                )
            }
        }
    }

    companion object {
        const val ACTION_MARK_BILL_PAID = "com.marea.action.MARK_BILL_PAID"
        const val ACTION_DISABLE_TIPS = "com.marea.action.DISABLE_TIPS"
        const val EXTRA_BILL_ID = "extra_bill_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
