package com.mi.couiopen17

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.mi.uifoundation.SmoothCornerShape

internal fun Modifier.squircleSurface(color: Color, cornerRadius: Dp): Modifier =
    clip(SmoothCornerShape(cornerRadius)).background(color)

internal fun Modifier.squircleClip(cornerRadius: Dp): Modifier =
    clip(SmoothCornerShape(cornerRadius))
