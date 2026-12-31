package com.marea.notifications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.marea.MainActivity
import com.marea.R
import com.marea.data.FixedBillEntity
import com.marea.data.MareaPersistedState
import com.marea.ui.theme.formatMxn
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Arma las notificaciones personalizadas de MAREA con
 * [NotificationCompat.DecoratedCustomViewStyle] y RemoteViews XML clásicas.
 * El header del sistema (MAREA · ahora) lo pone Android; aquí solo va el
 * cuerpo contraído/expandido del diseño de Diego. Nada queda fijo en la
 * barra: todo se puede deslizar para descartar.
 */
object MareaNotificationRenderer {

    /** Familia de color según el tipo/urgencia del aviso. */
    private enum class Family(val accentRes: Int, val softRes: Int) {
        TEAL(R.color.notif_teal, R.color.notif_teal_soft),
        COPPER(R.color.notif_copper, R.color.notif_copper_soft),
        TENSO(R.color.notif_tenso, R.color.notif_tenso_soft),
        OBSIDIANA(R.color.notif_obsidiana, R.color.notif_obsidiana_soft)
    }

    private data class Content(
        val badge: String,
        val collapsedTitle: String,
        val collapsedSubtitle: String,
        val expandedTitle: String,
        val expandedSubtitle: String,
        val amountText: String?,
        val progressRatio: Float?,
        val family: Family,
        val primaryLabel: String,
        val primaryIntent: PendingIntent,
        val secondaryLabel: String,
        val secondaryIntent: PendingIntent,
        val contentIntent: PendingIntent? = null
    )

    fun notificationIdForBill(billId: String): Int = 1000 + abs(billId.hashCode() % 900)

    // ------------------------------------------------------------------ Fijos

    fun showBillReminder(
        context: Context,
        bill: FixedBillEntity,
        daysUntilDue: Long,
        freeBalance: Double,
        marginRatio: Float
    ) {
        val whenText = when {
            daysUntilDue <= 0L -> "Vence hoy"
            daysUntilDue == 1L -> "Vence mañana"
            else -> "Faltan $daysUntilDue días"
        }
        val family = when {
            daysUntilDue <= 0L -> Family.TENSO
            daysUntilDue == 1L -> Family.COPPER
            else -> Family.TEAL
        }
        val notifId = notificationIdForBill(bill.id)
        show(
            context = context,
            channelId = MareaNotificationChannels.BILLS,
            notificationId = notifId,
            content = Content(
                badge = "RECORDATORIO",
                collapsedTitle = "Recordatorio · ${bill.name}",
                collapsedSubtitle = "$whenText · Vence el día ${bill.dueDay} · Apartado",
                expandedTitle = bill.name,
                expandedSubtitle = "$whenText · Vence el día ${bill.dueDay} · " +
                    "Saldo libre: ${formatMxn(freeBalance)}",
                amountText = formatMxn(bill.amount),
                progressRatio = marginRatio,
                family = family,
                primaryLabel = "Marcar pagado",
                primaryIntent = markBillPaidIntent(context, bill.id, notifId),
                secondaryLabel = "Abrir MAREA",
                secondaryIntent = openSheetIntent(context, SHEET_FIXED_BILLS, notifId)
            )
        )
    }

    // ----------------------------------------------------------- Registro diario

    fun showDailyLog(
        context: Context,
        movementsToday: Int,
        freeBalance: Double,
        marginRatio: Float
    ) {
        val hasMovements = movementsToday > 0
        val title = if (hasMovements) "¿Algo más hoy?" else "Registra tus movimientos de hoy"
        val subtitle = if (hasMovements) {
            "Llevas $movementsToday mov. hoy · Libre: ${formatMxn(freeBalance)}"
        } else {
            "Cada peso cuenta para mantener tu saldo real"
        }
        val notifId = MareaNotificationChannels.DAILY_NOTIFICATION_ID
        show(
            context = context,
            channelId = MareaNotificationChannels.DAILY,
            notificationId = notifId,
            content = Content(
                badge = "REGISTRO DIARIO",
                collapsedTitle = "Registro diario",
                collapsedSubtitle = subtitle,
                expandedTitle = title,
                expandedSubtitle = subtitle,
                amountText = formatMxn(freeBalance),
                progressRatio = marginRatio,
                family = Family.TEAL,
                primaryLabel = "+ Registrar",
                primaryIntent = openSheetIntent(context, SHEET_REGISTER, notifId),
                secondaryLabel = "Abrir MAREA",
                secondaryIntent = openSheetIntent(context, null, notifId + 1)
            )
        )
    }

    // ----------------------------------------------------------------- Consejos

