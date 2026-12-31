package com.marea.ui.screen

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.activity.result.IntentSenderRequest
import com.marea.backup.MareaDriveBackup
import com.marea.notifications.MareaNotificationScheduler
import com.marea.ui.components.GlassSheetOverlay
import com.marea.ui.components.MareaHairlineDivider
import com.marea.ui.components.MareaIcons
import com.marea.ui.components.MareaPillButton
import com.marea.ui.components.MareaSwitch
import com.marea.ui.components.RollingCurrencyText
import com.marea.ui.glass.LiquidGlassSurface
import com.marea.ui.motion.MareaBackgroundCanvas
import com.marea.ui.motion.RippleKind
import com.marea.ui.motion.rememberMareaRippleController
import com.marea.ui.theme.ClimateMode
import com.marea.ui.theme.MareaPalette
import com.marea.ui.theme.MareaPalettes
import com.marea.ui.theme.MoodState
import com.marea.ui.theme.formatMxn
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class MareaSheet {
    NONE,
    FIXED_BILLS,
    REGISTER,
    HISTORY,
    EDIT_BASE_BALANCE,
    ADD_FIXED_BILL,
    POCKETS,
    EDIT_POCKET,
    TRANSFER_POCKET,
    STATEMENT,
    ATMOSPHERE_NOTIFICATIONS
}

@Immutable
data class FixedBillUi(
    val id: String,
    val name: String,
    val amount: Double,
    val dueDay: Int,
    val isPaid: Boolean = false
)

@Immutable
data class TransactionUi(
    val id: String,
    val label: String,
    val category: String,
    val amount: Double,
    val isIncome: Boolean,
    val formattedDate: String,
    val pocketName: String? = null,
    val timestamp: Long = 0L,
    val linkedBillId: String? = null
)

@Immutable
data class PocketUi(
    val id: String,
    val name: String,
    val balance: Double
)

@Immutable
data class MareaVisualState(
    val baseBalance: Double,
    val freeBalance: Double,
    val totalRetained: Double,
    val marginRatio: Float, // 0f..1f
    val calmStreakDays: Int,
    val mood: MoodState,
    val climateMode: ClimateMode,
    val isAlertPreview: Boolean,
    val soundEnabled: Boolean,
    val fixedBills: List<FixedBillUi>,
    val transactions: List<TransactionUi>,
    val nextBill: FixedBillUi?,
    val canUndoDelete: Boolean,
    val pockets: List<PocketUi> = emptyList(),
    val pocketsTotal: Double = 0.0,
    val billRemindersEnabled: Boolean = true,
    val dailyLogReminderEnabled: Boolean = true,
    val financeTipsEnabled: Boolean = false,
    val driveBackupConnected: Boolean = false,
    val driveBackupFileId: String? = null,
    val driveLastUploadMillis: Long = 0L,
    val driveLastUploadOk: Boolean = false
)

@Immutable
class MareaVisualCallbacks(
    val onSelectClimate: (ClimateMode) -> Unit,
    val onToggleAlertPreview: (Boolean) -> Unit,
    val onToggleSound: (Boolean) -> Unit,
    val onToggleBillPaid: (String) -> Unit,
    val onAddFixedBill: (name: String, amount: Double, dueDay: Int) -> Unit = { _, _, _ -> },
    val onDeleteFixedBill: (String) -> Unit = {},
    val onSaveBaseBalance: (Double) -> Unit,
    val onSavePocket: (pocketId: String?, name: String, balance: Double) -> Unit = { _, _, _ -> },
    val onDeletePocket: (String) -> Unit = {},
    val onTransferPocket: (fromId: String, toId: String, amount: Double) -> Unit = { _, _, _ -> },
    val onRegisterMovement: (amount: Double, isIncome: Boolean, category: String, note: String, pocketId: String?) -> Unit,
    val onDeleteTransaction: (String) -> Unit,
    val onUndoLastDelete: () -> Unit,
    val onResetCycle: () -> Unit,
    val onBackgroundTap: () -> Unit = {},
    val onToggleBillReminders: (Boolean) -> Unit = {},
    val onToggleDailyLogReminder: (Boolean) -> Unit = {},
    val onToggleFinanceTips: (Boolean) -> Unit = {},
    val onTestNotifications: () -> Unit = {},
    val onDriveBackupUpdated: (Boolean, String?, Long) -> Unit = { _, _, _ -> },
    val onSheetVisibilityChanged: (Boolean) -> Unit = {}
)

private class BackgroundTapTracker {
    var lastTapAtMs: Long = 0L
    var lastTapOffset: Offset = Offset.Zero
}

private class HomeBlurCache {
    var lastStep: Int = -1
    var effect: androidx.compose.ui.graphics.RenderEffect? = null
}

