package com.watchreader.device

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log

internal object OppoCrownHapticPattern {
    const val EFFECT_TYPE = 302
    const val STRENGTH = 2
    const val LOOP = false
}

internal class LinearmotorHapticOutput(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private val linearmotorTick = resolveLinearmotorTick(appContext)
    private val fallbackVibrator = appContext.getSystemService(Vibrator::class.java)
    private val thread = HandlerThread("common_widgets_vibrate").apply { start() }
    private val handler = Handler(thread.looper)
    private val pendingTick = ReplacePendingHaptic(handler, ::performTick)
    private var linearmotorAvailable = linearmotorTick != null

    fun playTick() {
        pendingTick.request()
    }

    private fun performTick() {
        if (linearmotorAvailable) {
            try {
                linearmotorTick?.invoke()
                return
            } catch (error: Exception) {
                linearmotorAvailable = false
                Log.w(TAG, "ColorOS linearmotor tick failed; falling back to Vibrator", error)
            }
        }
        playFallbackTick()
    }

    private fun playFallbackTick() {
        val vibrator = fallbackVibrator ?: return
        if (!vibrator.hasVibrator()) return
        try {
            vibrator.vibrate(VibrationEffect.createOneShot(7L, 55))
        } catch (error: SecurityException) {
            Log.w(TAG, "Android vibrator fallback is not permitted", error)
        }
    }

    override fun close() {
        pendingTick.cancel()
        thread.quitSafely()
    }

    private companion object {
        const val TAG = "WatchReaderHaptics"
        const val WAVEFORM_EFFECT = "android.os.linearmotorvibrator.WaveformEffect"
        const val WAVEFORM_BUILDER = "android.os.linearmotorvibrator.WaveformEffect\$Builder"

        fun resolveLinearmotorTick(context: Context): (() -> Unit)? {
            return try {
                val service = context.getSystemService("linearmotor") ?: return null
                val loader = service.javaClass.classLoader ?: context.classLoader
                val effectClass = Class.forName(WAVEFORM_EFFECT, true, loader)
                val builderClass = Class.forName(WAVEFORM_BUILDER, true, loader)
                val builder = builderClass.getConstructor().newInstance()
                builderClass.getMethod("setEffectType", Int::class.javaPrimitiveType)
                    .invoke(builder, OppoCrownHapticPattern.EFFECT_TYPE)
                builderClass.getMethod("setEffectStrength", Int::class.javaPrimitiveType)
                    .invoke(builder, OppoCrownHapticPattern.STRENGTH)
                builderClass.getMethod("setEffectLoop", Boolean::class.javaPrimitiveType)
                    .invoke(builder, OppoCrownHapticPattern.LOOP)
                val effect = builderClass.getMethod("build").invoke(builder)
                val vibrate = service.javaClass.getMethod("vibrate", effectClass)
                val tick: () -> Unit = { vibrate.invoke(service, effect) }
                tick
            } catch (error: Exception) {
                Log.w(TAG, "ColorOS linearmotor API unavailable; using Vibrator", error)
                null
            } catch (error: LinkageError) {
                Log.w(TAG, "ColorOS linearmotor API unavailable; using Vibrator", error)
                null
            }
        }
    }
}
