package com.mi.oruviax.ui.update

import android.text.format.Formatter
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.oruviax.BuildConfig
import com.mi.oruviax.R
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.navigation.Page
import com.mi.oruviax.ui.navigation.Pages
import com.mi.uifoundation.snowSurface

@Composable
internal fun SoftwareUpdates(kit: UiKit, dark: Boolean, session: UpdateSession, onBack: () -> Unit) {
    LaunchedEffect(session) { session.checkIfNeeded() }
    var menu by remember { mutableStateOf(false) }
    // Keep the selected release separate from the latest check. An offer may arrive
    // while the user is reading the installed version's notes.
    var selectedRelease by rememberSaveable { mutableStateOf<String?>(null) }
    val updateScroll = rememberScrollState()
    val stage = session.stage
    val errorText = session.error?.text(LocalResources.current)
    val offer = when (stage) {
        UpdateStage.Available, UpdateStage.Downloading, UpdateStage.Downloaded,
        UpdateStage.DownloadFailed -> session.offer
        else -> null
    }
    val installedVersion = stringResource(
        R.string.version_format, BuildConfig.VERSION_NAME, BuildConfig.APP_VERSION_CODE_LABEL,
    )
    val offerVersion = offer?.let { stringResource(R.string.release_version, it.version, it.channel.label) }

    kit.Pages(Page.Update) { route, open, pop ->
        val title = when (route) {
            Page.Notes -> R.string.log_title
            Page.Settings -> R.string.update_settings
            Page.Update -> R.string.update
            else -> error("Not an update page")
        }
        val back = {
            when {
                menu -> menu = false
                route == Page.Update -> onBack()
                else -> pop()
            }
        }
        kit.Frame(
            title = stringResource(title), back = back,
            action = {
                if (route == Page.Update) {
                    if (stage == UpdateStage.Downloading) {
                        kit.Tool(R.drawable.oruviax_features_clear, stringResource(R.string.cancel_download),
                            session::cancelDownload)
                    }
                    Box {
                        kit.Tool(R.drawable.ic_menu, stringResource(R.string.update_options)) { menu = true }
                        kit.UpdateMenu(
                            show = menu, dismiss = { menu = false },
                            options = { open(Page.Settings) },
                            recheck = session::check,
                            canRecheck = stage != UpdateStage.Downloading && stage != UpdateStage.Checking,
                        )
                    }
                }
            },
            bottom = {
                if (route == Page.Update && offer != null) {
                    val context = LocalContext.current
                    kit.DownloadBar(
                        stage, session.progress, offer.size, errorText,
                        download = session::download, install = { session.install(context) },
                    )
                }
            },
        ) { insets ->
            kit.PageColumn(insets, if (route == Page.Update) updateScroll else rememberScrollState()) {
                when (route) {
                    Page.Update -> {
                        UpdateCard(dark, stage, compact = offer != null)
                        if (offer != null && offerVersion != null) {
                            ReleaseNotes(kit, offerVersion, offer.notes, isOffer = true) {
                                selectedRelease = offerVersion
                                open(Page.Notes)
                            }
                        } else {
                            UpdateMessage(errorText)
                        }
                        InstalledVersion(kit, installedVersion) {
                            selectedRelease = null
                            open(Page.Notes)
                        }
                    }
                    Page.Notes -> {
                        val selected = selectedRelease
                        val notes = if (selected == null) session.currentNotes
                            else offer?.notes.takeIf { selected == offerVersion }.orEmpty()
                        val content = when {
                            notes.isNotBlank() -> notes
                            stage == UpdateStage.Checking -> stringResource(R.string.loading_release_notes)
                            stage == UpdateStage.CheckFailed -> stringResource(R.string.release_notes_failed)
                            else -> ""
                        }
                        ReleaseNotes(kit, selected ?: installedVersion, content, isOffer = selected != null)
                    }
                    Page.Settings -> UpdateSettings(kit, session)
                }
            }
        }
    }
}

