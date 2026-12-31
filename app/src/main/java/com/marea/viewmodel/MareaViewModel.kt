package com.marea.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.marea.audio.MareaHaptics
import com.marea.audio.MareaSoundEngine
import com.marea.data.FixedBillEntity
import com.marea.data.MareaDataStore
import com.marea.data.MareaPersistedState
import com.marea.data.PocketEntity
import com.marea.data.TransactionEntity
import com.marea.notifications.MareaNotificationRenderer
import com.marea.backup.MareaDriveBackup
import com.marea.notifications.MareaNotificationScheduler
import com.marea.ui.screen.FixedBillUi
import com.marea.ui.screen.MareaVisualState
import com.marea.ui.screen.PocketUi
import com.marea.ui.screen.TransactionUi
import com.marea.ui.theme.ClimateMode
import com.marea.ui.theme.MoodState
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Fuente única de verdad: MareaPersistedState (JSON en DataStore) ->
 * MareaVisualState (contrato de la UI). Todos los cálculos son puros y
 * deterministas; la escritura se serializa en un canal conflated.
 */
class MareaViewModel(application: Application) : AndroidViewModel(application) {

    val soundEngine = MareaSoundEngine(application)
    val haptics = MareaHaptics(application)

    private val dataStore = MareaDataStore(application)
    private val persistChannel = Channel<MareaPersistedState>(Channel.CONFLATED)

    private var persisted = MareaPersistedState.initial()
    private var isAlertPreview = false
    private var stateLoaded = false
    private var alertJob: Job? = null

    private val _uiState = MutableStateFlow(buildUiState())
    val uiState: StateFlow<MareaVisualState> = _uiState.asStateFlow()

