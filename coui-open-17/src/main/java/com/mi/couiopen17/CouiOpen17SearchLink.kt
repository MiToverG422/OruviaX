package com.mi.couiopen17

import android.view.View
import kotlin.math.roundToInt

/** One pair per editor, never shared across screens, previews or native generations. */
internal class SearchMaterialLink(private val material: () -> SearchMaterialApi = { nativeSearchApi }) {
    val field = Slot()
    val cancel = Slot()
    private var applied: SearchMaterialApi? = null

    inner class Slot {
        var host: View? = null
            private set

        /** Invoked from ChromeNativeMaterial only after the corresponding glass is installed. */
        fun attach(view: View) {
            check(host == null)
            host = view
            val first = field.host ?: return
            val second = cancel.host ?: return
            check(first !== second && first.rootView === second.rootView)
            val api = material()
            // Register both sides before the first mutation so even partial
            // failure is reversible through the owning material's rollback.
            applied = api
            api.link(first, second)
        }

        fun detach(view: View) {
            if (host !== view) return
            val first = field.host
            val second = cancel.host
            host = null
            val api = applied ?: return
            applied = null
            api.unlink(checkNotNull(first), checkNotNull(second))
        }
    }
}

internal interface SearchMaterialApi {
    fun link(field: View, cancel: View)
    fun unlink(field: View, cancel: View)
}

private val nativeSearchApi by lazy { NativeSearchMaterialApi() }

/** COUISearchBar.setBallChain and OplusMaterialUtil in 17.0.2.301. */
private class NativeSearchMaterialApi : SearchMaterialApi {
    private val util = Class.forName("com.oplus.view.material.OplusMaterialUtil")
    private val params = Class.forName("com.oplus.view.material.OplusMaterialMetaBallParams")
    private val create = params.getConstructor(
        Integer.TYPE, Integer.TYPE, Integer.TYPE, java.lang.Float.TYPE, java.lang.Float.TYPE,
    )
    private val setParams = util.getMethod("setMetaBallParams", View::class.java, params)
    private val setChain = util.getMethod("setMetaBallChain", Set::class.java)

    override fun link(field: View, cancel: View) {
        val extension = (4f * field.resources.displayMetrics.density).roundToInt()
        setParams.invokeOplus(null, field, create.newInstance(1, 0, extension, 1.5f, 2f))
        setParams.invokeOplus(null, cancel, create.newInstance(2, 0, extension, 1.5f, 2f))
        setChain.invokeOplus(null, linkedSetOf(field, cancel))
    }

    override fun unlink(field: View, cancel: View) {
        // The .301 singleton call clears the node's links *before* checking
        // the minimum pair count, then returns false. Null params reset index 0.
        var failure: Throwable? = null
        for (host in listOf(field, cancel)) {
            runCatching { setChain.invoke(null, setOf(host)) }.onFailure { if (failure == null) failure = it }
            runCatching { setParams.invoke(null, host, null) }.onFailure { if (failure == null) failure = it }
        }
        failure?.let { throw it }
    }
}
