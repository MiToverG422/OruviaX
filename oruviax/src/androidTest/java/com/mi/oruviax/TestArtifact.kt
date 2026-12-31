package com.mi.oruviax

import android.app.Instrumentation
import android.content.Context
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

// Only redirect requested diagnostics. Keep the screenshot flags and private cache defaults.
private val exportDirectory: File? by lazy {
    if (InstrumentationRegistry.getArguments().getString("exportShots") != "1") return@lazy null
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val directory = checkNotNull(instrumentation.targetContext.getExternalFilesDir("test-artifacts")) {
        "External app storage unavailable for test artifacts"
    }
    instrumentation.sendStatus(2, Bundle().apply {
        putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\nTest artifacts: ${directory.absolutePath}\n")
    })
    directory
}

internal fun Context.testArtifact(name: String): File = (exportDirectory ?: cacheDir).resolve(name)
