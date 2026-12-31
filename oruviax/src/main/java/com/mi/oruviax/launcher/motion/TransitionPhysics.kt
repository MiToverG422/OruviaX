package com.mi.oruviax.launcher.motion

import kotlin.math.*

internal enum class Trip {
    Launch, Close, Swipe;

    companion object {
        fun of(value: Any?) = when ((value as? Enum<*>)?.name) {
            "LAUNCH_FROM_HOME", "PRE_START3_LAUNCH", "SWIPE_BREAK_LAUNCH" -> Launch
            "REMOTE_CLOSE_TO_HOME", "PREDICTIVE_BACK_TO_HOME" -> Close
            "SWIPE_TO_HOME", "SWIPE_TO_CLIENT_HOME" -> Swipe
            else -> null
        }
    }
}

internal enum class TargetSize {
    Icon, SmallWidget, LargeWidget;

    val shrink: Double get() = when (this) {
        Icon -> 0.4
        SmallWidget -> 1.0 / 1.75
        LargeWidget -> 0.8
    }

    companion object {
        fun of(widthRatio: Double, heightRatio: Double, widget: Boolean): TargetSize {
            if (!widget && max(widthRatio, heightRatio) <= 0.25) return Icon
            val small = max(widthRatio, heightRatio) < 0.5 && abs(widthRatio - heightRatio) < 0.08
            return if (small) SmallWidget else LargeWidget
        }
    }
}

internal class Spring(val seconds: Double, val damping: Double) {
    val omega = 2 * PI / seconds
    val stiffness = (omega * omega).toFloat()
}

internal class Timing(
    settings: MotionSettings,
    val trip: Trip,
    row: Double,
    allowBounce: Boolean,
    val targetSize: TargetSize = TargetSize.Icon,
    val widget: Boolean = targetSize != TargetSize.Icon,
) {
    val opening = trip == Trip.Launch
    val time = settings[MotionAmount.Time] / 100.0
    private val factor = time * 100.0 / settings[if (opening) MotionAmount.Open else MotionAmount.Close]
    private val bounceActive = allowBounce && settings[MotionSwitch.Bounce] && !opening
    private val rawStrength = if (bounceActive) settings[MotionAmount.Bounce] / 100.0 else 0.0
    private val strength = when (trip) {
        Trip.Swipe -> rawStrength
        Trip.Close -> rawStrength * 0.45
        Trip.Launch -> 0.0
    }
    private val p = row.coerceIn(0.0, 1.0)
    private val zoom = 0.8 * factor * (0.7 + 0.3 * strength)

    val body: Spring = when {
        opening -> Spring(0.24 * factor, 1.0)
        trip == Trip.Swipe && targetSize == TargetSize.SmallWidget ->
            Spring((0.425 - 0.05 * p) * 0.75 * factor, 1.0 + 0.1 * strength)
        trip == Trip.Swipe && targetSize == TargetSize.LargeWidget ->
            Spring(0.36 * factor, 1.0 - 0.04 * strength)
        else -> Spring(0.336 * factor, 1.0)
    }

    val position: Spring = when {
        opening -> body
        trip == Trip.Swipe && targetSize == TargetSize.SmallWidget ->
            Spring((0.45 + 0.10 * p) * 0.75 * factor * (0.7 + 0.3 * strength), 1.0 - (0.20 - 0.06 * p) * strength)
        trip == Trip.Swipe && targetSize == TargetSize.LargeWidget ->
            Spring(0.45 * zoom, 1.0 - 0.12 * strength)
        strength > 0.0 ->
            Spring((0.45 + 0.10 * p) * zoom, 1.0 - (0.20 - 0.06 * p) * strength)
        else -> body
    }

    val size: Spring = when {
        opening -> body
        trip == Trip.Swipe && targetSize == TargetSize.SmallWidget ->
            Spring(0.55 * 0.75 * factor * (0.7 + 0.3 * strength), 1.0 - 0.16 * strength)
        trip == Trip.Swipe && targetSize == TargetSize.LargeWidget ->
            Spring(0.54 * zoom, 1.0 - 0.04 * strength)
        strength > 0.0 ->
            Spring(0.55 * zoom, 1.0 - 0.16 * strength)
        else -> body
    }

    /** Warp mesh follows the active gesture spring so bending and settling bounce together. */
    val warpSpring: Spring = when {
        opening -> body
        strength > 0.0 -> Spring(
            (position.seconds + size.seconds) * 0.5,
            ((position.damping + size.damping) * 0.5).coerceIn(0.76, 1.0)
        )
        else -> body
    }

    val bend = if (settings[MotionSwitch.Bend] && settings[if (opening) MotionSwitch.Open else MotionSwitch.Close])
        settings[MotionAmount.Bend] * 0.01 else 0.0
    val corners = settings[MotionSwitch.Corners] && !widget

    fun cornerWeight(seconds: Double, minimized: Double): Float {
        if (!corners) return 0f
        val hold = (if (opening) 0.060 else 0.120) * time
        val release = (seconds - hold).coerceAtLeast(0.0)
        val spring = if (opening) body else warpSpring
        val phase = release * spring.omega
        val tail = if (opening) smooth(minimized / 0.08) else smooth((1.0 - minimized) / 0.14)
        return ((1.0 + phase) * exp(-phase) * tail).toFloat().coerceIn(0f, 1f)
    }

    /** Steep cubic fade curve for closing window content so the icon stays solid underneath. */
    fun closingSnapshotAlpha(minimized: Double): Float {
        val x = ((1.0 - minimized - 0.25) / 0.35).coerceIn(0.0, 1.0)
        if (x <= 0.0 || x >= 1.0) return x.toFloat()
        var lo = 0.0
        var hi = 1.0
        var t = x
        repeat(20) {
            t = (lo + hi) * 0.5
            val u = 1.0 - t
            val bx = 0.75 * u * u * t + 0.75 * u * t * t + t * t * t
            if (bx < x) lo = t else hi = t
        }
        val u = 1.0 - t
        val y = 0.3 * u * u * t + 3.0 * u * t * t + t * t * t
        return (10.0 * y).coerceIn(0.0, 1.0).toFloat()
    }
}

