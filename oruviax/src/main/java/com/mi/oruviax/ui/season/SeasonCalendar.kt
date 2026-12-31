package com.mi.oruviax.ui.season

import android.app.LocaleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.LocalDate
import java.time.ZoneId

private fun Context.localCalendar(): SeasonCalendar {
    val zone = ZoneId.systemDefault()
    // A user can pick an app language with a region unrelated to their system region.
    val country = getSystemService(LocaleManager::class.java)?.systemLocales?.get(0)?.country.orEmpty()
    return SeasonCalendar(LocalDate.now(zone), inferSeasonDivision(zone.id, country))
}

/** Android broadcasts the local date rollover. Recheck missed changes on every resume. */
@Composable
internal fun rememberSeasonCalendar(): SeasonCalendar {
    val context = LocalContext.current
    var calendar by remember(context) { mutableStateOf(context.localCalendar()) }
    LifecycleResumeEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                calendar = context.localCalendar()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_LOCALE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        calendar = context.localCalendar()
        onPauseOrDispose { context.unregisterReceiver(receiver) }
    }
    return calendar
}
