package com.mi.oruviax.scopes

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Menu
import android.view.MenuItem
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.mi.oruviax.R
import java.net.URI
import java.util.WeakHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors

private const val ENTRY = "com.oplus.otaui.activity.EntryActivity"
private const val DETAILS = 0x6f785044

internal fun AppHost.updateMenu() {
    group("local installation menu", Option.LocalUpdate) {
        val read = Settings.Global::class.java.getDeclaredMethod("getInt", ContentResolver::class.java, TEXT, INT)
        guarded(read, Option.LocalUpdate) { call ->
            if (buildingUpdateMenu.get() == true && call.getArg(1) == Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
                1 else call.proceed()
        }
    }
    group("updater menu", Option.LocalUpdate, Option.UpdateInfo) {
        val create = exact(ENTRY, "onCreateOptionsMenu", BOOL, Menu::class.java)
        val main = Handler(Looper.getMainLooper())
        val open = WeakHashMap<Activity, Unit>()
        val dialogs = WeakHashMap<Activity, java.lang.ref.WeakReference<AlertDialog>>()
        val io = Executors.newSingleThreadExecutor { work -> Thread(work, "OruviaX-UpdateInfo").apply { isDaemon = true } }
        around(create) { call ->
            val result = buildingUpdateMenu.during(enabled(Option.LocalUpdate)) { call.proceed() }
            val screen = call.thisObject as? Activity ?: return@around result
            val menu = call.getArg(0) as? Menu ?: return@around result
            open[screen] = Unit
            bind("cache menu item") {
                menu.removeItem(DETAILS)
                if (!enabled(Option.UpdateInfo)) return@bind
                val title = HostLabels(screen)[R.string.ota_details_menu, "更新包详情", "Update package details"]
                menu.add(Menu.NONE, DETAILS, Menu.NONE, title).apply {
                    setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                    setOnMenuItemClickListener {
                        if (enabled(Option.UpdateInfo) && !screen.isDestroyed && !screen.isFinishing) {
                            dialogs[screen]?.get()?.dismiss()
                            dialogs[screen] = java.lang.ref.WeakReference(showPackageDetails(screen, io, main))
                        }
                        true
                    }
                }
            }
            result
        }
        check(installed(create))
        deoptimize(create)
        for (key in listOf(Option.LocalUpdate, Option.UpdateInfo)) onOptionChange(key) {
            main.post {
                if (!enabled(Option.UpdateInfo)) dialogs.values.toList().forEach { it.get()?.dismiss() }
                open.keys.toList().forEach { if (!it.isDestroyed && !it.isFinishing) it.invalidateOptionsMenu() }
            }
        }
    }
}

private val buildingUpdateMenu = ThreadLocal<Boolean>()

private fun AppHost.showPackageDetails(screen: Activity, worker: Executor, main: Handler): AlertDialog {
    val labels = HostLabels(screen)
    val title = labels[R.string.ota_details_menu, "更新包详情", "Update package details"]
    val cancel = CancellationSignal()
    val builder = AlertDialog.Builder(screen)
    val context = builder.context
    val pad = (20 * context.resources.displayMetrics.density).toInt()
    val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(pad, pad / 2, pad, pad / 2)
    }
    val scroll = ScrollView(context).apply { addView(body) }
    val dialog = builder.setTitle(title).setView(scroll)
        .setPositiveButton(android.R.string.ok, null)
        .setNeutralButton(labels[R.string.ota_copy_links, "复制链接", "Copy links"], null)
        .setNegativeButton(labels[R.string.ota_copy_details, "复制详情", "Copy details"], null)
        .setOnDismissListener { cancel.cancel() }.show()

    fun active() = !cancel.isCanceled && dialog.isShowing && !screen.isDestroyed && !screen.isFinishing &&
        enabled(Option.UpdateInfo)

    fun copyButton(which: Int, text: String?) {
        val button = dialog.getButton(which)
        button.isEnabled = !text.isNullOrBlank()
        button.setOnClickListener {
            if (!text.isNullOrBlank() && active()) {
                val clip = ClipData.newPlainText(title, text)
                clip.description.extras = android.os.PersistableBundle().apply {
                    putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
                screen.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                Toast.makeText(screen, labels[R.string.ota_details_copied, "已复制", "Copied"], Toast.LENGTH_SHORT).show()
            }
        }
    }
    fun paragraph(value: String) {
        body.addView(TextView(context).apply {
            textSize = 15f
            text = value
            setTextIsSelectable(true)
            setPadding(0, pad / 2, 0, pad / 2)
        })
    }
    fun action(caption: String, run: () -> Unit) {
        body.addView(Button(context, null, android.R.attr.buttonBarButtonStyle).apply {
            text = caption
            isAllCaps = false
            setOnClickListener { if (active()) run() }
        })
    }
    val app = screen.applicationContext
    fun render(rows: List<PackageDescription>?, loading: Boolean) {
        if (!active()) return
        body.removeAllViews()
        val blocked = enabled(Option.StopVersions)
        if (blocked) paragraph(labels[R.string.ota_details_blocked,
            "OruviaX 已开启「屏蔽系统更新」，手动检查也会被拦截。要获取新版本，请先关闭此项。",
            "OruviaX is blocking update checks, including manual checks. Turn off Block system updates to get new versions."])
        when {
            rows == null -> paragraph(labels[R.string.ota_details_failed, "读取缓存失败", "Could not read cache"])
            rows.isEmpty() && !loading && !blocked ->
                paragraph(labels[R.string.ota_details_empty, "暂无缓存更新包", "No cached packages"])
            else -> rows.forEach { row ->
                paragraph(row.summary)
                row.links.forEachIndexed { index, url ->
                    val host = URI(url).host
                    val number = if (row.links.size == 1) "" else " " + (index + 1)
                    val label = labels[R.string.ota_open_browser, "在浏览器中打开", "Open in browser"]
                    action("$label$number · $host") {
                        runCatching { screen.startActivity(browserDownload(url)) }.onFailure {
                            Toast.makeText(screen, labels[R.string.ota_no_browser, "无法打开浏览器，请复制链接",
                                "Could not open a browser. Copy the link instead."], Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
        if (loading) paragraph(labels[R.string.ota_details_loading, "正在读取更新包并解析链接…", "Reading packages and resolving links…"])
        copyButton(AlertDialog.BUTTON_NEGATIVE, rows?.joinToString("\n\n") { it.details })
        copyButton(AlertDialog.BUTTON_NEUTRAL, rows?.flatMap { it.links }?.distinct()?.joinToString("\n"))
    }
    fun load() {
        render(emptyList(), true)
        worker.execute {
            val packages = runCatching { queryPackages(app, cancel) }.getOrNull()
            if (cancel.isCanceled) return@execute
            if (packages == null) {
                main.post { render(null, false) }
                return@execute
            }
            val cached = packages.map { it.describe(app, labels, PackageLinks(it.directLinks())) }
            val pending = packages.any { it.sources.isNotEmpty() && it.directLinks().isEmpty() }
            if (pending) main.post { render(cached, true) }
            val resolved = if (!pending) cached else runCatching {
                val probe = UpdateProbe(app, cancel)
                val resolver = UpdateLinks { url ->
                    if (!enabled(Option.UpdateInfo)) throw android.os.OperationCanceledException()
                    probe.read(url)
                }
                packages.map { item ->
                    cancel.throwIfCanceled()
                    item.describe(app, labels, resolver.forPackage(item))
                }
            }.getOrElse {
                packages.map { item ->
                    val direct = item.directLinks()
                    item.describe(app, labels, PackageLinks(direct, LinkProblem.Network.takeIf { direct.isEmpty() }))
                }
            }
            main.post {
                render(resolved, false)
                if (active() && resolved.any { it.links.isEmpty() })
                    action(labels[R.string.ota_link_retry, "刷新链接", "Refresh links"]) { load() }
            }
        }
    }
    load()
    return dialog
}
