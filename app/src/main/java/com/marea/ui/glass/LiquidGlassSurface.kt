package com.marea.ui.glass

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val LIQUID_GLASS_AGSL = """
uniform shader content;
uniform float2 resolution;
uniform float2 boxCenter;
uniform float2 boxHalfSize;
uniform float cornerRadius;
uniform float bevelWidth;
uniform float refractionStrength;
uniform float chromaticAberration;
uniform float3 lightDir;
uniform float4 tintColor;
uniform float shadowAlphaMax;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float2 calcGradient(float2 p, float2 b, float r) {
    float e = 1.0;
    float dx = sdRoundedBox(p + float2(e, 0.0), b, r) - sdRoundedBox(p - float2(e, 0.0), b, r);
    float dy = sdRoundedBox(p + float2(0.0, e), b, r) - sdRoundedBox(p - float2(0.0, e), b, r);
    float2 g = float2(dx, dy);
    float len = length(g);
    return len > 0.0001 ? g / len : float2(0.0, 1.0);
}

half4 main(float2 fragCoord) {
    float r = min(cornerRadius, min(boxHalfSize.x, boxHalfSize.y));
    float2 p = fragCoord - boxCenter;
    float dist = sdRoundedBox(p, boxHalfSize, r);

    // Sombra suave inferior
    float shadowDist = sdRoundedBox(p - float2(0.0, 10.0), boxHalfSize, r);
    float shadowAlpha = (1.0 - smoothstep(-2.0, 22.0, shadowDist)) * shadowAlphaMax;

    // Antialiasing exacto
    float mask = 1.0 - smoothstep(-1.0, 1.0, dist);
    if (mask <= 0.001) {
        return half4(0.0, 0.0, 0.0, half(clamp(shadowAlpha, 0.0, 1.0)));
    }

    // Bisel tipo squircle y normal 3D
    float inset = max(-dist, 0.0);
    float t = clamp(inset / max(bevelWidth, 1.0), 0.0, 1.0);
    float u = 1.0 - t;
    float2 grad = calcGradient(p, boxHalfSize, r);
    float xyMag = u * u;
    float nz = sqrt(max(1.0 - xyMag * xyMag, 0.02));
    float3 normal = normalize(float3(grad * xyMag, nz));

    // Refracción física (aire 1.0 -> vidrio 1.48)
    float eta = 1.0 / 1.48;
    float k = 1.0 - eta * eta * (1.0 - nz * nz);
    float refractScale = (k >= 0.0) ? (eta * nz - sqrt(k)) : 0.0;
    float2 baseOffset = grad * xyMag * refractScale * refractionStrength;

    // Dispersión cromática sutil en el bisel
    float2 maxCoord = max(resolution - float2(1.0), float2(1.0));
    float2 coordR = clamp(fragCoord + baseOffset * (1.0 - chromaticAberration), float2(0.0), maxCoord);
    float2 coordG = clamp(fragCoord + baseOffset, float2(0.0), maxCoord);
    float2 coordB = clamp(fragCoord + baseOffset * (1.0 + chromaticAberration), float2(0.0), maxCoord);

    float3 color = float3(
        content.eval(coordR).r,
        content.eval(coordG).g,
        content.eval(coordB).b
    );

    // Vibrancy (boost de saturación para evitar aspecto grisáceo) + tinte translúcido
    float luma = dot(color, float3(0.299, 0.587, 0.114));
    color = mix(float3(luma), color, 1.24);
    color = mix(color, tintColor.rgb, tintColor.a);

    // Especular Blinn-Phong + Fresnel + cáustica interna opuesta
    float3 viewDir = float3(0.0, 0.0, 1.0);
    float3 lDir = normalize(lightDir);
    float3 halfVec = normalize(lDir + viewDir);
    float spec = pow(max(dot(normal, halfVec), 0.0), 42.0);
    float fresnel = pow(max(clamp(1.0 - dot(normal, viewDir), 0.0, 1.0), 0.0001), 2.4);
    float rimLight = fresnel * (0.42 + 0.58 * max(dot(normal.xy, lDir.xy), 0.0));
    float oppositeBounce = max(dot(normal.xy, -lDir.xy), 0.0) * u * 0.22;
    float razorRim = smoothstep(-2.4, 0.0, dist);
    float topHighlight = clamp((-grad.y) * 0.5 + 0.5, 0.0, 1.0) * razorRim;

    color += float3(spec * 0.72 + rimLight * 0.52 + oppositeBounce + topHighlight * 0.36);
    color = clamp(color, 0.0, 1.0);

    float outAlpha = clamp(mask + shadowAlpha * (1.0 - mask), 0.0, 1.0);
    float3 outRgb = color * mask;
    return half4(half3(outRgb), half(outAlpha));
}
"""

