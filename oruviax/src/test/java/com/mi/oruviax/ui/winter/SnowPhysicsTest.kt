package com.mi.oruviax.ui.winter

import com.mi.oruviax.ui.season.EffectAmount
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class SnowPhysicsTest {
    private fun shelf() = SnowBank().apply { place(40f, 640f, 300f, 28f) }
    private fun SnowBank.pushTo(from: Float, to: Float) {
        repeat(30) { i ->
            move(from + (to - from) * (i + 1) / 30f, top)
            step(1f / 60f, 750f)
        }
        repeat(36) { step(1f / 60f, 750f) }
    }

    private fun SnowBank.roll(from: Float, to: Float): Snowball {
        beginRoll(from)
        pushTo(from, to)
        val ball = checkNotNull(held)
        release()
        return ball
    }

    private fun SnowBank.drop(ball: Snowball, x: Float, y: Float) {
        grab(ball, ball.x, ball.y)
        move(x, y)
        release()
        repeat(80) { step(.016f, 750f) }
    }

    @Test fun flakesFollowDragAndWindWithBoundedRecycling() {
        val field = Snowfall(Random(17))
        field.resize(380f, 810f)
        val particle = field.flakes[0]
        particle.vy = 0f
        field.step(.033f, null)
        assertTrue(particle.vy > 0f && particle.vy < particle.speed)
        val shapes = mutableSetOf<Int>()
        repeat(1800) {
            field.step(.033f, null)
            for (i in 0 until field.count) {
                val f = field.flakes[i]
                assertTrue(f.x in -6f..386f && f.y in -6f..816f)
                assertTrue(f.vy > 0f && f.vy < 100f && abs(f.vx) < 35f)
                shapes += f.kind
            }
        }
        assertEquals(setOf(0, 1, 2, 3), shapes)
        field.resize(4000f, 3000f)
        assertEquals(72, field.count)
        assertSame(particle, field.flakes[0])
    }

    @Test fun amountChangesKeepLiveFlakesAndTheOriginalDefaultDensity() {
        val field = Snowfall(Random(3))
        field.amount = EffectAmount.Light
        assertEquals(0, field.count)
        field.resize(420f, 800f)
        assertEquals(20, field.count)
        val particle = field.flakes.first()
        field.step(.02f, null)
        val before = listOf(particle.x, particle.y, particle.vx, particle.vy)
        field.amount = EffectAmount.Default
        assertEquals(40, field.count)
        field.amount = EffectAmount.Heavy
        assertEquals(80, field.count)
        assertSame(particle, field.flakes.first())
        assertEquals(before, listOf(particle.x, particle.y, particle.vx, particle.vy))
        field.resize(4000f, 3000f)
        assertEquals(144, field.count)
        val pool = field.flakes
        field.amount = EffectAmount.Light
        assertEquals(36, field.count)
        field.amount = EffectAmount.Heavy
        field.step(.016f, null)
        assertSame(pool, field.flakes)
        assertSame(particle, field.flakes.first())
    }

    @Test fun onlyExposedSurfacesCatchAndAccumulationIsBounded() {
        val bank = shelf()
        val y = bank.surface(170f)
        assertFalse(bank.land(15f, y - 2f, y, 1f))
        assertFalse(bank.land(170f, y - 5f, y - 3f, 1f))
        assertTrue(bank.land(170f, y - 2f, y, 1f))
        assertTrue(bank.surface(170f) < y)
        assertTrue(bank.base(52f) > bank.base(170f))
        repeat(1000) { bank.land(170f, 630f, 640f, 2f) }
        assertTrue(bank.surface(170f) >= 631f)
        bank.place(0f, 660f, 360f, 0f)
        assertEquals(bank.base(200f), bank.base(0f), 0f)
        assertTrue(bank.canRoll(1f, 655f))
        assertFalse(bank.canRoll(1f, 676f))
    }

    @Test fun rollingRemovesSnowAndTheClearedTrackDoesNotGrowABallTwice() {
        val bank = shelf()
        bank.beginRoll(70f)
        bank.pushTo(70f, 169f)
        val size = bank.held!!.radius
        assertTrue(size > 12f)
        bank.pushTo(169f, 70f)
        assertEquals(size, bank.held!!.radius, .001f)
        bank.release()
        assertFalse(bank.canRoll(130f, 636f))
        assertTrue(bank.land(130f, 637f, 640f, 1.6f))
        assertTrue(bank.canRoll(130f, 636f))
    }

    @Test fun aSmallBallDroppedAboveABigOneMakesAMovableSnowman() {
        val bank = shelf()
        val body = bank.roll(75f, 167f)
        val head = bank.roll(265f, 235f)
        assertTrue(body.radius > head.radius)
        bank.drop(head, body.x, 480f)
        assertSame(body, bank.balls.single())
        assertTrue(body.isSnowman)
        assertSame(body, bank.hit(body.x, body.headY))
        bank.drop(body, 100f, 500f)
        assertEquals(100f, body.x, 2f)
        bank.drop(body, 15f, 410f)
        assertTrue(bank.balls.isEmpty())
    }

    @Test fun reversedStackAndCancelledDragsDoNotTriggerTheSurprise() {
        val bank = shelf()
        val large = bank.roll(65f, 160f)
        val small = bank.roll(267f, 239f)
        bank.grab(small, small.x, small.y)
        bank.move(large.x, 511f)
        bank.release(cancel = true)
        assertEquals(239f, small.x, 2f)
        bank.drop(large, small.x, 451f)
        assertEquals(2, bank.balls.size)
        assertTrue(bank.balls.none { it.isSnowman })
        assertTrue(abs(large.x - small.x) >= large.radius + small.radius - .1f)
    }

    @Test fun foldingAndExpandingRestoresTheOriginalPositionsWithoutOverlaps() {
        val bank = shelf()
        val left = bank.roll(62f, 129f)
        val right = bank.roll(259f, 220f)
        val a = left.x
        val b = right.x
        bank.place(270f, 640f, 326f, 28f)
        assertEquals(1, bank.balls.count { !it.hidden })
        bank.place(40f, 640f, 300f, 28f)
        assertFalse(left.hidden || right.hidden)
        assertEquals(a, left.x, .001f)
        assertEquals(b, right.x, .001f)
    }

    @Test fun rollingAgainGrowsTheSameBallAndCoastingSpendsMomentum() {
        val bank = shelf()
        val b = bank.roll(80f, 104f)
        val r = b.radius
        val angle = b.spin
        bank.beginRoll(b.x, b)
        repeat(12) { i ->
            bank.move(104f + (i + 1) * 4f, bank.top)
            bank.step(1f / 60f, 750f)
        }
        val beforeRelease = b.x
        val rollingSpeed = b.vx
        bank.release(vx = 250f)
        val afterDrag = b.radius
        val speed = b.vx
        bank.step(.05f, 750f)
        assertSame(b, bank.balls.single())
        assertTrue(afterDrag > r && b.radius > afterDrag && b.spin > angle)
        assertEquals(rollingSpeed, speed, .001f)
        assertTrue(b.x > beforeRelease && b.vx in .1f..(speed - 1f))
        repeat(120) { bank.step(.016f, 750f) }
        assertEquals(0f, b.vx, 0f)
        assertTrue(b.x in 150f..230f)
        assertFalse(bank.playing)
    }

    @Test fun droppingLowReboundsAndDroppingHighSpraysMorePowder() {
        fun rebound(lift: Float): Pair<Float, Int> {
            val bank = shelf()
            val b = bank.roll(100f, 135f)
            bank.grab(b, b.x, b.y)
            bank.move(b.x, b.y - lift)
            bank.release()
            for (tick in 1..200) {
                bank.step(.008f, 750f)
                if (b.vy < 0f) {
                    assertTrue(b.falling && b.squash > 0f)
                    val speed = -b.vy
                    val particles = bank.puffs.count { it.life > 0f }
                    repeat(160) { bank.step(.016f, 750f) }
                    assertFalse(bank.playing)
                    assertEquals(bank.surface(b.x), b.y + b.radius, .1f)
                    return speed to particles
                }
            }
            error("no bounce")
        }
        val low = rebound(20f)
        val high = rebound(225f)
        assertTrue(low.first > 60f && high.first > low.first && high.second > low.second)
    }

    @Test fun collisionTransfersMomentumAndRollOffDoesNotSnapBack() {
        val bank = shelf()
        val first = bank.roll(75f, 116f)
        val second = bank.roll(202f, 175f)
        assertNotEquals(first.seed % 4, second.seed % 4)
        bank.beginRoll(first.x, first)
        bank.release(vx = 480f)
        var transfer = false
        repeat(50) {
            bank.step(.008f, 750f)
            if (second.vx > 40f && second.flash > 0f) transfer = true
        }
        assertTrue(transfer)
        assertTrue(second.x > 180f)
        val edge = shelf()
        val fast = edge.roll(200f, 256f)
        edge.beginRoll(fast.x, fast)
        edge.release(vx = 800f)
        repeat(90) { edge.step(.016f, 750f) }
        assertTrue(edge.balls.isEmpty())
    }

    @Test fun snowmanTakesAnImpactAndSettlesUpright() {
        val bank = shelf()
        val body = bank.roll(91f, 158f)
        val small = bank.roll(251f, 230f)
        bank.drop(small, body.x, 476f)
        assertTrue(body.isSnowman)
        bank.grab(body, body.x, body.y)
        bank.move(137f, 420f)
        bank.release()
        var bounced = false
        repeat(240) {
            bank.step(.012f, 750f)
            if (body.vy < 0f && abs(body.spin) > .02f && body.squash > 0f) bounced = true
        }
        assertTrue(bounced)
        assertFalse(bank.playing)
        assertSame(body, bank.hit(body.headX, body.headY))
        val ball = bank.roll(73f, 90f)
        bank.beginRoll(ball.x, ball)
        bank.release(vx = 380f)
        repeat(25) { bank.step(.01f, 750f) }
        assertTrue(body.x > 137f && abs(body.spin) > .01f)
    }

    @Test fun throwKeepsItsHorizontalVelocityAndDroppingOutsideLosesTheBall() {
        val bank = shelf()
        val b = bank.roll(114f, 130f)
        bank.grab(b, b.x, b.y)
        bank.move(122f, 525f)
        bank.release(vx = 200f, vy = -250f)
        bank.step(.05f, 750f)
        assertTrue(b.x > 128f && b.y < 520f && b.falling)
        repeat(240) { bank.step(.012f, 750f) }
        assertTrue(bank.balls.isEmpty())
    }

    @Test fun dropsAboveThresholdBreakAndCanBeRolledBackUp() {
        for (fps in listOf(30, 60, 120)) {
            val bank = shelf()
            val b = bank.roll(85f, 165f)
            val areaBefore = (0..bank.lastIndex).sumOf { bank.depthAt(it).toDouble() }
            bank.grab(b, b.x, b.y)
            bank.move(b.x, b.y - 345f)
            bank.release()
            repeat(fps * 4 / 5) { bank.step(1f / fps, 750f) }
            assertTrue(bank.balls.isEmpty())
            assertTrue(bank.puffs.any { it.chunk && it.life > 0f })
            repeat(fps * 2) { bank.step(1f / fps, 750f) }
            assertFalse(bank.playing)
            val areaAfter = (0..bank.lastIndex).sumOf { bank.depthAt(it).toDouble() }
            assertTrue(areaAfter > areaBefore + 10)
            val i = (0..bank.lastIndex).maxBy { bank.depthAt(it) }
            assertTrue(bank.canRoll(bank.xAt(i), bank.surface(bank.xAt(i))))
            assertTrue(bank.roll(bank.xAt(i), bank.xAt(i) - 40f).radius > 6f)
        }
    }

    @Test fun directBlowShattersBothAndClearsFingerOwnership() {
        val bank = shelf()
        val a = bank.roll(85f, 120f)
        val b = bank.roll(220f, 180f)
        bank.beginRoll(a.x, a)
        bank.move(b.x + 15f, b.y, vx = 650f)
        assertFalse(a.broken || b.broken)
        repeat(12) { bank.step(.01f, 750f) }
        assertTrue(a.broken && b.broken)
        assertNull(bank.held)
        bank.release()
        assertTrue(bank.balls.isEmpty())
        repeat(200) { bank.step(.01f, 750f) }
        assertFalse(bank.playing)
    }

    @Test fun fastGlancingMotionIsNotAHeadOnCollision() {
        val bank = shelf()
        val a = bank.roll(80f, 115f)
        val b = bank.roll(180f, 155f)
        bank.grab(a, a.x, a.y)
        bank.move(a.x, b.y - b.radius - a.radius + .1f)
        bank.move(205f, a.y, vx = 650f)
        assertFalse(a.broken || b.broken)
    }

    @Test fun droppedSnowmanAndFastWallImpactBothShatter() {
        val bank = shelf()
        val body = bank.roll(77f, 144f)
        val head = bank.roll(230f, 215f)
        bank.drop(head, body.x, 500f)
        assertTrue(body.isSnowman)
        bank.drop(body, body.x, 170f)
        assertTrue(body.broken)
        assertTrue(bank.balls.isEmpty())
        val ball = bank.roll(110f, 175f)
        bank.grab(ball, ball.x, ball.y)
        bank.move(210f, 425f)
        bank.release(vx = 850f, vy = -30f)
        repeat(30) { bank.step(.01f, 750f, width = 340f) }
        assertTrue(ball.broken)
        assertTrue(bank.balls.isEmpty())
    }

    @Test fun strongSlamAndFastFreeRollShatterWithoutSnappingToTheBar() {
        val bank = shelf()
        val b = bank.roll(85f, 140f)
        bank.grab(b, b.x, b.y)
        bank.move(140f, 540f)
        bank.move(145f, 652f, vy = 1120f)
        assertTrue(b.broken)
        assertNull(bank.held)
        val first = bank.roll(95f, 141f)
        val other = bank.roll(195f, 171f)
        bank.beginRoll(first.x, first)
        bank.release(vx = 950f)
        repeat(12) { bank.step(.01f, 750f) }
        assertTrue(first.broken && other.broken)
    }

    @Test fun fingerMovesBeforeBallAndOnlyRealMotionCollectsSnow() {
        val bank = shelf()
        bank.beginRoll(90f)
        val b = bank.held!!
        val start = b.radius
        bank.move(151f, 640f)
        assertEquals(90f, b.x, 0f)
        assertEquals(start, b.radius, 0f)
        assertEquals(0f, b.spin, 0f)
        bank.step(.016f, 750f)
        assertTrue(b.x in 90.1f..100f && b.vx > 0f)
        assertTrue(bank.canRoll(145f, 636f))
        repeat(45) { bank.step(.016f, 750f) }
        assertEquals(151f, b.x, .1f)
        assertTrue(b.radius > start && b.spin > 1f)
        assertFalse(bank.canRoll(145f, 636f))
        bank.release()
        assertEquals(0f, b.vx, 0f)
    }

    @Test fun rapidReversalBrakesBeforeTurningAndReleaseKeepsMomentum() {
        val bank = shelf()
        bank.beginRoll(105f)
        val b = bank.held!!
        bank.move(180f, 640f)
        bank.step(.048f, 750f)
        val before = b.x
        val speed = b.vx
        bank.move(94f, 640f, vx = -800f)
        bank.step(.012f, 750f)
        assertTrue(b.x > before && b.vx > 0f && b.vx < speed)
        val atRelease = b.vx
        bank.release(vx = -800f)
        assertEquals(atRelease, b.vx, 0f)
    }

    @Test fun samePushAtDifferentFrameRatesAndLargerBallHasMoreInertia() {
        fun simulate(fps: Int, large: Boolean = false): Float {
            val bank = shelf()
            val ball = if (large) bank.roll(69f, 144f) else null
            bank.beginRoll(144f, ball)
            repeat(fps / 5) { i ->
                bank.move(144f + (i + 1) * (300f / fps), 640f)
                bank.step(1f / fps, 750f)
            }
            return bank.held!!.x
        }
        val small = simulate(120)
        assertTrue(small in 172f..192f)
        assertTrue(simulate(120, large = true) < small - 1f)
        assertEquals(small, simulate(60), 2f)
        assertEquals(small, simulate(30), 4.5f)
    }

    @Test fun aLongSwipeSlipsAndCancellingDoesNotTeleportOrFling() {
        val bank = shelf()
        bank.beginRoll(100f)
        val b = bank.held!!
        bank.move(280f, 640f)
        bank.step(.05f, 750f)
        val x = b.x
        bank.release(cancel = true)
        bank.step(.05f, 750f)
        assertEquals(x, b.x, .01f)
        assertEquals(0f, b.vx, 0f)
        assertTrue(bank.canRoll(230f, 636f))
    }
}
