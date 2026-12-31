package com.marea.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Háptica discreta: VibrationEffect.createPredefined en API 29+ y
 * createOneShot como fallback en API 28. Nunca lanza: todo va en runCatching.
 */
class MareaHaptics(context: Context) {

    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    fun softTick() = perform(VibrationEffect.EFFECT_TICK, FALLBACK_SOFT_MS)

    fun confirmTick() = perform(VibrationEffect.EFFECT_CLICK, FALLBACK_CONFIRM_MS)

    fun alertPulse() = perform(VibrationEffect.EFFECT_HEAVY_CLICK, FALLBACK_ALERT_MS)

    private fun perform(effectId: Int, fallbackMillis: Long) {
        val target = vibrator ?: return
        if (!target.hasVibrator()) return
        runCatching {
            val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                VibrationEffect.createPredefined(effectId)
            } else {
                VibrationEffect.createOneShot(fallbackMillis, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            target.vibrate(effect)
        }
    }

    fun release() {
        runCatching { vibrator?.cancel() }
    }

    private companion object {
        const val FALLBACK_SOFT_MS = 14L
        const val FALLBACK_CONFIRM_MS = 24L
        const val FALLBACK_ALERT_MS = 40L
    }
}
