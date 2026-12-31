package com.mi.oruviax.ui.winter

import com.mi.oruviax.ui.season.EffectAmount
import kotlin.math.*
import kotlin.random.Random

/** All distances are in dp and times in seconds. Reuse the same particles on every page. */
internal class Snowfall(private val random: Random = Random.Default) {
    class Flake {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var speed = 0f
        var size = 0f
        var phase = 0f
        var spin = 0f
        var kind = 0
    }

    var flakes = Array(72) { Flake() }
        private set
    var amount = EffectAmount.Default
        set(value) {
            if (value == field) return
            field = value
            updateCount()
        }
    var count = 0
        private set
    var width = 0f
        private set
    var height = 0f
        private set
    private var time = 0f

    fun resize(w: Float, h: Float) {
        if (w <= 0 || h <= 0 || (w == width && h == height)) return
        for (i in 0 until count) {
            flakes[i].x *= w / width
            flakes[i].y *= h / height
        }
        width = w
        height = h
        updateCount()
    }

    // Retain live particles and the snow bank. Only expand the pool on first use of a larger count.
    private fun updateCount() {
        if (width <= 0f || height <= 0f) return
        val oldCount = count
        val normal = (width * height / 8400f).roundToInt().coerceIn(20, 72)
        count = (normal * amount.density).roundToInt()
        if (count > flakes.size) {
            val previous = flakes
            flakes = Array(144) { previous.getOrNull(it) ?: Flake() }
        }
        for (i in oldCount until count) spawn(flakes[i], true)
    }

    private fun spawn(f: Flake, initial: Boolean) {
        val seed = random.nextFloat()
        f.kind = when (random.nextInt(30)) {
            0 -> 3 // occasional six-armed crystal
            in 1..6 -> 2
            in 7..14 -> 1
            else -> 0
        }
        f.size = if (f.kind == 3) 3.2f + seed * 1.6f else .56f + seed * .91f
        f.x = width * random.nextFloat()
        f.y = if (initial) height * random.nextFloat() else -f.size
        f.phase = random.nextFloat() * 6.283185f
        f.spin = (random.nextFloat() - .5f) * 1.9f
        f.vx = 0f
        f.speed = if (f.kind == 3) 36f + seed * 16f else 42f + seed * 48f
        f.vy = f.speed * if (initial) 1f else .35f
    }

    fun step(dt: Float, bank: SnowBank?) {
        time += dt
        val breeze = sin(time * .53f) * 14f + sin(time * 1.12f) * 4f
        for (i in 0 until count) {
            val f = flakes[i]
            val oldY = f.y
            f.phase += f.spin * dt
            // Gravity and quadratic drag balance at the particle's terminal speed.
            val relative = f.vy / f.speed
            f.vy += 134f * (1f - relative * relative) * dt
            val wind = breeze + 15f * sin(time * 1.3f + f.phase + f.y * .014f)
            f.vx += (wind - f.vx) * minOf(1f, dt * 2.1f)
            f.x += f.vx * dt
            f.y += f.vy * dt
            if (f.x < -f.size) f.x += width + f.size * 2f
            if (f.x > width + f.size) f.x -= width + f.size * 2f
            if (f.y > height + f.size ||
                (bank != null && bank.land(f.x, oldY, f.y, f.size))) spawn(f, false)
        }
    }
}

internal class Snowball(var x: Float, var y: Float, var radius: Float, val seed: Int) {
    var spin = 0f
    var angularSpeed = 0f
    var vx = 0f
    var vy = 0f
    var falling = false
    var belowBar = false
    var broken = false
    var fraction = .5f
    var hidden = false
    var droppedFrom = Float.POSITIVE_INFINITY
    var head = 0f
    var reveal = 0f
    var squash = 0f
    var flash = 0f
    val isSnowman get() = head > 0f
    val headY get() = y - (radius + head * .69f) * cos(spin)
    val headX get() = x + (radius + head * .69f) * sin(spin)
    val mass get() = radius * radius + head * head
    val moving get() = falling || vx != 0f || reveal > 0f || flash > 0f || squash > 0f ||
        (isSnowman && (spin != 0f || angularSpeed != 0f))
}

