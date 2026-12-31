package com.mi.oruviax.ui.winter

import org.junit.Assert.*
import org.junit.Test

class SnowSweepTest {
    private fun shelf() = SnowBank().apply { place(40f, 640f, 380f, 28f) }
    private fun SnowBank.totalDepth() = (0..lastIndex).sumOf { depthAt(it).toDouble() }

    private fun SnowBank.settle() {
        repeat(180) { step(1f / 60f, 750f) }
        assertFalse(playing)
        assertTrue(puffs.none { it.life > 0f })
    }

    @Test fun aSweepClearsOnlyTheCrossedStripWithoutStartingARoll() {
        val bank = shelf()
        val left = bank.surface(80f)
        val right = bank.surface(340f)
        val strip = listOf(140f, 210f, 280f).associateWith { bank.base(it) - bank.surface(it) }
        bank.sweep(115f, 305f, 1250f)
        for ((x, before) in strip) {
            val remaining = bank.base(x) - bank.surface(x)
            assertTrue("Snow depth at $x went from $before to $remaining", remaining in 0f..(before * .2f))
        }
        assertEquals(left, bank.surface(80f), .001f)
        assertEquals(right, bank.surface(340f), .001f)
        assertTrue(bank.balls.isEmpty())
        assertNull(bank.held)
        assertFalse(bank.dragging)
    }

    @Test fun invalidOrOffBarMotionDoesNotLiftAnySnow() {
        val bank = shelf()
        val depth = bank.totalDepth()
        bank.sweep(200f, 200f, 1000f)
        bank.sweep(-400f, -100f, 1000f)
        bank.sweep(800f, 500f, -1000f)
        bank.sweep(Float.NaN, 200f, 1000f)
        bank.sweep(200f, Float.POSITIVE_INFINITY, 1000f)
        bank.sweep(100f, 300f, Float.NaN)
        assertEquals(depth, bank.totalDepth(), 0.0)
        assertFalse(bank.playing)
        assertTrue(bank.puffs.none { it.life > 0f })
    }

    @Test fun looseSnowCanBeSweptPastAnExistingBallAndSnowman() {
        val bank = shelf()
        val ball = Snowball(150f, bank.surface(150f) - 11f, 11f, seed = 1)
        val man = Snowball(260f, bank.surface(260f) - 16f, 16f, seed = 2).apply { head = 10f }
        for (b in listOf(ball, man)) {
            b.fraction = (b.x - bank.left) / (bank.right - bank.left)
            bank.balls.add(b)
        }
        bank.sweep(320f, 100f, -1400f)
        assertFalse(bank.canRoll(210f, bank.surface(210f)))
        bank.settle()
        assertEquals(2, bank.balls.size)
        assertSame(ball, bank.hit(ball.x, ball.y))
        assertSame(man, bank.hit(man.headX, man.headY))
        assertEquals(11f, ball.radius, .001f)
        assertEquals(16f, man.radius, .001f)
        assertEquals(10f, man.head, .001f)
    }

    @Test fun fragmentsLaunchUpAndAlongTheStrokeThenReturnToTheShelf() {
        for (direction in listOf(-1f, 1f)) {
            // Leave room for fragments to land, and oppose the stroke with the speed sign.
            val bank = SnowBank().apply { place(0f, 640f, 900f, 0f) }
            bank.sweep(450f - 90f * direction, 450f + 90f * direction, -1350f * direction)
            val cleared = bank.totalDepth()
            assertTrue(bank.playing)
            val chunks = bank.puffs.filter { it.life > 0f && it.chunk }
            assertTrue(chunks.isNotEmpty())
            assertTrue(chunks.all { it.vy < 0f && it.vx * direction > 0f })
            val first = chunks.first()
            val x = first.x
            val y = first.y
            bank.step(1f / 60f, 750f)
            assertTrue(first.y < y && (first.x - x) * direction > 0f)
            bank.settle()
            assertTrue(bank.totalDepth() > cleared)
            assertTrue(bank.balls.isEmpty())
        }
    }

    @Test fun repeatedEdgeToEdgeSweepsOnAFoldedBarReuseTheParticlePool() {
        val bank = SnowBank().apply { place(188f, 640f, 212f, 12f) }
        val pool = bank.puffs.toSet()
        repeat(80) { i ->
            bank.land(200f, 600f, 650f, 2f)
            val end = if (i % 2 == 0) 100_000f else -100_000f
            bank.sweep(-end, end, 50_000f)
        }
        assertEquals(pool.size, bank.puffs.size)
        assertEquals(pool, bank.puffs.toSet())
        assertTrue(bank.puffs.any { it.life > 0f })
        for (p in bank.puffs) {
            assertTrue(p.x.isFinite() && p.y.isFinite() && p.vx.isFinite() && p.vy.isFinite())
        }
        bank.settle()
        for (i in 0..bank.lastIndex) assertTrue(bank.depthAt(i).let { it.isFinite() && it >= 0f })
        assertTrue(bank.balls.isEmpty())
    }
}
