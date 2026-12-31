package com.marea.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

enum class ClimateMode(val label: String) {
    AUTO("Auto"),
    SALVIA("Salvia"),
    COBRE("Cobre"),
    OBSIDIANA("Obsidiana")
}

enum class MoodState(val label: String) {
    SERENO("Sereno"),
    CAUTELA("Cautela"),
    TENSO("Tenso")
}

@Immutable
data class MareaPalette(
    val base: Color,
    val primary: Color,
    val secondary: Color,
    val accent: Color,
    val sheetSurface: Color,
    val textPrimary: Color = Color(0xFFF3F6F8),
    val textSecondary: Color = Color(0xFFA7B3B8),
    val textMuted: Color = Color(0xFF6F7E84),
    val speed: Float,
    val tension: Float
)

object MareaPalettes {
    val Salvia = MareaPalette(
        base = Color(0xFF061110),
        primary = Color(0xFF13685B),
        secondary = Color(0xFF2FA88E),
        accent = Color(0xFF99EAD6),
        sheetSurface = Color(0xFF0A1413),
        speed = 0.58f,
        tension = 0.08f
    )

    val Cobre = MareaPalette(
        base = Color(0xFF120B08),
        primary = Color(0xFF8C4520),
        secondary = Color(0xFFD98245),
        accent = Color(0xFFF7CFA8),
        sheetSurface = Color(0xFF150E0B),
        speed = 0.72f,
        tension = 0.30f
    )

    val Obsidiana = MareaPalette(
        base = Color(0xFF090B10),
        primary = Color(0xFF273142),
        secondary = Color(0xFF6E7F9B),
        accent = Color(0xFFDDE6F5),
        sheetSurface = Color(0xFF0D1016),
        speed = 0.42f,
        tension = 0.14f
    )

    val Tenso = MareaPalette(
        base = Color(0xFF140609),
        primary = Color(0xFF8B1E30),
        secondary = Color(0xFFE0485A),
        accent = Color(0xFFFFB0B9),
        sheetSurface = Color(0xFF170A0D),
        speed = 1.28f,
        tension = 0.92f
    )

    val IncomeAccent = Color(0xFF5EEAD4)
    val ExpenseAccent = Color(0xFFFB7185)

    fun resolve(mode: ClimateMode, mood: MoodState, alertPreview: Boolean): MareaPalette {
        if (alertPreview) return Tenso
        return when (mode) {
            ClimateMode.SALVIA -> Salvia
            ClimateMode.COBRE -> Cobre
            ClimateMode.OBSIDIANA -> Obsidiana
            ClimateMode.AUTO -> when (mood) {
                MoodState.SERENO -> Salvia
                MoodState.CAUTELA -> Cobre
                MoodState.TENSO -> Tenso
            }
        }
    }

    fun swatchFor(mode: ClimateMode): Color = when (mode) {
        ClimateMode.AUTO -> Color(0xFF5EC4B0)
        ClimateMode.SALVIA -> Salvia.secondary
        ClimateMode.COBRE -> Cobre.secondary
        ClimateMode.OBSIDIANA -> Obsidiana.accent
    }
}

private val mxnFormatter = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
private val mxnWholeFormatter = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))

fun formatMxn(
    amount: Double,
    showPlusSign: Boolean = false,
    omitDecimalsIfWhole: Boolean = false
): String {
    val clean = if (abs(amount) < 0.005) 0.0 else amount
    val sign = when {
        clean < 0.0 -> "-"
        clean > 0.0 && showPlusSign -> "+"
        else -> ""
    }
    val absVal = abs(clean)
    val isWhole = abs(absVal - absVal.toLong()) < 0.005
    val number = if (omitDecimalsIfWhole && isWhole) {
        mxnWholeFormatter.format(absVal)
    } else {
        mxnFormatter.format(absVal)
    }
    return "$sign\$$number"
}