@Composable
fun MareaHomeScreen(
    state: MareaVisualState,
    callbacks: MareaVisualCallbacks,
    modifier: Modifier = Modifier,
    tiltProvider: () -> Offset = { Offset.Zero },
    initialSheet: MareaSheet? = null,
    initialSheetToken: Long = 0L
) {
    val palette = MareaPalettes.resolve(
        mode = state.climateMode,
        mood = state.mood,
        alertPreview = state.isAlertPreview
    )
    val accent by animateColorAsState(
        targetValue = palette.accent,
        animationSpec = tween(750),
        label = "home_accent"
    )
    val secondary by animateColorAsState(
        targetValue = palette.secondary,
        animationSpec = tween(750),
        label = "home_secondary"
    )

    val backdropLayer = rememberGraphicsLayer()
    val rippleController = rememberMareaRippleController()
    var backdropOffset by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(Offset.Zero) }
    val frameTick = remember { mutableFloatStateOf(0f) }

    var activeSheet by remember { mutableStateOf(MareaSheet.NONE) }
    var editingPocketId by remember { mutableStateOf<String?>(null) }
    var sheetProgress by remember { mutableFloatStateOf(0f) }

    // Cache sin MutableState para evitar invalidaciones dentro de graphicsLayer
    val blurCache = remember { HomeBlurCache() }
    val tapTracker = remember { BackgroundTapTracker() }
    val doubleTapSlopPx = with(LocalDensity.current) { 72.dp.toPx() }

    fun openSheet(sheet: MareaSheet) {
        activeSheet = sheet
        callbacks.onSheetVisibilityChanged(sheet != MareaSheet.NONE)
    }

    // Aterrizaje desde una notificación (Registrar / Fijos)
    LaunchedEffect(initialSheetToken) {
        if (initialSheet != null && initialSheet != MareaSheet.NONE) {
            openSheet(initialSheet)
        }
    }

    val displayedMood = if (state.isAlertPreview) MoodState.TENSO else state.mood

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                backdropOffset = coords.positionInRoot()
                rootSize = Offset(coords.size.width.toFloat(), coords.size.height.toFloat())
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (activeSheet == MareaSheet.NONE) {
                        rippleController.emit(offset, RippleKind.TAP)
                        callbacks.onBackgroundTap()
                        // Botón camuflado con el ambiente: doble tap en el
                        // fondo abre Atmósfera & Notificaciones. Se detecta a mano para
                        // que la onda del tap simple siga siendo inmediata
                        // (onDoubleTap de Compose la retrasaría ~300 ms).
                        val now = System.currentTimeMillis()
                        val isDoubleTap = now - tapTracker.lastTapAtMs in 1..400 &&
                            (offset - tapTracker.lastTapOffset).getDistance() < doubleTapSlopPx
                        if (isDoubleTap) {
                            tapTracker.lastTapAtMs = 0L
                            openSheet(MareaSheet.ATMOSPHERE_NOTIFICATIONS)
                        } else {
                            tapTracker.lastTapAtMs = now
                            tapTracker.lastTapOffset = offset
                        }
                    }
                }
            }
    ) {
        // 1. FONDO VIVO (única capa grabada en backdropLayer)
        MareaBackgroundCanvas(
            palette = palette,
            backdropLayer = backdropLayer,
            rippleController = rippleController,
            tiltProvider = tiltProvider,
            onFrameTick = { t -> frameTick.floatValue = t }
        )

        // 2. PORTADA MINIMALISTA (se desenfoca y retrocede suavemente al abrir hoja)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = sheetProgress.coerceIn(0f, 1f)
                    val s = 1f - p * 0.045f
                    scaleX = s
                    scaleY = s
                    alpha = 1f - p * 0.35f
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val targetStep = (p * 36f).roundToInt() // 0..36 px
                        if (targetStep == 0) {
                            renderEffect = null
                        } else {
                            if (targetStep != blurCache.lastStep) {
                                blurCache.lastStep = targetStep
                                blurCache.effect = RenderEffect.createBlurEffect(
                                    targetStep.toFloat(),
                                    targetStep.toFloat(),
                                    Shader.TileMode.CLAMP
                                ).asComposeRenderEffect()
                            }
                            renderEffect = blurCache.effect
                        }
                    }
                }
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            // Encabezado superior ultra-limpio
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "MAREA",
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 4.sp
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(secondary, CircleShape)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "control de gastos minimalista",
                            color = palette.textSecondary.copy(alpha = 0.8f),
                            fontSize = 11.5.sp,
                            letterSpacing = 0.2.sp
                        )
                    }
                }

                LiquidGlassSurface(
                    backdropLayer = backdropLayer,
                    backdropRootOffset = backdropOffset,
                    cornerRadius = 18.dp,
                    bevelWidth = 10.dp,
                    refractionStrength = 10.dp,
                    blurRadius = 10.dp,
                    tintColor = palette.sheetSurface.copy(alpha = 0.42f),
                    shadowAlpha = 0.20f,
                    frameTickProvider = { frameTick.floatValue }
                ) {
                    Text(
                        text = "${state.calmStreakDays}d · ${displayedMood.label}",
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.3.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            // Protagonista central
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "DINERO LIBRE REAL",
                    color = palette.textSecondary.copy(alpha = 0.84f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 3.sp
                )
                Spacer(Modifier.height(10.dp))
                RollingCurrencyText(
                    amount = state.freeBalance,
                    color = palette.textPrimary,
                    fontSize = 54.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "${formatMxn(state.baseBalance)} saldo  ·  ${formatMxn(state.totalRetained)} apartados",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                state.nextBill?.let { bill ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Próximo · ${bill.name} ${formatMxn(bill.amount, omitDecimalsIfWhole = true)} · día ${bill.dueDay}",
                        color = accent.copy(alpha = 0.90f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
                Spacer(Modifier.height(22.dp))
                MareaMarginBar(
                    progress = state.marginRatio.coerceIn(0f, 1f),
                    secondaryColor = secondary,
                    accentColor = accent,
                    modifier = Modifier
                        .fillMaxWidth(0.74f)
                        .height(16.dp)
                )
                Spacer(Modifier.height(18.dp))
                // Accesos discretos: dónde está el dinero y su estado, sin saturar
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.05f))
                            .clickable { openSheet(MareaSheet.POCKETS) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Bolsillos · ${formatMxn(state.pocketsTotal)}",
                            color = palette.textSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.3.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            maxLines = 1
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.12f))
                            .clickable { openSheet(MareaSheet.STATEMENT) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Estado de cuenta",
                            color = palette.textPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.3.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            // Acciones inferiores minimalistas
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassSurface(
                        backdropLayer = backdropLayer,
                        backdropRootOffset = backdropOffset,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        cornerRadius = 24.dp,
                        bevelWidth = 14.dp,
                        refractionStrength = 14.dp,
                        blurRadius = 12.dp,
                        tintColor = palette.sheetSurface.copy(alpha = 0.44f),
                        frameTickProvider = { frameTick.floatValue },
                        onClick = { openSheet(MareaSheet.FIXED_BILLS) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MareaIcons.Sliders(tint = accent)
                            Text(
                                text = "Fijos",
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }

                    LiquidGlassSurface(
                        backdropLayer = backdropLayer,
                        backdropRootOffset = backdropOffset,
                        modifier = Modifier
                            .weight(0.78f)
                            .height(48.dp),
                        cornerRadius = 24.dp,
                        bevelWidth = 14.dp,
                        refractionStrength = 14.dp,
                        blurRadius = 12.dp,
                        tintColor = palette.sheetSurface.copy(alpha = 0.44f),
                        frameTickProvider = { frameTick.floatValue },
                        onClick = { openSheet(MareaSheet.HISTORY) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MareaIcons.History(tint = accent)
                            Text(
                                text = "Historial",
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                // Cápsula solitaria protagonista
                LiquidGlassSurface(
                    backdropLayer = backdropLayer,
                    backdropRootOffset = backdropOffset,
                    modifier = Modifier
                        .height(56.dp)
                        .fillMaxWidth(0.62f),
                    cornerRadius = 28.dp,
                    bevelWidth = 20.dp,
                    refractionStrength = 20.dp,
                    blurRadius = 14.dp,
                    tintColor = secondary.copy(alpha = 0.24f),
                    highlightRimColor = accent,
                    shadowAlpha = 0.42f,
                    frameTickProvider = { frameTick.floatValue },
                    onClick = { openSheet(MareaSheet.REGISTER) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MareaIcons.Plus(tint = Color(0xFFF6FAFB))
                        Text(
                            text = "Registrar",
                            color = Color(0xFFF6FAFB),
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.3.sp
                        )
                    }
                }
            }
        }

        // 3. HOJAS IN-WINDOW (ancladas abajo, scrim + blur real + cero sangrado)
        GlassSheetOverlay(
            visible = activeSheet != MareaSheet.NONE,
            onDismiss = { openSheet(MareaSheet.NONE) },
            backdropLayer = backdropLayer,
            backdropRootOffset = backdropOffset,
            sheetBaseColor = palette.sheetSurface,
            accentColor = accent,
            frameTickProvider = { frameTick.floatValue },
            onProgressChanged = { sheetProgress = it }
        ) {
            AnimatedContent(
                targetState = activeSheet,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "sheet_content_transition"
            ) { sheet ->
                when (sheet) {
                    MareaSheet.FIXED_BILLS -> FixedBillsSheetContent(
                        state = state,
                        palette = palette,
                        onToggleBillPaid = callbacks.onToggleBillPaid,
                        onDeleteFixedBill = callbacks.onDeleteFixedBill,
                        onOpenAddBill = { activeSheet = MareaSheet.ADD_FIXED_BILL },
                        onClose = { openSheet(MareaSheet.NONE) }
                    )

                    MareaSheet.REGISTER -> RegisterMovementSheetContent(
                        palette = palette,
                        pockets = state.pockets,
                        onConfirm = { amount, isIncome, category, note, pocketId ->
                            callbacks.onRegisterMovement(amount, isIncome, category, note, pocketId)
                            if (rootSize != Offset.Zero) {
                                rippleController.emit(
                                    Offset(rootSize.x * 0.5f, rootSize.y * 0.86f),
                                    if (isIncome) RippleKind.INCOME else RippleKind.EXPENSE,
                                    1.3f
                                )
                            }
                            openSheet(MareaSheet.NONE)
                        },
                        onClose = { openSheet(MareaSheet.NONE) }
                    )

                    MareaSheet.HISTORY -> HistorySheetContent(
                        transactions = state.transactions,
                        canUndo = state.canUndoDelete,
                        palette = palette,
                        onDelete = callbacks.onDeleteTransaction,
                        onUndo = callbacks.onUndoLastDelete,
                        onClose = { openSheet(MareaSheet.NONE) }
                    )

                    MareaSheet.EDIT_BASE_BALANCE -> EditBaseBalanceSheetContent(
                        currentBase = state.baseBalance,
                        palette = palette,
                        onSave = { updated ->
                            callbacks.onSaveBaseBalance(updated)
                            activeSheet = MareaSheet.ATMOSPHERE_NOTIFICATIONS
                        },
                        onBack = { activeSheet = MareaSheet.ATMOSPHERE_NOTIFICATIONS }
                    )

                    MareaSheet.ADD_FIXED_BILL -> AddFixedBillSheetContent(
                        palette = palette,
                        onSave = { name, amount, dueDay ->
                            callbacks.onAddFixedBill(name, amount, dueDay)
                            activeSheet = MareaSheet.FIXED_BILLS
                        },
                        onBack = { activeSheet = MareaSheet.FIXED_BILLS }
                    )

                    MareaSheet.POCKETS -> PocketsSheetContent(
                        pockets = state.pockets,
                        total = state.pocketsTotal,
                        palette = palette,
                        onEditPocket = { pocketId ->
                            editingPocketId = pocketId
                            activeSheet = MareaSheet.EDIT_POCKET
                        },
                        onAddPocket = {
                            editingPocketId = null
                            activeSheet = MareaSheet.EDIT_POCKET
                        },
                        onOpenTransfer = { activeSheet = MareaSheet.TRANSFER_POCKET },
                        onClose = { openSheet(MareaSheet.NONE) }
                    )

                    MareaSheet.EDIT_POCKET -> EditPocketSheetContent(
                        pocket = state.pockets.firstOrNull { it.id == editingPocketId },
                        palette = palette,
                        onSave = { name, balance ->
                            callbacks.onSavePocket(editingPocketId, name, balance)
                            activeSheet = MareaSheet.POCKETS
                        },
                        onDelete = {
                            editingPocketId?.let { callbacks.onDeletePocket(it) }
                            activeSheet = MareaSheet.POCKETS
                        },
                        onBack = { activeSheet = MareaSheet.POCKETS }
                    )

                    MareaSheet.TRANSFER_POCKET -> TransferPocketSheetContent(
                        pockets = state.pockets,
                        palette = palette,
                        onConfirm = { fromId, toId, amount ->
                            callbacks.onTransferPocket(fromId, toId, amount)
                            activeSheet = MareaSheet.POCKETS
                        },
                        onBack = { activeSheet = MareaSheet.POCKETS }
                    )

                    MareaSheet.STATEMENT -> StatementSheetContent(
                        state = state,
                        palette = palette,
                        onInteract = callbacks.onBackgroundTap,
                        onClose = { openSheet(MareaSheet.NONE) }
                    )

                    MareaSheet.ATMOSPHERE_NOTIFICATIONS -> AtmosphereNotificationsSheetContent(
                        state = state,
                        palette = palette,
                        onSelectClimate = callbacks.onSelectClimate,
                        onToggleAlert = { enabled ->
                            callbacks.onToggleAlertPreview(enabled)
                            if (enabled && rootSize != Offset.Zero) {
                                rippleController.emit(
                                    Offset(rootSize.x * 0.5f, rootSize.y * 0.25f),
                                    RippleKind.ALERT,
                                    1.25f
                                )
                            }
                        },
                        onToggleSound = callbacks.onToggleSound,
                        onToggleBillReminders = callbacks.onToggleBillReminders,
                        onToggleDailyLogReminder = callbacks.onToggleDailyLogReminder,
                        onToggleFinanceTips = callbacks.onToggleFinanceTips,
                        onTestNotifications = callbacks.onTestNotifications,
                        onDriveBackupUpdated = callbacks.onDriveBackupUpdated,
                        onOpenEditBase = { activeSheet = MareaSheet.EDIT_BASE_BALANCE },
                        onResetCycle = callbacks.onResetCycle,
                        onClose = { openSheet(MareaSheet.NONE) }
                    )

                    MareaSheet.NONE -> Spacer(Modifier.height(1.dp))
                }
            }
        }
    }
}

@Composable
private fun MareaMarginBar(
    progress: Float,
    secondaryColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cy = size.height * 0.5f
        val trackH = 3.dp.toPx()
        val endX = size.width * progress.coerceIn(0.03f, 1f)

        drawRoundRect(
            color = Color.White.copy(alpha = 0.14f),
            topLeft = Offset(0f, cy - trackH * 0.5f),
            size = Size(size.width, trackH),
            cornerRadius = CornerRadius(trackH, trackH)
        )
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(secondaryColor.copy(alpha = 0.45f), accentColor)
            ),
            topLeft = Offset(0f, cy - trackH * 0.5f),
            size = Size(endX, trackH),
            cornerRadius = CornerRadius(trackH, trackH)
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.28f),
            radius = 9.dp.toPx(),
            center = Offset(endX, cy)
        )
        drawCircle(
            color = Color(0xFFF6FAFB),
            radius = 3.6.dp.toPx(),
            center = Offset(endX, cy)
        )
    }
}

@Composable
private fun SheetHeader(
    title: String,
    subtitle: String? = null,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color(0xFFF3F6F8),
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = Color(0xFF97A6AC),
                    fontSize = 12.5.sp
                )
            }
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose
                ),
            contentAlignment = Alignment.Center
        ) {
            MareaIcons.Close(tint = Color(0xFFD5E0E4), modifier = Modifier.size(14.dp))
        }
    }
}

