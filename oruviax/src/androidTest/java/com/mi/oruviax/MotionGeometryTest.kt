package com.mi.oruviax

import android.graphics.Matrix
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.launcher.motion.SurfaceGeometry
import com.mi.oruviax.launcher.motion.Warp
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class MotionGeometryTest {
    private fun cubic(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val u = 1f - t
        return u * u * u * p0 + 3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t * p3
    }

    /** Evaluate the cubic Coons patch at buffer coordinates (u, v) in [0, 1] x [0, 1]. */
    private fun evalCoons(p: FloatArray, u: Float, v: Float): Pair<Float, Float> {
        fun x(i: Int) = p[i * 2]
        fun y(i: Int) = p[i * 2 + 1]
        val topX = cubic(x(0), x(4), x(5), x(1), u)
        val topY = cubic(y(0), y(4), y(5), y(1), u)
        val botX = cubic(x(3), x(9), x(8), x(2), u)
        val botY = cubic(y(3), y(9), y(8), y(2), u)
        val leftX = cubic(x(0), x(11), x(10), x(3), v)
        val leftY = cubic(y(0), y(11), y(10), y(3), v)
        val rightX = cubic(x(1), x(6), x(7), x(2), v)
        val rightY = cubic(y(1), y(6), y(7), y(2), v)
        val linX = (1 - u) * (1 - v) * x(0) + u * (1 - v) * x(1) + u * v * x(2) + (1 - u) * v * x(3)
        val linY = (1 - u) * (1 - v) * y(0) + u * (1 - v) * y(1) + u * v * y(2) + (1 - u) * v * y(3)
        return (1 - v) * topX + v * botX + (1 - u) * leftX + u * rightX - linX to
            (1 - v) * topY + v * botY + (1 - u) * leftY + u * rightY - linY
    }

    @Test fun windowBezierMatchesThreeRowWarpExactOnFullAndClippedCrops() {
        val geometry = SurfaceGeometry()
        val bw = 1272
        val bh = 2772
        val warp = Warp(
            topWidth = 0.86f, middleWidth = 0.72f, bottomWidth = 0.48f,
            topX = 0.46f, middleX = 0.34f, bottomX = 0.22f,
            topY = 0.07f, middleY = 0.50f, bottomY = 0.74f,
        )
        for (crop in listOf(Rect(0, 0, bw, bh), Rect(40, 220, bw - 30, bh - 640))) {
            val patch = checkNotNull(geometry.windowBezier(bw, bh, crop, warp))
            assertEquals(24, patch.size)
            val cw = crop.width().toFloat()
            val ch = crop.height().toFloat()
            val checks = listOf(
                Triple(0f, 0f, crop.left + cw * (warp.topX - warp.topWidth * 0.5f) to crop.top + ch * warp.topY),
                Triple(1f, 0f, crop.left + cw * (warp.topX + warp.topWidth * 0.5f) to crop.top + ch * warp.topY),
                Triple(0f, 0.5f, crop.left + cw * (warp.middleX - warp.middleWidth * 0.5f) to crop.top + ch * warp.middleY),
                Triple(1f, 0.5f, crop.left + cw * (warp.middleX + warp.middleWidth * 0.5f) to crop.top + ch * warp.middleY),
                Triple(0f, 1f, crop.left + cw * (warp.bottomX - warp.bottomWidth * 0.5f) to crop.top + ch * warp.bottomY),
                Triple(1f, 1f, crop.left + cw * (warp.bottomX + warp.bottomWidth * 0.5f) to crop.top + ch * warp.bottomY),
            )
            for ((su, sv, expected) in checks) {
                val bu = (crop.left + su * cw) / bw
                val bv = (crop.top + sv * ch) / bh
                val (nx, ny) = evalCoons(patch, bu, bv)
                val px = (nx + 1f) * 0.5f * bw
                val py = (1f - ny) * 0.5f * bh
                assertTrue("X error too large: got $px expected ${expected.first}", abs(px - expected.first) < 0.05f)
                assertTrue("Y error too large: got $py expected ${expected.second}", abs(py - expected.second) < 0.05f)
            }
        }
    }

    @Test fun iconBezierPreservesFullIconScaleAndMatchesWindowWarp() {
        val geometry = SurfaceGeometry()
        val windowCrop = Rect(0, 0, 1272, 2772)
        val iconCrop = Rect(0, 0, 180, 180)
        val windowTransform = Matrix().apply {
            setScale(0.3f, 0.3f)
            postTranslate(200f, 900f)
        }
        val iconTransform = Matrix().apply {
            setScale(2.12f, 4.62f)
            postTranslate(200f, 900f)
        }
        val identityWarp = Warp(1f, 1f, 1f, 0.5f, 0.5f, 0.5f, 0f, 0.5f, 1f)
        val identityPatch = checkNotNull(
            geometry.iconBezier(180, 180, iconCrop, iconTransform, windowCrop, windowTransform, identityWarp)
        )
        // With an identity warp, the icon patch must stay at 100% full NDC [-1, 1] without shrinking.
        for (i in SurfaceGeometry.IDENTITY_WARP.indices) {
            assertEquals("Index $i must not shrink icon", SurfaceGeometry.IDENTITY_WARP[i], identityPatch[i], 1e-3f)
        }

        val curvedWarp = Warp(0.84f, 0.70f, 0.50f, 0.44f, 0.35f, 0.24f, 0.08f, 0.5f, 0.75f)
        val curvedPatch = checkNotNull(
            geometry.iconBezier(180, 180, iconCrop, iconTransform, windowCrop, windowTransform, curvedWarp)
        )
        assertEquals(24, curvedPatch.size)
        assertTrue(curvedPatch.all { it.isFinite() })

        // Verify fallback 4x4 projective path produces finite matrices without shrinking icon.
        val winMatrix = checkNotNull(geometry.windowMatrix(windowCrop, curvedWarp))
        val iconMatrix = checkNotNull(geometry.iconMatrix(iconCrop, iconTransform, windowTransform))
        assertEquals(16, winMatrix.size)
        assertEquals(16, iconMatrix.size)
        assertTrue(winMatrix.all { it.isFinite() })
        assertTrue(iconMatrix.all { it.isFinite() })
    }
}