internal class SnowPuff {
    var x = 0f
    var y = 0f
    var vx = 0f
    var vy = 0f
    var radius = 0f
    var life = 0f
    var chunk = false
    var spin = 0f
    var snowArea = 0f
    var airDrag = 0f
    var overLip = false
}

private const val ChunkGravity = 1100f
private const val SnowResponse = .05f // seconds for loose snow to catch up to a moving support

/** First-order contact drag. The lag is an acceleration impulse, independent of display Hz. */
internal class SnowShake {
    private var vx = 0f
    private var vy = 0f
    private var stretch = 0f

    fun step(bank: SnowBank, dt: Float, speedX: Float, speedY: Float, rateX: Float, rateY: Float) {
        if (dt <= 0f || bank.held != null) return
        val topSpeed = speedY - bank.corner * rateY
        val response = 1f - exp(-dt / SnowResponse)
        // Evaluate at the midpoint so a long frame doesn't exaggerate the first impulse.
        val mid = 1f - response * .5f
        bank.shakeLoose((vx - speedX) * mid, (vy - topSpeed) * mid, (stretch - rateX) * mid)
        vx += (speedX - vx) * response
        vy += (topSpeed - vy) * response
        stretch += (rateX - stretch) * response
    }
}

/** A bounded height field follows the exposed upper arc, including the capsule shoulders. */
internal class SnowBank {
    // Gravity is 1300 dp/s². A fall from rest of about 300 dp reaches 880 dp/s.
    private companion object {
        const val DROP_LIMIT = 880f
        const val SIDE_LIMIT = 455f
        const val EXTRA_PILE = 6f
    }

    private val capacity = FloatArray(73) { i ->
        6.8f + .91f * sin(i * .28f) + .51f * sin(i * .74f) + .36f * sin(i * .47f)
    }
    private val depths = FloatArray(capacity.size) { capacity[it] * .56f }
    val lastIndex get() = depths.lastIndex
    var left = 0f
        private set
    var right = 0f
        private set
    var top = 0f
        private set
    var corner = 0f
        private set
    private var span = 1f
    private var pitch = 1f
    private var start = 0f
    val balls = ArrayList<Snowball>(6)
    var held: Snowball? = null
        private set
    var dragging = false
        private set
    private var grabX = 0f
    private var grabY = 0f
    private var rollAim = 0f
    private var lastFingerX = 0f
    private var rollTime = 0f
    private var nextSeed = 0
    val puffs = Array(36) { SnowPuff() }
    private var nextPuff = 0
    private var spraying = false
    val playing get() = held != null || spraying || balls.any { !it.hidden && it.moving }
    var revision = 0
        private set

    fun place(l: Float, t: Float, r: Float, radius: Float) {
        if (left == l && top == t && right == r && corner == radius) return
        val w = (r - l).coerceAtLeast(1f)
        left = l
        right = r
        top = t
        span = w
        corner = radius.coerceIn(0f, w * .5f)
        start = l + corner * .32f
        pitch = (r - corner * .32f - start) / lastIndex
        revision++
        layoutBalls()
    }

    fun xAt(i: Int) = start + i * pitch
    fun base(x: Float): Float {
        val dx = (corner - min(x - left, right - x)).coerceIn(0f, corner)
        return top + corner - sqrt((corner * corner - dx * dx).coerceAtLeast(0f))
    }

    fun depthAt(i: Int): Float {
        val taper = if (corner > 0f) min(1f, min(i, lastIndex - i) / 5f) else 1f
        return depths[i] * taper
    }

    private fun index(x: Float) = ((x - start) / pitch).roundToInt().coerceIn(0, lastIndex)
    fun surface(x: Float): Float {
        val pos = ((x - start) / pitch).coerceIn(0f, lastIndex.toFloat())
        val i = pos.toInt().coerceAtMost(lastIndex - 1)
        val a = depthAt(i)
        return base(x) - (a + (depthAt(i + 1) - a) * (pos - i))
    }

