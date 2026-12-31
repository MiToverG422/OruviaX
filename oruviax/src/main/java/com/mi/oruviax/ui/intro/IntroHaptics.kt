package com.mi.oruviax.ui.intro

import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_TICK
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import com.mi.oruviax.ui.coui.SwitchHaptics
import kotlin.math.roundToInt

/** Short, cancellable movement envelopes and contacts driven by the foreground animation. */
internal class IntroHaptics(private val view: View) {
    private val motor = runCatching {
        view.context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            ?.takeIf { it.hasVibrator() }
    }.getOrNull()

    // Android reports a zero duration for unsupported primitives. Avoid long OEM effects too.
    private val durations = runCatching {
        motor?.getPrimitiveDurations(PRIMITIVE_TICK, PRIMITIVE_CLICK)
    }.getOrNull()
    private val tickMs = durations?.getOrNull(0)?.takeIf { it in 1..22 } ?: 0
    private val clickMs = durations?.getOrNull(1)?.takeIf { it in 1..28 } ?: 0
    private val amplitudeControl = runCatching { motor?.hasAmplitudeControl() == true }.getOrDefault(false)
    private val touch = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
    private val stretchedSteps = Build.BRAND.lowercase() in setOf("oneplus", "oppo", "realme")
    private var nextContact = 0L
    private var activeUntil = 0L

    private fun enabled() = view.isShown && view.hasWindowFocus() && view.isHapticFeedbackEnabled &&
        runCatching { SwitchHaptics.enabled(view.context) }.getOrDefault(false)

    fun play(cue: IntroTiming.Contact, scale: Float, late: Float) {
        if (cue.riseMs == 0) return play(cue.strength, cue.rebound)
        // Keep the final impact on its own frame. Only play the remaining pull
        // when a late frame or a faster animation scale shortens this motion.
        val remaining = ((cue.riseMs - late * 1000f) * scale).toInt().coerceAtMost(400)
        if (!amplitudeControl || remaining < 90 || !enabled()) return
        // On the OnePlus each requested step becomes a ~30 ms motor transient.
        // Sampling every 12 ms there would carry the pull past the collision.
        val step = if (stretchedSteps) 37 else 12
        val count = (remaining - 18) / step
        if (count < 2) return
        val timings = LongArray(count) { if (stretchedSteps) 10L else 12L }
        val floor = if (stretchedSteps) 85 else 0
        val amplitudes = IntArray(count) { i ->
            val u = (i + 1f) / count
            val rise = u * (.56f + .44f * u * u)
            floor + ((255 - floor) * cue.strength * rise).roundToInt()
        }
        emit(remaining) { VibrationEffect.createWaveform(timings, amplitudes, -1) }
    }

    fun play(strength: Float, spring: Float) {
        if (!strength.isFinite() || !spring.isFinite() || strength <= 0f) return
        val now = SystemClock.uptimeMillis()
        if (now < nextContact || !enabled()) return

        val force = strength.coerceAtMost(1f)
        val elasticity = spring.coerceIn(0f, 1f)
        // Request a full-strength initial contact. Keep the existing rebound thresholds
        // and use the cue's weight and elasticity to shape the softer second pulse.
        val reboundWeight = (.08f + .60f * force) * elasticity * (.14f + .40f * elasticity)
        val echoScale = (.24f + .50f * force) * elasticity
        val gap = 9 + (12f * elasticity).roundToInt()
        nextContact = now + 82L

        // Use calibrated hardware transients first. The delay starts AFTER the first pulse.
        val click = clickMs > 0 && (force >= .54f || tickMs == 0)
        val headMs = if (click) clickMs else tickMs
        if (headMs > 0) {
            val echoMs = if (reboundWeight >= .065f && tickMs > 0) gap + tickMs else 0
            val played = emit(headMs + echoMs) {
                val hit = VibrationEffect.startComposition()
                    .addPrimitive(if (click) PRIMITIVE_CLICK else PRIMITIVE_TICK, 1f)
                if (echoMs > 0) hit.addPrimitive(PRIMITIVE_TICK, echoScale, gap)
                hit.compose()
            }
            if (played) return
        }

        // Never send raw pulses to an on/off motor. Those would all play at full strength.
        if (amplitudeControl) {
            // On PYB110 each non-zero step is a separate 30 ms vendor effect, with
            // a floor at 800/2400. Do not encode an attack/release as extra steps.
            val peak = 255
            val floor = if (stretchedSteps) 85 else 0
            val tail = floor + ((peak - floor) * echoScale).roundToInt()
            val echo = if (stretchedSteps) {
                elasticity >= .5f && force >= .45f
            } else {
                (reboundWeight * 210).roundToInt() >= 14
            }
            val times = if (echo) longArrayOf(10, gap.toLong(), 6) else longArrayOf(10)
            val levels = if (echo) intArrayOf(peak, 0, tail) else intArrayOf(peak)
            val bound = if (stretchedSteps) (if (echo) 98 else 46) else times.sum().toInt()
            if (emit(bound) { VibrationEffect.createWaveform(times, levels, -1) }) return
        }

        val feedback = when {
            force < .28f -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            force < .60f -> HapticFeedbackConstants.CLOCK_TICK
            else -> HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(feedback)
    }

    private inline fun emit(durationMs: Int, effect: () -> VibrationEffect): Boolean {
        val vibrator = motor ?: return false
        return try {
            // USAGE_TOUCH applies system haptic intensity and user policy without bypass flags.
            vibrator.vibrate(effect(), touch)
            activeUntil = SystemClock.uptimeMillis() + durationMs
            true
        } catch (_: RuntimeException) {
            // Some vendor implementations reject compositions they advertise as supported.
            false
        }
    }

    fun stop() {
        if (SystemClock.uptimeMillis() < activeUntil) {
            try {
                motor?.cancel()
            } catch (_: RuntimeException) {
                // The service can disappear while stopping a transient effect.
            }
        }
        activeUntil = 0L
        nextContact = 0L
    }
}
