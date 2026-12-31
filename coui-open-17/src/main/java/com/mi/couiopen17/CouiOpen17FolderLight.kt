package com.mi.couiopen17

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.RenderEffect as ComposeEffect

// LauncherMaterialEffectUtils.BlurServiceEffectParams. Distances are physical
// pixels. The shader takes endpoints, while the launcher stores fade lengths.
internal enum class FolderLightProfile(
    near: Float, alpha: Float, nearFade: Float, farFade: Float, range: Float, offsetY: Float,
) {
    Small(2.5f, .3f, .3f, .3f, 20f, 75f),
    Tall(2f, .2f, .3f, .2f, 40f, 176f),
    Wide(2f, .3f, .4f, .4f, 40f, 60f),
    Large(2f, .3f, .3f, .25f, 40f, 120f);

    val edge = floatArrayOf(
        1f, 1f, 1f, near, near + 4.5f, 2f, 4f, alpha, .4f,
        .05f, .05f + nearFade, .05f, .05f + farFade, 0f, .8f, .5f,
    )
    val shadow = floatArrayOf(
        1f, 1f, 1f, .1f, 0f, .04f, range, 0f, offsetY, 1.2f, 1.8f, 10f, .5f, 9f, 4f, .5f,
    )
}

internal fun folderLightProfile(spanX: Int, spanY: Int) = when {
    spanX > 1 && spanY > 1 -> FolderLightProfile.Large
    spanX > 1 -> FolderLightProfile.Wide
    spanY > 1 -> FolderLightProfile.Tall
    else -> FolderLightProfile.Small
}

/** A+ evaluates the live blurred material. Cache only the shader and its
 * geometry, never a bitmap of the material. Null selects the B+ inset path. */
@Composable
fun rememberCouiOpen17FolderLight(spanX: Int, spanY: Int): ((Size, Float, Float) -> ComposeEffect?)? {
    if (menuContourForLevel(couiOpen17AnimationLevel) == MaterialContour.ReducedMenu) return null
    val shader = remember { runCatching { RuntimeShader(FolderFrameworkEdgeShader) }.getOrNull() } ?: return null
    val profile = folderLightProfile(spanX, spanY)
    return remember(shader, profile) {
        shader.setFloatUniform("u_edge", 1f)
        shader.setFloatUniform("u_shadow", 1f)
        shader.setFloatUniform("u_edgeArray", profile.edge)
        shader.setFloatUniform("u_shadowArray", profile.shadow)
        var lastSize = Size.Zero
        var lastRadius = -1f
        var lastWeight = -1f
        var cached: ComposeEffect? = null
        val effect: (Size, Float, Float) -> ComposeEffect? = { size, radius, weight ->
            if (size != lastSize || radius != lastRadius || weight != lastWeight) {
                shader.setFloatUniform("u_commonArray", floatArrayOf(
                    size.width, size.height, 0f, 0f, size.width, size.height,
                    radius, radius, radius, radius, weight, 1f,
                ))
                cached = RenderEffect.createRuntimeShaderEffect(shader, "material").asComposeRenderEffect()
                lastSize = size
                lastRadius = radius
                lastWeight = weight
            }
            cached
        }
        effect
    }
}
