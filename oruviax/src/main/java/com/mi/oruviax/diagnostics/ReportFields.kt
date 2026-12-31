package com.mi.oruviax.diagnostics

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.oruviax.R
import com.mi.oruviax.ui.UiKit
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Format only the visible copy. The archive retains exact identifiers, timestamps and byte counts.
internal fun String.modelLabel(): String {
    val model = removePrefix("Device: ")
    val brand = model.substringBefore(' ')
    val remainder = model.substringAfter(' ', "")
    return if (brand.equals(remainder.substringBefore(' '), ignoreCase = true)) remainder else model
}

private val memoryLine = Regex("""free=(\d+), total=(\d+), max=(\d+)(?: bytes)?""")
private val detailSeparator = Regex("""[,;] (?=(?:board|hardware|device|API|patch)=)""")
private val localTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

private fun Context.reportFields(kind: CrashPart, text: String): List<Pair<String, String>> = buildList {
    fun field(label: Int, value: String) { add(getString(label) to value) }
    val lines = text.lines()
    val hasVersion = lines.first().startsWith("OruviaX ") || lines.first().startsWith("ONextBox ")
    for (line in lines) {
        val label = line.substringBefore(": ")
        val value = line.substringAfter(": ")
        when {
            line.isBlank() -> continue
            kind == CrashPart.Summary -> when {
                hasVersion && line == lines.first() -> field(
                    if ("Demo: true" in lines) R.string.crash_demo else R.string.crash_report, line)
                hasVersion && (line == "Demo: true" || line == "Demo: false") -> continue
                label == "Report" -> field(R.string.report_id, value)
                label == "Time" -> field(R.string.report_time, runCatching {
                    localTime.format(Instant.parse(value).atZone(ZoneId.systemDefault()))
                }.getOrDefault(value))
                label == "Process" -> field(R.string.report_process, value)
                label == "Thread" -> field(R.string.report_thread, value)
                else -> add("" to line)
            }
            label == "Device" -> field(R.string.report_model, line.modelLabel())
            label == "Product" || label == "Android" -> {
                val parts = value.split(detailSeparator)
                if (label == "Product") field(R.string.report_product, parts.first())
                else add(label to parts.first())
                for (part in parts.drop(1)) {
                    val detail = part.substringAfter('=')
                    when (val key = part.substringBefore('=')) {
                        "device" -> field(R.string.report_device_code, detail)
                        "board" -> field(R.string.report_board, detail)
                        "hardware" -> field(R.string.report_hardware, detail)
                        "patch" -> field(R.string.report_patch, detail)
                        else -> add(key to detail)
                    }
                }
            }
            label == "Build" -> field(R.string.report_build, value)
            label == "Fingerprint" -> field(R.string.report_fingerprint, value)
            label == "ABIs" -> add("ABI" to value)
            label == "Kernel" -> field(R.string.report_kernel, value)
            label == "Memory" -> {
                val bytes = memoryLine.matchEntire(value)?.groupValues?.drop(1)?.mapNotNull(String::toLongOrNull)
                val labels = listOf(R.string.report_free, R.string.report_total, R.string.report_max)
                val sizes = if (bytes?.size == labels.size) labels.zip(bytes).joinToString("\n") { (id, size) ->
                    "${getString(id)} ${Formatter.formatShortFileSize(this@reportFields, size)}"
                } else value
                field(R.string.report_heap, sizes)
            }
            else -> add("" to line)
        }
    }
}

@Composable
internal fun ReportFields(kit: UiKit, kind: CrashPart, text: String, modifier: Modifier) {
    val context = LocalContext.current
    val fields = remember(kind, text, context, LocalConfiguration.current) { context.reportFields(kind, text) }
    val style = kit.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp)
    val labelStyle = style.copy(color = kit.palette.secondary)
    val valueStyle = style.copy(color = kit.palette.foreground, textDirection = TextDirection.ContentOrLtr)
    SelectionContainer {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            for ((name, value) in fields) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (name.isNotEmpty()) BasicText(name, Modifier.weight(.32f), style = labelStyle)
                    BasicText(value, Modifier.weight(.68f), style = valueStyle)
                }
            }
        }
    }
}