    private val shortDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale("es", "MX"))

    init {
        viewModelScope.launch {
            persisted = dataStore.load()
            // Migración v1.4: datos de v1.3 no traen bolsillos; se siembran
            // los cuatro de Diego sin tocar saldo, movimientos ni fijos.
            if (persisted.pockets.isEmpty()) {
                persisted = persisted.copy(pockets = MareaPersistedState.defaultPockets())
                persist()
            }
            soundEngine.setEnabled(persisted.soundEnabled)
            stateLoaded = true
            publish()
            // Al abrir la app, los trabajos de notificación se sincronizan
            // con las preferencias guardadas.
            MareaNotificationScheduler.sync(getApplication(), persisted, force = true)
            if (persisted.driveBackupConnected) {
                MareaDriveBackup.ensureScheduled(getApplication())
            }
        }
        viewModelScope.launch {
            while (true) {
                val snapshot = persistChannel.receive()
                dataStore.save(snapshot)
            }
        }
    }

    fun selectClimate(mode: ClimateMode) {
        if (!stateLoaded) return
        persisted = persisted.copy(climateMode = mode.name)
        publish()
        persist()
    }

    fun toggleAlertPreview(enabled: Boolean) {
        isAlertPreview = enabled
        publish()
        alertJob?.cancel()
        if (enabled) {
            alertJob = viewModelScope.launch {
                delay(ALERT_PREVIEW_MS)
                isAlertPreview = false
                publish()
            }
        }
    }

    fun toggleSound(enabled: Boolean) {
        if (!stateLoaded) return
        persisted = persisted.copy(soundEnabled = enabled)
        soundEngine.setEnabled(enabled)
        publish()
        persist()
    }

    fun toggleBillPaid(billId: String) {
        if (!stateLoaded) return
        val bill = persisted.fixedBills.firstOrNull { it.id == billId } ?: return
        if (!bill.isPaid) {
            MareaNotificationRenderer.cancelBill(getApplication(), billId)
        }
        persisted = if (!bill.isPaid) {
            val payment = TransactionEntity(
                id = UUID.randomUUID().toString(),
                label = bill.name,
                category = CATEGORY_FIJOS,
                amount = bill.amount,
                isIncome = false,
                formattedDate = formatShortDate(),
                timestamp = System.currentTimeMillis(),
                linkedBillId = bill.id
            )
            persisted.copy(
                fixedBills = persisted.fixedBills.map { current ->
                    if (current.id == billId) current.copy(isPaid = true) else current
                },
                transactions = listOf(payment) + persisted.transactions,
                lastDeletedTransaction = null
            )
        } else {
            persisted.copy(
                fixedBills = persisted.fixedBills.map { current ->
                    if (current.id == billId) current.copy(isPaid = false) else current
                },
                transactions = persisted.transactions.filterNot { it.linkedBillId == billId },
                lastDeletedTransaction = null
            )
        }
        publish()
        persist()
    }

    fun addFixedBill(name: String, amount: Double, dueDay: Int) {
        if (!stateLoaded) return
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        if (amount.isNaN() || amount.isInfinite() || amount <= 0.0) return
        if (dueDay !in 1..31) return
        val bill = FixedBillEntity(
            id = "bill_" + UUID.randomUUID().toString(),
            name = cleanName,
            amount = amount,
            dueDay = dueDay,
            isPaid = false
        )
        persisted = persisted.copy(
            fixedBills = (persisted.fixedBills + bill).sortedBy { it.dueDay }
        )
        publish()
        persist()
    }

    fun deleteFixedBill(billId: String) {
        if (!stateLoaded) return
        if (persisted.fixedBills.none { it.id == billId }) return
        MareaNotificationRenderer.cancelBill(getApplication(), billId)
        persisted = persisted.copy(
            fixedBills = persisted.fixedBills.filterNot { it.id == billId },
            transactions = persisted.transactions.filterNot { it.linkedBillId == billId },
            lastDeletedTransaction = persisted.lastDeletedTransaction
                ?.takeIf { it.linkedBillId != billId }
        )
        publish()
        persist()
    }

    fun saveBaseBalance(amount: Double) {
        if (!stateLoaded) return
        if (amount.isNaN() || amount.isInfinite() || amount < 0.0) return
        persisted = persisted.copy(baseBalance = amount)
        publish()
        persist()
    }

    fun savePocket(pocketId: String?, name: String, balance: Double) {
        if (!stateLoaded) return
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        if (balance.isNaN() || balance.isInfinite()) return
        persisted = if (pocketId == null) {
            persisted.copy(
                pockets = persisted.pockets + PocketEntity(
                    id = "pocket_" + UUID.randomUUID().toString(),
                    name = cleanName,
                    balance = balance
                )
            )
        } else {
            if (persisted.pockets.none { it.id == pocketId }) return
            persisted.copy(
                pockets = persisted.pockets.map { current ->
                    if (current.id == pocketId) {
                        current.copy(name = cleanName, balance = balance)
                    } else {
                        current
                    }
                }
            )
        }
        publish()
        persist()
    }

    fun deletePocket(pocketId: String) {
        if (!stateLoaded) return
        if (persisted.pockets.none { it.id == pocketId }) return
        persisted = persisted.copy(
            pockets = persisted.pockets.filterNot { it.id == pocketId }
        )
        publish()
        persist()
    }

    fun transferPocket(fromId: String, toId: String, amount: Double) {
        if (!stateLoaded) return
        if (fromId == toId) return
        if (amount.isNaN() || amount.isInfinite() || amount <= 0.0) return
        if (persisted.pockets.none { it.id == fromId }) return
        if (persisted.pockets.none { it.id == toId }) return
        persisted = persisted.copy(
            pockets = persisted.pockets.map { current ->
                when (current.id) {
                    fromId -> current.copy(balance = current.balance - amount)
                    toId -> current.copy(balance = current.balance + amount)
                    else -> current
                }
            }
        )
        publish()
        persist()
    }

    fun registerMovement(
        amount: Double,
        isIncome: Boolean,
        category: String,
        note: String,
        pocketId: String? = null
    ) {
        if (!stateLoaded) return
        if (amount.isNaN() || amount.isInfinite() || amount <= 0.0) return
        val cleanCategory = category.ifBlank { if (isIncome) "Ingreso" else "Gasto" }
        val label = note.ifBlank { cleanCategory }
        val movement = TransactionEntity(
            id = UUID.randomUUID().toString(),
            label = label,
            category = cleanCategory,
            amount = amount,
            isIncome = isIncome,
            formattedDate = formatShortDate(),
            timestamp = System.currentTimeMillis(),
            linkedBillId = null,
            pocketId = pocketId
        )
        persisted = persisted.copy(
            transactions = listOf(movement) + persisted.transactions,
            lastDeletedTransaction = null,
            pockets = applyPocketDelta(pocketId, if (isIncome) amount else -amount)
        )
        publish()
        persist()
    }

    fun deleteTransaction(transactionId: String) {
        if (!stateLoaded) return
        val target = persisted.transactions.firstOrNull { it.id == transactionId } ?: return
        val updatedBills = if (target.linkedBillId != null) {
            persisted.fixedBills.map { current ->
                if (current.id == target.linkedBillId) current.copy(isPaid = false) else current
            }
        } else {
            persisted.fixedBills
        }
        persisted = persisted.copy(
            fixedBills = updatedBills,
            transactions = persisted.transactions.filterNot { it.id == transactionId },
            lastDeletedTransaction = target,
            pockets = applyPocketDelta(
                target.pocketId,
                if (target.isIncome) -target.amount else target.amount
            )
        )
        publish()
        persist()
    }

    fun undoLastDelete() {
        if (!stateLoaded) return
        val restored = persisted.lastDeletedTransaction ?: return
        val updatedBills = if (restored.linkedBillId != null) {
            persisted.fixedBills.map { current ->
                if (current.id == restored.linkedBillId) current.copy(isPaid = true) else current
            }
        } else {
            persisted.fixedBills
        }
        persisted = persisted.copy(
            fixedBills = updatedBills,
            transactions = listOf(restored) +
                persisted.transactions.filterNot { it.id == restored.id },
            lastDeletedTransaction = null,
            pockets = applyPocketDelta(
                restored.pocketId,
                if (restored.isIncome) restored.amount else -restored.amount
            )
        )
        publish()
        persist()
    }

    fun resetCycle() {
        if (!stateLoaded) return
        persisted = persisted.copy(
            fixedBills = persisted.fixedBills.map { it.copy(isPaid = false) },
            transactions = emptyList(),
            lastDeletedTransaction = null
        )
        publish()
        persist()
    }

    fun setBillRemindersEnabled(enabled: Boolean) {
        if (!stateLoaded) return
        persisted = persisted.copy(billRemindersEnabled = enabled)
        if (!enabled) {
            persisted.fixedBills.forEach { bill ->
                MareaNotificationRenderer.cancelBill(getApplication(), bill.id)
            }
        }
        publish()
        persist()
        MareaNotificationScheduler.sync(getApplication(), persisted)
    }

    fun setDailyLogReminderEnabled(enabled: Boolean) {
        if (!stateLoaded) return
        persisted = persisted.copy(dailyLogReminderEnabled = enabled)
        if (!enabled) {
            MareaNotificationRenderer.cancelDaily(getApplication())
        }
        publish()
        persist()
        MareaNotificationScheduler.sync(getApplication(), persisted)
    }

    fun setFinanceTipsEnabled(enabled: Boolean) {
        if (!stateLoaded) return
        persisted = persisted.copy(financeTipsEnabled = enabled)
        if (!enabled) {
            MareaNotificationRenderer.cancelTips(getApplication())
        }
        publish()
        persist()
        MareaNotificationScheduler.sync(getApplication(), persisted)
    }

    /**
     * La hoja de ajustes conectó la cuenta o subió el respaldo: se guarda
     * el estado y se programa (o cancela) la subida diaria de madrugada.
     */
    fun updateDriveBackup(
        connected: Boolean,
        fileId: String?,
        lastUploadMillis: Long
    ) {
        if (!stateLoaded) return
        persisted = persisted.copy(
            driveBackupConnected = connected,
            driveBackupFileId = fileId ?: persisted.driveBackupFileId,
            driveLastUploadMillis = if (lastUploadMillis > 0L) {
                lastUploadMillis
            } else {
                persisted.driveLastUploadMillis
            },
            driveLastUploadOk = if (lastUploadMillis > 0L) {
                true
            } else {
                persisted.driveLastUploadOk
            }
        )
        publish()
        persist()
        if (connected) {
            MareaDriveBackup.ensureScheduled(getApplication())
        } else {
            MareaDriveBackup.cancelScheduled(getApplication())
        }
    }

    /** Vista previa real de las notificaciones para validar el diseño. */
    fun testNotifications() {
        if (!stateLoaded) return
        MareaNotificationRenderer.showTest(getApplication(), persisted)
    }

    /**
     * Recarga el estado desde DataStore. Cubre el caso en que un botón de
     * notificación (Marcar pagado / Desactivar consejos) modificó los datos
     * con la app en segundo plano.
     */
    fun refreshFromStore() {
        if (!stateLoaded) return
        viewModelScope.launch {
            val loaded = dataStore.load()
            if (loaded != persisted) {
                persisted = loaded
                soundEngine.setEnabled(persisted.soundEnabled)
                publish()
            }
            // Siempre: si Diego concedió un permiso en Ajustes del sistema
            // y volvió, la firma del scheduler cambia y reprograma solo.
            MareaNotificationScheduler.sync(getApplication(), persisted)
        }
    }

    override fun onCleared() {
        alertJob?.cancel()
        soundEngine.release()
        haptics.release()
        super.onCleared()
    }

    private fun persist() {
        persistChannel.trySend(persisted)
    }

    private fun publish() {
        _uiState.value = buildUiState()
    }

    private fun buildUiState(): MareaVisualState {
        val base = persisted.baseBalance
        val retained = persisted.fixedBills
            .filter { !it.isPaid }
            .sumOf { it.amount }
        val expenses = persisted.transactions
            .filter { !it.isIncome }
            .sumOf { it.amount }
        val incomes = persisted.transactions
            .filter { it.isIncome }
            .sumOf { it.amount }
        val freeBalance = base - retained - expenses + incomes
        val marginRatio = if (base <= 0.0) {
            0.0
        } else {
            (freeBalance / base).coerceIn(0.0, 1.0)
        }
        val mood = when {
            marginRatio >= MOOD_SERENO -> MoodState.SERENO
            marginRatio >= MOOD_CAUTELA -> MoodState.CAUTELA
            else -> MoodState.TENSO
        }

        return MareaVisualState(
            baseBalance = base,
            freeBalance = freeBalance,
            totalRetained = retained,
            marginRatio = marginRatio.toFloat(),
            calmStreakDays = persisted.calmStreakDays,
            mood = mood,
            climateMode = persisted.toClimateMode(),
            isAlertPreview = isAlertPreview,
            soundEnabled = persisted.soundEnabled,
            fixedBills = persisted.fixedBills.sortedBy { it.dueDay }.map { it.toUi() },
            transactions = persisted.transactions
                .sortedByDescending { it.timestamp }
                .map { it.toUi() },
            nextBill = nextUnpaidBill(persisted.fixedBills)?.toUi(),
            canUndoDelete = persisted.lastDeletedTransaction != null,
            pockets = persisted.pockets.map { it.toUi() },
            pocketsTotal = persisted.pockets.sumOf { it.balance },
            billRemindersEnabled = persisted.billRemindersEnabled,
            dailyLogReminderEnabled = persisted.dailyLogReminderEnabled,
            financeTipsEnabled = persisted.financeTipsEnabled,
            driveBackupConnected = persisted.driveBackupConnected,
            driveBackupFileId = persisted.driveBackupFileId,
            driveLastUploadMillis = persisted.driveLastUploadMillis,
            driveLastUploadOk = persisted.driveLastUploadOk
        )
    }

    private fun nextUnpaidBill(bills: List<FixedBillEntity>): FixedBillEntity? {
        val today = LocalDate.now().dayOfMonth
        return bills.filter { !it.isPaid && it.dueDay >= today }.minByOrNull { it.dueDay }
            ?: bills.filter { !it.isPaid }.minByOrNull { it.dueDay }
    }

    private fun formatShortDate(): String = LocalDate.now().format(shortDateFormatter)

    private fun MareaPersistedState.toClimateMode(): ClimateMode =
        runCatching { ClimateMode.valueOf(climateMode) }
            .getOrDefault(ClimateMode.AUTO)

    private fun FixedBillEntity.toUi(): FixedBillUi = FixedBillUi(
        id = id,
        name = name,
        amount = amount,
        dueDay = dueDay,
        isPaid = isPaid
    )

    private fun TransactionEntity.toUi(): TransactionUi = TransactionUi(
        id = id,
        label = label,
        category = category,
        amount = amount,
        isIncome = isIncome,
        formattedDate = formattedDate,
        pocketName = pocketId?.let { pid ->
            persisted.pockets.firstOrNull { it.id == pid }?.name
        },
        timestamp = timestamp,
        linkedBillId = linkedBillId
    )

    private fun PocketEntity.toUi(): PocketUi = PocketUi(
        id = id,
        name = name,
        balance = balance
    )

    private fun applyPocketDelta(pocketId: String?, delta: Double): List<PocketEntity> {
        if (pocketId == null || delta == 0.0) return persisted.pockets
        return persisted.pockets.map { current ->
            if (current.id == pocketId) {
                current.copy(balance = current.balance + delta)
            } else {
                current
            }
        }
    }

    private companion object {
        const val CATEGORY_FIJOS = "Fijos"
        const val ALERT_PREVIEW_MS = 4_000L
        const val MOOD_SERENO = 0.45
        const val MOOD_CAUTELA = 0.20
    }
}