@Composable
fun LiquidGlassSurface(
    backdropLayer: GraphicsLayer,
    backdropRootOffset: Offset,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    bevelWidth: Dp = 18.dp,
    refractionStrength: Dp = 18.dp,
    blurRadius: Dp = 12.dp,
    chromaticAberration: Float = 0.14f,
    tintColor: Color = Color(0xFF101618).copy(alpha = 0.36f),
    highlightRimColor: Color = Color.White,
    shadowAlpha: Float = 0.34f,
    lightDir: Triple<Float, Float, Float> = Triple(-0.42f, -0.68f, 0.65f),
    frameTickProvider: () -> Float = { 0f },
    onClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val cornerPx = with(density) { cornerRadius.toPx() }
    val bevelPx = with(density) { bevelWidth.toPx() }
    val refractionPx = with(density) { refractionStrength.toPx() }
    val blurPx = with(density) { blurRadius.toPx() }
    val bleedPx = with(density) { maxOf(blurRadius, refractionStrength).toPx() + 26.dp.toPx() }

    var glassPos by remember { mutableStateOf(Offset.Zero) }
    var glassSize by remember { mutableStateOf(IntSize.Zero) }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) 0.962f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "glass_press_scale"
    )
    val flashAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null
        ) {
            scope.launch {
                flashAnim.snapTo(0f)
                flashAnim.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            }
            onClick()
        }
    } else Modifier

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .onGloballyPositioned { coords ->
                glassPos = coords.positionInRoot()
                glassSize = coords.size
            }
            .then(clickableModifier),
        contentAlignment = contentAlignment
    ) {
        if (glassSize.width > 0 && glassSize.height > 0) {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                    LiquidGlassAgslLayer(
                        backdropLayer = backdropLayer,
                        backdropRootOffset = backdropRootOffset,
                        glassRootOffset = glassPos,
                        glassSize = glassSize,
                        bleedPx = bleedPx,
                        cornerPx = cornerPx,
                        bevelPx = bevelPx,
                        refractionPx = refractionPx,
                        blurPx = blurPx,
                        chromaticAberration = chromaticAberration,
                        tintColor = tintColor,
                        shadowAlpha = shadowAlpha,
                        lightDir = lightDir,
                        frameTickProvider = frameTickProvider
                    )
                }

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    LiquidGlassApi31Layer(
                        backdropLayer = backdropLayer,
                        backdropRootOffset = backdropRootOffset,
                        glassRootOffset = glassPos,
                        cornerRadius = cornerRadius,
                        cornerPx = cornerPx,
                        bevelPx = bevelPx,
                        blurPx = blurPx,
                        tintColor = tintColor,
                        highlightRimColor = highlightRimColor,
                        shadowAlpha = shadowAlpha,
                        frameTickProvider = frameTickProvider
                    )
                }

                else -> {
                    LiquidGlassFallbackLayer(
                        cornerRadius = cornerRadius,
                        cornerPx = cornerPx,
                        tintColor = tintColor,
                        highlightRimColor = highlightRimColor,
                        shadowAlpha = shadowAlpha
                    )
                }
            }
        }

        // Borde especular diagonal sutil + barrido de luz al tocar (tap flash)
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .drawWithContent {
                    drawContent()
                    val w = size.width
                    val h = size.height
                    val r = cornerPx.coerceAtMost(minOf(w, h) * 0.5f)

                    // Borde diagonal tipo cristal real (sin contorno uniforme plano)
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                highlightRimColor.copy(alpha = 0.56f),
                                highlightRimColor.copy(alpha = 0.14f),
                                Color.White.copy(alpha = 0.04f),
                                highlightRimColor.copy(alpha = 0.26f)
                            ),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        ),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = 1.dp.toPx())
                    )

                    // Barrido luminoso al hacer tap
                    val p = flashAnim.value
                    if (p in 0.001f..0.999f) {
                        val bandX = -w * 0.45f + p * (w * 1.9f)
                        val alpha = kotlin.math.sin(p * Math.PI).toFloat() * 0.28f
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = alpha),
                                    Color.Transparent
                                ),
                                start = Offset(bandX - w * 0.25f, 0f),
                                end = Offset(bandX + w * 0.25f, h)
                            )
                        )
                    }
                }
        )

        content()
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LiquidGlassAgslLayer(
    backdropLayer: GraphicsLayer,
    backdropRootOffset: Offset,
    glassRootOffset: Offset,
    glassSize: IntSize,
    bleedPx: Float,
    cornerPx: Float,
    bevelPx: Float,
    refractionPx: Float,
    blurPx: Float,
    chromaticAberration: Float,
    tintColor: Color,
    shadowAlpha: Float,
    lightDir: Triple<Float, Float, Float>,
    frameTickProvider: () -> Float
) {
    val shader = remember { RuntimeShader(LIQUID_GLASS_AGSL) }
    val blurEffect = remember(blurPx) {
        if (blurPx > 0.5f) {
            RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        } else null
    }
    val pad = bleedPx.toInt()

    Box(
        modifier = Modifier
            .layout { measurable, _ ->
                val w = glassSize.width + pad * 2
                val h = glassSize.height + pad * 2
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(0, 0) {
                    placeable.place(-pad, -pad)
                }
            }
            .graphicsLayer {
                if (size.width <= 0f || size.height <= 0f) return@graphicsLayer
                shader.setFloatUniform("resolution", size.width, size.height)
                shader.setFloatUniform("boxCenter", size.width * 0.5f, size.height * 0.5f)
                shader.setFloatUniform(
                    "boxHalfSize",
                    glassSize.width * 0.5f,
                    glassSize.height * 0.5f
                )
                shader.setFloatUniform("cornerRadius", cornerPx)
                shader.setFloatUniform("bevelWidth", bevelPx)
                shader.setFloatUniform("refractionStrength", refractionPx)
                shader.setFloatUniform("chromaticAberration", chromaticAberration)
                shader.setFloatUniform("lightDir", lightDir.first, lightDir.second, lightDir.third)
                shader.setFloatUniform(
                    "tintColor",
                    tintColor.red,
                    tintColor.green,
                    tintColor.blue,
                    tintColor.alpha
                )
                shader.setFloatUniform("shadowAlphaMax", shadowAlpha)

                val shaderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                renderEffect = (
                    if (blurEffect != null) {
                        RenderEffect.createChainEffect(shaderEffect, blurEffect)
                    } else {
                        shaderEffect
                    }
                ).asComposeRenderEffect()
            }
            .drawBehind {
                // Lee el tick solo en fase Draw para refrescar la refracción con la aurora en vivo
                frameTickProvider()
                val tx = backdropRootOffset.x - (glassRootOffset.x - pad.toFloat())
                val ty = backdropRootOffset.y - (glassRootOffset.y - pad.toFloat())
                translate(left = tx, top = ty) {
                    drawLayer(backdropLayer)
                }
            }
    )
}

