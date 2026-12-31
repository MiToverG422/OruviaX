package com.mi.oruviax.ui.intro

import android.animation.ValueAnimator
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.widget.Toast
import android.view.accessibility.AccessibilityManager
import android.view.animation.LinearInterpolator
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.animation.doOnEnd
import androidx.core.content.edit
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.mi.oruviax.access.Activation.Companion.AGREEMENT_DRAFT
import com.mi.oruviax.access.activation
import com.mi.oruviax.ui.AGREEMENT_REVISION
import com.mi.oruviax.ui.LocalAccess
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.mi.oruviax.AppIconSwitcher
import com.mi.oruviax.MainActivity
import com.mi.oruviax.R
import com.mi.oruviax.icons
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.AppearanceStore
import com.mi.oruviax.ui.AppLanguage
import com.mi.oruviax.ui.applyLanguage
import com.mi.oruviax.ui.selection
import com.mi.oruviax.ui.UiStyle
import kotlin.math.abs

/** Only the page name is persisted. Position is continuous so Back can retrace a transition. */
internal enum class IntroStep {
    Mark, Language, Theme, Colors, Icons, Navigation, Agreements, Permissions;

    val position get() = ordinal.toFloat()
    val previous get() = entries[(ordinal - 1).coerceAtLeast(0)]
    val next get() = entries.getOrNull(ordinal + 1)

    companion object {
        fun restore(name: String?, wasLanguage: Boolean): IntroStep =
            entries.firstOrNull { it.name == name } ?: if (wasLanguage) Language else Mark
    }
}

internal class IntroActivity : ComponentActivity() {
    private lateinit var scene: IntroView
    private val replay by lazy { intent.getBooleanExtra(Replay, false) }
    private val preferences by lazy { activation.preferences }
    private val rechecking by lazy { !replay && activation.introduced }
    private var confirming: Job? = null
    private val appearanceStore by lazy { AppearanceStore(getSharedPreferences("appearance", MODE_PRIVATE)) }
    private val icons by lazy { AppIconSwitcher(this) }
    private val locales by lazy { requireNotNull(getSystemService(LocaleManager::class.java)) }
    private var selection by mutableStateOf(AppLanguage.System)
    private var appearance by mutableStateOf(Appearance())
    private var progress by mutableFloatStateOf(0f)
    private var enabled by mutableStateOf(false)
    private var agreementAccepted by mutableStateOf(false)
    private var step = IntroStep.Mark
    private val atUpgradeStart get() = rechecking && step == IntroStep.Agreements
    private var leaving = false
    private var prepared = false
    private var animator: ValueAnimator? = null
    private var seeking = false

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackStarted(backEvent: BackEventCompat) {
            if (atUpgradeStart || !enabled || leaving) return
            seeking = true
            render(step.position, moving = true)
        }

        override fun handleOnBackProgressed(backEvent: BackEventCompat) {
            if (seeking) render(step.position - backEvent.progress, moving = true)
        }

        override fun handleOnBackCancelled() {
            if (seeking) {
                seeking = false
                transition(step, 270L)
            }
        }

