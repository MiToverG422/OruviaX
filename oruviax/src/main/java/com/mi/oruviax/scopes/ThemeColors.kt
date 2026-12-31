package com.mi.oruviax.scopes

import android.content.Context
import android.content.res.ColorStateList
import androidx.annotation.AttrRes

/** An optional color attribute can be absent from an older host theme. */
internal fun Context.themeColors(@AttrRes attribute: Int): ColorStateList? {
    if (attribute == 0) return null
    val colors = obtainStyledAttributes(intArrayOf(attribute))
    return try { colors.getColorStateList(0) } finally { colors.recycle() }
}