internal fun smooth(value: Double): Double {
    val x = value.coerceIn(0.0, 1.0)
    return x * x * (3 - 2 * x)
}

/** Exact damped oscillator with a moving destination. Evaluating a candidate time never
 * changes the initial conditions. This lets the window clock pause or reverse in mid-gesture. */
private class Axis {
    var x = 0.0
    var velocity = 0.0
    private var nextSpeed = 0.0

    fun predict(to: Double, rate: Double, damping: Double, seconds: Double): Double {
        val delta = x - to
        val fall = rate * damping
        val envelope = exp(-fall * seconds)
        val frequency = rate * sqrt(abs(1 - damping * damping))
        val angle = frequency * seconds
        val c: Double
        val s: Double
        when {
            frequency < 1e-6 -> { c = 1.0; s = seconds }
            damping < 1 -> { c = cos(angle); s = sin(angle) / frequency }
            else -> { c = cosh(angle); s = sinh(angle) / frequency }
        }
        nextSpeed = envelope * (velocity * c - (fall * velocity + rate * rate * delta) * s)
        return to + envelope * (delta * c + (velocity + fall * delta) * s)
    }

    fun tick(to: Double, rate: Double, damping: Double, dt: Double) {
        x = predict(to, rate, damping, dt)
        velocity = nextSpeed
    }

    fun elapsed(to: Double, actual: Double, spring: Spring, interval: Double, first: Boolean): Double {
        val direction = if (to == 1.0) 1 else -1
        if (abs(to - actual) < 0.001 || direction * velocity < -0.001) return interval
        val ahead = direction * (actual - x)
        if (ahead <= 0) return if (ahead > -0.02) 0.0 else interval
        var low = 0.0
        var high = if (first) 12.0 / spring.omega else max(0.1, interval * 4)
        if ((predict(to, spring.omega, spring.damping, high) - actual) * direction < 0) return interval
        var dt = interval.coerceIn(low, high)
        repeat(14) {
            val error = predict(to, spring.omega, spring.damping, dt) - actual
            if (abs(error) < 1e-6) return dt
            if (error * direction < 0) low = dt else high = dt
            val next = dt - error / nextSpeed
            dt = if (next > low && next < high) next else (low + high) * 0.5
        }
        return dt
    }
}

internal data class Anchor(val x: Float, val y: Float, val width: Float, val height: Float)

internal data class Warp(
    val topWidth: Float,
    val middleWidth: Float,
    val bottomWidth: Float,
    val topX: Float,
    val middleX: Float,
    val bottomX: Float,
    val topY: Float,
    val middleY: Float,
    val bottomY: Float,
)

/** Three-row spring model producing top, middle, and bottom cross-sections in normalized crop space. */
internal class WindowMotion {
    private val extent = Axis()
    private val north = Axis()
    private val middle = Axis()
    private val south = Axis()
    private var last = 0L
    private var leg: Trip? = null
    private var highWater = 0.0
    private var destination = 0.0
    private var output: Warp? = null