        override fun handleOnBackPressed() {
            if (seeking || enabled) previous()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val bars = WindowInsetsControllerCompat(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        selection = locales.selection()
        val resume = !replay && (preferences.contains(Step) || preferences.contains(Language))
        val restored = when {
            savedInstanceState != null -> IntroStep.restore(savedInstanceState.getString(Step),
                savedInstanceState.getBoolean(Language))
            rechecking -> IntroStep.Permissions
            resume -> IntroStep.restore(preferences.getString(Step, null), preferences.getBoolean(Language, false))
            else -> IntroStep.Mark
        }
        // Old versions could save the permissions page without ever asking for agreement.
        agreementAccepted = when {
            savedInstanceState != null -> savedInstanceState.getString(AGREEMENT_DRAFT) == AGREEMENT_REVISION
            replay || restored != IntroStep.Permissions -> false
            else -> preferences.getString(AGREEMENT_DRAFT, null) == AGREEMENT_REVISION
        }
        step = if (restored == IntroStep.Permissions && !agreementAccepted) IntroStep.Agreements else restored
        val start = savedInstanceState?.getFloat(Position) ?: if (resume || rechecking) IntroTiming.Finish else 0f
        scene = IntroView(this, start, ::preparePages, ::advance)
        lifecycleScope.launch {
            activation.access.snapshot.collect { status ->
                scene.allowCompletion(replay || (enabled && !leaving && status.ready),
                    checking = confirming?.isActive == true)
            }
        }
        onBackPressedDispatcher.addCallback(this, back)
        setContentView(scene)
        if (step != IntroStep.Mark) {
            preparePages()
            render(step.position, moving = false)
        }
    }

    private fun preparePages() {
        if (prepared || isDestroyed) return
        prepared = true
        // Only a brand-new setup starts in Oruvia. Replays and upgrades keep the user's design.
        appearance = if (!replay && getSharedPreferences("appearance", MODE_PRIVATE).all.isEmpty())
            appearanceStore.read(UiStyle.ORUVIA) else appearanceStore.read()
        scene.language.visibility = View.INVISIBLE
        scene.language.setContent {
            CompositionLocalProvider(LocalAccess provides activation.access) {
                IntroPages(selection, appearance, { progress }, enabled, ::select,
                    ::stylePreview, ::changeAppearance, ::previous, scene::buttonColors,
                    agreementAccepted, ::changeAgreement)
            }
        }
    }

    private fun select(language: AppLanguage) {
        if (!enabled || step != IntroStep.Language || selection == language || leaving) return
        scene.feedback(.33f, .20f)
        locales.applyLanguage(language)
        selection = locales.selection()
    }

    private fun stylePreview(style: UiStyle): Appearance =
        if (style == appearance.style) appearance else appearanceStore.read(style).copy(mode = appearance.mode)

    private fun changeAppearance(next: Appearance) {
        if (!enabled || step !in IntroStep.Theme..IntroStep.Navigation || appearance == next || leaving) return
        if (next.icons != appearance.icons && !icons.switchTo(next.icons)) {
            Toast.makeText(this, R.string.classic_icon_switch_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val changedStyle = next.style != appearance.style || next.mode != appearance.mode
        appearance = next
        appearanceStore.save(appearance)
        if (changedStyle) scene.feedback(.33f, .20f)
    }

    private fun changeAgreement(checked: Boolean) {
        if (!enabled || step != IntroStep.Agreements || leaving || agreementAccepted == checked) return
        agreementAccepted = checked
        scene.revealLanguage(progress, moving = false, agreementAccepted = checked)
    }

    private fun advance() {
        if (leaving || animator != null || seeking) return
        if (step >= IntroStep.Agreements && !agreementAccepted) return
        val opening = step == IntroStep.Mark
        if (opening) {
            scene.stopLoop()
            preparePages()
        } else if (!enabled) return
        if (opening) scene.feedback(.72f, .55f) else scene.feedback(.51f, .36f)
        val next = step.next
        if (next != null) {
            transition(next, if (opening) 800L else 350L)
            return
        }
        if (replay) {
            // Replay only dismisses this non-exported Activity. It cannot grant entry.
            finish()
            return
        }
        if (step != IntroStep.Permissions || !activation.access.snapshot.value.ready) return
        enabled = false
        scene.allowCompletion(false, checking = true)
        confirming = lifecycleScope.launch {
            if (!activation.complete()) {
                render(step.position, moving = false)
                Toast.makeText(this@IntroActivity, R.string.access_required, Toast.LENGTH_SHORT).show()
                return@launch
            }
            leaving = true
            if (!rechecking && appearanceStore.read() != appearance) appearanceStore.save(appearance)
            startActivity(Intent(this@IntroActivity, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
            finish()
        }
    }

    private fun previous() {
        if (step == IntroStep.Mark || animator != null || leaving || (!enabled && !seeking)) return
        if (atUpgradeStart) {
            finish()
            return
        }
        seeking = false
        transition(step.previous, if (step == IntroStep.Language) 560L else 350L)
    }

    private fun render(value: Float, moving: Boolean) {
        progress = value.coerceIn(0f, IntroStep.Permissions.position)
        enabled = !moving && step != IntroStep.Mark
        back.isEnabled = moving || step != IntroStep.Mark
        scene.allowCompletion(replay || (enabled && !leaving && activation.access.snapshot.value.ready))
        scene.revealLanguage(progress, moving, agreementAccepted)
    }

    private fun transition(to: IntroStep, durationMs: Long) {
        val betweenPages = step != IntroStep.Mark && to != IntroStep.Mark && progress >= 1f
        if (step != to) {
            step = to
            if (!replay) preferences.edit {
                putString(Step, step.name)
                if (step == IntroStep.Permissions && agreementAccepted) putString(AGREEMENT_DRAFT, AGREEMENT_REVISION)
                else remove(AGREEMENT_DRAFT)
            }
        }
        val target = to.position
        val distance = abs(progress - target)
        if (distance < .001f || !ValueAnimator.areAnimatorsEnabled() ||
            getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true) {
            render(target, moving = false)
            return
        }
        render(progress, moving = true)
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = (durationMs * distance).toLong().coerceAtLeast(90L)
            interpolator = if (betweenPages) android.view.animation.PathInterpolator(.3f, 0f, .1f, 1f)
                else LinearInterpolator()
            addUpdateListener { render(it.animatedValue as Float, moving = true) }
            doOnEnd {
                animator = null
                render(target, moving = false)
            }
        }
        animator?.start()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        selection = locales.selection()
    }

    override fun onResume() {
        super.onResume()
        selection = locales.selection()
        scene.resume()
    }

    override fun onStop() {
        if (!replay && !leaving && !isChangingConfigurations) activation.access.onSetupBackgrounded()
        super.onStop()
    }

    override fun onPause() {
        scene.pause()
        if (confirming?.isActive == true && !leaving) {
            confirming?.cancel()
            render(step.position, moving = false)
        }
        if (seeking) {
            seeking = false
            render(step.position, moving = false)
        }
        animator?.end()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putFloat(Position, scene.seconds)
        outState.putString(Step, step.name)
        if (agreementAccepted) outState.putString(AGREEMENT_DRAFT, AGREEMENT_REVISION)
        super.onSaveInstanceState(outState)
    }

    companion object {
        private const val Language = "language_open"
        private const val Step = "intro_step"
        private const val Replay = "intro_replay"
        private const val Position = "intro_position"

        fun pending(context: Context) = !context.activation.completed

        fun replay(context: Context) = Intent(context, IntroActivity::class.java).putExtra(Replay, true)
    }
}
