package com.mi.oruviax.launcher.motion

import android.graphics.Matrix
import android.graphics.Rect
import kotlin.math.abs

/** Scratch coordinates are confined to the renderer lock. Returned arrays are fresh snapshots
 * safe to retain across deferred transactions without aliasing mutable host state. */
internal class SurfaceGeometry {
    private val source = FloatArray(8)
    private val corner = FloatArray(8)
    private val coefficients = FloatArray(9)
    private val projection = Matrix()
    private val iconProjection = Matrix()
    private val inverse = Matrix()
    private val local = Matrix()
    private val samplePoints = FloatArray(12)

    /** Build 12 cubic Coons-patch control points (24 NDC floats) matching the 3-row curved warp
     * inside [crop] within a buffer of size [bufferWidth] x [bufferHeight]. */
    fun windowBezier(bufferWidth: Int, bufferHeight: Int, crop: Rect, warp: Warp?): FloatArray? {
        if (warp == null || crop.isEmpty || bufferWidth <= 0 || bufferHeight <= 0) return null
        val bw = bufferWidth.toFloat()
        val bh = bufferHeight.toFloat()
        val cw = crop.width().toFloat()
        val ch = crop.height().toFloat()
        if (cw <= 0f || ch <= 0f) return null

        val l0x = crop.left + cw * (warp.topX - warp.topWidth * 0.5f)
        val r0x = crop.left + cw * (warp.topX + warp.topWidth * 0.5f)
        val y0 = crop.top + ch * warp.topY

        val l1x = crop.left + cw * (warp.middleX - warp.middleWidth * 0.5f)
        val r1x = crop.left + cw * (warp.middleX + warp.middleWidth * 0.5f)
        val y1 = crop.top + ch * warp.middleY

        val l2x = crop.left + cw * (warp.bottomX - warp.bottomWidth * 0.5f)
        val r2x = crop.left + cw * (warp.bottomX + warp.bottomWidth * 0.5f)
        val y2 = crop.top + ch * warp.bottomY

        if (r0x <= l0x || r1x <= l1x || r2x <= l2x || y2 <= y0) return null
        return buildCoonsPatch(
            bw, bh, crop,
            l0x, y0, r0x, y0,
            l1x, y1, r1x, y1,
            l2x, y2, r2x, y2,
        )
    }

    /** Express the icon crop inside the window's curved 3-row deformation so the full-size icon
     * bends edge-to-edge with the window without shrinking or clipping inside rounded corners. */
    fun iconBezier(
        iconBufferWidth: Int,
        iconBufferHeight: Int,
        iconCrop: Rect,
        iconTransform: Matrix,
        windowCrop: Rect,
        windowTransform: Matrix,
        warp: Warp?,
    ): FloatArray? {
        if (warp == null || iconCrop.isEmpty || windowCrop.isEmpty ||
            iconBufferWidth <= 0 || iconBufferHeight <= 0) return null
        if (!windowTransform.invert(inverse)) return null
        local.setConcat(inverse, iconTransform)
        if (!iconTransform.invert(inverse)) return null

        val l = iconCrop.left.toFloat()
        val r = iconCrop.right.toFloat()
        val t = iconCrop.top.toFloat()
        val m = iconCrop.exactCenterY()
        val b = iconCrop.bottom.toFloat()

        samplePoints[0] = l; samplePoints[1] = t
        samplePoints[2] = r; samplePoints[3] = t
        samplePoints[4] = l; samplePoints[5] = m
        samplePoints[6] = r; samplePoints[7] = m
        samplePoints[8] = l; samplePoints[9] = b
        samplePoints[10] = r; samplePoints[11] = b

        // Map icon edge anchors into window local coordinates, apply the exact 3-row curved warp,
        // then map back into icon local coordinates.
        local.mapPoints(samplePoints)
        val cw = windowCrop.width().toFloat()
        val ch = windowCrop.height().toFloat()
        if (cw <= 0f || ch <= 0f) return null
        for (i in 0 until 12 step 2) {
            val sx = (samplePoints[i] - windowCrop.left) / cw
            val sy = (samplePoints[i + 1] - windowCrop.top) / ch
            val rowW = evalQuad1D(warp.topWidth, warp.middleWidth, warp.bottomWidth, sy)
            val rowX = evalQuad1D(warp.topX, warp.middleX, warp.bottomX, sy)
            val rowY = evalQuad1D(warp.topY, warp.middleY, warp.bottomY, sy)
            samplePoints[i] = windowCrop.left + cw * (rowX + (sx - 0.5f) * rowW)
            samplePoints[i + 1] = windowCrop.top + ch * rowY
        }
        windowTransform.mapPoints(samplePoints)
        inverse.mapPoints(samplePoints)

        return buildCoonsPatch(
            iconBufferWidth.toFloat(), iconBufferHeight.toFloat(), iconCrop,
            samplePoints[0], samplePoints[1], samplePoints[2], samplePoints[3],
            samplePoints[4], samplePoints[5], samplePoints[6], samplePoints[7],
            samplePoints[8], samplePoints[9], samplePoints[10], samplePoints[11],
        )
    }