// Hoja camuflada (doble tap en el fondo): Atmósfera y Notificaciones juntos,
// con saldo base y reiniciar ciclo, que ya vivían del lado de atmósfera.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AtmosphereNotificationsSheetContent(
    state: MareaVisualState,
    palette: MareaPalette,
    onSelectClimate: (ClimateMode) -> Unit,
    onToggleAlert: (Boolean) -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onToggleBillReminders: (Boolean) -> Unit,
    onToggleDailyLogReminder: (Boolean) -> Unit,
    onToggleFinanceTips: (Boolean) -> Unit,
    onTestNotifications: () -> Unit,
    onDriveBackupUpdated: (Boolean, String?, Long) -> Unit,
    onOpenEditBase: () -> Unit,
    onResetCycle: () -> Unit,
    onClose: () -> Unit
) {
    var confirmReset by remember { mutableStateOf(false) }

    // Permiso de notificaciones (Android 13+): se pide solo al activar un
    // interruptor o probar, nunca al instalar.
    val context = LocalContext.current
    var notifPermissionDenied by remember { mutableStateOf(false) }
    var permissionRefresh by remember { mutableStateOf(0) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifPermissionDenied = !granted
        permissionRefresh++
    }
    // Al volver de Ajustes del sistema, los estados se releen solos.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                permissionRefresh++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationsGranted = remember(permissionRefresh) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
    }
    val batteryExempt = remember(permissionRefresh) {
        val powerManager =
            context.getSystemService(android.content.Context.POWER_SERVICE)
                as? PowerManager
        powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
    val exactAlarmsGranted = remember(permissionRefresh) {
        MareaNotificationScheduler.canUseExactAlarms(context)
    }
    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        SheetHeader(
            title = "Atmósfera & Notificaciones",
            subtitle = "El clima de tu dinero y tus avisos, nada fijo en la barra",
            onClose = onClose
        )

        Spacer(Modifier.height(18.dp))
        Text(
            text = "CLIMA",
            color = palette.textMuted,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp
        )
        Spacer(Modifier.height(10.dp))

        // Selector INLINE (sin subdiálogo ni parpadeo)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClimateMode.entries.forEach { mode ->
                val selected = state.climateMode == mode && !state.isAlertPreview
                val swatch = MareaPalettes.swatchFor(mode)
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (selected) swatch.copy(alpha = 0.22f)
                            else Color.White.copy(alpha = 0.06f)
                        )
                        .drawBehind {
                            drawRoundRect(
                                color = if (selected) swatch.copy(alpha = 0.85f)
                                else Color.White.copy(alpha = 0.14f),
                                cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                        .clickable { onSelectClimate(mode) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(swatch, CircleShape)
                    )
                    Text(
                        text = mode.label,
                        color = if (selected) Color(0xFFF6FAFB) else palette.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        MareaHairlineDivider()

        // Controles rápidos con switches reales
        SheetToggleRow(
            title = "Probar alerta",
            subtitle = "Previsualiza el clima tenso sin tocar datos",
            checked = state.isAlertPreview,
            accentColor = MareaPalettes.Tenso.secondary,
            onCheckedChange = onToggleAlert
        )
        MareaHairlineDivider()
        SheetToggleRow(
            title = "Sonido orgánico",
            subtitle = "Ondas, cambios de clima y confirmaciones",
            checked = state.soundEnabled,
            accentColor = palette.accent,
            onCheckedChange = onToggleSound
        )

        Spacer(Modifier.height(18.dp))
        Text(
            text = "NOTIFICACIONES",
            color = palette.textMuted,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp
        )
        Spacer(Modifier.height(14.dp))
        SheetToggleRow(
            title = "Recordatorios de pago",
            subtitle = "Diario 3 días antes de vencer",
            checked = state.billRemindersEnabled,
            accentColor = palette.accent,
            onCheckedChange = { enabled ->
                if (enabled) ensureNotificationPermission()
                onToggleBillReminders(enabled)
            }
        )
        MareaHairlineDivider()
        SheetToggleRow(
            title = "Registro diario",
            subtitle = "Todos los días · 20:30",
            checked = state.dailyLogReminderEnabled,
            accentColor = palette.accent,
            onCheckedChange = { enabled ->
                if (enabled) ensureNotificationPermission()
                onToggleDailyLogReminder(enabled)
            }
        )
        MareaHairlineDivider()
        SheetToggleRow(
            title = "Consejos financieros (opcional)",
            subtitle = "Un micro-consejo cada 2 días",
            checked = state.financeTipsEnabled,
            accentColor = palette.accent,
            onCheckedChange = { enabled ->
                if (enabled) ensureNotificationPermission()
                onToggleFinanceTips(enabled)
            }
        )
        if (notifPermissionDenied && !notificationsGranted) {
            Text(
                text = "Sin permiso de notificaciones no podrán llegar; " +
                    "actívalo aquí abajo cuando quieras.",
                color = palette.textMuted,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Para que lleguen aunque no abras MAREA, tu realme " +
                "necesita estos permisos; si no, duerme la app para " +
                "ahorrar batería.",
            color = palette.textMuted,
            fontSize = 11.5.sp,
            lineHeight = 16.sp
        )
        PermissionStatusRow(
            title = "Notificaciones",
            granted = notificationsGranted,
            palette = palette,
            onRequest = {
                if (notifPermissionDenied) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(
                                    Settings.EXTRA_APP_PACKAGE,
                                    context.packageName
                                )
                        )
                    }
                } else {
                    ensureNotificationPermission()
                }
            }
        )
        MareaHairlineDivider()
        PermissionStatusRow(
            title = "Segundo plano sin dormir",
            granted = batteryExempt,
            palette = palette,
            onRequest = {
                val direct = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + context.packageName)
                )
                runCatching { context.startActivity(direct) }.onFailure {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        )
                    }
                }
            }
        )
        MareaHairlineDivider()
        PermissionStatusRow(
            title = "Alarmas exactas",
            granted = exactAlarmsGranted,
            palette = palette,
            onRequest = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val direct = Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:" + context.packageName)
                    )
                    runCatching { context.startActivity(direct) }.onFailure {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                    .setData(
                                        Uri.parse("package:" + context.packageName)
                                    )
                            )
                        }
                    }
                }
            }
        )
        Spacer(Modifier.height(8.dp))
        MareaPillButton(
            label = "Probar notificaciones",
            accentColor = palette.accent,
            onClick = {
                ensureNotificationPermission()
                onTestNotifications()
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(18.dp))
        DriveBackupSection(
            state = state,
            palette = palette,
            onDriveBackupUpdated = onDriveBackupUpdated
        )

        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MareaPillButton(
                label = "Saldo base",
                onClick = onOpenEditBase,
                modifier = Modifier.weight(1f)
            )
            MareaPillButton(
                label = if (confirmReset) "¿Confirmar?" else "Reiniciar ciclo",
                accentColor = MareaPalettes.ExpenseAccent,
                primary = confirmReset,
                onClick = {
                    if (confirmReset) {
                        confirmReset = false
                        onResetCycle()
                    } else {
                        confirmReset = true
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Fila discreta de estado de un permiso: palomita si ya está concedido o
 * botón pill para ir directo a activarlo. Sin diálogos genéricos.
 */
@Composable
private fun PermissionStatusRow(
    title: String,
    granted: Boolean,
    palette: MareaPalette,
    onRequest: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.textSecondary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = if (granted) "Activo" else "Falta activarlo",
                color = if (granted) palette.accent else palette.textMuted,
                fontSize = 11.5.sp
            )
        }
        if (granted) {
            Text(
                text = "✓",
                color = palette.accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(end = 6.dp)
            )
        } else {
            MareaPillButton(
                label = "Activar",
                accentColor = palette.accent,
                onClick = onRequest
            )
        }
    }
}

/**
 * Respaldo en Drive: un solo archivo visible «marea-respaldo.json» en la
 * carpeta «MAREA», sobrescrito cada madrugada. Conectar cuenta, estado de
 * la última subida y subir ahora.
 */
@Composable
private fun DriveBackupSection(
    state: MareaVisualState,
    palette: MareaPalette,
    onDriveBackupUpdated: (Boolean, String?, Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uploading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun handleResult(result: MareaDriveBackup.UploadResult) {
        uploading = false
        when (result) {
            is MareaDriveBackup.UploadResult.Success -> {
                message = "Respaldo guardado en tu Drive."
                onDriveBackupUpdated(true, result.fileId, result.uploadedAtMillis)
            }
            is MareaDriveBackup.UploadResult.NeedsConsent -> {
                message = "Falta autorizar tu cuenta de Google."
            }
            is MareaDriveBackup.UploadResult.Failure -> {
                message = "No se pudo subir todavía. " +
                    "Revisa tu conexión y tu cuenta de Google."
            }
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) {
            uploading = true
            scope.launch {
                handleResult(
                    MareaDriveBackup.uploadAfterConsent(
                        context,
                        activityResult.data
                    )
                )
            }
        } else {
            uploading = false
            message = "Autorización cancelada; la app sigue igual."
        }
    }

    fun startUpload() {
        if (uploading) return
        uploading = true
        message = null
        scope.launch {
            when (val result = MareaDriveBackup.uploadNow(context)) {
                is MareaDriveBackup.UploadResult.NeedsConsent -> {
                    runCatching {
                        consentLauncher.launch(
                            IntentSenderRequest.Builder(
                                result.pendingIntent.intentSender
                            ).build()
                        )
                    }.onFailure {
                        uploading = false
                        message = "No se pudo abrir la autorización de Google."
                    }
                }
                else -> handleResult(result)
            }
        }
    }

    Text(
        text = "RESPALDO EN DRIVE",
        color = palette.textMuted,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 2.sp
    )
    Spacer(Modifier.height(8.dp))
    val lastUploadText = if (state.driveLastUploadMillis > 0L) {
        val formatter = DateTimeFormatter.ofPattern(
            "d MMM · HH:mm",
            Locale("es", "MX")
        )
        "Última subida: " + formatter.format(
            Instant.ofEpochMilli(state.driveLastUploadMillis)
                .atZone(ZoneId.systemDefault())
        ) + if (state.driveLastUploadOk) "" else " (la última falló)"
    } else {
        "Aún sin subir"
    }
    Text(
        text = if (state.driveBackupConnected) {
            "Cuenta conectada. Cada madrugada se guarda «marea-respaldo.json» " +
                "en tu carpeta MAREA, sobrescrito, sin acumular copias. " + lastUploadText
        } else {
            "Conecta tu cuenta y cada madrugada se guardará " +
                "«marea-respaldo.json» en tu carpeta MAREA de Drive, " +
                "sobrescrito, sin acumular copias. " + lastUploadText
        },
        color = palette.textMuted,
        fontSize = 11.5.sp,
        lineHeight = 16.sp
    )
    if (message != null) {
        Text(
            text = message.orEmpty(),
            color = palette.textSecondary,
            fontSize = 11.5.sp,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MareaPillButton(
            label = when {
                uploading -> "Subiendo…"
                state.driveBackupConnected -> "Cuenta conectada"
                else -> "Conectar cuenta"
            },
            accentColor = palette.accent,
            primary = !state.driveBackupConnected,
            enabled = !uploading,
            onClick = { startUpload() },
            modifier = Modifier.weight(1f)
        )
        MareaPillButton(
            label = if (uploading) "Subiendo…" else "Subir ahora",
            accentColor = palette.accent,
            enabled = !uploading,
            onClick = { startUpload() },
            modifier = Modifier.weight(1f)
        )
    }
}

// Hoja del botón visible: solo Fijos, sin atmósfera ni notificaciones.
@Composable
private fun FixedBillsSheetContent(
    state: MareaVisualState,
    palette: MareaPalette,
    onToggleBillPaid: (String) -> Unit,
    onDeleteFixedBill: (String) -> Unit,
    onOpenAddBill: () -> Unit,
    onClose: () -> Unit
) {
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        SheetHeader(
            title = "Fijos",
            subtitle = "Tus apartados y fechas de pago",
            onClose = onClose
        )

        Spacer(Modifier.height(18.dp))
        Text(
            text = "FIJOS APARTADOS · ${formatMxn(state.totalRetained)}",
            color = palette.textMuted,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
        Spacer(Modifier.height(8.dp))

        state.fixedBills.forEachIndexed { idx, bill ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onToggleBillPaid(bill.id) }
                    .padding(vertical = 11.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(
                                if (bill.isPaid) palette.accent.copy(alpha = 0.24f)
                                else Color.White.copy(alpha = 0.06f)
                            )
                            .drawBehind {
                                drawCircle(
                                    color = if (bill.isPaid) palette.accent else Color.White.copy(alpha = 0.26f),
                                    style = Stroke(width = 1.dp.toPx())
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (bill.isPaid) {
                            MareaIcons.Check(tint = palette.accent, modifier = Modifier.size(12.dp))
                        }
                    }
                    Column {
                        Text(
                            text = bill.name,
                            color = if (bill.isPaid) palette.textMuted else palette.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (bill.isPaid) "Pagado · día ${bill.dueDay}" else "Día ${bill.dueDay}",
                            color = palette.textMuted,
                            fontSize = 11.5.sp
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = formatMxn(bill.amount),
                        color = if (bill.isPaid) palette.textMuted else palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    if (pendingDeleteId == bill.id) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MareaPalettes.ExpenseAccent.copy(alpha = 0.22f))
                                .clickable {
                                    pendingDeleteId = null
                                    onDeleteFixedBill(bill.id)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "¿Borrar?",
                                color = MareaPalettes.ExpenseAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.05f))
                                .clickable { pendingDeleteId = bill.id },
                            contentAlignment = Alignment.Center
                        ) {
                            MareaIcons.Trash(tint = palette.textMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            if (idx < state.fixedBills.lastIndex) {
                MareaHairlineDivider()
            }
        }

        Spacer(Modifier.height(14.dp))
        MareaPillButton(
            label = "+ Agregar fijo",
            accentColor = palette.accent,
            onClick = onOpenAddBill,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SheetToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accentColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = Color(0xFFF3F6F8),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = Color(0xFF7D8C93),
                fontSize = 11.5.sp
            )
        }
        MareaSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            accentColor = accentColor
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RegisterMovementSheetContent(
    palette: MareaPalette,
    pockets: List<PocketUi>,
    onConfirm: (amount: Double, isIncome: Boolean, category: String, note: String, pocketId: String?) -> Unit,
    onClose: () -> Unit
) {
    var isIncome by remember { mutableStateOf(false) }
    var amountText by remember { mutableStateOf("") }
    var conceptText by remember { mutableStateOf("") }
    val expenseCategories = remember { listOf("Comida", "Transporte", "Gustos", "Proyectos") }
    val incomeCategories = remember { listOf("Pago", "Extra", "Reembolso", "Otro") }
    val categories = if (isIncome) incomeCategories else expenseCategories
    var selectedCategory by remember(isIncome) { mutableStateOf(categories.first()) }
    var selectedPocketId by remember { mutableStateOf<String?>(null) }
    val parsedAmount = amountText.replace(",", "").toDoubleOrNull() ?: 0.0
    val activeAccent = if (isIncome) MareaPalettes.IncomeAccent else palette.accent

    Column(modifier = Modifier.fillMaxWidth()) {
        SheetHeader(
            title = "Registrar movimiento",
            subtitle = "Se reflejará al instante en tu saldo libre",
            onClose = onClose
        )

        Spacer(Modifier.height(16.dp))

        // Toggle segmentado Gasto / Ingreso
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.36f))
                .padding(4.dp)
        ) {
            listOf(false to "Gasto", true to "Ingreso").forEach { (incomeOption, label) ->
                val active = isIncome == incomeOption
                val pillColor = if (incomeOption) MareaPalettes.IncomeAccent else MareaPalettes.ExpenseAccent
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (active) pillColor.copy(alpha = 0.22f) else Color.Transparent)
                        .drawBehind {
                            if (active) {
                                drawRoundRect(
                                    color = pillColor.copy(alpha = 0.65f),
                                    cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f),
                                    style = Stroke(1.dp.toPx())
                                )
                            }
                        }
                        .clickable { isIncome = incomeOption }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) Color(0xFFF6FAFB) else palette.textMuted,
                        fontSize = 13.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        MareaDarkField(
            value = amountText,
            onValueChange = { raw ->
                val cleaned = raw.filter { it.isDigit() || it == '.' }
                if (cleaned.count { it == '.' } <= 1) amountText = cleaned
            },
            placeholder = "0.00",
            prefix = "$",
            accentColor = activeAccent,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            large = true
        )

        Spacer(Modifier.height(10.dp))

        // Atajos rápidos de monto
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(50, 100, 200, 500).forEach { quick ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.06f))
                        .clickable { amountText = quick.toString() }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "\$$quick",
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        MareaDarkField(
            value = conceptText,
            onValueChange = { conceptText = it },
            placeholder = "Concepto (opcional)",
            accentColor = activeAccent
        )

        Spacer(Modifier.height(16.dp))

        // FlowRow: garantiza que NINGÚN chip se corte ("Proyectos" completo)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { cat ->
                val selected = selectedCategory == cat
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (selected) activeAccent.copy(alpha = 0.22f)
                            else Color.White.copy(alpha = 0.06f)
                        )
                        .drawBehind {
                            drawRoundRect(
                                color = if (selected) activeAccent.copy(alpha = 0.85f)
                                else Color.White.copy(alpha = 0.14f),
                                cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                        .clickable { selectedCategory = cat }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = cat,
                        color = if (selected) Color(0xFFF6FAFB) else palette.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }

        if (pockets.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = if (isIncome) "¿A QUÉ BOLSILLO ENTRA?" else "¿DE QUÉ BOLSILLO SALE?",
                color = palette.textMuted,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PocketChip(
                    label = "Ninguno",
                    selected = selectedPocketId == null,
                    accentColor = activeAccent,
                    palette = palette,
                    onClick = { selectedPocketId = null }
                )
                pockets.forEach { pocket ->
                    PocketChip(
                        label = pocket.name,
                        selected = selectedPocketId == pocket.id,
                        accentColor = activeAccent,
                        palette = palette,
                        onClick = { selectedPocketId = pocket.id }
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MareaPillButton(
                label = "Cancelar",
                onClick = onClose,
                modifier = Modifier.weight(0.85f)
            )
            MareaPillButton(
                label = if (isIncome) "Agregar ingreso" else "Guardar gasto",
                accentColor = activeAccent,
                primary = true,
                enabled = parsedAmount > 0.0,
                onClick = {
                    onConfirm(parsedAmount, isIncome, selectedCategory, conceptText.trim(), selectedPocketId)
                },
                modifier = Modifier.weight(1.25f)
            )
        }
    }
}

@Composable
private fun HistorySheetContent(
    transactions: List<TransactionUi>,
    canUndo: Boolean,
    palette: MareaPalette,
    onDelete: (String) -> Unit,
    onUndo: () -> Unit,
    onClose: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SheetHeader(
            title = "Historial",
            subtitle = if (transactions.isEmpty()) "Sin movimientos aún" else "${transactions.size} movimientos en este ciclo",
            onClose = onClose
        )

        Spacer(Modifier.height(14.dp))

        if (transactions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 38.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Todo en calma. Tu historial aparecerá aquí.",
                    color = palette.textMuted,
                    fontSize = 13.5.sp
                )
            }
        } else {
            // LazyColumn sin LiquidGlassSurface en items repetidos (120 fps fijos)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
            ) {
                items(transactions, key = { it.id }) { tx ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(
                                    if (tx.isIncome) MareaPalettes.IncomeAccent else MareaPalettes.ExpenseAccent,
                                    CircleShape
                                )
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tx.label.ifBlank { tx.category },
                                color = palette.textPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tx.pocketName?.let { "${tx.category} · $it · ${tx.formattedDate}" }
                                    ?: "${tx.category} · ${tx.formattedDate}",
                                color = palette.textMuted,
                                fontSize = 11.5.sp
                            )
                        }
                        Text(
                            text = formatMxn(
                                if (tx.isIncome) tx.amount else -tx.amount,
                                showPlusSign = tx.isIncome
                            ),
                            color = if (tx.isIncome) MareaPalettes.IncomeAccent else palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.05f))
                                .clickable { onDelete(tx.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            MareaIcons.Trash(tint = palette.textMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                    MareaHairlineDivider()
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (canUndo) {
                MareaPillButton(
                    label = "Deshacer último",
                    accentColor = palette.accent,
                    onClick = onUndo,
                    modifier = Modifier.weight(1.2f)
                )
            }
            MareaPillButton(
                label = "Cerrar",
                onClick = onClose,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun AddFixedBillSheetContent(
    palette: MareaPalette,
    onSave: (name: String, amount: Double, dueDay: Int) -> Unit,
    onBack: () -> Unit
) {
    var nameText by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var dayText by remember { mutableStateOf("") }
    val parsedAmount = amountText.replace(",", "").toDoubleOrNull() ?: 0.0
    val parsedDay = dayText.toIntOrNull()
    val valid = nameText.isNotBlank() && parsedAmount > 0.0 &&
        parsedDay != null && parsedDay in 1..31

    Column(modifier = Modifier.fillMaxWidth()) {
        SheetHeader(
            title = "Nuevo gasto fijo",
            subtitle = "Se apartará cada ciclo antes de gastar",
            onClose = onBack
        )
        Spacer(Modifier.height(18.dp))
        MareaDarkField(
            value = nameText,
            onValueChange = { nameText = it },
            placeholder = "Nombre (ej. Netflix)",
            accentColor = palette.accent
        )
        Spacer(Modifier.height(10.dp))
        MareaDarkField(
            value = amountText,
            onValueChange = { raw ->
                val cleaned = raw.filter { it.isDigit() || it == '.' }
                if (cleaned.count { it == '.' } <= 1) amountText = cleaned
            },
            placeholder = "0.00",
            prefix = "$",
            accentColor = palette.accent,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            large = true
        )
        Spacer(Modifier.height(10.dp))
        MareaDarkField(
            value = dayText,
            onValueChange = { raw ->
                val cleaned = raw.filter { it.isDigit() }.take(2)
                dayText = cleaned
            },
            placeholder = "Día de cobro (1 a 31)",
            prefix = "Día",
            accentColor = palette.accent,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        Spacer(Modifier.height(22.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MareaPillButton(
                label = "Volver",
                onClick = onBack,
                modifier = Modifier.weight(0.9f)
            )
            MareaPillButton(
                label = "Agregar fijo",
                accentColor = palette.accent,
                primary = true,
                enabled = valid,
                onClick = {
                    val day = parsedDay
                    if (valid && day != null) onSave(nameText.trim(), parsedAmount, day)
                },
                modifier = Modifier.weight(1.1f)
            )
        }
    }
}

@Composable
private fun EditBaseBalanceSheetContent(
    currentBase: Double,
    palette: MareaPalette,
    onSave: (Double) -> Unit,
    onBack: () -> Unit
) {
    var input by remember(currentBase) {
        mutableStateOf(
            if (currentBase == currentBase.toLong().toDouble()) currentBase.toLong().toString()
            else currentBase.toString()
        )
    }
    val parsed = input.replace(",", "").toDoubleOrNull()

    Column(modifier = Modifier.fillMaxWidth()) {
        SheetHeader(
            title = "Saldo base",
            subtitle = "Monto inicial antes de fijos y gastos del ciclo",
            onClose = onBack
        )
        Spacer(Modifier.height(18.dp))
        MareaDarkField(
            value = input,
            onValueChange = { raw ->
                val cleaned = raw.filter { it.isDigit() || it == '.' }
                if (cleaned.count { it == '.' } <= 1) input = cleaned
            },
            placeholder = "0.00",
            prefix = "$",
            accentColor = palette.accent,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            large = true
        )
        Spacer(Modifier.height(22.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MareaPillButton(
                label = "Volver",
                onClick = onBack,
                modifier = Modifier.weight(0.9f)
            )
            MareaPillButton(
                label = "Guardar",
                accentColor = palette.accent,
                primary = true,
                enabled = parsed != null && parsed >= 0.0,
                onClick = { parsed?.let(onSave) },
                modifier = Modifier.weight(1.1f)
            )
        }
    }
}

@Composable
private fun PocketChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    palette: MareaPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (selected) accentColor.copy(alpha = 0.22f)
                else Color.White.copy(alpha = 0.06f)
            )
            .drawBehind {
                drawRoundRect(
                    color = if (selected) accentColor.copy(alpha = 0.85f)
                    else Color.White.copy(alpha = 0.14f),
                    cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFFF6FAFB) else palette.textSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Composable
private fun PocketsSheetContent(
    pockets: List<PocketUi>,
    total: Double,
    palette: MareaPalette,
    onEditPocket: (String) -> Unit,
    onAddPocket: () -> Unit,
    onOpenTransfer: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        SheetHeader(
            title = "¿Dónde está tu dinero?",
            subtitle = "Toca un bolsillo para ajustar su saldo",
            onClose = onClose
        )

        Spacer(Modifier.height(18.dp))
        Text(
            text = "TOTAL EN BOLSILLOS",
            color = palette.textMuted,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp
        )
        Spacer(Modifier.height(6.dp))
        RollingCurrencyText(
            amount = total,
            color = palette.textPrimary,
            fontSize = 36.sp,
            fontWeight = FontWeight.SemiBold
        )

        Spacer(Modifier.height(14.dp))

        if (pockets.isEmpty()) {
            Text(
                text = "Sin bolsillos todavía. Agrega el primero.",
                color = palette.textMuted,
                fontSize = 13.5.sp,
                modifier = Modifier.padding(vertical = 18.dp)
            )
        } else {
            pockets.forEachIndexed { idx, pocket ->
                val share = if (total > 0.0) {
                    (pocket.balance / total).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onEditPocket(pocket.id) }
                        .padding(vertical = 11.dp, horizontal = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(palette.accent, CircleShape)
                            )
                            Text(
                                text = pocket.name,
                                color = palette.textPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Text(
                            text = formatMxn(pocket.balance),
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(share.coerceAtLeast(0.02f))
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(palette.accent.copy(alpha = 0.85f))
                        )
                    }
                }
                if (idx < pockets.lastIndex) {
                    MareaHairlineDivider()
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MareaPillButton(
                label = "+ Agregar bolsillo",
                accentColor = palette.accent,
                onClick = onAddPocket,
                modifier = Modifier.weight(1f)
            )
            MareaPillButton(
                label = "Mover entre bolsillos",
                onClick = onOpenTransfer,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun EditPocketSheetContent(
    pocket: PocketUi?,
    palette: MareaPalette,
    onSave: (name: String, balance: Double) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit
) {
    var nameText by remember(pocket?.id) { mutableStateOf(pocket?.name ?: "") }
    var balanceText by remember(pocket?.id) {
        mutableStateOf(
            pocket?.let {
                if (it.balance == it.balance.toLong().toDouble()) {
                    it.balance.toLong().toString()
                } else {
                    it.balance.toString()
                }
            } ?: ""
        )
    }
    var confirmDelete by remember(pocket?.id) { mutableStateOf(false) }
    val parsedBalance = balanceText.replace(",", "").toDoubleOrNull()
    val valid = nameText.isNotBlank() && parsedBalance != null

    Column(modifier = Modifier.fillMaxWidth()) {
        SheetHeader(
            title = if (pocket == null) "Nuevo bolsillo" else pocket.name,
            subtitle = "Nombre y saldo actual de este bolsillo",
            onClose = onBack
        )
        Spacer(Modifier.height(18.dp))
        MareaDarkField(
            value = nameText,
            onValueChange = { nameText = it },
            placeholder = "Nombre (ej. Morralla)",
            accentColor = palette.accent
        )
        Spacer(Modifier.height(10.dp))
        MareaDarkField(
            value = balanceText,
            onValueChange = { raw ->
                val cleaned = raw.filter { it.isDigit() || it == '.' || it == '-' }
                if (cleaned.count { it == '.' } <= 1 &&
                    cleaned.count { it == '-' } <= 1 &&
                    (cleaned.indexOf('-') <= 0)
                ) {
                    balanceText = cleaned
                }
            },
            placeholder = "0.00",
            prefix = "$",
            accentColor = palette.accent,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            large = true
        )
        Spacer(Modifier.height(22.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MareaPillButton(
                label = "Volver",
                onClick = onBack,
                modifier = Modifier.weight(0.9f)
            )
            MareaPillButton(
                label = "Guardar",
                accentColor = palette.accent,
                primary = true,
                enabled = valid,
                onClick = { parsedBalance?.let { onSave(nameText.trim(), it) } },
                modifier = Modifier.weight(1.1f)
            )
        }
        if (pocket != null) {
            Spacer(Modifier.height(12.dp))
            MareaPillButton(
                label = if (confirmDelete) "¿Confirmar borrado?" else "Borrar bolsillo",
                accentColor = MareaPalettes.ExpenseAccent,
                primary = confirmDelete,
                onClick = {
                    if (confirmDelete) onDelete() else confirmDelete = true
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferPocketSheetContent(
    pockets: List<PocketUi>,
    palette: MareaPalette,
    onConfirm: (fromId: String, toId: String, amount: Double) -> Unit,
    onBack: () -> Unit
) {
    var fromId by remember(pockets) { mutableStateOf(pockets.firstOrNull()?.id) }
    var toId by remember(pockets) {
        mutableStateOf(pockets.firstOrNull { it.id != pockets.firstOrNull()?.id }?.id)
    }
    var amountText by remember { mutableStateOf("") }
    val parsedAmount = amountText.replace(",", "").toDoubleOrNull() ?: 0.0
    val valid = fromId != null && toId != null && fromId != toId && parsedAmount > 0.0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        SheetHeader(
            title = "Mover entre bolsillos",
            subtitle = "El total no cambia, solo dónde está",
            onClose = onBack
        )

        Spacer(Modifier.height(18.dp))
        Text(
            text = "DESDE",
            color = palette.textMuted,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp
        )
        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            pockets.forEach { pocket ->
                PocketChip(
                    label = pocket.name,
                    selected = fromId == pocket.id,
                    accentColor = palette.accent,
                    palette = palette,
                    onClick = {
                        fromId = pocket.id
                        if (toId == pocket.id) {
                            toId = pockets.firstOrNull { it.id != pocket.id }?.id
                        }
                    }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "HACIA",
            color = palette.textMuted,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp
        )
        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            pockets.forEach { pocket ->
                PocketChip(
                    label = pocket.name,
                    selected = toId == pocket.id,
                    accentColor = MareaPalettes.IncomeAccent,
                    palette = palette,
                    onClick = {
                        toId = pocket.id
                        if (fromId == pocket.id) {
                            fromId = pockets.firstOrNull { it.id != pocket.id }?.id
                        }
                    }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        MareaDarkField(
            value = amountText,
            onValueChange = { raw ->
                val cleaned = raw.filter { it.isDigit() || it == '.' }
                if (cleaned.count { it == '.' } <= 1) amountText = cleaned
            },
            placeholder = "0.00",
            prefix = "$",
            accentColor = palette.accent,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            large = true
        )

        Spacer(Modifier.height(22.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MareaPillButton(
                label = "Volver",
                onClick = onBack,
                modifier = Modifier.weight(0.9f)
            )
            MareaPillButton(
                label = "Mover",
                accentColor = palette.accent,
                primary = true,
                enabled = valid,
                onClick = {
                    val from = fromId
                    val to = toId
                    if (valid && from != null && to != null) {
                        onConfirm(from, to, parsedAmount)
                    }
                },
                modifier = Modifier.weight(1.1f)
            )
        }
    }
}

@Composable
private fun MareaDarkField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    accentColor: Color,
    prefix: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    large: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.42f))
            .drawBehind {
                drawRoundRect(
                    color = if (focused) accentColor.copy(alpha = 0.80f)
                    else Color.White.copy(alpha = 0.14f),
                    cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                    style = Stroke(width = if (focused) 1.3.dp.toPx() else 1.dp.toPx())
                )
            }
            .padding(horizontal = 16.dp, vertical = if (large) 16.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (prefix != null) {
            Text(
                text = prefix,
                color = accentColor.copy(alpha = 0.85f),
                fontSize = if (large) 22.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(end = 6.dp)
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = Color(0xFF66757C),
                    fontSize = if (large) 22.sp else 14.5.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = keyboardOptions,
                cursorBrush = SolidColor(accentColor),
                textStyle = TextStyle(
                    color = Color(0xFFF3F6F8),
                    fontSize = if (large) 22.sp else 14.5.sp,
                    fontWeight = if (large) FontWeight.SemiBold else FontWeight.Normal,
                    fontFeatureSettings = "tnum",
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
    }
}


// ───────────────────────── Estado de cuenta ─────────────────────────
// Digital dentro de la app (sin PDF): mini al día, mensual navegable,
// semanal y diario por fecha, con consejos en lenguaje natural o
// felicitación cuando el periodo va bien. Todo se calcula localmente
// desde los movimientos reales; nada sale del teléfono.

private enum class StatementPeriod(val label: String) {
    MINI("Al día"),
    MONTH("Mensual"),
    WEEK("Semanal"),
    DAY("Diario")
}

private data class StatementRange(
    val start: LocalDate,
    val end: LocalDate,
    val label: String,
    val previousStart: LocalDate,
    val previousEnd: LocalDate,
    val elapsedDays: Int,
    val totalDays: Int,
    val isCurrent: Boolean
)

private data class StatementSummary(
    val transactions: List<TransactionUi>,
    val income: Double,
    val expenses: Double,
    val net: Double,
    val categories: List<Pair<String, Double>>,
    val pocketFlows: List<Triple<String, Double, Double>>,
    val fixedPaid: List<TransactionUi>,
    val biggestExpense: TransactionUi?
)

private data class StatementAdvice(
    val isCongrats: Boolean,
    val headline: String,
    val messages: List<String>
)

private val statementLocale = Locale("es", "MX")
private val statementMonthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", statementLocale)
private val statementDayFormatter = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", statementLocale)
private val statementShortFormatter = DateTimeFormatter.ofPattern("d MMM", statementLocale)

private fun String.capitalizedEs(): String =
    replaceFirstChar { if (it.isLowerCase()) it.titlecase(statementLocale) else it.toString() }

private fun statementRangeFor(
    period: StatementPeriod,
    anchor: LocalDate,
    today: LocalDate
): StatementRange {
    val (start, end, label) = when (period) {
        StatementPeriod.MINI -> Triple(
            today.withDayOfMonth(1),
            today,
            "Al día · ${today.format(statementMonthFormatter).capitalizedEs()}"
        )
        StatementPeriod.MONTH -> {
            val month = YearMonth.from(anchor)
            Triple(
                month.atDay(1),
                month.atEndOfMonth(),
                month.format(statementMonthFormatter).capitalizedEs()
            )
        }
        StatementPeriod.WEEK -> {
            val monday = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val sunday = monday.plusDays(6)
            Triple(
                monday,
                sunday,
                "${monday.format(statementShortFormatter)} – " +
                    "${sunday.format(statementShortFormatter)} ${sunday.year}"
            )
        }
        StatementPeriod.DAY -> Triple(
            anchor,
            anchor,
            anchor.format(statementDayFormatter).capitalizedEs()
        )
    }
    val totalDays = (ChronoUnit.DAYS.between(start, end) + 1).toInt().coerceAtLeast(1)
    val elapsedDays = when {
        end.isBefore(today) -> totalDays
        start.isAfter(today) -> 0
        else -> (ChronoUnit.DAYS.between(start, today) + 1).toInt()
    }
    val (previousStart, previousEnd) = when (period) {
        StatementPeriod.MINI -> {
            val prevMonth = YearMonth.from(today).minusMonths(1)
            val prevStart = prevMonth.atDay(1)
            val prevEnd = minOf(
                prevStart.plusDays((elapsedDays - 1).coerceAtLeast(0).toLong()),
                prevMonth.atEndOfMonth()
            )
            prevStart to prevEnd
        }
        StatementPeriod.MONTH -> {
            val prevMonth = YearMonth.from(anchor).minusMonths(1)
            prevMonth.atDay(1) to prevMonth.atEndOfMonth()
        }
        StatementPeriod.WEEK -> start.minusDays(7) to end.minusDays(7)
        StatementPeriod.DAY -> start.minusDays(1) to end.minusDays(1)
    }
    return StatementRange(
        start = start,
        end = end,
        label = label,
        previousStart = previousStart,
        previousEnd = previousEnd,
        elapsedDays = elapsedDays,
        totalDays = totalDays,
        isCurrent = !today.isBefore(start) && !today.isAfter(end)
    )
}

private fun summarizeStatement(
    dated: List<Pair<TransactionUi, LocalDate>>,
    start: LocalDate,
    end: LocalDate
): StatementSummary {
    val tx = dated
        .filter { (_, date) -> !date.isBefore(start) && !date.isAfter(end) }
        .map { it.first }
        .sortedByDescending { it.timestamp }
    val income = tx.filter { it.isIncome }.sumOf { it.amount }
    val expenses = tx.filter { !it.isIncome }.sumOf { it.amount }
    val categories = tx.filter { !it.isIncome }
        .groupBy { it.category.ifBlank { "Gasto" } }
        .map { (name, list) -> name to list.sumOf { it.amount } }
        .sortedByDescending { it.second }
    val pocketFlows = tx
        .groupBy { it.pocketName ?: "Sin bolsillo" }
        .map { (name, list) ->
            Triple(
                name,
                list.sumOf { if (it.isIncome) it.amount else -it.amount },
                list.filter { !it.isIncome }.sumOf { it.amount }
            )
        }
        .sortedByDescending { abs(it.second) }
    return StatementSummary(
        transactions = tx,
        income = income,
        expenses = expenses,
        net = income - expenses,
        categories = categories,
        pocketFlows = pocketFlows,
        fixedPaid = tx.filter { it.linkedBillId != null },
        biggestExpense = tx.filter { !it.isIncome }.maxByOrNull { it.amount }
    )
}

private fun nextBillDate(bill: FixedBillUi, today: LocalDate): LocalDate {
    val thisMonth = YearMonth.from(today)
    val dayThisMonth = bill.dueDay.coerceAtMost(thisMonth.lengthOfMonth())
    val candidate = thisMonth.atDay(dayThisMonth)
    if (!candidate.isBefore(today)) return candidate
    val nextMonth = thisMonth.plusMonths(1)
    return nextMonth.atDay(bill.dueDay.coerceAtMost(nextMonth.lengthOfMonth()))
}

private fun buildStatementAdvice(
    state: MareaVisualState,
    period: StatementPeriod,
    range: StatementRange,
    summary: StatementSummary,
    previous: StatementSummary,
    today: LocalDate
): StatementAdvice {
    val nextPeriodName = when (period) {
        StatementPeriod.MINI -> "el resto del mes"
        StatementPeriod.MONTH -> "el siguiente mes"
        StatementPeriod.WEEK -> "la próxima semana"
        StatementPeriod.DAY -> "mañana"
    }
    if (summary.transactions.isEmpty()) {
        return StatementAdvice(
            isCongrats = true,
            headline = "Marea en calma, hermano",
            messages = listOf(
                "No hay movimientos registrados en este periodo. Si así fue, felicidades: ni un peso se te escapó.",
                "Y si gastaste algo, regístralo para que tu estado te cuente la historia completa."
            )
        )
    }

    val budgetDays = when (period) {
        StatementPeriod.MINI -> range.elapsedDays.coerceAtLeast(1)
        StatementPeriod.MONTH -> range.totalDays
        StatementPeriod.WEEK -> 7
        StatementPeriod.DAY -> 1
    }
    val allowance = if (state.baseBalance > 0.0) {
        state.baseBalance * budgetDays / 30.44
    } else {
        0.0
    }
    val reference = if (summary.income > 0.0) summary.income else allowance
    // La proyección de cierre se compara contra el periodo completo,
    // no contra el ritmo parcial (si no, a inicios de mes siempre regaña).
    val fullReference = maxOf(
        reference,
        if (period == StatementPeriod.MINI || period == StatementPeriod.MONTH) {
            state.baseBalance
        } else {
            0.0
        }
    )
    val dominant = summary.categories.firstOrNull()
    val dominantShare = if (summary.expenses > 0.0 && dominant != null) {
        dominant.second / summary.expenses
    } else {
        0.0
    }
    val projection = if (range.isCurrent && range.elapsedDays in 1 until range.totalDays) {
        summary.expenses / range.elapsedDays * range.totalDays
    } else {
        summary.expenses
    }
    val negativePocket = state.pockets.firstOrNull { it.balance < -0.01 }
    val unpaidTotal = state.fixedBills.filter { !it.isPaid }.sumOf { it.amount }

    val goesWell = negativePocket == null &&
        (summary.net >= 0.0 || (reference > 0.0 && summary.expenses <= reference * 1.02)) &&
        (dominantShare < 0.62 || dominant?.first == "Fijos") &&
        (!range.isCurrent || fullReference <= 0.0 || projection <= fullReference * 1.15)

    if (goesWell) {
        val headline = when (period) {
            StatementPeriod.MINI -> "Vas de lujo, hermano"
            StatementPeriod.MONTH -> "Mes como se debe, hermano"
            StatementPeriod.WEEK -> "Semana limpia, hermano"
            StatementPeriod.DAY -> "Día en calma, hermano"
        }
        val messages = mutableListOf<String>()
        messages += if (summary.income > 0.0 && summary.net >= 0.0) {
            "Entró ${formatMxn(summary.income)} y salió ${formatMxn(summary.expenses)}: " +
                "quedaste ${formatMxn(summary.net)} arriba. Sin consejos que darte, nomás sigue así."
        } else {
            "Salió ${formatMxn(summary.expenses)} y se mantuvo dentro de tu ritmo. " +
                "Tu marea va serena, sin consejos que darte."
        }
        if (dominant != null && summary.expenses > 0.0) {
            messages += "Tu mayor salida fue ${dominant.first} con ${formatMxn(dominant.second)} " +
                "y ni así se comió el periodo. Bien administrado."
        }
        if (previous.expenses > 0.0 && summary.expenses < previous.expenses) {
            messages += "Además gastaste ${formatMxn(previous.expenses - summary.expenses)} " +
                "menos que el periodo anterior. Se nota el control."
        } else if (unpaidTotal > 0.0 && state.freeBalance >= unpaidTotal) {
            messages += "Y tus fijos ya están apartados (${formatMxn(unpaidTotal)}), " +
                "así que ninguno te va a agarrar en curva."
        }
        return StatementAdvice(true, headline, messages.take(3))
    }

    val advice = mutableListOf<String>()
    if (summary.income > 0.0 && summary.net < 0.0) {
        val deficit = -summary.net
        val perDay = deficit / when (period) {
            StatementPeriod.MONTH -> 30.0
            StatementPeriod.WEEK -> 7.0
            else -> 7.0
        }
        advice += "Salió ${formatMxn(deficit)} más de lo que entró. Para $nextPeriodName, " +
            "apartar unos ${formatMxn(perDay)} diarios desde el inicio te pone de vuelta en positivo sin sentirlo."
    } else if (reference > 0.0 && summary.expenses > reference) {
        advice += "Tu gasto (${formatMxn(summary.expenses)}) pasó tu ritmo de referencia " +
            "(${formatMxn(reference)}). Para $nextPeriodName, ponte un tope diario y revísalo aquí al día."
    }
    if (range.isCurrent && range.elapsedDays in 1 until range.totalDays &&
        fullReference > 0.0 && projection > fullReference * 1.15
    ) {
        val daysLeft = (range.totalDays - range.elapsedDays).coerceAtLeast(1)
        val dailyRoom = if (state.freeBalance > 0.0) state.freeBalance / daysLeft else 0.0
        advice += "Al ritmo de hoy cerrarías cerca de ${formatMxn(projection)}. " +
            if (dailyRoom > 0.0) {
                "Te quedan ${formatMxn(state.freeBalance)} libres: unos ${formatMxn(dailyRoom)} por día y llegas tranquilo."
            } else {
                "Conviene bajar el ritmo unos días para no llegar apretado al cierre."
            }
    }
    if (dominant != null && dominant.first != "Fijos" && dominantShare >= 0.35) {
        val suggestedCap = dominant.second * 0.8
        advice += "${dominant.first} se llevó ${formatMxn(dominant.second)} " +
            "(${(dominantShare * 100).roundToInt()}% de tu gasto). Si para $nextPeriodName lo dejas " +
            "cerca de ${formatMxn(suggestedCap)}, liberas ${formatMxn(dominant.second - suggestedCap)} sin dejar de disfrutarlo."
    }
    if (previous.expenses > 0.0 && summary.expenses > previous.expenses * 1.2) {
        advice += "Gastaste ${formatMxn(summary.expenses - previous.expenses)} más que el periodo anterior. " +
            "Vale la pena ver qué categoría empujó y decidir si fue gusto consciente o fuga."
    }
    val nextUnpaid = state.fixedBills.filter { !it.isPaid }
        .minByOrNull { nextBillDate(it, today) }
    if (nextUnpaid != null && unpaidTotal > 0.0 && state.freeBalance < unpaidTotal) {
        advice += "Ojo con tus fijos: tienes ${formatMxn(unpaidTotal)} apartados por pagar y " +
            "${formatMxn(state.freeBalance)} libres. El próximo es ${nextUnpaid.name} " +
            "(${formatMxn(nextUnpaid.amount)}, día ${nextUnpaid.dueDay}); apártalo primero y gasta después."
    }
    if (negativePocket != null) {
        advice += "Tu bolsillo ${negativePocket.name} quedó en ${formatMxn(negativePocket.balance)}. " +
            "Revisa si falta registrar un ingreso ahí o mueve un poco desde otro bolsillo para dejarlo en paz."
    }
    val biggest = summary.biggestExpense
    if (advice.size < 2 && biggest != null && summary.expenses > 0.0 &&
        biggest.amount >= summary.expenses * 0.4 && biggest.linkedBillId == null
    ) {
        advice += "Tu gasto más fuerte fue ${biggest.label} (${formatMxn(biggest.amount)}). " +
            "Si fue gusto, que sea consciente; si se repite seguido, ahí hay una fuga que tapar."
    }
    if (advice.isEmpty()) {
        advice += "Tu periodo quedó apretado pero manejable. Para $nextPeriodName, " +
            "revisa tu estado al día a mitad de camino y ajusta antes de que la marea suba."
    }
    return StatementAdvice(
        isCongrats = false,
        headline = "Tu marea te está hablando",
        messages = advice.take(3)
    )
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatementSheetContent(
    state: MareaVisualState,
    palette: MareaPalette,
    onInteract: () -> Unit,
    onClose: () -> Unit
) {
    val today = remember { LocalDate.now() }
    var period by remember { mutableStateOf(StatementPeriod.MINI) }
    var anchor by remember { mutableStateOf(today) }
    var showCalendar by remember { mutableStateOf(false) }
    var calendarMonth by remember { mutableStateOf(YearMonth.from(today)) }

    val dated = remember(state.transactions) {
        val zone = ZoneId.systemDefault()
        state.transactions.map { tx ->
            tx to if (tx.timestamp > 0L) {
                Instant.ofEpochMilli(tx.timestamp).atZone(zone).toLocalDate()
            } else {
                today
            }
        }
    }
    val range = remember(period, anchor, today) { statementRangeFor(period, anchor, today) }
    val summary = remember(dated, range) { summarizeStatement(dated, range.start, range.end) }
    val previous = remember(dated, range) {
        summarizeStatement(dated, range.previousStart, range.previousEnd)
    }
    val todaySummary = remember(dated, today) { summarizeStatement(dated, today, today) }
    val advice = remember(state, period, range, summary, previous) {
        buildStatementAdvice(state, period, range, summary, previous, today)
    }

    val mood = when {
        summary.transactions.isEmpty() -> MoodState.SERENO
        summary.net >= 0.0 -> MoodState.SERENO
        summary.income > 0.0 && summary.expenses <= summary.income * 1.2 -> MoodState.CAUTELA
        summary.income == 0.0 && state.baseBalance > 0.0 &&
            summary.expenses <= state.baseBalance * 0.5 -> MoodState.CAUTELA
        else -> MoodState.TENSO
    }
    val moodAccent by animateColorAsState(
        targetValue = when (mood) {
            MoodState.SERENO -> MareaPalettes.IncomeAccent
            MoodState.CAUTELA -> MareaPalettes.Cobre.accent
            MoodState.TENSO -> MareaPalettes.ExpenseAccent
        },
        animationSpec = tween(800),
        label = "statement_mood_accent"
    )

    fun shiftAnchor(steps: Long) {
        val shifted = when (period) {
            StatementPeriod.MONTH -> anchor.plusMonths(steps)
            StatementPeriod.WEEK -> anchor.plusWeeks(steps)
            StatementPeriod.DAY -> anchor.plusDays(steps)
            StatementPeriod.MINI -> anchor
        }
        // Si el día ancla cae después de hoy dentro del periodo actual,
        // se aterriza en hoy en vez de bloquear la navegación.
        anchor = if (shifted.isAfter(today)) today else shifted
        onInteract()
    }

    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp - 88).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight)
            .verticalScroll(rememberScrollState())
    ) {
        SheetHeader(
            title = "Estado de cuenta",
            subtitle = "Tu marea, contada bonito · digital, sin PDF",
            onClose = onClose
        )

        Spacer(Modifier.height(16.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatementPeriod.entries.forEach { option ->
                PocketChip(
                    label = option.label,
                    selected = period == option,
                    accentColor = moodAccent,
                    palette = palette,
                    onClick = {
                        period = option
                        if (option == StatementPeriod.MINI) anchor = today
                        onInteract()
                    }
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (period != StatementPeriod.MINI) {
                StatementNavButton(label = "‹", palette = palette) { shiftAnchor(-1) }
            } else {
                Spacer(Modifier.width(38.dp))
            }
            Text(
                text = range.label,
                color = palette.textPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            )
            if (period != StatementPeriod.MINI) {
                val canGoForward = when (period) {
                    StatementPeriod.MONTH -> YearMonth.from(anchor) < YearMonth.from(today)
                    StatementPeriod.WEEK -> anchor.with(
                        TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)
                    ) < today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    StatementPeriod.DAY -> anchor.isBefore(today)
                    StatementPeriod.MINI -> false
                }
                StatementNavButton(
                    label = "›",
                    palette = palette,
                    enabled = canGoForward
                ) { shiftAnchor(1) }
            } else {
                Spacer(Modifier.width(38.dp))
            }
            Spacer(Modifier.width(8.dp))
            PocketChip(
                label = if (showCalendar) "Ocultar fecha" else "Elegir fecha",
                selected = showCalendar,
                accentColor = moodAccent,
                palette = palette,
                onClick = {
                    if (!showCalendar) calendarMonth = YearMonth.from(anchor)
                    showCalendar = !showCalendar
                    onInteract()
                }
            )
        }

        if (showCalendar) {
            Spacer(Modifier.height(12.dp))
            StatementCalendar(
                month = calendarMonth,
                selected = anchor,
                today = today,
                accentColor = moodAccent,
                palette = palette,
                onMonthChange = { calendarMonth = it; onInteract() },
                onPick = { date ->
                    anchor = date
                    if (period == StatementPeriod.MINI) period = StatementPeriod.DAY
                    showCalendar = false
                    onInteract()
                }
            )
        }

        Spacer(Modifier.height(18.dp))

        // Protagonista: balance del periodo sobre ondas concéntricas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            moodAccent.copy(alpha = 0.16f),
                            Color.White.copy(alpha = 0.04f)
                        )
                    )
                )
                .drawBehind {
                    val cx = size.width * 0.82f
                    val cy = size.height * 0.18f
                    var radius = 26.dp.toPx()
                    repeat(5) {
                        drawCircle(
                            color = moodAccent.copy(alpha = 0.10f),
                            radius = radius,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.dp.toPx())
                        )
                        radius += 26.dp.toPx()
                    }
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.34f),
                                moodAccent.copy(alpha = 0.10f),
                                Color.White.copy(alpha = 0.05f)
                            )
                        ),
                        cornerRadius = CornerRadius(26.dp.toPx(), 26.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(moodAccent, CircleShape)
                    )
                    Text(
                        text = when (period) {
                            StatementPeriod.MINI -> "BALANCE DEL MES AL DÍA · ${mood.label.uppercase()}"
                            StatementPeriod.MONTH -> "BALANCE DEL MES · ${mood.label.uppercase()}"
                            StatementPeriod.WEEK -> "BALANCE DE LA SEMANA · ${mood.label.uppercase()}"
                            StatementPeriod.DAY -> "BALANCE DEL DÍA · ${mood.label.uppercase()}"
                        },
                        color = palette.textSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 2.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                RollingCurrencyText(
                    amount = summary.net,
                    color = palette.textPrimary,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.SemiBold,
                    showPlusSign = true
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (period == StatementPeriod.MINI) {
                        "Hoy ${formatMxn(todaySummary.net, showPlusSign = true)} · " +
                            "${formatMxn(state.freeBalance)} libres · " +
                            "${formatMxn(state.totalRetained)} apartados"
                    } else {
                        "Entró ${formatMxn(summary.income)} · salió ${formatMxn(summary.expenses)}"
                    },
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatementStat(
                label = "ENTRÓ",
                value = formatMxn(summary.income, showPlusSign = true),
                color = MareaPalettes.IncomeAccent,
                palette = palette,
                modifier = Modifier.weight(1f)
            )
            StatementStat(
                label = "SALIÓ",
                value = formatMxn(-summary.expenses),
                color = palette.textPrimary,
                palette = palette,
                modifier = Modifier.weight(1f)
            )
            StatementStat(
                label = "PROMEDIO / DÍA",
                value = formatMxn(
                    if (range.elapsedDays > 0) summary.expenses / range.elapsedDays else 0.0
                ),
                color = palette.textPrimary,
                palette = palette,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(16.dp))

        // Consejos o felicitación, en lenguaje natural
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            (if (advice.isCongrats) MareaPalettes.IncomeAccent else moodAccent)
                                .copy(alpha = 0.14f),
                            Color.White.copy(alpha = 0.03f)
                        )
                    )
                )
                .drawBehind {
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.30f),
                                Color.White.copy(alpha = 0.05f)
                            )
                        ),
                        cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Text(
                text = if (advice.isCongrats) "✦ PARA TI" else "LECTURA DE TU MAREA",
                color = palette.textMuted,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = advice.headline,
                color = palette.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
            advice.messages.forEach { message ->
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(5.dp)
                            .background(
                                if (advice.isCongrats) MareaPalettes.IncomeAccent else moodAccent,
                                CircleShape
                            )
                    )
                    Text(
                        text = message,
                        color = palette.textSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (summary.categories.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            StatementSectionTitle("A DÓNDE SE FUE", palette)
            Spacer(Modifier.height(10.dp))
            val maxCategory = summary.categories.first().second.coerceAtLeast(0.01)
            summary.categories.take(5).forEach { (name, amount) ->
                val share = (amount / summary.expenses).toFloat().coerceIn(0f, 1f)
                val animatedShare by animateFloatAsState(
                    targetValue = (amount / maxCategory).toFloat().coerceIn(0f, 1f),
                    animationSpec = tween(800),
                    label = "statement_category_bar"
                )
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = name,
                            color = palette.textPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${formatMxn(amount)} · ${(share * 100).roundToInt()}%",
                            color = palette.textSecondary,
                            fontSize = 12.5.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedShare.coerceAtLeast(0.02f))
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(moodAccent.copy(alpha = 0.55f), moodAccent)
                                    )
                                )
                        )
                    }
                }
            }
        }

        if (summary.pocketFlows.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            StatementSectionTitle("POR BOLSILLO", palette)
            Spacer(Modifier.height(6.dp))
            summary.pocketFlows.forEachIndexed { index, (name, net, _) ->
                val currentBalance = state.pockets.firstOrNull { it.name == name }?.balance
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = name,
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (currentBalance != null) {
                            Text(
                                text = "Saldo actual ${formatMxn(currentBalance)}",
                                color = palette.textMuted,
                                fontSize = 11.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                    Text(
                        text = formatMxn(net, showPlusSign = true),
                        color = if (net >= 0.0) MareaPalettes.IncomeAccent else palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                if (index < summary.pocketFlows.lastIndex) MareaHairlineDivider()
            }
        }

        Spacer(Modifier.height(20.dp))
        StatementSectionTitle("FIJOS DEL PERIODO", palette)
        Spacer(Modifier.height(6.dp))
        if (summary.fixedPaid.isEmpty() && state.fixedBills.none { !it.isPaid }) {
            Text(
                text = "Sin fijos pagados ni apartados por ahora.",
                color = palette.textMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            summary.fixedPaid.forEach { tx ->
                StatementSimpleRow(
                    title = tx.label,
                    subtitle = "Pagado · ${tx.formattedDate}",
                    amount = formatMxn(-tx.amount),
                    palette = palette
                )
            }
            state.fixedBills.filter { !it.isPaid }
                .sortedBy { nextBillDate(it, today) }
                .forEach { bill ->
                    val due = nextBillDate(bill, today)
                    val days = ChronoUnit.DAYS.between(today, due).toInt()
                    StatementSimpleRow(
                        title = bill.name,
                        subtitle = when {
                            days <= 0 -> "Apartado · vence hoy"
                            days == 1 -> "Apartado · vence mañana"
                            else -> "Apartado · vence en $days días (día ${bill.dueDay})"
                        },
                        amount = formatMxn(bill.amount),
                        palette = palette
                    )
                }
        }

        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.04f))
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Text(
                text = "Racha en calma · ${state.calmStreakDays} días",
                color = palette.textPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = when {
                    previous.transactions.isEmpty() ->
                        "Sin periodo anterior para comparar todavía; este será tu punto de partida."
                    summary.expenses < previous.expenses ->
                        "Comparado con el periodo anterior, gastaste " +
                            "${formatMxn(previous.expenses - summary.expenses)} menos. Buen rumbo."
                    summary.expenses > previous.expenses ->
                        "Comparado con el periodo anterior, gastaste " +
                            "${formatMxn(summary.expenses - previous.expenses)} más."
                    else -> "Mismo gasto que el periodo anterior, ni más ni menos."
                },
                color = palette.textSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
        }

        if (summary.transactions.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            StatementSectionTitle(
                "MOVIMIENTOS · ${summary.transactions.size}",
                palette
            )
            Spacer(Modifier.height(6.dp))
            summary.transactions.take(8).forEachIndexed { index, tx ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(
                                if (tx.isIncome) MareaPalettes.IncomeAccent
                                else MareaPalettes.ExpenseAccent,
                                CircleShape
                            )
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tx.label.ifBlank { tx.category },
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = tx.pocketName?.let { "${tx.category} · $it · ${tx.formattedDate}" }
                                ?: "${tx.category} · ${tx.formattedDate}",
                            color = palette.textMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    Text(
                        text = formatMxn(
                            if (tx.isIncome) tx.amount else -tx.amount,
                            showPlusSign = tx.isIncome
                        ),
                        color = if (tx.isIncome) MareaPalettes.IncomeAccent else palette.textPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                if (index < minOf(8, summary.transactions.size) - 1) MareaHairlineDivider()
            }
            if (summary.transactions.size > 8) {
                Text(
                    text = "Y ${summary.transactions.size - 8} más en tu Historial.",
                    color = palette.textMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StatementNavButton(
    label: String,
    palette: MareaPalette,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 0.07f else 0.03f))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (enabled) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f),
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun StatementSectionTitle(text: String, palette: MareaPalette) {
    Text(
        text = text,
        color = palette.textMuted,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 2.sp,
        style = TextStyle(fontFeatureSettings = "tnum")
    )
}

@Composable
private fun StatementStat(
    label: String,
    value: String,
    color: Color,
    palette: MareaPalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .drawBehind {
                drawRoundRect(
                    brush = Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f))
                    ),
                    cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            color = palette.textMuted,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp,
            maxLines = 1
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = value,
            color = color,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun StatementSimpleRow(
    title: String,
    subtitle: String,
    amount: String,
    palette: MareaPalette
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = palette.textMuted,
                fontSize = 11.5.sp
            )
        }
        Text(
            text = amount,
            color = palette.textPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun StatementCalendar(
    month: YearMonth,
    selected: LocalDate,
    today: LocalDate,
    accentColor: Color,
    palette: MareaPalette,
    onMonthChange: (YearMonth) -> Unit,
    onPick: (LocalDate) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .drawBehind {
                drawRoundRect(
                    brush = Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.04f))
                    ),
                    cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            StatementNavButton(label = "‹", palette = palette) {
                onMonthChange(month.minusMonths(1))
            }
            Text(
                text = month.format(statementMonthFormatter).capitalizedEs(),
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            StatementNavButton(
                label = "›",
                palette = palette,
                enabled = month < YearMonth.from(today)
            ) {
                if (month < YearMonth.from(today)) onMonthChange(month.plusMonths(1))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("L", "M", "X", "J", "V", "S", "D").forEach { day ->
                Text(
                    text = day,
                    color = palette.textMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        val firstDay = month.atDay(1)
        val blanks = firstDay.dayOfWeek.value - 1
        val cells: List<LocalDate?> = List(blanks) { null } +
            (1..month.lengthOfMonth()).map { month.atDay(it) }
        cells.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (date != null) {
                            val isFuture = date.isAfter(today)
                            val isSelected = date == selected
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) accentColor.copy(alpha = 0.28f)
                                        else Color.Transparent
                                    )
                                    .drawBehind {
                                        if (date == today && !isSelected) {
                                            drawCircle(
                                                color = accentColor.copy(alpha = 0.65f),
                                                style = Stroke(width = 1.dp.toPx())
                                            )
                                        }
                                    }
                                    .clickable(enabled = !isFuture) { onPick(date) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = date.dayOfMonth.toString(),
                                    color = when {
                                        isFuture -> palette.textMuted.copy(alpha = 0.35f)
                                        isSelected -> Color(0xFFF6FAFB)
                                        else -> palette.textSecondary
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
