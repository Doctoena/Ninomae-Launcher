package dev.ninomae.home

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.graphics.Outline
import android.graphics.Rect
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.lang.ref.WeakReference
import kotlin.math.ceil

/** Hosts other apps' Android widgets: binding, their setup screens, and drawing them. */
object AppWidgets {
    private const val HOST_ID = 1066
    const val REQ_BIND = 7101
    const val REQ_CONFIG = 7102

    private var host: AppWidgetHost? = null
    private var mgr: AppWidgetManager? = null
    private var activity: WeakReference<Activity>? = null

    private data class Pending(val id: Int, val info: AppWidgetProviderInfo, val screen: Int, val page: Int, val w: Int, val h: Int, val feed: Boolean)
    private var pending: Pending? = null

    fun init(a: Activity) {
        activity = WeakReference(a)
        if (host == null) {
            host = AppWidgetHost(a.applicationContext, HOST_ID)
            mgr = AppWidgetManager.getInstance(a.applicationContext)
        }
    }

    fun start() = runCatching { host?.startListening() }
    fun stop() = runCatching { host?.stopListening() }

    fun delete(id: Int) {
        if (id != 0) runCatching { host?.deleteAppWidgetId(id) }
    }

    fun info(id: Int): AppWidgetProviderInfo? = mgr?.getAppWidgetInfo(id)

    /** Set up (by the activity) and able to answer whether a widget still exists. */
    val ready get() = mgr != null

    fun providers(): List<AppWidgetProviderInfo> = mgr?.installedProviders.orEmpty()

    /** Cells a widget wants, from its own target size or its minimum size. */
    fun spans(info: AppWidgetProviderInfo, ctx: Context, cellWdp: Float, cellHdp: Float, screen: Int): Pair<Int, Int> {
        if (info.targetCellWidth > 0 && info.targetCellHeight > 0) {
            // Targets assume a ~5-column phone grid; the inner screen has 8 roomier columns.
            return info.targetCellWidth.coerceAtMost(gridCols(screen)) to info.targetCellHeight.coerceAtMost(gridRows(screen))
        }
        val d = ctx.resources.displayMetrics.density
        val w = ceil(info.minWidth / d / cellWdp).toInt().coerceIn(1, gridCols(screen))
        val h = ceil(info.minHeight / d / cellHdp).toInt().coerceIn(1, gridRows(screen))
        return w to h
    }

    fun add(info: AppWidgetProviderInfo, screen: Int, page: Int, w: Int, h: Int, feed: Boolean = false) {
        val a = activity?.get() ?: return
        val hst = host ?: return
        val m = mgr ?: return
        val id = hst.allocateAppWidgetId()
        pending = Pending(id, info, screen, page, w, h, feed)
        if (m.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) {
            afterBind()
        } else {
            val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            @Suppress("DEPRECATION")
            a.startActivityForResult(i, REQ_BIND)
        }
    }

    private fun afterBind() {
        val p = pending ?: return
        val a = activity?.get() ?: return
        val optional = p.info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (p.info.configure != null && !optional) {
            runCatching { host?.startAppWidgetConfigureActivityForResult(a, p.id, 0, REQ_CONFIG, null) }
                .onFailure { place() }
        } else {
            place()
        }
    }

    private fun place() {
        val p = pending ?: return
        val a = activity?.get() ?: return
        if (p.feed) HomeState.get(a).addFeedAndroidWidget(p.id, p.w, p.h)
        else HomeState.get(a).addAndroidWidget(p.id, p.screen, p.page, p.w, p.h)
        pending = null
    }

    /** Called from the activity's onActivityResult. */
    fun onResult(requestCode: Int, resultCode: Int): Boolean {
        if (pending == null) return false
        when (requestCode) {
            REQ_BIND -> if (resultCode == Activity.RESULT_OK) afterBind() else cancel()
            REQ_CONFIG -> if (resultCode == Activity.RESULT_OK) place() else cancel()
            else -> return false
        }
        return true
    }

    private fun cancel() {
        pending?.let { delete(it.id) }
        pending = null
        activity?.get()?.let { Toast.makeText(it, "Widget not added", Toast.LENGTH_SHORT).show() }
    }

    fun createView(ctx: Context, id: Int) = host?.let { h ->
        info(id)?.let { h.createView(ctx, id, it) }
    }
}

/** An Android widget at its cell size. */
@Composable
fun AndroidWidget(id: Int, wDp: Float, hDp: Float, modifier: Modifier = Modifier, fill: Boolean = false) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val view = remember(id) { AppWidgets.createView(ctx, id) }
    if (view == null) {
        Box(modifier.fillMaxSize().panel(HomeState.get(ctx))) {
            Lbl("Widget unavailable", Modifier.align(Alignment.Center), size = 13.sp, color = pal.sub)
        }
        return
    }
    AndroidView(
        factory = {
            view.apply {
                setPadding(0, 0, 0, 0)
                addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitBackground(this, fill) }
            }
        },
        modifier = modifier.fillMaxSize(),
        update = { v -> runCatching { v.updateAppWidgetSize(Bundle(), listOf(SizeF(wDp, hDp))) } },
    )
}

/**
 * Widgets leave rounding their background to the launcher, and many keep a margin round it. On the home screen the
 * background gets round corners. With [fill] there's a panel behind already, so the widget grows until its background
 * reaches the panel's edges.
 */
private fun fitBackground(host: ViewGroup, fill: Boolean) {
    val back = host.findViewById<View>(android.R.id.background) ?: run {
        var v: View = host
        while (v is ViewGroup && v.childCount == 1 && (v === host || v.background == null)) v = v.getChildAt(0)
        v.takeIf { it !== host && it.background != null }
    }
    if (fill) { host.scaleX = 1f; host.scaleY = 1f; host.translationX = 0f; host.translationY = 0f }
    if (back == null) return
    if (back.width == 0 || back.height == 0) return
    val dp = host.resources.displayMetrics.density
    if (fill) {
        val r = Rect(0, 0, back.width, back.height)
        runCatching { host.offsetDescendantRectToMyCoords(back, r) }.onFailure { return }
        val margin = 20 * dp
        // Only a margin: a background far from the edges is part of the design.
        if (r.left > margin || r.top > margin || host.width - r.right > margin || host.height - r.bottom > margin) return
        host.pivotX = 0f; host.pivotY = 0f
        host.scaleX = host.width / r.width().toFloat(); host.scaleY = host.height / r.height().toFloat()
        host.translationX = -r.left * host.scaleX; host.translationY = -r.top * host.scaleY
    } else if (!back.clipToOutline) {
        back.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, 24 * dp)
        }
        back.clipToOutline = true
    }
}
