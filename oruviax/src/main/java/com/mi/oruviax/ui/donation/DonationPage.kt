// From MiToverG422/ONextBox (ee2d691), ui/settings/AboutDonationPage.kt
package com.mi.oruviax.ui.donation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mi.oruviax.R
import com.mi.oruviax.ui.PageColumn
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.UiKit

@Composable
internal fun DonationPage(kit: UiKit, back: () -> Unit) {
    val board = rememberDonationLeaderboard()
    kit.Frame(
        title = stringResource(R.string.about_donate_title),
        back = back,
        action = {
            kit.RefreshTool(
                reading = board.refreshing,
                label = stringResource(R.string.diagnostics_refresh),
                modifier = Modifier.testTag("donationRefresh"),
                click = board::refresh,
            )
        },
        bottom = {},
    ) { padding ->
        kit.PageColumn(padding) {
            DonationContent(kit, board.records, board.refreshFailed)
        }
    }
}

@Composable
internal fun DonationContent(kit: UiKit, records: List<DonationRecord>?, refreshFailed: Boolean) {
    var sort by rememberSaveable { mutableStateOf(DonationSort.AmountDescending) }
    val status = when {
        refreshFailed && records == null -> R.string.about_donation_leaderboard_load_failed
        refreshFailed -> R.string.about_donation_leaderboard_cached
        records == null -> R.string.about_donation_leaderboard_loading
        records.isEmpty() -> R.string.about_donation_leaderboard_empty
        else -> null
    }
    val labels = listOf(
        stringResource(R.string.about_donation_sort_amount_desc),
        stringResource(R.string.about_donation_sort_amount_asc),
        stringResource(R.string.about_donation_sort_time_desc),
        stringResource(R.string.about_donation_sort_time_asc),
    )
    kit.Group(stringResource(R.string.about_donation_responsible), listOf<Slot>(
        { kit.GroupContent { AppreciationCode(kit) } },
        {
            kit.GroupContent {
                Text(
                    text = stringResource(R.string.about_donation_instructions),
                    style = kit.bodyLarge,
                    color = kit.palette.foreground,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }
        },
    ))
    kit.Group(stringResource(R.string.about_donation_leaderboard), listOf<Slot>(
        {
            kit.Dropdown(stringResource(R.string.about_donation_sort), labels, sort.ordinal) { index ->
                DonationSort.entries.getOrNull(index)?.let { sort = it }
            }
        },
        { Leaderboard(kit, sort, records, status) },
    ))
}

@Composable
private fun AppreciationCode(kit: UiKit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.wechat_appreciation_code),
            contentDescription = stringResource(R.string.about_donation_wechat_code),
            modifier = Modifier.widthIn(max = 172.dp).fillMaxWidth().aspectRatio(1f),
        )
        Text(
            text = stringResource(R.string.about_donation_wechat_note),
            style = kit.bodyLarge,
            color = kit.palette.foreground,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Leaderboard(kit: UiKit, sort: DonationSort, records: List<DonationRecord>?, status: Int?) {
    AnimatedContent(
        targetState = Triple(sort, records, status),
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
        label = "Donation leaderboard",
    ) { (order, entries, message) ->
        val sortedEntries = remember(order, entries) { entries.orEmpty().sortedFor(order) }
        kit.JoinedRows(buildList<Slot> {
            for (record in sortedEntries) add { kit.GroupContent { DonationRecordRow(kit, record) } }
            if (message != null) add {
                kit.GroupContent {
                    Text(
                        text = stringResource(message),
                        style = kit.bodyMedium,
                        color = kit.palette.secondary,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    )
                }
            }
        })
    }
}

@Composable
private fun DonationRecordRow(kit: UiKit, record: DonationRecord) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("donationRecord"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = record.name,
            style = kit.bodyLarge,
            color = kit.palette.foreground,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = record.amountText,
                style = kit.bodyMedium,
                color = kit.palette.primary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = record.dateText,
                style = kit.bodyMedium,
                color = kit.palette.secondary,
            )
        }
    }
}