    fun land(x: Float, previousY: Float, y: Float, size: Float): Boolean {
        if (x < left || x > right || y < top - 110f) return false
        for (i in balls.indices) {
            val ball = balls[i]
            if (ball.hidden) continue
            if (hypot(x - ball.x, y - ball.y) <= ball.radius + size ||
                (ball.isSnowman && hypot(x - ball.headX, y - ball.headY) <= ball.head + size)) return true
        }
        if (y + size < top - 10f - EXTRA_PILE || x < start || x > xAt(lastIndex)) return false
        val floor = surface(x)
        if (y + size < floor) return false
        // Flakes already inside a newly appearing bar must not land a second time.
        if (previousY > floor) return previousY < top + 2f * corner || corner == 0f
        val reach = 6f + min(size, 3f) * 2f
        var changed = false
        for (i in index(x - reach)..index(x + reach)) {
            val d = (xAt(i) - x) / reach
            val weight = max(0f, 1f - d * d)
            if (depths[i] >= capacity[i] || weight == 0f) continue
            changed = true
            depths[i] = min(capacity[i], depths[i] + weight * weight * min(2f, .5f + size * .55f))
        }
        if (changed) revision++
        return true
    }

    fun canRoll(x: Float, y: Float) = balls.size < 6 && hasSnowAt(x, y)

    fun hasSnowAt(x: Float, y: Float): Boolean {
        if (x !in start..xAt(lastIndex)) return false
        val base = base(x)
        return depthAt(index(x)) > .55f && y in (surface(x) - 13f)..(base + 2f)
    }

    fun hit(x: Float, y: Float): Snowball? {
        for (i in balls.indices.reversed()) {
            val b = balls[i]
            if (b.falling || b.hidden || y > base(b.x) + 1f) continue
            if (hypot(x - b.x, y - b.y) <= b.radius + 5f ||
                (b.isSnowman && hypot(x - b.headX, y - b.headY) <= b.head + 5f)) return b
        }
        return null
    }

    fun stop(ball: Snowball) {
        ball.vx = 0f
        if (!ball.falling) ball.vy = 0f
    }

    fun beginRoll(x: Float, ball: Snowball? = null) {
        if (held != null) return
        val b = if (ball != null) {
            if (ball !in balls || ball.hidden || ball.falling) return
            ball
        } else {
            if (balls.size >= 6) return
            Snowball(x, surface(x) - 5f, 5f, ++nextSeed).also {
                it.fraction = (x - left) / span
                balls.add(it)
            }
        }
        stop(b)
        held = b
        lastFingerX = x
        rollAim = b.x
        rollTime = 0f
        roll(b, b.x)
    }

    fun grab(ball: Snowball, x: Float, y: Float) {
        if (held != null || !balls.remove(ball)) return
        balls.add(ball)
        stop(ball)
        held = ball
        dragging = true
        grabX = ball.x - x
        grabY = ball.y - y
    }

    fun move(x: Float, y: Float, vx: Float = 0f, vy: Float = 0f) {
        val b = held ?: return
        if (!dragging) {
            // The finger applies a finite push. Let a very fast swipe slip past the
            // ball instead of making it chase a distant coordinate after a pause.
            rollAim = (rollAim + (x - lastFingerX)).coerceIn(b.x - 76f, b.x + 76f)
            lastFingerX = x
            return
        }

        // A deliberate long press picks the ball up for precise stacking.
        val fromX = b.x
        val fromY = b.y
        val dx = x + grabX - fromX
        val dy = y + grabY - fromY
        if (b.isSnowman) b.angularSpeed += (dx * .045f).coerceIn(-1.5f, 1.5f)
        val fastLift = abs(vx) >= SIDE_LIMIT || abs(vy) >= SIDE_LIMIT
        val steps = if (fastLift) ceil(max(abs(dx), abs(dy)) / 5f).toInt().coerceIn(1, 128) else 1
        b.vx = vx.coerceIn(-1200f, 1200f)
        b.vy = vy.coerceIn(-1500f, 1500f)
        for (n in 1..steps) {
            val t = n.toFloat() / steps
            b.x = fromX + dx * t
            b.y = fromY + dy * t
            if (!fastLift) continue
            if (vy >= DROP_LIMIT && b.x in start..xAt(lastIndex) && fromY < surface(b.x) - b.radius &&
                b.y + b.radius >= surface(b.x)) {
                shatter(b)
                break
            }
            for (i in balls.indices) {
                val other = balls[i]
                if (other === b || other.broken || other.hidden || other.belowBar) continue
                collide(b, other)
                if (b.broken) break
            }
            if (b.broken) break
        }
        b.vx = 0f
        b.vy = 0f
        clearBroken()
    }

