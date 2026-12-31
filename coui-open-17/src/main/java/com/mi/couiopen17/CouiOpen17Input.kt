package com.mi.couiopen17

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Single untitled preference editor. The owner decides when the draft is applied. */
@Composable
fun CouiOpen17Input(
    state: TextFieldState,
    hint: String,
    clearDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDone: (String) -> Unit = {},
) {
    val colors = CouiOpen17Theme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    BasicTextField(
        state = state, enabled = enabled,
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        textStyle = TextStyle(fontSize = 16.sp, color = if (enabled) colors.onSurface else colors.onSurfaceVariantActions),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        onKeyboardAction = {
            focus.clearFocus()
            onDone(state.text.toString())
        },
        decorator = { inner ->
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp)
                .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(vertical = 13.dp).heightIn(min = 22.dp),
                    contentAlignment = Alignment.CenterStart) {
                    if (state.text.isEmpty()) Text(
                        hint, color = colors.onSurfaceVariantSummary, fontSize = 16.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    inner()
                }
                if (enabled && focused && state.text.isNotEmpty()) {
                    Canvas(Modifier.size(48.dp).semantics { contentDescription = clearDescription }
                        .clickable(role = Role.Button) { state.clearText() }) {
                        drawCircle(colors.onSurfaceVariantActions, 9.dp.toPx())
                        val d = 3.dp.toPx()
                        for (dy in listOf(-d, d)) {
                            val offset = Offset(d, dy)
                            drawLine(colors.background, center - offset, center + offset,
                                strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                        }
                    }
                } else Spacer(Modifier.width(12.dp))
            }
        },
    )
}
