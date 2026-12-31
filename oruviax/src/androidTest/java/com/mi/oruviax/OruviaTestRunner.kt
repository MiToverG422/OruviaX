package com.mi.oruviax

import android.app.Application
import android.content.Context
import androidx.annotation.Keep
import androidx.core.content.edit
import androidx.test.runner.AndroidJUnitRunner
import com.mi.oruviax.access.AccessController
import com.mi.oruviax.access.Activation
import com.mi.oruviax.access.OruviaApplication
import com.mi.oruviax.access.RootState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Only present in the test APK. Tests never grant access to the installed app or invoke su. */
class OruviaTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, IsolatedApplication::class.java.name, context)
}

@Keep
internal class IsolatedApplication : OruviaApplication() {
    private val defaultSession by lazy {
        val prefs = getSharedPreferences("instrumented_welcome", MODE_PRIVATE)
        prefs.edit {
            clear()
            putBoolean("intro_watched", true)
            putInt("activation_version", Activation.VERSION)
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        Activation(prefs, AccessController(scope, probe = { RootState.Unchecked }))
    }

    var fixture: Activation? = null
    override val activation get() = fixture ?: defaultSession
}
