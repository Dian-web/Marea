package com.marea.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.marea.ui.screen.MareaHomeScreen
import com.marea.ui.screen.MareaSheet
import com.marea.ui.screen.MareaVisualCallbacks
import com.marea.viewmodel.MareaViewModel

/**
 * Raíz de la app: colecta el estado con ciclo de vida y conecta cada callback
 * visual con la lógica del ViewModel más el feedback de audio y háptica.
 */
@Composable
fun MareaAppRoot(
    viewModel: MareaViewModel,
    modifier: Modifier = Modifier,
    tiltProvider: () -> Offset = { Offset.Zero },
    initialSheet: MareaSheet? = null,
    initialSheetToken: Long = 0L
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sound = viewModel.soundEngine
    val haptics = viewModel.haptics

    val callbacks = remember(viewModel) {
        MareaVisualCallbacks(
            onSelectClimate = { mode ->
                viewModel.selectClimate(mode)
                sound.playClimateShift()
                haptics.softTick()
            },
            onToggleAlertPreview = { enabled ->
                viewModel.toggleAlertPreview(enabled)
                if (enabled) {
                    sound.playAlertPulse()
                    haptics.alertPulse()
                } else {
                    sound.playRippleDrop()
                    haptics.softTick()
                }
            },
            onToggleSound = { enabled ->
                viewModel.toggleSound(enabled)
                if (enabled) sound.playRippleDrop()
                haptics.softTick()
            },
            onToggleBillPaid = { billId ->
                viewModel.toggleBillPaid(billId)
                sound.playRippleDrop()
                haptics.softTick()
            },
            onAddFixedBill = { name, amount, dueDay ->
                viewModel.addFixedBill(name, amount, dueDay)
                sound.playRippleDrop()
                haptics.confirmTick()
            },
            onDeleteFixedBill = { billId ->
                viewModel.deleteFixedBill(billId)
                sound.playRippleDrop()
                haptics.softTick()
            },
            onSaveBaseBalance = { amount ->
                viewModel.saveBaseBalance(amount)
                sound.playRippleDrop()
                haptics.softTick()
            },
            onSavePocket = { pocketId, name, balance ->
                viewModel.savePocket(pocketId, name, balance)
                sound.playRippleDrop()
                haptics.confirmTick()
            },
            onDeletePocket = { pocketId ->
                viewModel.deletePocket(pocketId)
                sound.playRippleDrop()
                haptics.softTick()
            },
            onTransferPocket = { fromId, toId, amount ->
                viewModel.transferPocket(fromId, toId, amount)
                sound.playRippleDrop()
                haptics.confirmTick()
            },
            onRegisterMovement = { amount, isIncome, category, note, pocketId ->
                viewModel.registerMovement(amount, isIncome, category, note, pocketId)
                if (isIncome) {
                    sound.playIncomeConfirm()
                } else {
                    sound.playExpenseConfirm()
                }
                haptics.confirmTick()
            },
            onDeleteTransaction = { transactionId ->
                viewModel.deleteTransaction(transactionId)
                sound.playRippleDrop()
                haptics.softTick()
            },
            onUndoLastDelete = {
                viewModel.undoLastDelete()
                sound.playRippleDrop()
                haptics.softTick()
            },
            onResetCycle = {
                viewModel.resetCycle()
                sound.playRippleDrop()
                haptics.confirmTick()
            },
            onBackgroundTap = {
                sound.playRippleDrop()
                haptics.softTick()
            },
            onToggleBillReminders = { enabled ->
                viewModel.setBillRemindersEnabled(enabled)
                sound.playRippleDrop()
                haptics.softTick()
            },
            onToggleDailyLogReminder = { enabled ->
                viewModel.setDailyLogReminderEnabled(enabled)
                sound.playRippleDrop()
                haptics.softTick()
            },
            onToggleFinanceTips = { enabled ->
                viewModel.setFinanceTipsEnabled(enabled)
                sound.playRippleDrop()
                haptics.softTick()
            },
            onTestNotifications = {
                viewModel.testNotifications()
                sound.playRippleDrop()
                haptics.confirmTick()
            },
            onDriveBackupUpdated = { connected, fileId, lastUploadMillis ->
                viewModel.updateDriveBackup(connected, fileId, lastUploadMillis)
                sound.playRippleDrop()
                haptics.confirmTick()
            },
            onSheetVisibilityChanged = { visible ->
                if (visible) {
                    sound.playSheetOpen()
                } else {
                    sound.playSheetClose()
                }
                haptics.softTick()
            }
        )
    }

    MareaHomeScreen(
        state = state,
        callbacks = callbacks,
        modifier = modifier.fillMaxSize(),
        tiltProvider = tiltProvider,
        initialSheet = initialSheet,
        initialSheetToken = initialSheetToken
    )
}
