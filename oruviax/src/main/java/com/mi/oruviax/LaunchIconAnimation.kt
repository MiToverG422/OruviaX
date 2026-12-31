package com.mi.oruviax

import android.animation.ValueAnimator
import android.view.animation.PathInterpolator
import android.window.SplashScreenView
import androidx.activity.ComponentActivity
import androidx.core.animation.doOnEnd
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlin.math.roundToInt

// On .301, transferring an animated SplashScreenView also transfers its SurfaceView.
// That requests transparent regions for the entire lifetime of the Activity's ViewRoot.
// Let the system own the animated gear and fade just the launch color in our decor.
internal fun ComponentActivity.fadeFromSystemSplash(onVisibilityChanged: (Boolean) -> Unit) {
    if (!ValueAnimator.areAnimatorsEnabled()) return
    onVisibilityChanged(true)
    val decor = window.decorView
    decor.doOnPreDraw {
        if (isFinishing || isDestroyed || !ValueAnimator.areAnimatorsEnabled()) {
            onVisibilityChanged(false)
            return@doOnPreDraw
        }
        val cover = getColor(R.color.launch).toDrawable()
        cover.setBounds(0, 0, decor.width, decor.height)
        decor.overlay.add(cover)
        val fade = launchFade { alpha -> cover.alpha = (255 * alpha).roundToInt() }
        fade.doOnEnd {
            decor.overlay.remove(cover)
            onVisibilityChanged(false)
        }
        fade.start()
    }
}

private fun launchFade(onAlpha: (Float) -> Unit) = ValueAnimator.ofFloat(1f, 0f).apply {
    duration = 180L
    interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
    addUpdateListener { onAlpha(it.animatedValue as Float) }
}

internal fun ComponentActivity.installLaunchIconAnimation(onVisibilityChanged: (Boolean) -> Unit) {
    if (!ValueAnimator.areAnimatorsEnabled()) return
    splashScreen.setOnExitAnimationListener { view ->
        splashScreen.clearOnExitAnimationListener()
        if (isFinishing || isDestroyed || !ValueAnimator.areAnimatorsEnabled()) {
            view.remove()
            return@setOnExitAnimationListener
        }

        onVisibilityChanged(true)
        val background = view.background?.mutate()
        val layers = view.children.toList()
        val fade = launchFade { alpha ->
            background?.alpha = (255 * alpha).roundToInt()
            layers.forEach { layer -> layer.alpha = alpha }
        }
        val startFade = Runnable { fade.start() }
        val cleanup = object : DefaultLifecycleObserver {
            fun finish() {
                lifecycle.removeObserver(this)
                view.removeCallbacks(startFade)
                fade.removeAllListeners()
                fade.cancel()
                view.remove()
                onVisibilityChanged(false)
            }

            override fun onStop(owner: LifecycleOwner) = finish()
            override fun onDestroy(owner: LifecycleOwner) = finish()
        }
        lifecycle.addObserver(cleanup)
        fade.doOnEnd { cleanup.finish() }
        view.postDelayed(startFade, view.remainingIconMillis())
    }
}

// Android starts the animated vector before the first app frame is ready.
private fun SplashScreenView.remainingIconMillis(): Long {
    val duration = iconAnimationDuration?.toMillis() ?: return 0L
    val start = iconAnimationStart?.toEpochMilli() ?: return 0L
    return (duration - (System.currentTimeMillis() - start)).coerceIn(0L, duration)
}
