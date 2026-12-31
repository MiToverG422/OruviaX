// ONextBox ee2d691, SettingsMainPage.AboutAgreementsSection.
package com.mi.oruviax.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.oruviax.R

@Composable
internal fun ONextBoxSnapshotPage(kit: UiKit, back: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf<ONextBoxAgreement?>(null) }
    kit.Frame(stringResource(R.string.onextbox_references_title), back, action = {}, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            ONextBoxAgreement.entries.forEachIndexed { index, agreement ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                val heading = if (index == 0) stringResource(R.string.onextbox_agreements_activation_section) else null
                val visible = expanded == agreement
                kit.ExpandableRowGroup(title = heading, bottomPadding = 16.dp, expanded = visible, header = {
                    val state = stringResource(if (visible) R.string.expanded else R.string.collapsed)
                    kit.Item(
                        title = stringResource(agreement.title),
                        summary = stringResource(agreement.summary),
                        modifier = Modifier.semantics { stateDescription = state },
                        onClick = { expanded = if (visible) null else agreement },
                        trailing = { kit.ExpandArrow(visible) },
                    )
                }, body = {
                    kit.GroupContent { AgreementText(agreement, kit.palette) }
                })
            }
            kit.ReferenceGroups(onextboxReferences, bottomPadding = 16.dp)
        }
    }
}

@Composable
private fun AgreementText(agreement: ONextBoxAgreement, colors: Palette) {
    val resources = LocalResources.current
    val body = remember(agreement, LocalConfiguration.current) {
        resources.openRawResource(agreement.body).bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
    }
    BasicText(
        text = body,
        style = TextStyle(color = colors.secondary, fontSize = 14.sp, lineHeight = 21.sp),
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
    )
}