    // Critically damped rolling contact, integrated on the same substeps as collisions.
    // Larger balls take longer to accelerate and reverse. Only real travel picks up snow.
    private fun push(b: Snowball, dt: Float) {
        rollTime += dt
        val rate = 32f - .4f * sqrt(b.mass).coerceAtMost(32f)
        val gap = rollAim - b.x
        if (abs(gap) < .04f && abs(b.vx) < 1f) {
            b.vx = 0f
            return
        }
        val traction = 430f * rate
        val acceleration = (rate * (rate * gap - 2f * b.vx)).coerceIn(-traction, traction)
        b.vx = (b.vx + acceleration * dt).coerceIn(-720f, 720f)
        roll(b, b.x + b.vx * dt)
    }

    private fun roll(b: Snowball, end: Float) {
        val delta = end - b.x
        if (!b.isSnowman) {
            // Integrate only new snow along the swept strip. Re-rolling never resets the radius.
            var area = 0f
            val lo = min(b.x, end) - 5f
            val hi = max(b.x, end) + 5f
            if (hi >= start && lo <= xAt(lastIndex)) {
                for (i in index(lo)..index(hi)) {
                    if (depths[i] <= .2f) continue
                    area += (depths[i] - .2f) * pitch
                    depths[i] = .2f
                }
            }
            if (area > 0f) {
                b.radius = sqrt(b.mass + area * .62f).coerceAtMost(30f)
                revision++
            }
            b.spin += delta / b.radius
        } else if (b === held) {
            b.angularSpeed += delta * .055f
        }
        b.x = end
        b.y = surface(end.coerceIn(start, xAt(lastIndex))) - b.radius
    }

    fun release(cancel: Boolean = false, vx: Float = 0f, vy: Float = 0f) {
        val b = held ?: return
        held = null
        val lifted = dragging
        dragging = false
        if (cancel && lifted) {
            layoutBalls()
            return
        }
        b.vx = when {
            cancel -> 0f
            lifted -> if (abs(vx) < 18f) 0f else (vx * .83f).coerceIn(-690f, 690f)
            // A flick can finish before the first physics frame. Blend out that initial
            // impulse quickly, then coast with the actual ball velocity, even on reversal.
            rollTime < .045f && abs(vx) >= 18f -> {
                val impulse = (vx * .62f).coerceIn(-510f, 510f)
                impulse + (b.vx - impulse) * (rollTime / .045f)
            }
            abs(b.vx) < 6f -> 0f
            else -> b.vx
        }
        b.vy = if (lifted && abs(vy) > 22f) (vy * .85f).coerceIn(-880f, 880f) else 0f
        if (b.isSnowman) b.angularSpeed -= b.vx * .007f
        b.droppedFrom = if (lifted) b.y else Float.POSITIVE_INFINITY
        b.falling = lifted || b.x !in start..xAt(lastIndex)
        b.belowBar = b.y > top + corner + 2f
        if (!b.falling) b.fraction = (b.x - left) / span
    }

    // Change coordinate systems only on bar layout, never snap a release to a sampled point.
    private fun layoutBalls() {
        for (i in balls.indices) {
            val b = balls[i]
            if (b === held || b.falling) continue
            b.x = left + b.fraction * span
            b.y = surface(b.x) - b.radius
            b.hidden = b.radius * 2f > span
            for (j in 0 until i) {
                val before = balls[j]
                if (!before.hidden && !before.falling && before !== held &&
                    abs(before.x - b.x) < before.radius + b.radius - .1f) b.hidden = true
            }
        }
    }

    private fun react(b: Snowball, strength: Float, direction: Float) {
        if (strength < 30f) return
        b.squash = max(b.squash, min(.26f, strength * .00058f))
        b.flash = max(b.flash, min(1f, strength / 450f))
        if (b.isSnowman) {
            b.angularSpeed = (b.angularSpeed + direction * strength * .018f).coerceIn(-6f, 6f)
        }
    }

