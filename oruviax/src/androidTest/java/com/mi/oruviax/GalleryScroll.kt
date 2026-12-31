package com.mi.oruviax

import android.content.Context
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.core.content.edit
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.mi.oruviax.ui.AppearanceStore
import com.mi.oruviax.ui.GalleryHost
import com.mi.oruviax.ui.update.SoftwareUpdates
import com.mi.oruviax.ui.update.UpdateSession

// performScrollTo only sees the scroll rectangle. A floating bar is a sibling above that rectangle.
// Move the control clear of the actual capsule before injecting real pointer input.
internal fun SemanticsNodeInteraction.scrollAboveBar(ui: SemanticsNodeInteractionsProvider) = apply {
    performScrollTo()
    val capsule = hasTestTag("standardBottomBarSurface") or hasTestTag("liquidBottomBarSurface") or
        hasTestTag("materialFloatingBarSurface") or hasTestTag("oruviaBottomBarSurface")
    val page = onAncestors().filterToOne(hasScrollAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
    // The expanding title can consume part of a scroll. Re-read the actual bounds after it settles.
    repeat(3) {
        val bar = ui.onAllNodes(capsule, useUnmergedTree = true).fetchSemanticsNodes().singleOrNull()
            ?.boundsInRoot ?: return@apply
        val node = fetchSemanticsNode()
        val bottom = node.positionInRoot.y + node.size.height
        if (bottom <= bar.top) return@apply
        check(it < 2) { "Control ${node.boundsInRoot} is still behind the floating bar $bar" }
        page.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            check(scroll(0f, bottom - bar.top + 1f))
        }
    }
}

internal class GalleryFixture(val store: AppearanceStore, private val restoration: StateRestorationTester) {
    fun recreate() = restoration.emulateSavedInstanceStateRestore()
}

internal fun AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>.openGallery(): GalleryFixture {
    val preferences = activity.getSharedPreferences("gallery_test_appearance", Context.MODE_PRIVATE)
    preferences.edit { clear() }
    val store = AppearanceStore(preferences)
    val updates by activity.viewModels<UpdateSession>()
    // MainActivity already installed a ComposeView. Remove that tree before the rule
    // installs its own content so state restoration never relaunches the real home page.
    runOnUiThread { activity.findViewById<ViewGroup>(android.R.id.content).removeAllViews() }
    val restoration = StateRestorationTester(this)
    restoration.setContent {
        GalleryHost(store) { kit, dark, back -> SoftwareUpdates(kit, dark, updates, back) }
    }
    onNodeWithTag("hero").assertExists()
    return GalleryFixture(store, restoration)
}