@Composable
private fun InstalledVersion(kit: UiKit, version: String, openNotes: () -> Unit) {
    Column(Modifier.padding(horizontal = 36.dp)) {
        BasicText(stringResource(R.string.version_label),
            style = TextStyle(kit.palette.foreground, 16.sp, FontWeight.Medium))
        Spacer(Modifier.height(4.dp))
        BasicText(version, Modifier.testTag("installedVersion"), style = TextStyle(kit.palette.secondary, 13.sp))
        val link = TextStyle(kit.palette.secondary, 13.sp)
        Row(
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null, role = Role.Button, onClick = openNotes,
            ).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(stringResource(R.string.log_link), style = link)
            BasicText(">", Modifier.padding(start = 6.dp).clearAndSetSemantics { }, style = link)
        }
    }
}

@Composable
private fun UpdateMessage(message: String?) {
    if (message.isNullOrBlank()) return
    BasicText(
        message, Modifier.padding(horizontal = 36.dp).padding(bottom = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        style = TextStyle(LocalPalette.current.secondary, 13.sp, lineHeight = 20.sp),
    )
}

@Composable
private fun UiKit.UpdateMenu(
    show: Boolean, dismiss: () -> Unit, options: () -> Unit, recheck: () -> Unit,
    canRecheck: Boolean,
) {
    val actions = buildList {
        add(R.string.update_settings to options)
        if (canRecheck) add(R.string.check_again to recheck)
    }
    ActionMenu(show, dismiss, actions.map { stringResource(it.first) }) { index ->
        if (show) {
            dismiss()
            actions.getOrNull(index)?.second?.invoke()
        }
    }
}

@Composable
internal fun UiKit.DownloadBar(
    stage: UpdateStage, percent: Int, size: Long, error: String?,
    download: () -> Unit, install: () -> Unit,
) {
    val downloading = stage == UpdateStage.Downloading
    val amount by animateFloatAsState(
        if (downloading) percent / 100f else 0f,
        if (downloading) tween(80, easing = LinearEasing) else snap(),
        label = "softwareUpdateDownloadProgress",
    )
    val label = when (stage) {
        UpdateStage.Downloaded -> stringResource(R.string.install)
        UpdateStage.Downloading -> stringResource(R.string.download_percent, percent)
        UpdateStage.DownloadFailed -> stringResource(R.string.download_again)
        else -> if (size > 0) {
            stringResource(R.string.download_size, Formatter.formatShortFileSize(LocalContext.current, size))
        } else stringResource(R.string.download)
    }
    // Keep the button's backdrop and snow surface stable from download through installation.
    // Cancellation has its own toolbar action so the progress track retains its full width.
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp)) {
        UpdateMessage(error)
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            ProgressButton(
                label = label,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("updateAction")
                    .semantics {
                        if (downloading) progressBarRangeInfo = ProgressBarRangeInfo(percent / 100f, 0f..1f)
                    },
                materialModifier = Modifier.snowSurface(capsule = true),
                progress = if (downloading) ({ amount }) else null,
                click = {
                    when (stage) {
                        UpdateStage.Downloaded -> install()
                        UpdateStage.Available, UpdateStage.DownloadFailed -> download()
                        else -> Unit
                    }
                },
            )
        }
    }
}

@Composable
private fun UpdateSettings(kit: UiKit, session: UpdateSession) {
    kit.Group(null, listOf<Slot>(
        {
            kit.SwitchItem(stringResource(R.string.startup_prompt), session.startup,
                stringResource(R.string.startup_summary), change = session::setStartup)
        },
        {
            kit.Dropdown(
                stringResource(R.string.channel), UpdateChannel.entries.map { it.label },
                selected = session.channel.ordinal, enabled = session.stage != UpdateStage.Downloading,
            ) { session.selectChannel(UpdateChannel.entries[it]) }
        },
        {
            kit.Item(stringResource(R.string.build_type),
                summary = BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercaseChar() })
        },
    ))
}
