package com.mi.oruviax.ui

import android.os.Build

internal fun deviceSystemProperty(key: String): String? = runCatching {
    Class.forName("android.os.SystemProperties")
        .getMethod("get", String::class.java, String::class.java)
        .invoke(null, key, "") as? String
}.getOrNull()?.trim()?.takeIf(String::isNotEmpty)

internal fun deviceMarketName(): String = deviceSystemProperty("ro.vendor.oplus.market.name") ?: Build.MODEL
