package com.marea.ui.components

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marea.ui.theme.formatMxn
import kotlinx.coroutines.launch

/**
 * Monto monetario con interpolación suave en Double (cero pérdida de centavos)
 * y dígitos tabulares ("tnum") para que jamás baile horizontalmente.
 */
@Composable
fun RollingCurrencyText(
    amount: Double,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFFF3F6F8),
    fontSize: TextUnit = 52.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    showPlusSign: Boolean = false
) {
    var fromAmount by remember { mutableDoubleStateOf(amount) }
    var targetAmount by remember { mutableDoubleStateOf(amount) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(amount) {
        val current = fromAmount + (targetAmount - fromAmount) * progress.value
        fromAmount = current
        targetAmount = amount
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.88f,
                stiffness = Spring.StiffnessLow
            )
        )
    }

    val displayed = fromAmount + (targetAmount - fromAmount) * progress.value

    Text(
        text = formatMxn(displayed, showPlusSign = showPlusSign),
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        letterSpacing = (-1.6).sp,
        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
fun MareaHairlineDivider(
    modifier: Modifier = Modifier,
    color: Color = Color.White.copy(alpha = 0.08f)
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.75.dp)
            .background(color)
    )
}

@Composable
fun MareaSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 3.dp,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "marea_switch_thumb"
    )
    val trackAlpha by animateFloatAsState(
        targetValue = if (checked) 0.42f else 0.14f,
        animationSpec = tween(220),
        label = "marea_switch_track"
    )
    val shape = CircleShape

    Box(
        modifier = modifier
            .size(width = 46.dp, height = 26.dp)
            .clip(shape)
            .background(if (checked) accentColor.copy(alpha = trackAlpha) else Color.White.copy(alpha = 0.10f))
            .drawBehind {
                drawRoundRect(
                    color = if (checked) accentColor.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.22f),
                    cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                .size(20.dp)
                .background(
                    color = if (checked) Color(0xFFF6FAFB) else Color(0xFFB7C2C7),
                    shape = CircleShape
                )
        )
    }
}

@Composable
fun MareaPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = Color.White,
    primary: Boolean = false,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "pill_btn_scale"
    )
    val shape = CircleShape

    val bgBrush = when {
        !enabled -> Brush.horizontalGradient(
            listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.04f))
        )
        primary -> Brush.linearGradient(
            listOf(accentColor.copy(alpha = 0.88f), accentColor.copy(alpha = 0.62f))
        )
        else -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.07f))
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(shape)
            .background(bgBrush, shape)
            .drawBehind {
                val strokeColor = if (primary) {
                    Color.White.copy(alpha = 0.48f)
                } else {
                    Color.White.copy(alpha = 0.24f)
                }
                drawRoundRect(
                    brush = Brush.linearGradient(
                        listOf(strokeColor, strokeColor.copy(alpha = 0.08f))
                    ),
                    cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 20.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (primary) Color(0xFF071012) else Color(0xFFF3F6F8),
            fontSize = 14.sp,
            fontWeight = if (primary) FontWeight.Bold else FontWeight.Medium,
            letterSpacing = 0.2.sp,
            maxLines = 1
        )
    }
}

/**
 * Bottom sheet in-window (NO usa AlertDialog ni ModalBottomSheet):
 * - Vive en la misma ventana para refractar la aurora viva detrás del cristal
 * - Scrim oscuro real que cierra al tocar afuera
 * - Superficie oscura esmerilada suficientemente densa para que jamás sangre texto
 * - Drag vertical para cerrar con velocidad + BackHandler + imePadding()
 */
