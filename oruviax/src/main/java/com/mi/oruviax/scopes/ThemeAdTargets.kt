package com.mi.oruviax.scopes

import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** 17.27's v$c is local to v.b(...). Only v$i appears in v.getDeclaredClasses(). */
internal fun splashLifecycleTask(request: Method, local: Class<*>?): Constructor<*>? {
    val manager = request.declaringClass
    val activity = request.parameterTypes.firstOrNull() ?: return null
    fun constructor(type: Class<*>): Constructor<*>? {
        if (!Runnable::class.java.isAssignableFrom(type) || Modifier.isAbstract(type.modifiers)) return null
        return type.declaredConstructors.singleOrNull { it.parameterTypes.contentEquals(arrayOf(manager, activity)) }
    }
    val task = if (local != null && local.enclosingMethod == request) constructor(local) else null
    val match = task ?: manager.declaredClasses.mapNotNull(::constructor).singleOrNull()
    return match?.apply { isAccessible = true }
}

/** An obfuscated zero-argument method is insufficient to identify a campaign banner. */
internal fun floatingBannerMethod(view: Class<*>, imageView: Class<*>): Method? {
    fun instanceMethod(name: String, result: Class<*>) = view.declaredMethods.singleOrNull {
        it.name == name && it.parameterCount == 0 && it.returnType == result &&
            !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers)
    }
    instanceMethod("getFloatImageView", imageView) ?: return null
    instanceMethod("getFloatImageViewCloseIcon", imageView) ?: return null
    return instanceMethod("m", Void.TYPE)?.apply { isAccessible = true }
}

// Each detail slot has its own code space. The same bar also carries coupons
// (10) and vouchers (18). Phone cases use a separate photo-print payload.
internal class DetailPromotion private constructor(private val payload: Class<*>, private vararg val codes: Int) {
    private val getCode = payload.getMethod("getCode").also {
        check(it.returnType == Integer.TYPE && !Modifier.isStatic(it.modifiers))
    }

    fun matchCode(value: Any?): Int? {
        if (!payload.isInstance(value)) return null
        return try {
            (getCode.invoke(value) as Int).takeIf { it in codes }
        } catch (_: ReflectiveOperationException) {
            null
        }
    }

    companion object {
        fun corner(richImage: Class<*>) = DetailPromotion(richImage, 1069, 3059)
        fun merchandise(photoPrint: Class<*>) = DetailPromotion(photoPrint, 1139)
        // VIP upsell, task ad, app distribution, brand ad and standard big/small ad.
        fun bar(horizontal: Class<*>) = DetailPromotion(horizontal, 9, 11, 15, 17, 201, 202)
    }
}

/** Preserve the store's list, paging cache and row identities when no ad matches. */
internal inline fun List<*>.withoutThemeAds(isAd: (Any) -> Boolean): List<*> {
    var kept: ArrayList<Any?>? = null
    for ((index, row) in withIndex()) {
        if (row != null && isAd(row)) {
            if (kept == null) kept = ArrayList(subList(0, index))
        } else kept?.add(row)
    }
    return kept ?: this
}

// The dynamic theme card split marks these code/payload pairs AD or BLUR_AD.
// Ordinary app and image rows can have the same payload, in a different wrapper.
internal class WaterfallAds(
    private val wrapper: Class<*>,
    private val app: Class<*>?,
    private val image: Class<*>?,
    private val ad: Class<*>?,
) {
    private val getCard = wrapper.getMethod("getCard")
    private val getCode = wrapper.getMethod("getCode")

    fun matches(row: Any): Boolean {
        if (!wrapper.isInstance(row)) return false
        return try {
            when (getCode.invoke(row)) {
                301, 302 -> app?.isInstance(getCard.invoke(row)) == true
                303, 304 -> image?.isInstance(getCard.invoke(row)) == true
                305 -> ad?.isInstance(getCard.invoke(row)) == true
                else -> false
            }
        } catch (_: ReflectiveOperationException) {
            false
        }
    }
}
