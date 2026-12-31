package com.mi.oruviax.scopes

import org.junit.Assert.*
import org.junit.Test

class ThemeAdTargetsTest {
    private class Page { var registered = false }

    private class Current {
        fun request(page: Page): Class<*> {
            class LocalTask(val owner: Current, val target: Page) : Runnable {
                override fun run() { target.registered = true }
            }
            return LocalTask(this, page).javaClass
        }

        fun other(page: Page): Class<*> {
            class Unrelated(val owner: Current, val target: Page) : Runnable {
                override fun run() = error("wrong callback")
            }
            return Unrelated(this, page).javaClass
        }
    }

    private class Legacy {
        fun request(page: Page) = page.registered
        inner class Task(val page: Page) : Runnable {
            override fun run() { page.registered = true }
        }
    }

    private class Ambiguous {
        fun request(page: Page) = page.registered
        inner class First(val page: Page) : Runnable { override fun run() = Unit }
        inner class Second(val page: Page) : Runnable { override fun run() = Unit }
    }

    private fun requestOf(type: Class<*>) = type.getDeclaredMethod("request", Page::class.java)

    @Test fun methodLocalTaskCanBeUsedWithoutBeingAMemberClass() {
        val owner = Current()
        val page = Page()
        val local = owner.request(page)
        assertFalse(local in Current::class.java.declaredClasses)
        val task = checkNotNull(splashLifecycleTask(requestOf(Current::class.java), local))
        (task.newInstance(owner, page) as Runnable).run()
        assertTrue(page.registered)
    }

    @Test fun missingOrUnrelatedTasksLeaveTheNativeRequestAlone() {
        val request = requestOf(Current::class.java)
        assertNull(splashLifecycleTask(request, null))
        assertNull(splashLifecycleTask(request, Current().other(Page())))
        assertNull(splashLifecycleTask(requestOf(Ambiguous::class.java), null))
    }

    @Test fun legacyMemberTaskStillRuns() {
        val page = Page()
        val task = checkNotNull(splashLifecycleTask(requestOf(Legacy::class.java), null))
        (task.newInstance(Legacy(), page) as Runnable).run()
        assertTrue(page.registered)
    }

    private class Image
    private class Banner {
        fun getFloatImageView() = Image()
        fun getFloatImageViewCloseIcon() = Image()
        fun m() = Unit
    }
    private class OrdinaryImage {
        fun getFloatImageView() = Image()
        fun m() = Unit
    }
    private class ChangedBanner {
        fun getFloatImageView() = Image()
        fun getFloatImageViewCloseIcon() = Image()
        fun m() = true
    }

    @Test fun showRequiresTheBannerImageCloseIconAndExactSignature() {
        val image = Image::class.java
        assertEquals(Banner::class.java.getDeclaredMethod("m"), floatingBannerMethod(Banner::class.java, image))
        assertNull(floatingBannerMethod(Banner::class.java, String::class.java))
        assertNull(floatingBannerMethod(OrdinaryImage::class.java, image))
        assertNull(floatingBannerMethod(ChangedBanner::class.java, image))
    }

    private class App
    private class Ad
    private open class Item(val code: Int)
    private class RichImage(code: Int) : Item(code)
    private class PhotoPrint(code: Int) : Item(code)
    private class Horizontal(val code: Int)
    private class Unreadable { fun getCode(): Int = error("bad data") }

    @Test fun detailCornerChecksBothThePayloadAndTheSlotCode() {
        val corner = DetailPromotion.corner(RichImage::class.java)
        assertEquals(1069, corner.matchCode(RichImage(1069)))
        assertNull(corner.matchCode(Item(1069)))
        assertEquals(3059, corner.matchCode(RichImage(3059)))
        assertNull(corner.matchCode(RichImage(1139)))
        assertNull(corner.matchCode(null))
        val merchandise = DetailPromotion.merchandise(PhotoPrint::class.java)
        assertEquals(1139, merchandise.matchCode(PhotoPrint(1139)))
        assertNull(merchandise.matchCode(PhotoPrint(1069)))
        assertNull(merchandise.matchCode(Item(1139)))
    }

    @Test fun detailAdBarsLeaveCouponsVouchersAndOtherActionsAlone() {
        val bar = DetailPromotion.bar(Horizontal::class.java)
        for (code in listOf(9, 11, 15, 17, 201, 202)) assertEquals(code, bar.matchCode(Horizontal(code)))
        for (code in listOf(0, 10, 13, 14, 16, 18, 203, 1069)) assertNull(bar.matchCode(Horizontal(code)))
        assertNull(bar.matchCode(RichImage(202)))
        assertNull(bar.matchCode(null))
        assertNull(DetailPromotion.bar(Unreadable::class.java).matchCode(Unreadable()))
    }

    private open class Wrapped(code: Int, open val card: Any?) : Item(code)
    private class Broken : Wrapped(305, null) {
        override val card: Any get() = error("unavailable")
    }
    private val waterfall = WaterfallAds(Wrapped::class.java, App::class.java, Image::class.java, Ad::class.java)

    @Test fun waterfallAdsAreRemovedBeforeLayoutWithoutMutatingCachedRows() {
        val ordinary = Wrapped(201, App())
        val picture = Wrapped(1, Image())
        val feed = listOf(Wrapped(305, Ad()), ordinary, Wrapped(301, App()), Wrapped(302, App()),
            null, picture, Wrapped(303, Image()), ordinary, Wrapped(304, Image()))
        val kept = feed.withoutThemeAds(waterfall::matches)
        assertEquals(listOf(ordinary, null, picture, ordinary), kept)
        assertEquals(9, feed.size)
        assertSame(picture, kept[2])
        assertTrue(listOf(Wrapped(305, Ad())).withoutThemeAds(waterfall::matches).isEmpty())
    }

    @Test fun wrongPayloadUnknownRowsAndUnreadableCardsKeepTheOriginalList() {
        val mixed = listOf(Item(305), null, Wrapped(301, Image()), Wrapped(304, App()),
            Wrapped(305, App()), Wrapped(305, null), Broken(), Wrapped(501, Ad()), Image())
        assertSame(mixed, mixed.withoutThemeAds(waterfall::matches))
    }
}