    /** Fallback 4x4 projective transform for systems without curved mesh warp support. */
    fun windowMatrix(crop: Rect, warp: Warp?): FloatArray? {
        projection.reset()
        if (warp == null || crop.isEmpty) return null
        val w = crop.width().toFloat()
        val h = crop.height().toFloat()
        val a = crop.left + w * warp.topX
        val b = crop.left + w * warp.bottomX
        val u = w * warp.topWidth * 0.5f
        val v = w * warp.bottomWidth * 0.5f
        val top = crop.top + h * warp.topY
        val bottom = crop.top + h * warp.bottomY
        if (bottom <= top || u <= 0f || v <= 0f) return null
        corners(source, crop)
        corner[0] = a - u
        corner[1] = top
        corner[2] = a + u
        corner[3] = top
        corner[4] = b + v
        corner[5] = bottom
        corner[6] = b - v
        corner[7] = bottom
        return pack(projection)
    }

    /** Fallback 4x4 projective icon fit paired with [windowMatrix], preserving full icon scale. */
    fun iconMatrix(icon: Rect, iconTransform: Matrix, windowTransform: Matrix): FloatArray? {
        if (icon.isEmpty || !windowTransform.invert(inverse)) return null
        local.setConcat(inverse, iconTransform)
        if (!iconTransform.invert(inverse)) return null
        corners(source, icon)
        local.mapPoints(corner, source)
        projection.mapPoints(corner)
        windowTransform.mapPoints(corner)
        inverse.mapPoints(corner)
        return pack(iconProjection)
    }

    private fun evalQuad1D(p0: Float, p1: Float, p2: Float, t: Float): Float {
        val mid = 2f * p1 - 0.5f * (p0 + p2)
        val u = 1f - t
        return u * u * p0 + 2f * u * t * mid + t * t * p2
    }

