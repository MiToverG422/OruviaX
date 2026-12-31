package com.mi.oruviax

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.mi.oruviax.ui.intro.IntroActivity

// Disabling the launcher that owns a running screen finishes it even with DONT_KILL_APP.
// Hand the starting window and task to the permanent activity before drawing a frame.
open class Launcher : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = if (IntroActivity.pending(this)) IntroActivity::class.java else MainActivity::class.java
        startActivity(Intent(this, target).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        })
        finish()
    }
}

class ClassicLauncher : Launcher()

// Always enabled. The same fixed routing drops any extras supplied by an external caller.
class ModuleSettings : Launcher()
