package com.marea.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class MareaSound {
    RIPPLE_DROP,
    CLIMATE_SHIFT,
    SHEET_OPEN,
    SHEET_CLOSE,
    EXPENSE_CONFIRM,
    INCOME_CONFIRM,
    ALERT_PULSE
}

/**
 * Motor de audio 100% sintetizado: PCM 16-bit mono generado en
 * Dispatchers.Default, escrito como WAV en cacheDir y cargado en un
 * SoundPool con maxStreams 6 para sonificación de asistencia.
 */
class MareaSoundEngine(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val sampleIds = ConcurrentHashMap<MareaSound, Int>()
    private val loadedIds: MutableSet<Int> = ConcurrentHashMap.newKeySet<Int>()
    private val released = AtomicBoolean(false)

    @Volatile
    var enabled: Boolean = true
        private set

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                loadedIds.add(sampleId)
            }
        }
        scope.launch {
            MareaSound.entries.forEach { sound ->
                runCatching {
                    val file = ensureWav(sound)
                    sampleIds[sound] = soundPool.load(file.absolutePath, PRIORITY_NORMAL)
                }
            }
        }
    }

    fun setEnabled(value: Boolean) {
        enabled = value
    }

    fun playRippleDrop() = play(MareaSound.RIPPLE_DROP, VOLUME_SOFT)

    fun playClimateShift() = play(MareaSound.CLIMATE_SHIFT, VOLUME_SOFT)

    fun playSheetOpen() = play(MareaSound.SHEET_OPEN, VOLUME_SOFT)

    fun playSheetClose() = play(MareaSound.SHEET_CLOSE, VOLUME_SOFT)

    fun playExpenseConfirm() = play(MareaSound.EXPENSE_CONFIRM, VOLUME_STRONG)

    fun playIncomeConfirm() = play(MareaSound.INCOME_CONFIRM, VOLUME_STRONG)

    fun playAlertPulse() = play(MareaSound.ALERT_PULSE, VOLUME_STRONG)

    private fun play(sound: MareaSound, volume: Float) {
        if (released.get() || !enabled) return
        val sampleId = sampleIds[sound] ?: return
        if (!loadedIds.contains(sampleId)) return
        runCatching {
            soundPool.play(
                sampleId,
                volume,
                volume,
                PRIORITY_NORMAL,
                LOOP_NONE,
                PLAYBACK_RATE
            )
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        scope.cancel()
        runCatching { soundPool.release() }
        runCatching { File(appContext.cacheDir, AUDIO_DIR).deleteRecursively() }
    }

    private fun ensureWav(sound: MareaSound): File {
        val directory = File(appContext.cacheDir, AUDIO_DIR).apply { mkdirs() }
        val file = File(directory, sound.name.lowercase() + ".wav")
        if (file.exists() && file.length() > HEADER_BYTES) {
            return file
        }
        writeWav(file, generate(sound))
        return file
    }

    // Sonidos tipo teclado creamy: thock grave, corto, sin zumbido ni campana.
    private fun thock(t: Double, freq: Double, decay: Double, noiseSeed: Int): Double {
        if (t < 0.0) return 0.0
        val body = sin(TWO_PI * freq * t) * exp(-t * decay)
        val sub = sin(TWO_PI * freq * 0.5 * t) * exp(-t * decay * 0.8) * 0.55
        // golpe inicial suave filtrado (ruido determinista de baja frecuencia)
        val n = sin(t * 9137.0 + noiseSeed) * sin(t * 3713.0 + noiseSeed * 2.0)
        val click = n * exp(-t * 260.0) * 0.28
        val attack = (t / 0.003).coerceAtMost(1.0)
        return (body * 0.62 + sub + click) * attack
    }

    private fun generate(sound: MareaSound): ShortArray {
        val seconds = when (sound) {
            MareaSound.RIPPLE_DROP -> 0.22
            MareaSound.CLIMATE_SHIFT -> 0.55
            MareaSound.SHEET_OPEN -> 0.45
            MareaSound.SHEET_CLOSE -> 0.40
            MareaSound.EXPENSE_CONFIRM -> 0.35
            MareaSound.INCOME_CONFIRM -> 0.60
            MareaSound.ALERT_PULSE -> 0.70
        }
        val totalSamples = (SAMPLE_RATE * seconds).toInt()
        val samples = ShortArray(totalSamples)
        for (index in 0 until totalSamples) {
            val t = index.toDouble() / SAMPLE_RATE
            val value: Double = when (sound) {
                MareaSound.RIPPLE_DROP -> thock(t, 240.0, 34.0, 11)
                MareaSound.CLIMATE_SHIFT ->
                    thock(t, 190.0, 26.0, 21) * 0.8 + thock(t - 0.13, 230.0, 26.0, 22) * 0.8 +
                    thock(t - 0.26, 280.0, 24.0, 23) * 0.8
                MareaSound.SHEET_OPEN ->
                    thock(t, 210.0, 30.0, 31) * 0.85 + thock(t - 0.11, 260.0, 28.0, 32) * 0.85 +
                    thock(t - 0.22, 320.0, 26.0, 33) * 0.8
                MareaSound.SHEET_CLOSE ->
                    thock(t, 300.0, 30.0, 41) * 0.85 + thock(t - 0.11, 240.0, 28.0, 42) * 0.85 +
                    thock(t - 0.22, 190.0, 26.0, 43) * 0.8
                MareaSound.EXPENSE_CONFIRM ->
                    thock(t, 170.0, 24.0, 51) + thock(t - 0.12, 150.0, 22.0, 52) * 0.9
                MareaSound.INCOME_CONFIRM ->
                    thock(t, 230.0, 26.0, 61) * 0.85 + thock(t - 0.10, 290.0, 24.0, 62) * 0.85 +
                    thock(t - 0.20, 360.0, 22.0, 63) * 0.85 + thock(t - 0.30, 450.0, 20.0, 64) * 0.8
                MareaSound.ALERT_PULSE ->
                    thock(t, 140.0, 20.0, 71) + thock(t - 0.22, 140.0, 20.0, 72) +
                    thock(t - 0.44, 140.0, 18.0, 73)
            }
            samples[index] = (value.coerceIn(-1.0, 1.0) * 32767.0).toInt().toShort()
        }
        return samples
    }

    private fun envelope(progress: Double, attack: Double, release: Double): Double {
        val fadeIn = if (attack <= 0.0) 1.0 else (progress / attack).coerceAtMost(1.0)
        val fadeOut = if (release <= 0.0) 1.0 else ((1.0 - progress) / release).coerceAtMost(1.0)
        return (fadeIn * fadeOut).coerceIn(0.0, 1.0)
    }

    private fun writeWav(file: File, samples: ShortArray) {
        val dataSize = samples.size * BYTES_PER_SAMPLE
        val buffer = ByteBuffer.allocate(HEADER_BYTES + dataSize)
            .order(ByteOrder.LITTLE_ENDIAN)

        buffer.put("RIFF".toByteArray())
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".toByteArray())
        buffer.put("fmt ".toByteArray())
        buffer.putInt(16)
        buffer.putShort(1.toShort())
        buffer.putShort(1.toShort())
        buffer.putInt(SAMPLE_RATE)
        buffer.putInt(SAMPLE_RATE * BYTES_PER_SAMPLE)
        buffer.putShort(BYTES_PER_SAMPLE.toShort())
        buffer.putShort(16.toShort())
        buffer.put("data".toByteArray())
        buffer.putInt(dataSize)

        for (sample in samples) {
            buffer.putShort(sample)
        }

        FileOutputStream(file).use { output ->
            output.write(buffer.array())
        }
    }

    private companion object {
        const val MAX_STREAMS = 6
        const val PRIORITY_NORMAL = 1
        const val LOOP_NONE = 0
        const val PLAYBACK_RATE = 1f
        const val SAMPLE_RATE = 44100
        const val BYTES_PER_SAMPLE = 2
        const val HEADER_BYTES = 44
        const val AUDIO_DIR = "marea_audio"
        const val VOLUME_SOFT = 0.55f
        const val VOLUME_STRONG = 0.65f
        const val TWO_PI = 2.0 * PI
    }
}
