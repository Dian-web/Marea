package com.marea.ui.motion

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.RuntimeShader
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.marea.ui.theme.MareaPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class RippleKind { TAP, EXPENSE, INCOME, ALERT }

/**
 * Buffer circular fijo de 8 ondas físicas (cero allocations por frame).
 */
@Stable
class MareaRippleController {
    private val capacity = 8
    private val xs = FloatArray(capacity)
    private val ys = FloatArray(capacity)
    private val starts = FloatArray(capacity) { -100f }
    private val strengths = FloatArray(capacity)
    private val kinds = IntArray(capacity)
    private var cursor = 0
    @Volatile
    private var lastClock = 0f

    internal fun updateClock(seconds: Float) {
        lastClock = seconds
    }

    fun emit(position: Offset, kind: RippleKind = RippleKind.TAP, strength: Float = 1f) {
        val i = cursor
        xs[i] = position.x
        ys[i] = position.y
        starts[i] = lastClock
        strengths[i] = strength.coerceIn(0.4f, 1.5f)
        kinds[i] = kind.ordinal
        cursor = (cursor + 1) % capacity
    }

    internal fun drawInto(
        drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
        now: Float,
        accentColor: Color
    ) {
        val maxRadiusBase = minOf(drawScope.size.width, drawScope.size.height) * 0.68f
        for (i in 0 until capacity) {
            val age = now - starts[i]
            val life = when (kinds[i]) {
                RippleKind.EXPENSE.ordinal, RippleKind.INCOME.ordinal, RippleKind.ALERT.ordinal -> 1.85f
                else -> 1.35f
            }
            if (age < 0f || age > life) continue

            val t = (age / life).coerceIn(0f, 1f)
            val eased = 1f - (1f - t) * (1f - t) * (1f - t)
            val fade = (1f - t) * (1f - t)
            val center = Offset(xs[i], ys[i])
            val radius = (18f + eased * maxRadiusBase * strengths[i])

            val color = when (kinds[i]) {
                RippleKind.EXPENSE.ordinal -> Color(0xFFFB7185)
                RippleKind.INCOME.ordinal -> Color(0xFF5EEAD4)
                RippleKind.ALERT.ordinal -> Color(0xFFFF5E73)
                else -> accentColor
            }

            // Anillo principal suave
            drawScope.drawCircle(
                color = color.copy(alpha = fade * 0.42f),
                radius = radius,
                center = center,
                style = Stroke(width = (2.8f - t * 1.4f).coerceAtLeast(0.8f))
            )

            // Halo interior secundario
            if (t > 0.06f) {
                val innerRadius = (radius * 0.62f).coerceAtLeast(4f)
                drawScope.drawCircle(
                    color = color.copy(alpha = fade * 0.22f),
                    radius = innerRadius,
                    center = center,
                    style = Stroke(width = 1.2f)
                )
            }

            // Destello puntual al nacer la onda
            if (t < 0.28f) {
                val flashAlpha = (1f - t / 0.28f) * 0.28f
                drawScope.drawCircle(
                    color = color.copy(alpha = flashAlpha),
                    radius = 22f + eased * 44f,
                    center = center
                )
            }
        }
    }
}

@Composable
fun rememberMareaRippleController(): MareaRippleController = remember { MareaRippleController() }