    fun showTip(context: Context, tip: String) {
        val notifId = MareaNotificationChannels.TIPS_NOTIFICATION_ID
        show(
            context = context,
            channelId = MareaNotificationChannels.TIPS,
            notificationId = notifId,
            content = Content(
                badge = "CONSEJO",
                collapsedTitle = "Consejo MAREA",
                collapsedSubtitle = tip,
                expandedTitle = "Un consejo, hermano",
                expandedSubtitle = tip,
                amountText = null,
                progressRatio = null,
                family = Family.OBSIDIANA,
                primaryLabel = "Abrir MAREA",
                primaryIntent = openSheetIntent(context, null, notifId),
                secondaryLabel = "Desactivar",
                secondaryIntent = disableTipsIntent(context, notifId),
                contentIntent = openSheetIntent(context, null, notifId + 3)
            )
        )
    }

    // ------------------------------------------------------------------- Prueba

    /**
     * Vista previa real para validar el diseño al instante: cada toque rota
     * entre recordatorio de fijo, registro diario y consejo, usando los
     * datos actuales de Diego cuando existen.
     */
    fun showTest(context: Context, state: MareaPersistedState) {
        val prefs = context.getSharedPreferences("marea_notif_test", Context.MODE_PRIVATE)
        val index = prefs.getInt("test_index", 0)
        prefs.edit().putInt("test_index", index + 1).apply()

        val freeBalance = freeBalanceOf(state)
        val marginRatio = marginRatioOf(state, freeBalance)
        when (index % 3) {
            0 -> {
                val bill = state.fixedBills.firstOrNull { !it.isPaid }
                    ?: state.fixedBills.firstOrNull()
                    ?: FixedBillEntity(
                        id = "bill_crunchyroll",
                        name = "Crunchyroll",
                        amount = 39.0,
                        dueDay = 14,
                        isPaid = false
                    )
                val days = daysUntilDue(bill.dueDay, LocalDate.now())
                showBillReminder(context, bill, days, freeBalance, marginRatio)
            }
            1 -> showDailyLog(
                context = context,
                movementsToday = movementsTodayOf(state),
                freeBalance = freeBalance,
                marginRatio = marginRatio
            )
            else -> {
                val tips = MareaNotificationTips.tips
                val tip = tips[(state.lastTipIndex + 1).mod(tips.size)]
                showTip(context, tip)
            }
        }
    }

    // ----------------------------------------------------------------- Cancelar

    fun cancelBill(context: Context, billId: String) {
        NotificationManagerCompat.from(context).cancel(notificationIdForBill(billId))
    }

    fun cancelDaily(context: Context) {
        NotificationManagerCompat.from(context)
            .cancel(MareaNotificationChannels.DAILY_NOTIFICATION_ID)
    }

    fun cancelTips(context: Context) {
        NotificationManagerCompat.from(context)
            .cancel(MareaNotificationChannels.TIPS_NOTIFICATION_ID)
    }

