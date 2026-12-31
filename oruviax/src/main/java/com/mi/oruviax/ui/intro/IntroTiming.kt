package com.mi.oruviax.ui.intro

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Seconds on the visible, foreground-only clock. The two hand sweeps have distinct rests. */
internal object IntroTiming {
    const val LiquidRate = 1.2f
    const val DropRate = 1.125f
    const val Burst = 5.92f
    const val Quiet = 7.32f
    const val Greeting = Quiet + .75f
    // Anchor the rest of the film to the first visible greeting frame.
    const val Dial = Greeting + 4.52f
    const val Rewind = Dial + 2.70f
    const val OldGone = Dial + 5.10f
    const val Write = Dial + 6.05f
    const val NewSet = Dial + 8.42f
    const val Fresh = Dial + 9.43f
    const val Collect = Dial + 12.35f
    const val Clock = Dial + 13.80f
    const val Plate = 8.02f
    const val Finish = Clock + 9f * 1.26f
    const val RingStroke = 1.25f
    const val DotPeriod = 8 * RingStroke

    // Each end advances half a turn per stroke. The tail pursues the head
    // after a delay, with matching velocity on both sides of the wrap.
    fun ringTurns(idle: Float, head: Boolean): Float {
        val strokes = idle / RingStroke
        val index = strokes.toInt()
        val phase = strokes - index
        val drift = .16f + .5f * index + .14f * phase
        return drift + if (head) .075f + .36f * ease(0f, .60f, phase)
            else .36f * ease(.40f, 1f, phase)
    }

    fun clockTime(t: Float) = ((t - Clock) / 1.26f).coerceIn(0f, 9f)

    fun ease(a: Float, b: Float, t: Float): Float {
        val u = ((t - a) / (b - a)).coerceIn(0f, 1f)
        return u * u * u * (10f + u * (6f * u - 15f))
    }

    /** Unit response of a damped spring. Input in seconds, natural frequency in rad/s. */
    fun spring(t: Float, frequency: Float, damping: Float): Float {
        if (t <= 0f) return 0f
        val ratio = sqrt(1f - damping * damping)
        val phase = frequency * t * ratio
        return 1f - exp(-damping * frequency * t) * (cos(phase) + damping / ratio * sin(phase))
    }

    fun sweep(t: Float): Float = ease(Rewind, OldGone, t) + ease(Write, NewSet, t)

    data class Contact(val time: Float, val strength: Float, val rebound: Float, val riseMs: Int = 0)

    // The hand contacts each quadrant at the actual eased crossing, not on a metronome.
    private fun crossing(fraction: Float): Float {
        var lo = 0f
        var hi = 1f
        repeat(16) {
            val mid = (lo + hi) * .5f
            if (ease(0f, 1f, mid) < fraction) lo = mid else hi = mid
        }
        return (hi + lo) * .5f
    }

    val contacts = buildList {
        fun hit(time: Float, force: Float, tail: Float = 0f) = add(Contact(time, force, tail))
        // Follow IntroLiquid's local field clock. Pulls build up to a contact,
        // with separate peaks as the orbit tightens and opens again.
        fun drop(at: Float, strength: Float, spring: Float, rise: Int = 0) {
            val peak = at * LiquidRate / DropRate
            if (rise > 0) add(Contact(peak - rise / 1000f, strength, 0f, rise))
            hit(peak, strength, spring)
        }
        drop(.39f, .35f, .30f)
        drop(1.13f, .77f, .58f, 300) // neck separates
        drop(1.53f, .43f, .22f)
        drop(2.13f, .53f, .32f, 212)
        drop(2.46f, .40f, .18f)
        drop(2.79f, .56f, .36f, 176) // first contact
        drop(3.09f, .84f, .76f)
        drop(3.67f, .75f, .54f, 300) // four droplets
        drop(4.12f, .42f, .27f)
        drop(4.48f, .37f, .19f, 165)
        drop(4.69f, .33f, .24f)
        drop(4.99f, .64f, .52f)
        hit(5.60f, .70f, .60f)
        add(Contact(Burst - .145f, .83f, 0f, 145))
        hit(Burst, 1f, .92f)
        hit(Greeting + .91f, .34f, .28f)
        hit(Dial + .93f, .48f, .39f)
        for (i in 0..1) {
            val start = if (i == 0) Rewind else Write
            val end = if (i == 0) OldGone else NewSet
            hit(start + .09f, .24f)
            for (q in 1..3) hit(start + (end - start) * crossing(q * .25f), if (q == 2) .24f else .16f)
            hit(end - .04f, if (i == 0) .42f else .57f, if (i == 0) .30f else .53f)
        }
        hit(Fresh + .82f, .33f, .29f)
        hit(Collect + 1.24f, .38f, .49f)
        fun clock(at: Float, force: Float, tail: Float = 0f) = hit(Clock + at * 1.26f, force, tail)
        clock(.49f, .20f)
        clock(.94f, .25f)
        clock(1.39f, .30f, .14f)
        clock(2.37f, .48f, .36f)
        clock(3.45f, .26f, .28f)
        clock(4.31f, .22f)
        clock(5.16f, .33f, .17f)
        clock(5.85f, .76f, .78f)
        clock(6.104f, .14f)
        clock(7.51f, .38f, .55f)
        clock(8.13f, .32f, .34f)
        clock(8.88f, .22f, .18f)
    }

    fun contactBetween(previous: Float, now: Float): Contact? {
        if (now <= previous) return null
        // Derive each tactile peak from the same foreground time as the visible
        // ring. No repeating motor effect, background timer or catch-up queue.
        if (now >= Finish) {
            val first = Finish + .5f * RingStroke
            if (now < first) return null
            val stroke = ((now - first) / RingStroke).toInt()
            val time = first + stroke * RingStroke
            if (previous >= time || now - time >= .105f) return null
            return Contact(time, 1f, if (stroke % 2 == 0) .66f else .32f)
        }
        val last = contacts.lastOrNull { it.time <= now } ?: return null
        return last.takeIf { it.time > previous && now - it.time < .105f }
    }
}