    // Remove only what the fingertip crossed. Integrating the whole interval
    // keeps a fast, batched swipe from leaving gaps between MOVE samples.
    fun sweep(fromX: Float, toX: Float, speed: Float) {
        if (fromX == toX || !fromX.isFinite() || !toX.isFinite() || !speed.isFinite()) return
        val direction = sign(toX - fromX)
        val force = ((abs(speed) - 400f) / 1550f).coerceIn(0f, 1f)
        val reach = 4f + force * 3f
        val lo = min(fromX, toX) - reach
        val hi = max(fromX, toX) + reach
        if (lo > xAt(lastIndex) || hi < start) return
        val first = index(lo)
        val last = index(hi)
        var area = 0f
        var center = 0f
        var lifted = false
        for (i in first..last) {
            val amount = depthAt(i) * pitch
            if (amount > 0f) {
                area += amount
                center += xAt(i) * amount
                depths[i] = 0f
            }
            if (area <= 0f || (i < last && i % 3 != 2)) continue

            // Dense clumps carry the displaced snow. Light powder travels in
            // the same direction but sheds speed faster and disperses in air.
            val clump = newClump(center / area, area)
            clump.vx = direction * (100f + 310f * force) * (.5f + Random.nextFloat() * .65f)
            clump.vy = -(136f + 245f * force) * (.64f + Random.nextFloat() * .55f)
            if (area > 4f && (i / 3) % 2 == 0) {
                scatterPowder(clump, 1.1f + Random.nextFloat(), .8f + Random.nextFloat() * .7f)
            }
            lifted = true
            area = 0f
            center = 0f
        }
        if (lifted) revision++
    }

    /** Break the crust in small sections. Positive Y points down, so an accelerating
     * upward surface loads the snow, while a retreating surface relieves that load. */
    fun shakeLoose(slipX: Float, slipY: Float, stretch: Float) {
        val load = ChunkGravity * SnowResponse + slipY
        if (abs(slipX) + abs(stretch) * span * .5f < .35f * load) return
        val center = (left + right) * .5f
        // 18 sections, at most one clump and one puff per section, in the existing pool.
        for (first in 1..lastIndex step 4) {
            val last = min(first + 3, lastIndex)
            val mid = (first + last) / 2
            val shear = slipX + stretch * (xAt(mid) - center)
            val friction = (.64f + (capacity[mid] - 6.8f) * .24f).coerceIn(.35f, .94f)
            if (abs(shear) <= friction * load) continue
            var area = 0f
            var moment = 0f
            for (i in first..last) {
                val mass = depthAt(i) * pitch
                area += mass
                moment += mass * xAt(i)
            }
            if (area < 1f) continue
            for (i in first..last) depths[i] = 0f
            val impulse = hypot(shear, min(0f, slipY)).coerceAtMost(175f)
            val clump = newClump(moment / area, area)
            clump.vx = shear.coerceIn(-175f, 175f) * 1.55f + (Random.nextFloat() - .5f) * impulse
            clump.vy = -impulse * (1.55f + Random.nextFloat() * .65f)
            // Fragments thrown beyond the narrow front lip fall past the bar, even
            // when their screen X still overlaps it. The others can settle again.
            val flight = -2f * clump.vy / ChunkGravity
            clump.overLip = impulse * Random.nextFloat() * flight > 1.8f
            if (area > 4f) scatterPowder(clump, 1.35f, 1.2f + Random.nextFloat() * .6f)
            revision++
        }
    }

    private fun newClump(x: Float, area: Float) = nextParticle().apply {
        chunk = true
        snowArea = area
        radius = (.43f * sqrt(area)).coerceIn(1.2f, 4.6f)
        this.x = x
        y = base(x) - radius
        airDrag = 1.35f / radius
        spin = Random.nextFloat() * 6.28f
    }

    private fun scatterPowder(clump: SnowPuff, speedX: Float, speedY: Float) {
        val mist = nextParticle()
        mist.chunk = false
        mist.radius = .6f + Random.nextFloat() * 1.35f
        mist.x = clump.x
        mist.y = clump.y
        mist.vx = clump.vx * speedX
        mist.vy = clump.vy * speedY
        mist.airDrag = 3.6f
    }

    private fun nextParticle(): SnowPuff {
        val p = puffs[nextPuff]
        nextPuff = (nextPuff + 1) % puffs.size
        spraying = true
        p.life = 1f
        p.overLip = false
        p.airDrag = 0f
        p.snowArea = 0f
        return p
    }

