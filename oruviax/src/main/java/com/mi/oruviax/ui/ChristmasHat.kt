package com.mi.oruviax.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke

/** The lower edge of the cuff rests on the card's straight top edge. */
internal fun christmasHat(dark: Boolean): Ornament {
    val crown = Path().apply {
        moveTo(5f, 40f)
        cubicTo(9f, 22f, 20f, 4f, 37f, 4f)
        cubicTo(53f, 4f, 63f, 14f, 71f, 31f)
        lineTo(65f, 34f)
        quadraticTo(57f, 24f, 50f, 23f)
        quadraticTo(51f, 30f, 57f, 40f)
        close()
    }
    val velvet = Brush.linearGradient(
        listOf(Color(0xFFFF5963), Color(0xFFE91B40), Color(0xFFB60A32)),
        Offset(23f, 10f), Offset(40f, 41f),
    )
    val fold = Path().apply {
        moveTo(52f, 16f)
        cubicTo(48f, 24f, 44f, 27f, 36f, 29f)
        quadraticTo(40f, 30f, 44f, 29f)
        quadraticTo(40f, 34f, 31f, 38f)
        lineTo(56f, 38f)
        cubicTo(52f, 30f, 48f, 22f, 52f, 16f)
        close()
    }
    val glint = Path().apply {
        moveTo(13f, 30f)
        quadraticTo(20f, 10f, 35f, 9f)
        quadraticTo(23f, 14f, 13f, 30f)
        close()
    }
    // Keep the entire contact line horizontal, including the half-stroke at y = 52.
    val cuff = Path().apply {
        moveTo(8f, 51.25f)
        cubicTo(3f, 51.25f, 1f, 48.5f, 1f, 44f)
        cubicTo(1f, 39f, 4f, 36f, 9f, 36f)
        lineTo(52f, 36f)
        cubicTo(57f, 36f, 60f, 39f, 60f, 44f)
        cubicTo(60f, 48.5f, 58f, 51.25f, 53f, 51.25f)
        close()
    }
    val fur = Brush.verticalGradient(
        listOf(Color.White, Color(0xFFFAFCFF), Color(0xFFD2DFEF)), startY = 38f, endY = 51f,
    )
    val pom = Offset(69f, 33f)
    val wool = Brush.radialGradient(
        listOf(Color.White, Color(0xFFFAFCFF), Color(0xFFC3D4E8)),
        Offset(66f, 30f), 13f,
    )
    val edge = if (dark) Color(0xFFB6C7D9) else Color(0xFFA9BBD1)
    val seam = Stroke(1.5f)
    return {
        drawPath(crown, velvet)
        drawPath(fold, Color(0x5490002C))
        drawPath(glint, Color(0x66FFFFFF))
        drawPath(cuff, edge, style = seam)
        drawPath(cuff, fur)
        drawCircle(edge, 9.75f, pom)
        drawCircle(wool, 9f, pom)
    }
}
