package com.mi.oruviax.ui

import android.content.ClipData
import android.widget.Toast
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import com.mi.oruviax.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun rememberFieldCopy(kit: UiKit): (String, String) -> Unit {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // Capture exactly the value displayed when selected, even if a status refreshes mid-dialog.
    var pending by remember { mutableStateOf<CopyField?>(null) }
    kit.Dialog(pending?.let { field ->
        DialogSpec(
            title = stringResource(R.string.home_copy_title, field.title),
            summary = field.value,
            accept = stringResource(R.string.home_copy_action),
            cancel = stringResource(R.string.cancel),
            dismiss = { pending = null },
            confirm = {
                if (pending === field) {
                    pending = null
                    scope.launch {
                        try {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(field.title, field.value)))
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: RuntimeException) {
                            Toast.makeText(context, R.string.home_copy_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
        )
    })
    return remember { { title, value -> pending = CopyField(title, value) } }
}

private data class CopyField(val title: String, val value: String)

@Composable
internal fun UiKit.CopyableDataItem(
    title: String,
    value: String,
    requestCopy: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    trailing: Slot = {},
) {
    val haptic = LocalHapticFeedback.current
    val copy = stringResource(R.string.home_copy_action)
    val action = modifier
        .semantics(mergeDescendants = true) {
            onLongClick(copy) { requestCopy(title, value); true }
        }
        .pointerInput(title, value, haptic, requestCopy) {
            detectTapGestures(onLongPress = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                requestCopy(title, value)
            })
        }
    DataItem(title, value, modifier = action, trailing = trailing)
}
