package com.mi.oruviax.ui.season

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonParticlesTest {
    @Test fun effectAmountScalesLiveCountsWithoutRestartingTheScene() {
        for ((season, normal) in listOf(SolarSeason.Spring to 13, SolarSeason.Summer to 12, SolarSeason.Autumn to 9)) {
            val field = SeasonParticles(season, Random(14))
            field.resize(360f, 780f)
            assertEquals(normal, field.count)
            field.step(.03f)
            val first = field.particles.first()
            val pose = listOf(first.x, first.y, first.phase, first.angle, first.pulse)
            field.resize(360f, 780f, EffectAmount.Light)
            assertEquals((normal + 1) / 2, field.count)
            field.resize(360f, 780f, EffectAmount.Heavy)
            assertEquals(normal * 2, field.count)
            assertEquals(pose, listOf(first.x, first.y, first.phase, first.angle, first.pulse))
            field.resize(4000f, 3000f)
            assertEquals(52, field.count)
            assertSame(first, field.particles.first())
            val pool = field.particles
            field.resize(4000f, 3000f, EffectAmount.Default)
            assertEquals(26, field.count)
            field.resize(4000f, 3000f, EffectAmount.Heavy)
            assertSame(pool, field.particles)
            assertEquals(52, field.count)
            field.resize(200f, 300f, EffectAmount.Light)
            assertEquals(2, field.count)
        }
    }

    @Test fun particlesRemainBoundedAndReuseTheSamePoolAcrossResizes() {
        for (season in listOf(SolarSeason.Spring, SolarSeason.Summer, SolarSeason.Autumn)) {
            val field = SeasonParticles(season, Random(17))
            val first = field.particles.first()
            field.resize(360f, 780f)
            assertTrue(field.count in 8..14)
            repeat(2400) {
                field.step(1f / 60f)
                for (i in 0 until field.count) {
                    val p = field.particles[i]
                    assertTrue(p.x in 0f..360f && p.y in 0f..780f)
                    assertTrue(p.opacity in 0f..1f && p.pulse in 0f..1f)
                }
            }
            val x = first.x
            val y = first.y
            field.resize(3600f, 3900f)
            assertSame(first, field.particles.first())
            assertEquals(x * 10, first.x, .01f)
            assertEquals(y * 5, first.y, .01f)
            assertEquals(field.particles.size, field.count)
        }
    }

    @Test fun petalsAndLeavesTumbleDownWhileFirefliesPulseAndDriftUp() {
        for (season in listOf(SolarSeason.Spring, SolarSeason.Summer, SolarSeason.Autumn)) {
            val field = SeasonParticles(season, Random(9))
            field.resize(360f, 1300f)
            val p = field.particles.first()
            p.y = 560f
            var low = 1f
            var high = -1f
            repeat(1200) {
                field.step(1f / 120f)
                val sample = if (season == SolarSeason.Summer) p.pulse else p.facing
                low = minOf(low, sample)
                high = maxOf(high, sample)
            }
            assertTrue(high > .95f)
            if (season == SolarSeason.Summer) {
                assertTrue(low < .05f && p.y < 560f)
            } else {
                assertTrue(low < -.95f && p.y > 810f)
            }
        }
    }
}