private class GlassPathCache {
    private var keyW = -1f
    private var keyH = -1f
    private var keyR = -1f
    private var keyInset = -1f
    private var outer: Path? = null
    private var ring: Path? = null

    fun pathsFor(w: Float, h: Float, r: Float, inset: Float): Pair<Path, Path> {
        val cachedOuter = outer
        val cachedRing = ring
        if (cachedOuter != null && cachedRing != null &&
            w == keyW && h == keyH && r == keyR && inset == keyInset
        ) {
            return cachedOuter to cachedRing
        }
        val newOuter = Path().apply {
            addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(r, r)))
        }
        val innerR = (r - inset).coerceAtLeast(0f)
        val inner = Path().apply {
            addRoundRect(
                RoundRect(inset, inset, w - inset, h - inset, CornerRadius(innerR, innerR))
            )
        }
        val newRing = Path.combine(PathOperation.Difference, newOuter, inner)
        keyW = w; keyH = h; keyR = r; keyInset = inset
        outer = newOuter; ring = newRing
        return newOuter to newRing
    }
}

@RequiresApi(Build.VERSION_CODES.S)
@Composable
private fun BoxScope.LiquidGlassApi31Layer(
    backdropLayer: GraphicsLayer,
    backdropRootOffset: Offset,
    glassRootOffset: Offset,
    cornerRadius: Dp,
    cornerPx: Float,
    bevelPx: Float,
    blurPx: Float,
    tintColor: Color,
    highlightRimColor: Color,
    shadowAlpha: Float,
    frameTickProvider: () -> Float
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    // Paths del bisel cacheados por tamaño: antes se creaban 3 Path y un
    // Path.combine por superficie en cada frame.
    val pathCache = remember { GlassPathCache() }
    val renderEffect = remember(blurPx) {
        val blur = RenderEffect.createBlurEffect(
            blurPx.coerceAtLeast(1f),
            blurPx.coerceAtLeast(1f),
            Shader.TileMode.CLAMP
        )
        val matrix = ColorMatrix().apply { setSaturation(1.26f) }
        val vibrancy = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix))
        RenderEffect.createChainEffect(vibrancy, blur).asComposeRenderEffect()
    }

    Box(modifier = Modifier.matchParentSize()) {
        // Sombra suave exterior
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val r = cornerPx.coerceAtMost(minOf(size.width, size.height) * 0.5f)
                    drawRoundRect(
                        color = Color.Black.copy(alpha = shadowAlpha),
                        topLeft = Offset(0f, 7.dp.toPx()),
                        size = size,
                        cornerRadius = CornerRadius(r, r)
                    )
                }
        )

        // Centro 1.0x + anillo biselado 1.15x procesados por blur GPU + vibrancy
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    this.renderEffect = renderEffect
                    this.clip = true
                    this.shape = shape
                }
                .drawBehind {
                    frameTickProvider()
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@drawBehind
                    val r = cornerPx.coerceAtMost(minOf(w, h) * 0.5f)
                    val tx = backdropRootOffset.x - glassRootOffset.x
                    val ty = backdropRootOffset.y - glassRootOffset.y

                    val inset = bevelPx.coerceAtMost(minOf(w, h) * 0.38f)
                    val (outer, ring) = pathCache.pathsFor(w, h, r, inset)

                    clipPath(outer) {
                        translate(left = tx, top = ty) {
                            drawLayer(backdropLayer)
                        }
                    }
                    clipPath(ring) {
                        scale(scale = 1.15f, pivot = Offset(w * 0.5f, h * 0.5f)) {
                            translate(left = tx, top = ty) {
                                drawLayer(backdropLayer)
                            }
                        }
                    }
                    drawRoundRect(color = tintColor, cornerRadius = CornerRadius(r, r))
                }
        )

        // Micro-dispersión cromática sutil en bordes (fuera del blur para que quede filosa)
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val r = cornerPx.coerceAtMost(minOf(size.width, size.height) * 0.5f)
                    val stroke = 1.1.dp.toPx()
                    drawRoundRect(
                        color = Color(0xFF38BDF8).copy(alpha = 0.22f),
                        topLeft = Offset(-0.7.dp.toPx(), -0.7.dp.toPx()),
                        size = Size(size.width, size.height),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = stroke),
                        blendMode = BlendMode.Plus
                    )
                    drawRoundRect(
                        color = highlightRimColor.copy(alpha = 0.14f),
                        topLeft = Offset(0.7.dp.toPx(), 0.7.dp.toPx()),
                        size = Size(size.width, size.height),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = stroke),
                        blendMode = BlendMode.Plus
                    )
                }
        )
    }
}

@Composable
private fun BoxScope.LiquidGlassFallbackLayer(
    cornerRadius: Dp,
    cornerPx: Float,
    tintColor: Color,
    highlightRimColor: Color,
    shadowAlpha: Float
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawBehind {
                val r = cornerPx.coerceAtMost(minOf(size.width, size.height) * 0.5f)
                drawRoundRect(
                    color = Color.Black.copy(alpha = shadowAlpha),
                    topLeft = Offset(0f, 6.dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(r, r)
                )
            }
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        highlightRimColor.copy(alpha = 0.14f),
                        tintColor.copy(alpha = tintColor.alpha.coerceAtLeast(0.46f)),
                        Color(0xFF06090B).copy(alpha = 0.58f)
                    )
                ),
                shape = shape
            )
    )
}