    private fun spray(x: Float, y: Float, speed: Float) {
        if (speed < 100f) return
        val power = min(1f, speed / 860f)
        repeat(2 + (power * 14f).toInt()) {
            val p = nextParticle()
            p.chunk = false
            p.x = x
            p.y = y
            p.vx = (Random.nextFloat() - .5f) * (95f + 230f * power)
            p.vy = -(42f + Random.nextFloat() * (62f + 175f * power))
            p.radius = .6f + Random.nextFloat() * 1.65f
        }
    }

    // Breakage converts the same ball area back into loose snow. The excess above
    // the normal drift limit is temporary: rolling can collect it, flakes cannot refill it.
    private fun deposit(x: Float, area: Float) {
        val reach = (sqrt(area) * 2.2f).coerceIn(8f, 27f)
        for (i in index(x - reach)..index(x + reach)) {
            val weight = max(0f, 1f - abs(xAt(i) - x) / reach)
            depths[i] = min(capacity[i] + EXTRA_PILE, depths[i] + area / reach * weight)
        }
        revision++
    }

    private fun shatter(b: Snowball) {
        if (b.broken) return
        b.broken = true
        spray(b.x, b.y, 210f)
        val count = (6 + sqrt(b.mass) * .36f).toInt().coerceAtMost(16)
        for (i in 0 until count) {
            val p = nextParticle()
            val head = b.isSnowman && i % 3 == 0
            val size = if (head) b.head else b.radius
            val direction = (i + Random.nextFloat()) / count * 2f - 1f
            p.chunk = true
            p.spin = direction * 3f
            p.radius = (size * (.09f + .14f * Random.nextFloat())).coerceIn(1.4f, 5f)
            p.x = (if (head) b.headX else b.x) + direction * size * .72f
            p.y = min(if (head) b.headY else b.y, surface(p.x.coerceIn(start, xAt(lastIndex))) - p.radius)
            p.vx = direction * 147f + b.vx.coerceIn(-360f, 360f) * .12f
            p.vy = -90f - 150f * Random.nextFloat()
            p.snowArea = b.mass / count
        }
    }

    private fun clearBroken() {
        for (i in balls.indices.reversed()) {
            val b = balls[i]
            if (!b.broken) continue
            if (b === held) {
                held = null
                dragging = false
            }
            balls.removeAt(i)
        }
    }

    private fun advancePuffs(dt: Float) {
        spraying = false
        for (p in puffs) {
            if (p.life <= 0f) continue
            p.life -= (if (p.chunk) .56f else 2.8f) * dt
            if (p.airDrag > 0f) {
                val damping = 1f / (1f + p.airDrag * dt)
                p.vx *= damping
                p.vy *= damping
            }
            p.vy += (if (p.chunk) ChunkGravity else 700f) * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            if (p.chunk) {
                p.spin += p.vx * dt * .085f
                if (!p.overLip && p.vy > 0f && p.x in start..xAt(lastIndex) && p.y + p.radius >= surface(p.x)) {
                    deposit(p.x, p.snowArea)
                    p.life = 0f
                } else if (p.y > top + corner * 2f + 12f) p.life = 0f
            }
            spraying = true
        }
    }

    // The snowman has two round contact surfaces. A deliberate top-down placement is
    // the only contact that can merge two objects. Side impacts always transfer momentum.
    private fun stack(small: Snowball, big: Snowball): Boolean {
        if (!small.falling || big.falling || big === held || small.vy !in 0f..<DROP_LIMIT ||
            small.isSnowman || big.isSnowman || small.radius >= big.radius ||
            small.droppedFrom >= big.y || abs(small.vx - big.vx) > 175f ||
            abs(small.x - big.x) > max(10f, big.radius * .9f)) return false
        big.head = min(small.radius, big.radius * .86f)
        big.vx = (big.vx * big.radius * big.radius + small.vx * big.head * big.head) / big.mass
        big.spin = 0f
        big.reveal = 1f
        react(big, small.vy, .32f)
        spray(big.x, big.y - big.radius, small.vy * .58f)
        balls.remove(small)
        return true
    }

