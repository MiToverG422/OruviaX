package com.mi.oruviax.diagnostics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.oruviax.R
import com.mi.oruviax.ui.UiKit

private val CrashPart.title get() = when (this) {
    CrashPart.Summary -> R.string.report_overview
    CrashPart.Device -> R.string.report_device
    CrashPart.Exception -> R.string.report_exception
    CrashPart.Environment -> R.string.report_environment
    CrashPart.Logs -> R.string.report_log
    CrashPart.Threads -> R.string.report_threads
}

private fun CrashSection.preview(): String? {
    val line = when (kind) {
        CrashPart.Device -> text.lineSequence().firstOrNull()?.modelLabel()
        CrashPart.Exception -> text.lineSequence().firstOrNull()
        CrashPart.Summary -> text.lineSequence().firstOrNull()
        else -> null
    } ?: return null
    return if (line.length <= 90) line else line.take(89).trimEnd() + "…"
}

/** Separate the display into sections without changing the original clipboard/export payload. */
@Composable
internal fun ReportCard(kit: UiKit, section: CrashSection) {
    val part = section.kind
    var expanded by rememberSaveable(part) { mutableStateOf(part == CrashPart.Summary) }
    val preview = remember(section) { section.preview() }
    kit.ExpandableGroup(
        header = {
            kit.Item(stringResource(part.title), modifier = Modifier.testTag("report-$part").animateContentSize(tween(220)),
                summary = if (expanded) null else preview, onClick = { expanded = !expanded },
                trailing = { kit.ExpandArrow(expanded) })
        },
        body = { ReportBody(kit, section) },
        expanded = expanded,
    )
}

/** Keep even the largest thread dump inside a bounded card. Never measure a 128 KiB Text. */
@Composable
private fun ReportBody(kit: UiKit, section: CrashSection) {
    val pages = remember(section) { CrashText.chunks(section.text).ifEmpty { listOf("") } }
    var selected by rememberSaveable(section.kind) { mutableIntStateOf(0) }
    val page = selected.coerceIn(pages.indices)
    Column(Modifier.fillMaxWidth()) {
        if (pages.size > 1) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                ReportStep(kit, R.string.report_previous, page > 0) { selected = page - 1 }
                BasicText("${page + 1} / ${pages.size}", style = kit.bodyMedium.copy(color = kit.palette.secondary))
                ReportStep(kit, R.string.report_next, page < pages.lastIndex) { selected = page + 1 }
            }
        }
        val raw = when (section.kind) {
            CrashPart.Exception, CrashPart.Threads, CrashPart.Logs -> true
            else -> false
        }
        val textStyle = kit.bodyMedium.copy(
            color = kit.palette.foreground,
            fontFamily = if (raw) FontFamily.Monospace else kit.bodyMedium.fontFamily,
            fontSize = if (raw) 12.sp else 14.sp, lineHeight = if (raw) 18.sp else 21.sp,
            textDirection = TextDirection.Ltr,
        )
        AnimatedContent(page, label = "reportPage", transitionSpec = {
            val sign = if (targetState > initialState) 1 else -1
            (fadeIn(tween(170)) + slideInHorizontally(tween(220)) { sign * it / 12 }) togetherWith
                (fadeOut(tween(110)) + slideOutHorizontally(tween(165)) { -sign * it / 12 })
        }) { index ->
            val text = pages[index].trimEnd('\n')
            val body = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)
                .testTag("reportText-${section.kind}")
            if (section.kind == CrashPart.Summary || section.kind == CrashPart.Device) {
                ReportFields(kit, section.kind, text, body)
            } else {
                SelectionContainer { BasicText(text, body, style = textStyle) }
            }
        }
    }
}

@Composable
private fun ReportStep(kit: UiKit, label: Int, enabled: Boolean, click: () -> Unit) {
    Box(Modifier.heightIn(min = 44.dp).clickable(enabled = enabled, role = Role.Button, onClick = click)
        .padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        BasicText(stringResource(label), style = kit.bodyMedium.copy(fontWeight = FontWeight.Medium,
            color = if (enabled) kit.palette.primary else kit.palette.secondary.copy(alpha = .48f)))
    }
}
