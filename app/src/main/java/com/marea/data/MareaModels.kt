package com.marea.data

import kotlinx.serialization.Serializable

private const val DEFAULT_BASE_BALANCE = 1998.0
private const val DEFAULT_CLIMATE_MODE = "AUTO"

/**
 * Suscripción fija que se aparta cada ciclo antes de gastar.
 */
@Serializable
data class FixedBillEntity(
    val id: String,
    val name: String,
    val amount: Double,
    val dueDay: Int,
    val isPaid: Boolean = false
)

/**
 * Movimiento del ciclo. [linkedBillId] conecta el gasto automático que se
 * genera al marcar un fijo como pagado, para poder revertirlo al desmarcarlo.
 */
@Serializable
data class TransactionEntity(
    val id: String,
    val label: String,
    val category: String,
    val amount: Double,
    val isIncome: Boolean,
    val formattedDate: String,
    val timestamp: Long,
    val linkedBillId: String? = null,
    /** Bolsillo del que salió (gasto) o al que entró (ingreso), si se eligió. */
    val pocketId: String? = null
)

/**
 * Bolsillo: dónde está físicamente el dinero (BBVA, Spin, efectivo, morralla).
 * Es un registro de ubicación, independiente del saldo base/libre del ciclo.
 */
@Serializable
data class PocketEntity(
    val id: String,
    val name: String,
    val balance: Double = 0.0
)

/**
 * Único documento persistido en DataStore Preferences como JSON.
 * [lastDeletedTransaction] sobrevive para mantener válido "Deshacer último".
 */
@Serializable
data class MareaPersistedState(
    val baseBalance: Double = DEFAULT_BASE_BALANCE,
    val climateMode: String = DEFAULT_CLIMATE_MODE,
    val soundEnabled: Boolean = true,
    val calmStreakDays: Int = 1,
    val fixedBills: List<FixedBillEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val lastDeletedTransaction: TransactionEntity? = null,
    val pockets: List<PocketEntity> = emptyList(),
    // Notificaciones (v1.7): todo con valor por defecto para no romper
    // los datos guardados por versiones anteriores.
    val billRemindersEnabled: Boolean = true,
    val dailyLogReminderEnabled: Boolean = true,
    val financeTipsEnabled: Boolean = false,
    val dailyLogHour: Int = 20,
    val dailyLogMinute: Int = 30,
    /** billId -> "yyyy-MM-dd" del último recordatorio enviado. */
    val lastBillNotifiedDate: Map<String, String> = emptyMap(),
    val lastDailyLogNotifiedDate: String? = null,
    val lastTipSentMillis: Long = 0L,
    val lastTipIndex: Int = -1,
    // Respaldo en Drive (v1.9): un solo archivo visible en carpeta MAREA,
    // sobrescrito cada madrugada. Defaults para no romper datos previos.
    val driveBackupConnected: Boolean = false,
    val driveBackupFileId: String? = null,
    val driveLastUploadMillis: Long = 0L,
    val driveLastUploadOk: Boolean = false
) {
    companion object {
        fun initial(): MareaPersistedState = MareaPersistedState(
            baseBalance = DEFAULT_BASE_BALANCE,
            climateMode = DEFAULT_CLIMATE_MODE,
            soundEnabled = true,
            calmStreakDays = 1,
            fixedBills = listOf(
                FixedBillEntity(
                    id = "bill_crunchyroll",
                    name = "Crunchyroll",
                    amount = 39.0,
                    dueDay = 14,
                    isPaid = false
                ),
                FixedBillEntity(
                    id = "bill_torbox",
                    name = "TorBox",
                    amount = 60.0,
                    dueDay = 15,
                    isPaid = false
                ),
                FixedBillEntity(
                    id = "bill_google_one",
                    name = "Google One",
                    amount = 99.0,
                    dueDay = 17,
                    isPaid = false
                )
            ),
            transactions = emptyList(),
            lastDeletedTransaction = null,
            pockets = defaultPockets()
        )

        fun defaultPockets(): List<PocketEntity> = listOf(
            PocketEntity(id = "pocket_bbva", name = "BBVA"),
            PocketEntity(id = "pocket_spin", name = "Spin"),
            PocketEntity(id = "pocket_efectivo", name = "Efectivo"),
            PocketEntity(id = "pocket_morralla", name = "Morralla")
        )
    }
}