    fun sample(
        timing: Timing,
        measured: Double,
        now: Long,
        x: Double,
        y: Double,
        width: Double,
        height: Double,
    ): Warp? {
        if (timing.bend <= 0) return null
        if (now <= last && leg == timing.trip) return output
        val first = leg == null
        val dt = if (first) 1.0 / 120.0 else ((now - last) * 1e-9).coerceIn(0.0, 0.05)
        last = now
        val spring = timing.warpSpring
        val row = y.coerceIn(-1.0, 1.0) * if (y < 0) 0.75 else 1.0
        val shrink = timing.targetSize.shrink
        val centralWeight = if (row >= 0) 1.0 - sqrt(2.0) else sqrt(2.0) - 1.0

        if (leg != timing.trip) {
            destination = if (timing.opening) 0.0 else 1.0
            highWater = measured
            leg = timing.trip
            if (first) {
                val origin = if (abs(measured - destination) < 0.001) destination else 1.0 - destination
                extent.x = origin; extent.velocity = 0.0
                north.x = origin; north.velocity = 0.0
                middle.x = origin; middle.velocity = 0.0
                south.x = origin; south.velocity = 0.0
                // When a swipe-to-home release starts mid-screen, pre-seed the axes smoothly
                // instead of snapping instantaneously with zero momentum on the first frame.
                if (timing.trip == Trip.Swipe && measured in 0.05..0.92) {
                    val seedTarget = measured * 0.75
                    val seedBias = (if (shrink == 0.8) 0.25 else 0.5) * row
                    val seedElapsed = extent.elapsed(destination, seedTarget, spring, dt, true)
                    extent.tick(destination, spring.omega, spring.damping, seedElapsed)
                    north.tick(destination, spring.omega / (1.0 + seedBias), spring.damping, seedElapsed)
                    middle.tick(destination, spring.omega / (1.0 + seedBias * centralWeight), spring.damping, seedElapsed)
                    south.tick(destination, spring.omega / (1.0 - seedBias), spring.damping, seedElapsed)
                }
            }
        } else {
            val sign = if (destination == 1.0) 1 else -1
            if (sign * (measured - highWater) > 0) highWater = measured
            if (sign * (measured - highWater) < -0.018 && measured in 0.025..0.975) {
                highWater = measured
                destination = 1.0 - destination
            }
        }

        val elapsed = extent.elapsed(destination, measured, spring, dt, first && timing.trip != Trip.Swipe)
        val bias = (if (shrink == 0.8) 0.25 else 0.5) * row * (2.0 * destination - 1.0)
        extent.tick(destination, spring.omega, spring.damping, elapsed)
        north.tick(destination, spring.omega / (1.0 + bias), spring.damping, elapsed)
        middle.tick(destination, spring.omega / (1.0 + bias * centralWeight), spring.damping, elapsed)
        south.tick(destination, spring.omega / (1.0 - bias), spring.damping, elapsed)

        val b = extent.x.coerceIn(0.0, 1.0)
        val ratio = (width / shrink).coerceIn(0.05, 4.0)
        val stretch = (1.0 - b + b * ratio) / (1.0 - b + b * ratio * shrink)
        val gain = timing.bend * smooth(measured / 0.025) * smooth((1.0 - measured) / 0.02)
        val axis = (1.0 - shrink) * (x.coerceIn(0.0, 1.0) - 0.5)
        val offset = middle.x - (stretch - 1.0) * shrink / (1.0 - shrink)

        fun span(edge: Double) = (1.0 + gain * (stretch * (1.0 - (1.0 - shrink) * edge) - 1.0)).coerceIn(0.15, 2.5)
        fun center(edge: Double) = 0.5 + axis * gain * (offset + stretch * (edge - middle.x))

        val topW = span(north.x)
        val midW = span(middle.x)
        val botW = span(south.x)
        val topX = center(north.x)
        val midX = center(middle.x)
        val botX = center(south.x)
        val topY = 0.5 - 0.5 * topW
        val midY = 0.5
        val botY = 0.5 + 0.5 * botW

        val inactive = !topX.isFinite() || !midX.isFinite() || !botX.isFinite() ||
            !topW.isFinite() || !midW.isFinite() || !botW.isFinite() ||
            maxOf(
                abs(topW - 1.0), abs(midW - 1.0), abs(botW - 1.0),
                abs(topX - 0.5), abs(midX - 0.5), abs(botX - 0.5),
            ) < 0.0004
        output = if (inactive) null else Warp(
            topWidth = topW.toFloat(),
            middleWidth = midW.toFloat(),
            bottomWidth = botW.toFloat(),
            topX = topX.toFloat(),
            middleX = midX.toFloat(),
            bottomX = botX.toFloat(),
            topY = topY.toFloat(),
            middleY = midY.toFloat(),
            bottomY = botY.toFloat(),
        )
        return output
    }
}