    private fun collide(a: Snowball, b: Snowball) {
        if (abs(b.x - a.x) > a.radius + b.radius + 24f) return
        if (contact(a, b, false, false)) return
        if (a.isSnowman && contact(a, b, true, false)) return
        if (b.isSnowman && contact(a, b, false, true)) return
        if (a.isSnowman && b.isSnowman) contact(a, b, true, true)
    }

    private fun contact(a: Snowball, b: Snowball, headA: Boolean, headB: Boolean): Boolean {
        val ax = if (headA) a.headX else a.x
        val ay = if (headA) a.headY else a.y
        val dx = (if (headB) b.headX else b.x) - ax
        val dy = (if (headB) b.headY else b.y) - ay
        val ra = if (headA) a.head else a.radius
        val rb = if (headB) b.head else b.radius
        val distance2 = dx * dx + dy * dy
        if (distance2 >= (ra + rb) * (ra + rb)) return false

        val dist = sqrt(distance2)
        val lane = !a.falling && !b.falling && !(dragging && (a === held || b === held))
        val along = if (abs(dx) < .001f && !lane) {
            // A perfectly centred, inverted stack tips the lighter ball toward open snow.
            if ((dy > 0f) == (ax < (left + right) * .5f)) 1f else -1f
        } else if (dx < 0f) -1f else 1f
        // Grounded objects transfer momentum along the bar. For an unstable vertical
        // stack let the upper ball glance off, rather than balancing indefinitely.
        val nx = when {
            lane || dist < .001f -> along
            abs(dx) < .23f * dist -> .23f * along
            else -> dx / dist
        }
        val ny = if (lane || dist < .001f) 0f else sign(dy) * sqrt(max(0f, 1f - nx * nx))
        // Only the closing component counts. Glancing hits keep rolling. In a hard,
        // uneven collision the smaller body can fail under the greater change in speed.
        val approach = if (dist > .001f && !lane) {
            ((a.vx - b.vx) * dx + (a.vy - b.vy) * dy) / dist
        } else (a.vx - b.vx) * nx + (a.vy - b.vy) * ny
        val limit = SIDE_LIMIT + (DROP_LIMIT - SIDE_LIMIT) * ny * ny
        val totalMass = a.mass + b.mass
        if (approach >= limit || approach > limit * .72f && min(a.mass, b.mass) < totalMass * .24f) {
            if (approach >= limit || a.mass < b.mass) shatter(a) else react(a, approach, nx)
            if (approach >= limit || b.mass < a.mass) shatter(b) else react(b, approach, -nx)
            return true
        }
        val ia = if (dragging && a === held) 0f else 1f / a.mass
        val ib = if (dragging && b === held) 0f else 1f / b.mass
        val correction = (ra + rb - dist + .01f) / (ia + ib)
        a.x -= correction * ia * nx
        b.x += correction * ib * nx
        if (a.falling) a.y -= correction * ia * ny
        if (b.falling) b.y += correction * ib * ny
        if (approach <= 0f) return true
        // An impact spends the stored push. Further force requires new finger travel.
        if (!dragging) held?.let { if (it === a || it === b) rollAim = it.x }
        val impulse = approach * (if (lane) 1.58f else 1.39f) / (ia + ib)
        a.vx -= impulse * ia * nx
        b.vx += impulse * ib * nx
        if (a.falling) {
            a.vy -= impulse * ia * ny
            a.droppedFrom = Float.POSITIVE_INFINITY
        }
        if (b.falling) {
            b.vy += impulse * ib * ny
            b.droppedFrom = Float.POSITIVE_INFINITY
        }
        react(a, approach, nx)
        react(b, approach, -nx)
        spray(ax + nx * ra, ay + ny * ra, approach)
        return true
    }

    private fun animate(b: Snowball, dt: Float) {
        b.reveal = max(0f, b.reveal - dt * 1.6f)
        b.flash = max(0f, b.flash - dt * 4.6f)
        b.squash = max(0f, b.squash - dt * 1.35f)
        if (b.isSnowman) {
            b.angularSpeed -= (120f * b.spin + 9f * b.angularSpeed) * dt
            b.spin = (b.spin + b.angularSpeed * dt).coerceIn(-.55f, .55f)
            if (abs(b.spin) < .001f && abs(b.angularSpeed) < .01f) {
                b.spin = 0f
                b.angularSpeed = 0f
            }
        }
    }