    fun cancel(context: Context, notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    // ------------------------------------------------------------- Cálculos base

    fun freeBalanceOf(state: MareaPersistedState): Double {
        val retained = state.fixedBills.filter { !it.isPaid }.sumOf { it.amount }
        val expenses = state.transactions.filter { !it.isIncome }.sumOf { it.amount }
        val incomes = state.transactions.filter { it.isIncome }.sumOf { it.amount }
        return state.baseBalance - retained - expenses + incomes
    }

    fun marginRatioOf(state: MareaPersistedState, freeBalance: Double): Float {
        if (state.baseBalance <= 0.0) return 0f
        return (freeBalance / state.baseBalance).coerceIn(0.0, 1.0).toFloat()
    }

    fun movementsTodayOf(state: MareaPersistedState): Int {
        val today = LocalDate.now()
        return state.transactions.count { tx ->
            val date = java.time.Instant.ofEpochMilli(tx.timestamp)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalDate()
            date == today
        }
    }

    /** Próxima fecha real de vencimiento, con clamping en meses cortos. */
    fun nextDueDate(dueDay: Int, today: LocalDate): LocalDate {
        val clampedDay = dueDay.coerceIn(1, 31)
        val thisMonth = today.withDayOfMonth(minOf(clampedDay, today.lengthOfMonth()))
        if (!thisMonth.isBefore(today)) return thisMonth
        val nextMonth = today.plusMonths(1)
        return nextMonth.withDayOfMonth(minOf(clampedDay, nextMonth.lengthOfMonth()))
    }

    fun daysUntilDue(dueDay: Int, today: LocalDate): Long =
        java.time.temporal.ChronoUnit.DAYS.between(today, nextDueDate(dueDay, today))

    // -------------------------------------------------------------------- Intents

    const val SHEET_REGISTER = "REGISTER"
    const val SHEET_FIXED_BILLS = "FIXED_BILLS"

    private fun openSheetIntent(context: Context, sheet: String?, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("marea://open/${sheet ?: "home"}/$requestCode")
            if (sheet != null) putExtra(MainActivity.EXTRA_OPEN_SHEET, sheet)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun markBillPaidIntent(
        context: Context,
        billId: String,
        notificationId: Int
    ): PendingIntent {
        val intent = Intent(context, MareaNotificationActionReceiver::class.java).apply {
            action = MareaNotificationActionReceiver.ACTION_MARK_BILL_PAID
            data = Uri.parse("marea://mark-paid/$billId")
            putExtra(MareaNotificationActionReceiver.EXTRA_BILL_ID, billId)
            putExtra(MareaNotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun disableTipsIntent(context: Context, notificationId: Int): PendingIntent {
        val intent = Intent(context, MareaNotificationActionReceiver::class.java).apply {
            action = MareaNotificationActionReceiver.ACTION_DISABLE_TIPS
            data = Uri.parse("marea://disable-tips")
            putExtra(MareaNotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId + 7,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // -------------------------------------------------------------------- Render

    private fun show(
        context: Context,
        channelId: String,
        notificationId: Int,
        content: Content
    ) {
        MareaNotificationChannels.ensure(context)

        val accent = ContextCompat.getColor(context, content.family.accentRes)
        val soft = ContextCompat.getColor(context, content.family.softRes)
        val secondaryText = ContextCompat.getColor(context, R.color.notif_text_secondary)

        val collapsed = RemoteViews(context.packageName, R.layout.notif_marea_collapsed).apply {
            setInt(R.id.notif_accent_bar, "setColorFilter", accent)
            setTextViewText(R.id.notif_title, content.collapsedTitle)
            setTextViewText(R.id.notif_subtitle, content.collapsedSubtitle)
            if (content.amountText != null) {
                setViewVisibility(R.id.notif_amount, View.VISIBLE)
                setTextViewText(R.id.notif_amount, content.amountText)
                setTextColor(R.id.notif_amount, soft)
            } else {
                setViewVisibility(R.id.notif_amount, View.GONE)
            }
        }

        val expanded = RemoteViews(context.packageName, R.layout.notif_marea_expanded).apply {
            setTextViewText(R.id.notif_badge, content.badge)
            setTextColor(R.id.notif_badge, soft)
            setTextViewText(R.id.notif_title, content.expandedTitle)
            setTextViewText(R.id.notif_subtitle, content.expandedSubtitle)
            if (content.amountText != null) {
                setViewVisibility(R.id.notif_amount, View.VISIBLE)
                setTextViewText(R.id.notif_amount, content.amountText)
                setTextColor(R.id.notif_amount, soft)
            } else {
                setViewVisibility(R.id.notif_amount, View.GONE)
            }
            if (content.progressRatio != null) {
                setViewVisibility(R.id.notif_progress, View.VISIBLE)
                setProgressBar(
                    R.id.notif_progress,
                    100,
                    (content.progressRatio.coerceIn(0f, 1f) * 100f).roundToInt(),
                    false
                )
            } else {
                setViewVisibility(R.id.notif_progress, View.GONE)
            }
            setTextViewText(R.id.notif_btn_primary, content.primaryLabel)
            setOnClickPendingIntent(R.id.notif_btn_primary, content.primaryIntent)
            setTextViewText(R.id.notif_btn_secondary, content.secondaryLabel)
            setOnClickPendingIntent(R.id.notif_btn_secondary, content.secondaryIntent)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Tintes exactos por familia (Android 12+; en versiones
                // anteriores quedan los drawables base en teal).
                setColorStateList(
                    R.id.notif_badge,
                    "setBackgroundTintList",
                    ColorStateList.valueOf(soft)
                )
                setColorStateList(
                    R.id.notif_btn_primary,
                    "setBackgroundTintList",
                    ColorStateList.valueOf(accent)
                )
                setColorStateList(
                    R.id.notif_btn_secondary,
                    "setBackgroundTintList",
                    ColorStateList.valueOf(withAlpha(secondaryText, 0.55f))
                )
                setColorStateList(
                    R.id.notif_progress,
                    "setProgressTintList",
                    ColorStateList.valueOf(accent)
                )
            }
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_marea)
            .setColor(accent)
            .setContentTitle(content.expandedTitle)
            .setContentText(content.expandedSubtitle)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(collapsed)
            .setCustomBigContentView(expanded)
            .setCustomHeadsUpContentView(collapsed)
            .setContentIntent(content.contentIntent ?: content.secondaryIntent)
            .setAutoCancel(true)
            .setPriority(MareaNotificationChannels.priorityFor(channelId))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    private fun withAlpha(color: Int, alpha: Float): Int =
        Color.argb(
            (alpha.coerceIn(0f, 1f) * 255f).roundToInt(),
            Color.red(color),
            Color.green(color),
            Color.blue(color)
        )
}
