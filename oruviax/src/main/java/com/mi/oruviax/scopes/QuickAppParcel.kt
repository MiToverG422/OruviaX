package com.mi.oruviax.scopes

import java.net.URI
import java.net.URLDecoder

/** Links produced by the parcel card, not a general handler for Quick App URLs. */
internal object QuickAppParcel {
    const val APP = "com.nearme.quickapp.express"
    private const val PAGES = "hap://app/$APP/pages/"
    private const val SEARCH = "${PAGES}expressSearch"
    private const val MARKER = "__nomini"
    private val code = Regex("(?:[0-9]{10,24}|[A-Za-z]{2}[0-9]{9,20})")
    private val cardNumber = Regex(
        "(?:^|[?&\\s])(?:expressNo|mailNo|waybillNo|trackingNo|billNo)=([a-z0-9]{10,24})(?=$|[&#\\s])",
        RegexOption.IGNORE_CASE,
    )
    private val trackingLabels = listOf("waybill", "express", "mail", "tracking", "billno", "bill_no", "kuaidi")

    private fun number(raw: String?) = raw?.trim()?.takeIf(code::matches)
    fun expressPage(uri: String?) = uri?.startsWith("hap://app/$APP/") == true
    fun destination(value: String?): String {
        val tracking = number(value) ?: return "${PAGES}expressList"
        return "$SEARCH?expressNo=$tracking&waybillno=$tracking&$MARKER=$tracking"
    }

    private fun query(link: String?): Map<String, String> = runCatching {
        val raw = link?.let(::URI)?.rawQuery ?: return emptyMap()
        raw.split('&').mapNotNull { part ->
            if ('=' !in part) return@mapNotNull null
            URLDecoder.decode(part.substringBefore('='), "UTF-8").lowercase() to
                URLDecoder.decode(part.substringAfter('='), "UTF-8")
        }.toMap()
    }.getOrDefault(emptyMap())

    fun pendingNumber(link: String?): String? =
        if (link?.startsWith("$SEARCH?") == true) number(query(link)[MARKER]) else null

    fun platformLink(link: String?): String? {
        if (link == null || !link.startsWith("hap://app/") || expressPage(link) ||
            link.removePrefix("hap://app/").substringBefore('?').isBlank()) return null
        val values = query(link)
        return (number(values["waybillno"]) ?: number(values["expressno"]))?.let(::destination)
    }

    fun cardLink(link: String?, keys: Set<String>, read: (String) -> String?): String? {
        if (expressPage(link)) return null
        if (read("HAP_PACKAGE") != APP && read("EXTRA_CALLING_QUICK_PKG") != APP &&
            read("EXTRA_CALLING_PKG") != APP && read("EXTRA_FROM")?.contains(APP) != true) return null
        fun matches(key: String) = trackingLabels.any { key.contains(it, ignoreCase = true) }
        val tracking = query(link).entries.firstNotNullOfOrNull { (key, value) ->
            if (matches(key)) number(value) else null
        } ?: keys.firstNotNullOfOrNull { if (matches(it)) number(read(it)) else null }
        return destination(tracking)
    }

    fun miniProgram(fields: List<String>, fromCard: Boolean): String? {
        if (!fromCard && fields.none { it.contains("sceneid=card", ignoreCase = true) }) return null
        val tracking = fields.firstNotNullOfOrNull { value ->
            cardNumber.findAll(value).firstNotNullOfOrNull { number(it.groupValues[1]) }
        }
        if (tracking == null && fields.none { it.contains(APP) }) return null
        return destination(tracking)
    }
}
