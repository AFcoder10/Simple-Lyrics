package com.lyrq.player.core

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Hardware-aware haptic engine supporting both modern LRA primitive motors
 * (120Hz flagships) and pure on/off ERM motors (e.g. SM-M315F).
 */
object HapticsHelper {
    private var cachedVibrator: Vibrator? = null
    private var hasAmplitude = false
    private var hasTickPrimitive = false
    private var hasClickPrimitive = false

    private val mediaAudioAttrs: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    private val mediaVibrationAttrs: Any? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_MEDIA)
                .build()
        } else {
            null
        }
    }

    private fun vibrator(context: Context): Vibrator? {
        cachedVibrator?.let { return it }
        val mgr = context.applicationContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        val vib = mgr?.defaultVibrator ?: return null
        if (!vib.hasVibrator()) return null
        cachedVibrator = vib
        hasAmplitude = vib.hasAmplitudeControl()
        hasTickPrimitive = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
        hasClickPrimitive = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
        return vib
    }

    fun wordTick(
        context: Context,
        intensity: Float,
        isBackground: Boolean,
        isHeld: Boolean,
    ): Boolean {
        val vib = vibrator(context) ?: return false
        val level = intensity.coerceIn(0.1f, 1f) * if (isBackground) 0.55f else 1f
        val effect = when {
            hasTickPrimitive -> {
                val prim = if (isHeld && hasClickPrimitive) {
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                } else {
                    VibrationEffect.Composition.PRIMITIVE_TICK
                }
                val scale = (level * if (isHeld) 0.90f else 0.72f).coerceIn(0.20f, 1f)
                VibrationEffect.startComposition().addPrimitive(prim, scale).compose()
            }
            hasAmplitude -> {
                val ms = if (isHeld) 30L else 22L
                val amp = (level * if (isHeld) 235f else 200f).toInt().coerceIn(75, 255)
                VibrationEffect.createOneShot(ms, amp)
            }
            else -> {
                // ERM motors with zero amplitude control drop short pulses (<25ms) during spin-up.
                val ms = when {
                    isHeld -> (42f + intensity.coerceIn(0.1f, 1f) * 22f).toLong()
                    isBackground -> (26f + intensity.coerceIn(0.1f, 1f) * 14f).toLong()
                    else -> (32f + intensity.coerceIn(0.1f, 1f) * 20f).toLong()
                }
                VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
            }
        }
        return dispatch(vib, effect)
    }

    fun lineTick(context: Context, intensity: Float): Boolean {
        val vib = vibrator(context) ?: return false
        val level = intensity.coerceIn(0.1f, 1f)
        val effect = when {
            hasClickPrimitive -> VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, level.coerceIn(0.25f, 1f))
                .compose()
            hasTickPrimitive -> VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, (level * 0.95f).coerceIn(0.25f, 1f))
                .compose()
            hasAmplitude -> {
                val amp = (level * 255f).toInt().coerceIn(110, 255)
                VibrationEffect.createOneShot(28L, amp)
            }
            else -> {
                val ms = (44f + level * 24f).toLong()
                VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
            }
        }
        return dispatch(vib, effect)
    }

    fun previewTick(context: Context, intensity: Float) {
        lineTick(context, intensity)
    }

    private fun dispatch(vib: Vibrator, effect: VibrationEffect): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vib.vibrate(effect, mediaVibrationAttrs as VibrationAttributes)
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(effect, mediaAudioAttrs)
        }
        true
    }.getOrDefault(false)
}
