package com.mi.oruviax.ui

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.test.platform.app.InstrumentationRegistry

// The host is MainActivity, but sample labels belong to the instrumentation APK.
private val galleryResources get() = InstrumentationRegistry.getInstrumentation().context.resources

internal fun galleryString(@StringRes id: Int, vararg args: Any): String =
    galleryResources.getString(id, *args)

internal fun galleryOptions(@ArrayRes id: Int) = galleryResources.getStringArray(id).toList()
