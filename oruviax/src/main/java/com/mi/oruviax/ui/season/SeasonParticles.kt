package com.mi.oruviax.ui.season

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Positions are in dp. A shared breeze moves the field while each particle keeps its own phase. */
internal class SeasonParticles(val season: SolarSeason, private val random: Random = Random.Default) {
    class Particle(random: Random, season: SolarSeason) {
        val depth = random.nextFloat()
        val tint = random.nextInt(3)
        val radius = when (season) {
            SolarSeason.Spring -> 2.5f + depth * 2.4f
            SolarSeason.Summer -> 5f + depth * 5f
            else -> 3.8f + depth * 3f
        }
        val rate = .72f + random.nextFloat() * .64f
        var x = random.nextFloat()
        var y = random.nextFloat()
        var phase = random.nextFloat() * TAU
        var angle = random.nextFloat() * 360f
        var opacity = 1f
        var facing = 1f
        var pulse = 0f
    }

    var particles = Array(DEFAULT_LIMIT) { Particle(random, season) }
        private set
    var count = 0
        private set
    private var width = 0f
    private var height = 0f
    private var time = 0f
    private var amount = EffectAmount.Default

    fun resize(w: Float, h: Float, amount: EffectAmount = this.amount) {
        if (w <= 0f || h <= 0f || (w == width && h == height && amount == this.amount)) return
        val area = when (season) {
            SolarSeason.Spring -> 22_000f
            SolarSeason.Summer -> 24_000f
            else -> 32_000f
        }
        val normal = (w * h / area).roundToInt().coerceIn(4, DEFAULT_LIMIT)
        count = (normal * amount.density).roundToInt()
        if (w != width || h != height) {
            val scaleX = if (width == 0f) w else w / width
            val scaleY = if (height == 0f) h else h / height
            for (p in particles) {
                p.x *= scaleX
                p.y *= scaleY
            }
        }
        // Only a large or dense field needs the extra slots. Keep the existing trajectories.
        if (count > particles.size) {
            val previous = particles
            particles = Array((DEFAULT_LIMIT * EffectAmount.Heavy.density).roundToInt()) { i ->
                previous.getOrNull(i) ?: Particle(random, season).apply { x *= w; y *= h }
            }
        }
        this.amount = amount
        width = w
        height = h
        step(0f) // Initialize the same pose and edge fades even when system animations are off.
    }

    fun step(dt: Float) {
        time += dt
        val breeze = 9f * sin(.52f * time) + 4f * sin(1.14f * time)
        for (i in 0 until count) {
            val p = particles[i]
            p.phase += dt * p.rate
            if (season == SolarSeason.Summer) {
                p.x += dt * (11f * cos(p.phase) + 6f * sin(p.phase * .37f))
                p.y += dt * (9f * sin(.89f * p.phase) - 4f - 3f * p.depth)
                val light = .5f + .5f * sin(1.85f * p.phase + .5f * sin(p.phase))
                p.pulse = light * light
            } else {
                val sway = sin(1.8f * p.phase)
                p.facing = cos(p.phase * 2.3f)
                p.x += dt * (breeze + 20f * sway + 6f * p.depth)
                // Edge-on leaves descend faster, then slow down as they turn broadside.
                p.y += dt * (25f + 17f * p.depth + 12f * (1f - abs(p.facing)))
                p.angle += dt * (48f * sway + 17f * p.rate)
            }
            p.x = wrap(p.x, width)
            p.y = wrap(p.y, height)
            // Fade near the window boundary so a drifting particle never pops on at the other edge.
            val distance = minOf(minOf(p.x, width - p.x), minOf(p.y, height - p.y))
            p.opacity = (distance / 18f).coerceIn(0f, 1f)
        }
    }

    private fun wrap(value: Float, span: Float): Float = when {
        value < 0f -> value % span + span
        value >= span -> value % span
        else -> value
    }

    private companion object {
        const val TAU = 6.2831855f
        const val DEFAULT_LIMIT = 26
    }
}