    private fun advance(b: Snowball, dt: Float, width: Float, ceiling: Float) {
        if (b.hidden) return
        animate(b, dt)
        if (b === held && dragging) return
        if (b === held) {
            push(b, dt)
        } else if (!b.falling && b.x in start..xAt(lastIndex)) {
            // Snow gives rolling resistance. The exposed shoulders slope outwards.
            val slope = (base(b.x + 1f) - base(b.x - 1f)) * .5f
            b.vx += slope * 960f * dt
            val drag = (if (b.isSnowman) 280f else 156f) + abs(b.vx) * 1.45f
            b.vx = sign(b.vx) * max(0f, abs(b.vx) - dt * drag)
            if (b.vx != 0f) roll(b, b.x + b.vx * dt)
        }
        if (b.falling) {
            b.vy += 1300f * dt
            b.y += b.vy * dt
            b.x += b.vx * dt
            if (!b.isSnowman) b.spin += b.vx * dt / b.radius
            if (b.x !in start..xAt(lastIndex) && b.y > top) b.belowBar = true
        }
        if (b.falling && b.vy < 0f && b.y - b.radius - b.head * 1.69f < ceiling) {
            b.y = ceiling + b.radius + b.head * 1.69f
            if (-b.vy >= DROP_LIMIT) return shatter(b)
            react(b, -b.vy, .4f)
            b.vy *= -.45f
        }
        // Only a screen edge is a wall. A short floating shelf has actual drop-offs.
        if (!b.belowBar && (b.x < b.radius && b.vx < 0f || b.x > width - b.radius && b.vx > 0f)) {
            b.x = if (b.vx < 0f) b.radius else width - b.radius
            if (abs(b.vx) >= SIDE_LIMIT) return shatter(b)
            react(b, abs(b.vx), sign(b.vx))
            b.vx *= -.52f
        }
    }

    private fun ground(b: Snowball) {
        if ((b === held && dragging) || b.hidden || b.belowBar) return
        if (b.x !in start..xAt(lastIndex)) {
            if (b === held) held = null
            b.falling = true
            return
        }
        val floor = surface(b.x) - b.radius
        if (b.falling) {
            if (b.vy < 0f || b.y < floor) return
            val impact = b.vy
            if (impact >= DROP_LIMIT) {
                b.y = floor
                shatter(b)
                return
            }
            b.droppedFrom = Float.POSITIVE_INFINITY
            val direction = if (b.vx == 0f) .47f else sign(b.vx)
            react(b, impact, direction)
            spray(b.x, floor + b.radius, impact)
            // A short drop rebounds visibly. Packed snow absorbs more energy at high speed.
            b.vx *= .84f
            b.vy = if (impact < 62f) 0f else -min(impact * .52f, 185f + impact * .145f)
            b.falling = b.vy < 0f
        }
        b.y = floor
        b.fraction = (b.x - left) / span
    }

    fun step(dt: Float, height: Float, width: Float = Float.POSITIVE_INFINITY, ceiling: Float = 0f) {
        if (dt <= 0f) return
        if (spraying) advancePuffs(dt)
        // Short substeps keep even a fast, small ball from tunnelling through a neighbour.
        val steps = ceil(dt * 180f).toInt().coerceIn(1, 12)
        val delta = dt / steps
        repeat(steps) {
            for (i in balls.indices.reversed()) {
                val b = balls[i]
                advance(b, delta, width, ceiling)
                if (b.falling && b.y - b.radius - b.head * 2f > height) balls.removeAt(i)
            }
            for (i in balls.indices.reversed()) {
                val a = balls[i]
                if (a.broken || a === held && dragging || a.hidden || a.belowBar) continue
                for (j in 0 until i) {
                    val b = balls[j]
                    if (b.broken || b === held && dragging || b.hidden || b.belowBar) continue
                    // A lifted ball is last in draw order, except after a second grab.
                    if (a.falling && a.y + a.radius >= b.y - b.radius && stack(a, b)) break
                    if (b.falling && b.y + b.radius >= a.y - a.radius && stack(b, a)) break
                    collide(a, b)
                    if (a.broken) break
                }
            }
            for (i in balls.indices) if (!balls[i].broken) ground(balls[i])
            clearBroken()
        }
    }
}