private const val MAREA_AURORA_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float2 uParallax;
uniform float4 uBaseColor;
uniform float4 uPrimaryColor;
uniform float4 uSecondaryColor;
uniform float4 uAccentColor;
uniform float uTension;
uniform float uSpeed;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 uv = fragCoord / res;
    float aspect = res.x / res.y;
    float2 p = (uv - 0.5) * float2(aspect, 1.0);
    p += uParallax * 0.08;

    float t = uTime * max(uSpeed, 0.0);

    // Domain warping suave para sensación de fluido orgánico
    float2 w = p;
    w.x += 0.16 * sin(p.y * 2.5 + t * 0.55) + 0.08 * cos(p.x * 2.2 - t * 0.39);
    w.y += 0.16 * cos(p.x * 2.3 - t * 0.46) + 0.08 * sin(p.y * 2.1 + t * 0.33);

    float2 c1 = float2(-0.18 + 0.24 * sin(t * 0.34), -0.20 + 0.18 * cos(t * 0.28));
    float2 c2 = float2( 0.20 + 0.22 * cos(t * 0.27),  0.14 + 0.24 * sin(t * 0.31));
    float2 c3 = float2(-0.08 + 0.28 * sin(t * 0.23 + 1.8), 0.34 + 0.14 * cos(t * 0.36));
    float2 c4 = float2( 0.04 + 0.18 * cos(t * 0.43 + 0.7), -0.02 + 0.18 * sin(t * 0.38));

    float g1 = exp(-dot(w - c1, w - c1) * (2.3 + uTension * 0.8));
    float g2 = exp(-dot(w - c2, w - c2) * (2.5 + uTension * 0.6));
    float g3 = exp(-dot(w - c3, w - c3) * 3.1);
    float g4 = exp(-dot(w - c4, w - c4) * 4.6);

    float3 col = uBaseColor.rgb;
    col += uPrimaryColor.rgb * g1 * 0.92;
    col += uSecondaryColor.rgb * g2 * 0.72;
    col += uPrimaryColor.rgb * g3 * 0.42;
    col += uAccentColor.rgb * g4 * (0.34 + 0.14 * sin(t * 0.72));

    // Banda sedosa transversal (multiplicación directa, sin pow de negativos)
    float ry = (w.y + 0.07 * sin(w.x * 2.9 + t * 0.68)) * 3.2;
    float ribbon = exp(-(ry * ry));
    col += mix(uSecondaryColor.rgb, uAccentColor.rgb, 0.5) * ribbon * 0.20;

    // Viñeta suave para profundidad OLED sin apagar el centro
    float vig = smoothstep(1.18, 0.20, length((uv - 0.5) * float2(1.0, 0.88)));
    col = mix(uBaseColor.rgb * 0.58, col, mix(0.52, 1.0, vig));

    // Micro-dither anti-banding
    float dither = (hash21(fragCoord) - 0.5) * (1.2 / 255.0);
    col = clamp(col + dither, 0.0, 1.0);
    return half4(half3(col), 1.0);
}
"""

@Composable
fun MareaBackgroundCanvas(
    palette: MareaPalette,
    backdropLayer: GraphicsLayer,
    rippleController: MareaRippleController,
    modifier: Modifier = Modifier,
    tiltProvider: () -> Offset = { Offset.Zero },
    onFrameTick: (Float) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Transición suave entre climas (850 ms, cero parpadeos)
    val baseColor by animateColorAsState(
        targetValue = palette.base,
        animationSpec = tween(850, easing = FastOutSlowInEasing),
        label = "marea_base"
    )
    val primaryColor by animateColorAsState(
        targetValue = palette.primary,
        animationSpec = tween(850, easing = FastOutSlowInEasing),
        label = "marea_primary"
    )
    val secondaryColor by animateColorAsState(
        targetValue = palette.secondary,
        animationSpec = tween(850, easing = FastOutSlowInEasing),
        label = "marea_secondary"
    )
    val accentColor by animateColorAsState(
        targetValue = palette.accent,
        animationSpec = tween(850, easing = FastOutSlowInEasing),
        label = "marea_accent"
    )
    val speed by animateFloatAsState(
        targetValue = palette.speed,
        animationSpec = tween(850, easing = FastOutSlowInEasing),
        label = "marea_speed"
    )
    val tension by animateFloatAsState(
        targetValue = palette.tension,
        animationSpec = tween(850, easing = FastOutSlowInEasing),
        label = "marea_tension"
    )

    val reduceMotion = remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        scale <= 0.01f
    }

    val timeState = remember { mutableFloatStateOf(1.2f) }

    // Loop único consciente del ciclo de vida (0% batería en background)
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (lastNanos == 0L) {
                        lastNanos = nanos
                        return@withFrameNanos
                    }
                    // Tope ~60 fps para el fondo vivo: en pantallas de 120 Hz
                    // redibujar aurora + cristal con blur a 120 fps duplica el
                    // trabajo de GPU sin ganancia visual y causa lag.
                    if (nanos - lastNanos < 15_500_000L) return@withFrameNanos
                    val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    lastNanos = nanos
                    val next = timeState.floatValue + dt
                    timeState.floatValue = if (next > 10_000f) next - 10_000f else next
                    rippleController.updateClock(timeState.floatValue)
                    onFrameTick(timeState.floatValue)
                }
            }
        }
    }

    // Grano cinematográfico cacheado una sola vez en background
    val grainBrush by produceState<ShaderBrush?>(initialValue = null) {
        value = withContext(Dispatchers.Default) {
            val size = 128
            val pixels = IntArray(size * size)
            val rng = Random(2505)
            for (i in pixels.indices) {
                val luma = rng.nextInt(160, 256)
                val alpha = rng.nextInt(8, 28)
                pixels[i] = AndroidColor.argb(alpha, luma, luma, luma)
            }
            val bmp = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
            ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithContent {
                backdropLayer.record {
                    this@drawWithContent.drawContent()
                }
                drawLayer(backdropLayer)
            }
    ) {
        // Capa 1: Aurora líquida (AGSL a 0.6x en API 33+, fallback fluido en API 28-32)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AuroraAgslLayer(
                timeState = { timeState.floatValue },
                tiltProvider = tiltProvider,
                baseColor = baseColor,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                accentColor = accentColor,
                tension = tension,
                speed = if (reduceMotion) 0f else speed
            )
        } else {
            AuroraFallbackLayer(
                timeState = { timeState.floatValue },
                tiltProvider = tiltProvider,
                baseColor = baseColor,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                accentColor = accentColor,
                speed = if (reduceMotion) 0f else speed
            )
        }

        // Capa 2 + 3 + 4: Vectores orbitales con parallax, ondas físicas y grano cacheado
        Canvas(modifier = Modifier.fillMaxSize()) {
            val now = timeState.floatValue
            val tilt = tiltProvider()
            val tAnim = if (reduceMotion) 0f else now * speed
            val cx = size.width * 0.5f + tilt.x * 26f
            val cy = size.height * 0.42f + tilt.y * 22f
            val minDim = minOf(size.width, size.height)

            // Arcos arquitectónicos finos flotando con respiración sutil
            val r1 = minDim * (0.44f + 0.015f * sin(tAnim * 0.42f))
            val r2 = minDim * (0.62f + 0.018f * cos(tAnim * 0.31f))
            val r3 = minDim * (0.86f + 0.012f * sin(tAnim * 0.24f))

            drawCircle(
                color = accentColor.copy(alpha = 0.09f),
                radius = r1,
                center = Offset(cx, cy),
                style = Stroke(width = 1.2f)
            )
            drawCircle(
                color = secondaryColor.copy(alpha = 0.075f),
                radius = r2,
                center = Offset(cx + tilt.x * 14f, cy + tilt.y * 12f),
                style = Stroke(width = 1f)
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.045f),
                radius = r3,
                center = Offset(cx - tilt.x * 10f, cy - tilt.y * 8f),
                style = Stroke(width = 0.9f)
            )

            // Destellos orbitales discretos (profundidad atmosférica)
            for (k in 0 until 7) {
                val angle = tAnim * (0.09f + k * 0.017f) + k * 0.94f
                val orbitR = if (k % 2 == 0) r1 else r2
                val px = cx + cos(angle) * orbitR
                val py = cy + sin(angle) * orbitR
                val twinkle = 0.30f + 0.35f * (0.5f + 0.5f * sin(tAnim * 1.4f + k * 1.7f))
                drawCircle(
                    color = accentColor.copy(alpha = twinkle * 0.55f),
                    radius = if (k % 3 == 0) 3.4f else 2.2f,
                    center = Offset(px, py)
                )
            }

            // Burbujas flotantes ascendentes (profundidad acuática)
            for (b in 0 until 42) {
                val seed = b * 0.6180339887f
                val bx0 = (seed * 7.13f) % 1f
                val speedB = 0.018f + (b % 7) * 0.006f
                val prog = ((now * speedB * speed + seed) % 1f + 1f) % 1f
                val by = size.height * (1.05f - prog * 1.15f)
                val sway = sin(now * (0.6f + (b % 5) * 0.13f) + b * 1.7f) * (10f + (b % 4) * 6f)
                val bx = size.width * bx0 + sway + tilt.x * (6f + (b % 3) * 5f)
                val br = 2.5f + (b % 6) * 2.1f
                val fadeB = sin(prog * 3.14159f).coerceIn(0f, 1f)
                val alphaB = fadeB * (0.10f + (b % 4) * 0.05f)
                drawCircle(color = accentColor.copy(alpha = alphaB * 0.35f), radius = br, center = Offset(bx, by))
                drawCircle(color = Color.White.copy(alpha = alphaB), radius = br, center = Offset(bx, by), style = Stroke(width = 1.1f))
                drawCircle(color = Color.White.copy(alpha = alphaB * 1.6f), radius = br * 0.28f, center = Offset(bx - br * 0.35f, by - br * 0.35f))
            }

            // Ondas interactivas al tocar fondo o registrar movimiento
            rippleController.drawInto(this, now, accentColor)

            // Grano cinematográfico (quita banding en negros OLED)
            grainBrush?.let { brush ->
                drawRect(brush = brush, alpha = 0.52f)
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AuroraAgslLayer(
    timeState: () -> Float,
    tiltProvider: () -> Offset,
    baseColor: Color,
    primaryColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    tension: Float,
    speed: Float
) {
    val shader = remember { RuntimeShader(MAREA_AURORA_AGSL) }
    val brush = remember(shader) { ShaderBrush(shader) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val fullW = constraints.maxWidth.coerceAtLeast(1)
        val fullH = constraints.maxHeight.coerceAtLeast(1)
        val scaledW = ceil(fullW * 0.6f).toInt().coerceAtLeast(1)
        val scaledH = ceil(fullH * 0.6f).toInt().coerceAtLeast(1)
        val sx = fullW.toFloat() / scaledW.toFloat()
        val sy = fullH.toFloat() / scaledH.toFloat()

        Canvas(
            modifier = Modifier
                .size(
                    width = with(density) { scaledW.toDp() },
                    height = with(density) { scaledH.toDp() }
                )
                .graphicsLayer {
                    scaleX = sx
                    scaleY = sy
                    transformOrigin = TransformOrigin(0f, 0f)
                }
        ) {
            val tilt = tiltProvider()
            shader.setFloatUniform("uResolution", size.width, size.height)
            shader.setFloatUniform("uTime", timeState())
            shader.setFloatUniform("uParallax", tilt.x, tilt.y)
            shader.setFloatUniform("uBaseColor", baseColor.red, baseColor.green, baseColor.blue, 1f)
            shader.setFloatUniform(
                "uPrimaryColor",
                primaryColor.red,
                primaryColor.green,
                primaryColor.blue,
                1f
            )
            shader.setFloatUniform(
                "uSecondaryColor",
                secondaryColor.red,
                secondaryColor.green,
                secondaryColor.blue,
                1f
            )
            shader.setFloatUniform(
                "uAccentColor",
                accentColor.red,
                accentColor.green,
                accentColor.blue,
                1f
            )
            shader.setFloatUniform("uTension", tension)
            shader.setFloatUniform("uSpeed", speed)

            drawRect(brush = brush)
        }
    }
}

@Composable
private fun AuroraFallbackLayer(
    timeState: () -> Float,
    tiltProvider: () -> Offset,
    baseColor: Color,
    primaryColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    speed: Float
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val t = timeState() * speed
        val tilt = tiltProvider()
        val w = size.width
        val h = size.height

        drawRect(color = baseColor)

        val c1 = Offset(
            x = w * (0.32f + 0.16f * sin(t * 0.34f)) + tilt.x * 28f,
            y = h * (0.28f + 0.12f * cos(t * 0.27f)) + tilt.y * 22f
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(primaryColor.copy(alpha = 0.85f), Color.Transparent),
                center = c1,
                radius = maxOf(w, h) * 0.72f
            )
        )

        val c2 = Offset(
            x = w * (0.70f + 0.14f * cos(t * 0.26f)) - tilt.x * 22f,
            y = h * (0.62f + 0.15f * sin(t * 0.31f)) - tilt.y * 18f
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(secondaryColor.copy(alpha = 0.56f), Color.Transparent),
                center = c2,
                radius = maxOf(w, h) * 0.65f
            )
        )

        val c3 = Offset(
            x = w * (0.50f + 0.10f * sin(t * 0.42f)),
            y = h * (0.43f + 0.08f * cos(t * 0.38f))
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(accentColor.copy(alpha = 0.24f), Color.Transparent),
                center = c3,
                radius = minOf(w, h) * 0.58f
            )
        )
    }
}