    /** Degree-elevate the quadratic curves passing through top/middle/bottom of [crop] and
     * reparameterize them onto the full [0, 1] x [0, 1] buffer coordinates in NDC [-1, 1]. */
    private fun buildCoonsPatch(
        bw: Float, bh: Float, crop: Rect,
        l0x: Float, l0y: Float, r0x: Float, r0y: Float,
        l1x: Float, l1y: Float, r1x: Float, r1y: Float,
        l2x: Float, l2y: Float, r2x: Float, r2y: Float,
    ): FloatArray? {
        val u0 = crop.left / bw
        val u1 = crop.right / bw
        val v0 = crop.top / bh
        val v1 = crop.bottom / bh
        val du = u1 - u0
        val dv = v1 - v0
        if (du < 0.05f || dv < 0.05f) return null

        fun ndcX(px: Float) = 2f * (px / bw) - 1f
        fun ndcY(py: Float) = 1f - 2f * (py / bh)

        var nl0x = ndcX(l0x); var nl0y = ndcY(l0y); var nr0x = ndcX(r0x); var nr0y = ndcY(r0y)
        var nl1x = ndcX(l1x); var nl1y = ndcY(l1y); var nr1x = ndcX(r1x); var nr1y = ndcY(r1y)
        var nl2x = ndcX(l2x); var nl2y = ndcY(l2y); var nr2x = ndcX(r2x); var nr2y = ndcY(r2y)

        if (abs(u0) > 1e-4f || abs(1f - u1) > 1e-4f) {
            val s0 = -u0 / du
            val s1 = (1f - u0) / du
            val a0x = nl0x + s0 * (nr0x - nl0x); val a0y = nl0y + s0 * (nr0y - nl0y)
            val b0x = nl0x + s1 * (nr0x - nl0x); val b0y = nl0y + s1 * (nr0y - nl0y)
            nl0x = a0x; nl0y = a0y; nr0x = b0x; nr0y = b0y

            val a1x = nl1x + s0 * (nr1x - nl1x); val a1y = nl1y + s0 * (nr1y - nl1y)
            val b1x = nl1x + s1 * (nr1x - nl1x); val b1y = nl1y + s1 * (nr1y - nl1y)
            nl1x = a1x; nl1y = a1y; nr1x = b1x; nr1y = b1y

            val a2x = nl2x + s0 * (nr2x - nl2x); val a2y = nl2y + s0 * (nr2y - nl2y)
            val b2x = nl2x + s1 * (nr2x - nl2x); val b2y = nl2y + s1 * (nr2y - nl2y)
            nl2x = a2x; nl2y = a2y; nr2x = b2x; nr2y = b2y
        }

        val tStart = -v0 / dv
        val tMid = (0.5f - v0) / dv
        val tEnd = (1f - v0) / dv

        val tlx = evalQuad1D(nl0x, nl1x, nl2x, tStart)
        val tly = evalQuad1D(nl0y, nl1y, nl2y, tStart)
        val mlx = evalQuad1D(nl0x, nl1x, nl2x, tMid)
        val mly = evalQuad1D(nl0y, nl1y, nl2y, tMid)
        val blx = evalQuad1D(nl0x, nl1x, nl2x, tEnd)
        val bly = evalQuad1D(nl0y, nl1y, nl2y, tEnd)

        val trx = evalQuad1D(nr0x, nr1x, nr2x, tStart)
        val try_ = evalQuad1D(nr0y, nr1y, nr2y, tStart)
        val mrx = evalQuad1D(nr0x, nr1x, nr2x, tMid)
        val mry = evalQuad1D(nr0y, nr1y, nr2y, tMid)
        val brx = evalQuad1D(nr0x, nr1x, nr2x, tEnd)
        val bry = evalQuad1D(nr0y, nr1y, nr2y, tEnd)

        // Top edge (TL -> TR): linear cubic handles A, B
        val hAx = tlx + (trx - tlx) / 3f
        val hAy = tly + (try_ - tly) / 3f
        val hBx = tlx + (trx - tlx) * (2f / 3f)
        val hBy = tly + (try_ - tly) * (2f / 3f)

        // Right edge (TR -> BR): quadratic through (TR, MR, BR) elevated to cubic handles C, D
        val hCx = (4f * mrx - brx) / 3f
        val hCy = (4f * mry - bry) / 3f
        val hDx = (4f * mrx - trx) / 3f
        val hDy = (4f * mry - try_) / 3f

        // Bottom edge (BR -> BL): linear cubic handles E, F
        val hEx = brx + (blx - brx) / 3f
        val hEy = bry + (bly - bry) / 3f
        val hFx = brx + (blx - brx) * (2f / 3f)
        val hFy = bry + (bly - bry) * (2f / 3f)

        // Left edge (BL -> TL): quadratic through (TL, ML, BL) reversed -> handles G (near BL), H (near TL)
        val hGx = (4f * mlx - tlx) / 3f
        val hGy = (4f * mly - tly) / 3f
        val hHx = (4f * mlx - blx) / 3f
        val hHy = (4f * mly - bly) / 3f

        val result = floatArrayOf(
            tlx, tly, trx, try_, brx, bry, blx, bly,
            hAx, hAy, hBx, hBy, hCx, hCy, hDx, hDy,
            hEx, hEy, hFx, hFy, hGx, hGy, hHx, hHy,
        )
        for (value in result) if (!value.isFinite() || abs(value) > 16f) return null
        return result
    }

    private fun corners(points: FloatArray, rect: Rect) {
        points[0] = rect.left.toFloat()
        points[1] = rect.top.toFloat()
        points[2] = rect.right.toFloat()
        points[3] = points[1]
        points[4] = points[2]
        points[5] = rect.bottom.toFloat()
        points[6] = points[0]
        points[7] = points[5]
    }

    private fun pack(dest: Matrix): FloatArray? {
        if (!corner.all(Float::isFinite) || !dest.setPolyToPoly(source, 0, corner, 0, 4)) return null
        val m = coefficients
        dest.getValues(m)
        if (!m.all(Float::isFinite)) return null
        var sign = 0f
        for (i in 0..6 step 2) {
            val z = source[i] * m[6] + source[i + 1] * m[7] + m[8]
            if (!z.isFinite() || abs(z) < 1e-5f || i > 0 && z * sign <= 0f) return null
            sign = z
        }
        if (sign < 0f) for (i in m.indices) m[i] = -m[i]
        return floatArrayOf(
            m[0], m[1], 0f, m[2],
            m[3], m[4], 0f, m[5],
            0f, 0f, 1f, 0f,
            m[6], m[7], 0f, m[8]
        )
    }

    companion object {
        val IDENTITY_WARP = floatArrayOf(
            -1f, 1f, 1f, 1f, 1f, -1f, -1f, -1f,
            -1f / 3f, 1f, 1f / 3f, 1f,
            1f, 1f / 3f, 1f, -1f / 3f,
            1f / 3f, -1f, -1f / 3f, -1f,
            -1f, -1f / 3f, -1f, 1f / 3f,
        )
    }
}
