package com.mi.oruviax.ui

import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mi.oruviax.R
import com.mi.oruviax.scopes.clearLaunchRecords
import kotlinx.coroutines.launch

@Composable
internal fun LaunchRecordClear(kit: UiKit, enabled: Boolean, message: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf(false) }
    var all by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val title = stringResource(R.string.feature_permission_clear_allow_title)
    SearchAnchor(R.string.feature_permission_clear_allow_title) {
        kit.Item(title, summary = message, enabled = enabled && !busy,
            onClick = { all = false; confirm = true }, trailing = { kit.Chevron() })
    }
    kit.Dialog(if (!confirm || !enabled) null else DialogSpec(
        title = title, summary = stringResource(R.string.feature_permission_clear_allow_confirm),
        accept = stringResource(R.string.confirm), cancel = stringResource(R.string.cancel),
        dismiss = { confirm = false }, confirm = {
            confirm = false
            busy = true
            val users = all
            scope.launch {
                try {
                    val cleared = clearLaunchRecords(context.applicationContext, users)
                    Toast.makeText(context, if (cleared) R.string.feature_permission_clear_allow_done
                        else R.string.feature_permission_clear_allow_failed, Toast.LENGTH_LONG).show()
                } finally { busy = false }
            }
        }, content = {
            kit.SwitchItem(stringResource(R.string.feature_permission_clear_all_users_title), all,
                stringResource(R.string.feature_permission_clear_all_users_summary)) { all = it }
        },
    ))
}
