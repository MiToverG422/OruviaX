package com.mi.oruviax.ui.winter

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class SnowShakeTest {
    private fun shelf() = SnowBank().apply { place(60f, 640f, 310f, 28f) }
    private fun SnowBank.area() = (0..lastIndex).sumOf { depthAt(it).toDouble() } * (xAt(1) - xAt(0))
    private fun SnowBank.chunks() = puffs.filter { it.life > 0f && it.chunk }

    @Test fun gentleMovementAndSteadyTravelStayBelowStaticFriction() {
        val bank = shelf()
        val shake = SnowShake()
        val before = bank.revision
        // A gentle acceleration can reach a high speed without shedding snow.
        for (i in 0..120) shake.step(bank, 1f / 120, i.toFloat(), 0f, 0f, 0f)
        repeat(60) { shake.step(bank, 1f / 120, 120f, 0f, 0f, 0f) }
        assertEquals(before, bank.revision)
        assertFalse(bank.playing)
        // Braking lets the loose snow keep moving in the original direction.
        shake.step(bank, 1f / 120, 0f, 0f, 0f, 0f)
        assertTrue(bank.chunks().isNotEmpty())
        assertTrue(bank.chunks().all { it.vx > 0f && it.vy < 0f })
    }

    @Test fun suddenPullGivesOppositeSlipAndTransfersOnlyTheDetachedMass() {
        for (sign in listOf(-1f, 1f)) {
            val bank = shelf()
            val area = bank.area()
            val shake = SnowShake()
            shake.step(bank, 1f / 60, sign * 44f, 0f, 0f, 0f)
            val chunks = bank.chunks()
            assertTrue(chunks.size in 1..17)
            assertTrue(chunks.all { it.vx * sign < 0f && it.vy < 0f })
            assertEquals(area, bank.area() + chunks.sumOf { it.snowArea.toDouble() }, .01)
            val revision = bank.revision
            repeat(20) { shake.step(bank, 1f / 60, sign * 44f, 0f, 0f, 0f) }
            assertEquals(revision, bank.revision)
        }
    }

    @Test fun stretchingMovesTheTwoShouldersInOppositeDirectionsAndKeepsTheMiddle() {
        val bank = shelf()
        val mid = bank.depthAt(36)
        SnowShake().step(bank, .016f, 0f, 0f, 1f, 0f)
        assertEquals(mid, bank.depthAt(36))
        assertTrue(bank.chunks().any { it.x < 185f && it.vx > 0f })
        assertTrue(bank.chunks().any { it.x > 185f && it.vx < 0f })
        assertTrue(bank.balls.isEmpty())
    }

    @Test fun upwardContactLoadsTheSnowAndDownwardAccelerationLetsItGo() {
        val bank = shelf()
        val shake = SnowShake()
        shake.step(bank, .016f, 0f, -120f, 0f, 0f)
        assertFalse(bank.playing)
        shake.step(bank, .016f, 0f, 85f, 0f, -.5f)
        assertTrue(bank.playing)
        val chunks = bank.chunks()
        // Control the depth direction so both outcomes are always exercised.
        for (p in chunks) p.overLip = true
        val returning = chunks.first { it.x in 150f..200f }
        returning.overLip = false
        returning.vx = 0f
        val escaped = chunks.first { it.overLip }
        val origin = escaped.y
        val speed = escaped.vy
        bank.step(.016f, 780f)
        assertTrue(escaped.y < origin && escaped.vy > speed)
        repeat(150) { bank.step(.016f, 780f) }
        assertFalse(bank.playing)
        assertTrue(bank.surface(returning.x) < bank.base(returning.x))
        assertEquals(0f, bank.depthAt(4))
    }

    @Test fun releaseOfAStretchedBarShedsTheSamePatchesAtDifferentRefreshRates() {
        // Underdamped return from a sustained pull, using the bar's 450 ms response.
        fun release(hz: Int): List<Int> {
            val bank = shelf()
            val shake = SnowShake()
            val omega = 2 * PI / .45
            val damping = .35 * omega
            val damped = sqrt(omega * omega - damping * damping)
            for (i in 1..hz / 2) {
                val t = i.toDouble() / hz
                val speed = (-omega * omega / damped * exp(-damping * t) * sin(damped * t)).toFloat()
                shake.step(bank, 1f / hz, 6.5f * speed, 0f, .037f * speed, -.036f * speed)
            }
            return (1 until bank.lastIndex).filter { bank.depthAt(it) == 0f }
        }
        val baseline = release(60)
        assertTrue(baseline.isNotEmpty() && baseline.all { it > 36 })
        for (hz in listOf(30, 90, 120, 144)) assertEquals("Hz=$hz", baseline, release(hz))
    }

    @Test fun shakingDoesNotTakeOverASnowballOrAllocateMoreParticles() {
        val bank = shelf()
        val pool = bank.puffs.toList()
        bank.beginRoll(170f)
        val ball = bank.held!!
        val before = bank.revision
        val shake = SnowShake()
        shake.step(bank, .016f, 160f, 0f, 0f, 0f)
        assertEquals(before, bank.revision)
        assertSame(ball, bank.held)
        bank.release()
        ball.head = 4f
        repeat(40) { i ->
            bank.land(130f, 610f, 660f, 3f)
            shake.step(bank, .016f, if (i % 2 == 0) 160f else -160f, 0f, 0f, 0f)
            bank.step(.016f, 780f)
        }
        assertEquals(pool, bank.puffs.toList())
        assertSame(ball, bank.balls.single())
        assertTrue(ball.isSnowman)
        repeat(150) { bank.step(.016f, 780f) }
        assertFalse(bank.playing)
    }
}