@Composable
fun GlassSheetOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    backdropLayer: GraphicsLayer,
    backdropRootOffset: Offset,
    sheetBaseColor: Color,
    accentColor: Color,
    frameTickProvider: () -> Float,
    onProgressChanged: (Float) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val progress = remember { Animatable(if (visible) 1f else 0f) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var sheetPos by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismissThresholdPx = with(density) { 104.dp.toPx() }
    val sheetShape = remember { RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) }

    BackHandler(enabled = visible, onBack = onDismiss)

    LaunchedEffect(visible) {
        dragOffsetPx = 0f
        if (visible) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 320f)
            )
        } else {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(220, easing = FastOutSlowInEasing)
            )
        }
    }

    // Reportar progreso sin recomponer: antes LaunchedEffect(progress.value)
    // se relanzaba en cada frame de la animación de la hoja.
    LaunchedEffect(Unit) {
        snapshotFlow { progress.value }.collect { onProgressChanged(it) }
    }

    val isAnimatingOut by remember {
        derivedStateOf { progress.value > 0.004f }
    }
    if (!visible && !isAnimatingOut) return

    val sheetBlurEffect = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderEffect.createBlurEffect(56f, 56f, Shader.TileMode.CLAMP).asComposeRenderEffect()
        } else null
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Scrim oscuro real — mata el sangrado del fondo y cierra al tocar afuera
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = 0.62f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        // Hoja inferior anclada abajo
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    val hiddenOffset = size.height.coerceAtLeast(1f)
                    translationY = (1f - progress.value) * hiddenOffset + dragOffsetPx.coerceAtLeast(0f)
                }
                .onGloballyPositioned { coords ->
                    sheetPos = coords.positionInRoot()
                }
                .clip(sheetShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { /* consume tap para no cerrar al tocar dentro */ }
        ) {
            // Capa de aurora desenfocada detrás del vidrio de la hoja (API 31+)
            if (sheetBlurEffect != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            renderEffect = sheetBlurEffect
                            clip = true
                            shape = sheetShape
                        }
                        .drawBehind {
                            frameTickProvider()
                            val tx = backdropRootOffset.x - sheetPos.x
                            val ty = backdropRootOffset.y - sheetPos.y
                            translate(left = tx, top = ty) {
                                drawLayer(backdropLayer)
                            }
                        }
                )
            }

            // Tinte esmerilado denso (lectura perfecta en TODOS los Android) + filo especular superior
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                sheetBaseColor.copy(alpha = 0.88f),
                                Color(0xFF070A0C).copy(alpha = 0.94f)
                            )
                        )
                    )
                    .drawBehind {
                        // Resplandor ambiental superior muy sutil
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.14f),
                                    Color.Transparent
                                ),
                                startY = 0f,
                                endY = 140.dp.toPx()
                            )
                        )
                        // Filo especular superior curvo
                        val r = 28.dp.toPx()
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.08f),
                                    Color.White.copy(alpha = 0.42f),
                                    accentColor.copy(alpha = 0.34f),
                                    Color.White.copy(alpha = 0.08f)
                                )
                            ),
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 22.dp)
                    .padding(top = 10.dp, bottom = 22.dp)
            ) {
                // Drag handle para cerrar deslizando hacia abajo
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                dragOffsetPx = (dragOffsetPx + delta).coerceAtLeast(0f)
                            },
                            onDragStopped = { velocity ->
                                if (dragOffsetPx > dismissThresholdPx || velocity > 950f) {
                                    onDismiss()
                                } else {
                                    scope.launch {
                                        val start = dragOffsetPx
                                        val anim = Animatable(start)
                                        anim.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
                                        ) {
                                            dragOffsetPx = value
                                        }
                                    }
                                }
                            }
                        )
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .background(Color.White.copy(alpha = 0.24f), CircleShape)
                    )
                }

                Spacer(Modifier.height(6.dp))
                content()
            }
        }
    }
}

/**
 * Iconos vectoriales minimalistas dibujados en Canvas (cero dependencias extra).
 */
object MareaIcons {
    @Composable
    fun Sliders(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.12f, h * 0.28f), Offset(w * 0.88f, h * 0.28f), stroke.width, StrokeCap.Round)
            drawCircle(tint, radius = w * 0.11f, center = Offset(w * 0.34f, h * 0.28f))
            drawLine(tint, Offset(w * 0.12f, h * 0.72f), Offset(w * 0.88f, h * 0.72f), stroke.width, StrokeCap.Round)
            drawCircle(tint, radius = w * 0.11f, center = Offset(w * 0.68f, h * 0.72f))
        }
    }

    @Composable
    fun History(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val strokeW = 1.5.dp.toPx()
            drawCircle(tint, radius = minOf(w, h) * 0.42f, style = Stroke(width = strokeW))
            drawLine(tint, Offset(w * 0.5f, h * 0.27f), Offset(w * 0.5f, h * 0.52f), strokeW, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.5f, h * 0.52f), Offset(w * 0.69f, h * 0.62f), strokeW, StrokeCap.Round)
        }
    }

    @Composable
    fun Plus(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
        Canvas(modifier) {
            val strokeW = 1.9.dp.toPx()
            drawLine(tint, Offset(size.width * 0.5f, size.height * 0.18f), Offset(size.width * 0.5f, size.height * 0.82f), strokeW, StrokeCap.Round)
            drawLine(tint, Offset(size.width * 0.18f, size.height * 0.5f), Offset(size.width * 0.82f, size.height * 0.5f), strokeW, StrokeCap.Round)
        }
    }

    @Composable
    fun Close(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
        Canvas(modifier) {
            val strokeW = 1.7.dp.toPx()
            drawLine(tint, Offset(size.width * 0.22f, size.height * 0.22f), Offset(size.width * 0.78f, size.height * 0.78f), strokeW, StrokeCap.Round)
            drawLine(tint, Offset(size.width * 0.78f, size.height * 0.22f), Offset(size.width * 0.22f, size.height * 0.78f), strokeW, StrokeCap.Round)
        }
    }

    @Composable
    fun Check(tint: Color, modifier: Modifier = Modifier.size(14.dp)) {
        Canvas(modifier) {
            val path = Path().apply {
                moveTo(size.width * 0.18f, size.height * 0.52f)
                lineTo(size.width * 0.42f, size.height * 0.76f)
                lineTo(size.width * 0.84f, size.height * 0.26f)
            }
            drawPath(
                path = path,
                color = tint,
                style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }

    @Composable
    fun Trash(tint: Color, modifier: Modifier = Modifier.size(16.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val strokeW = 1.4.dp.toPx()
            drawLine(tint, Offset(w * 0.18f, h * 0.26f), Offset(w * 0.82f, h * 0.26f), strokeW, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.36f, h * 0.16f), Offset(w * 0.64f, h * 0.16f), strokeW, StrokeCap.Round)
            val path = Path().apply {
                moveTo(w * 0.28f, h * 0.28f)
                lineTo(w * 0.32f, h * 0.84f)
                lineTo(w * 0.68f, h * 0.84f)
                lineTo(w * 0.72f, h * 0.28f)
            }
            drawPath(path, tint, style = Stroke(strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
