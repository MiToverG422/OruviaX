package com.mi.oruviax.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.oruviax.R

// Fixed document edit time (UTC+8), independent of build and device time.
internal const val AGREEMENT_UPDATED_AT = "2026-12-31 21:56:38"
// Only a change to the terms invalidates consent saved during unfinished setup.
internal const val AGREEMENT_REVISION = "2026-12-30.4"
internal const val AGPL_URL = "https://www.gnu.org/licenses/agpl-3.0.html"

/** Setup and About each own their scroll container and title. Reading this document
 * never requests access or records consent, including during a setup replay. */
@Composable
internal fun ProjectAgreement(kit: UiKit) {
    val colors = kit.palette
    val open = rememberAboutLink()
    val body = TextStyle(color = colors.foreground.copy(alpha = .86f), fontSize = 15.sp, lineHeight = 24.sp)
    val note = TextStyle(color = colors.secondary, fontSize = 13.sp, lineHeight = 19.sp)
    val headingStyle = TextStyle(colors.foreground, 17.sp, FontWeight.SemiBold, lineHeight = 24.sp)

    @Composable fun section(number: String, @StringRes title: Int, @StringRes text: Int, @StringRes more: Int? = null) {
        Spacer(Modifier.height(22.dp))
        Row(Modifier.semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically) {
            BasicText(number, Modifier.padding(end = 10.dp), headingStyle.copy(color = colors.primary, fontSize = 14.sp))
            BasicText(stringResource(title), style = headingStyle)
        }
        BasicText(stringResource(text), Modifier.padding(top = 7.dp), body)
        if (more != null) BasicText(stringResource(more), Modifier.padding(top = 8.dp), body)
    }

    @Composable fun link(@StringRes label: Int, value: String, url: String) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { open(url) }
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                BasicText(stringResource(label), style = note)
                BasicText(value, style = body.copy(fontWeight = FontWeight.Medium))
            }
            kit.Chevron()
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)
            .background(colors.card, colors.shape).padding(vertical = 12.dp).testTag("projectAgreement"),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 10.dp)) {
            OruviaXWordmark(colors.foreground, Modifier.size(104.dp, 29.dp))
            BasicText(stringResource(R.string.agreement_updated, AGREEMENT_UPDATED_AT), Modifier.padding(top = 5.dp), note)
            BasicText(stringResource(R.string.agreement_lead), Modifier.padding(top = 15.dp), body)
            section("01", R.string.agreement_access_title, R.string.agreement_access, R.string.agreement_risk)
            section("02", R.string.agreement_local_title, R.string.agreement_local, R.string.agreement_storage)
            section("03", R.string.agreement_network_title, R.string.agreement_network)
            section("04", R.string.agreement_rights_title, R.string.agreement_rights)
            Spacer(Modifier.padding(vertical = 18.dp).height(1.dp).fillMaxWidth()
                .background(colors.foreground.copy(alpha = .09f)))
            BasicText(stringResource(R.string.about_author), style = note)
            BasicText(stringResource(R.string.agreement_signature, stringResource(R.string.about_author_name)),
                Modifier.padding(bottom = 5.dp), body.copy(fontWeight = FontWeight.SemiBold))
        }
        link(R.string.agreement_source, ProjectLinks.GITHUB.removePrefix("https://"), ProjectLinks.GITHUB)
        link(R.string.agreement_license, "GNU AGPL v3", AGPL_URL)
    }
}
