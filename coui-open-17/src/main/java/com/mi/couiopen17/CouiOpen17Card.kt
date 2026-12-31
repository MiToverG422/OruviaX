package com.mi.couiopen17

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Modifier.couiOpen17CardSurface(color: Color, cornerRadius: Dp = CouiOpen17Theme.corner): Modifier =
    couiCardSurface(color = color, cornerRadius = cornerRadius, preferenceGroup = true)

@Composable
fun CouiOpen17CardSubtitle(text: String, maxLines: Int = 2) {
    Text(
        text = text,
        style = CouiOpen17Theme.textStyles.title3,
        color = Color.White.copy(alpha = .92f),
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun CouiOpen17OverflowIcon(name: String) {
    if (LocalFlatControls.current) {
        FlatToolIcon(FlatToolSymbol.More, name)
        return
    }
    Column(
        Modifier.semantics { contentDescription = name },
        verticalArrangement = Arrangement.spacedBy(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        repeat(3) {
            Box(Modifier.size(4.dp).background(CouiOpen17Theme.colorScheme.onBackground, CircleShape))
        }
    }
}

@Composable
fun CouiOpen17ThemeIcon(name: String) =
    Icon(CouiOpen17Icons.Theme, name, Modifier.size(24.dp), tint = CouiOpen17Theme.onSurface)
