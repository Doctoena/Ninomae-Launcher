package dev.ninomae.home

import androidx.compose.ui.platform.LocalConfiguration
import android.annotation.SuppressLint
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val SIDE = 24.dp
const val OWN = "ninomae"

/** An app with widgets. [app] is missing for the ones that aren't in the drawer. */
class Source(val pkg: String, val label: String, val app: AppEntry?, val widgets: List<AppWidgetProviderInfo>, val names: List<String>)

/** One widget on offer: the sizes it can go in at (what they're called, then width and height), a picture, and adding it. */
private class Offer(val name: String, val sizes: List<Triple<String, Int, Int>>, val first: Int, val picture: @Composable () -> Unit, val add: (Int, Int) -> Unit)

fun sources(ctx: Context, st: HomeState): List<Source> {
    val pm = ctx.packageManager
    return AppWidgets.providers().groupBy { it.provider.packageName }.map { (pkg, list) ->
        val app = st.byPkg[pkg]
        val label = app?.label ?: runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
        // Some apps list a widget twice, an old one kept for older phones and its successor. The one that says more about itself is the current one.
        val named = list.map { it to it.loadLabel(pm) }
            .sortedByDescending { (i, _) -> (if (i.initialLayout != 0) 4 else 0) + (if (i.targetCellWidth > 0) 2 else 0) + (if (i.configure != null) 1 else 0) }
            .distinctBy { (i, name) -> if (i.previewLayout != 0) name to i.previewLayout else i.provider }
            .sortedBy { it.second.lowercase() }
        Source(pkg, label, app, named.map { it.first }, named.map { it.second })
    }.sortedBy { it.label.lowercase() }
}

/**
 * Picking a widget: a floating list of the apps that have some, with the search by your thumb. An app opens into its
 * widgets as cards to swipe through. On the home screen Ninomae's own come first; the widgets page lists those itself.
 */
@Composable
fun WidgetPicker(st: HomeState, ui: Ui, progress: () -> Float, modifier: Modifier) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val forFeed = remember { ui.pickForFeed }
    DisposableEffect(Unit) { onDispose { ui.pickForFeed = false; ui.pickOpen = null } }
    val all by produceState<List<Source>?>(null, st.apps) { value = withContext(Dispatchers.IO) { sources(ctx, st) } }
    var open by remember { mutableStateOf(ui.pickOpen?.first) }
    var at by remember { mutableIntStateOf(ui.pickOpen?.second ?: 0) }
    var q by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    fun show(pkg: String, page: Int = 0) { focus.clearFocus(); at = page; open = pkg }
    BackHandler(ui.layer == Layer.Widgets && (open != null || q.isNotEmpty())) { if (open != null) open = null else q = "" }

    Box(modifier) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress().coerceIn(0f, 1f) }.background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { ui.close() } })
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(start = 14.dp, end = 14.dp, top = 56.dp, bottom = 8.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier.widthIn(max = 460.dp).fillMaxWidth()
                    .graphicsLayer { val p = progress().coerceIn(0f, 1f); alpha = p; translationY = (1f - p) * 60.dp.toPx() }
                    .frosted(st, RoundedCornerShape(38.dp), wash = 0.86f, edge = 0.09f).holdTaps()
                    .animateContentSize(spring(0.9f, 420f), Alignment.BottomCenter),
            ) {
                val which = open
                // What's shown fades in; the panel itself stays and takes its size.
                val fade = remember(which) { Animatable(0f) }
                LaunchedEffect(which) { fade.animateTo(1f, tween(220)) }
                Box(Modifier.graphicsLayer { alpha = fade.value }) {
                    if (which == null) Apps(st, all, q, { q = it }, list, forFeed, ::show) { ui.close() }
                    else if (which != OWN && all == null) Spacer(Modifier.fillMaxWidth().height(380.dp))
                    else {
                        val source = all.orEmpty().firstOrNull { it.pkg == which }
                        Cards(source, if (source != null) offers(st, ui, source, forFeed) else ownOffers(st, ui), at) { open = null }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- the list

@Composable
private fun Apps(
    st: HomeState, all: List<Source>?, q: String, onType: (String) -> Unit, list: androidx.compose.foundation.lazy.LazyListState, forFeed: Boolean,
    onOpen: (String, Int) -> Unit, onClose: () -> Unit,
) {
    val pal = LocalPal.current
    val t = q.trim()
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = SIDE, end = 12.dp, top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Lbl("Widgets", Modifier.weight(1f), size = 20.sp, weight = FontWeight.SemiBold)
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) { Glyph("close", size = 22.dp, color = pal.sub) }
        }
        val pad = PaddingValues(top = 8.dp, bottom = 12.dp)
        if (t.isEmpty()) LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).fadeEnds(), list, pad) {
            if (!forFeed) item(key = OWN) { SourceLine("Ninomae", ninomaeWidgets.size, { Glyph("widgets", size = 25.dp, color = pal.acc) }) { onOpen(OWN, 0) } }
            items(all.orEmpty(), key = { it.pkg }) { s -> SourceLine(s.label, s.widgets.size, { SourceMark(s) }) { onOpen(s.pkg, 0) } }
        } else {
            // Apps by name with all they have, and widgets by their own name under their app.
            val hits = all.orEmpty().mapNotNull { s ->
                val named = s.names.indices.filter { s.names[it].contains(t, true) }
                when { s.label.contains(t, true) -> s to s.names.indices.toList(); named.isNotEmpty() -> s to named; else -> null }
            }.sortedByDescending { it.first.label.startsWith(t, true) }
            val own = if (forFeed) emptyList() else ninomaeWidgets.withIndex().filter { it.value.second.contains(t, true) }
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).fadeEnds(), contentPadding = pad) {
                if (own.isNotEmpty()) {
                    item { SourceLine("Ninomae", ninomaeWidgets.size, { Glyph("widgets", size = 25.dp, color = pal.acc) }) { onOpen(OWN, 0) } }
                    items(own) { (i, w) -> NameLine(w.second) { onOpen(OWN, i) } }
                }
                hits.forEach { (s, found) ->
                    item(key = s.pkg) { SourceLine(s.label, s.widgets.size, { SourceMark(s) }) { onOpen(s.pkg, 0) } }
                    itemsIndexed(found, key = { _, i -> s.pkg + "/" + i }) { _, i -> NameLine(s.names[i]) { onOpen(s.pkg, i) } }
                }
                if (own.isEmpty() && hits.isEmpty()) item { Lbl("No widget matches “$t”", Modifier.padding(horizontal = SIDE, vertical = 12.dp), size = 15.sp, color = pal.sub, maxLines = 2) }
            }
        }
        Row(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp).fillMaxWidth().height(54.dp).frosted(st, CircleShape, wash = 0.78f, edge = 0.09f).padding(start = 20.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph("search", size = 21.dp, color = pal.acc)
            Spacer(Modifier.width(13.dp))
            TextLine(q, "Search widgets", Modifier.weight(1f), size = 16.sp, onChange = onType)
            if (q.isNotEmpty()) Box(Modifier.size(42.dp).clip(CircleShape).clickable { onType("") }, contentAlignment = Alignment.Center) { Glyph("close", size = 20.dp) }
        }
    }
}

@Composable
private fun SourceLine(name: String, count: Int, mark: @Composable () -> Unit, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(48.dp).clickable(interactionSource = null, indication = null, onClick = onClick).padding(horizontal = SIDE), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { mark() }
        Spacer(Modifier.width(18.dp))
        Lbl(name, Modifier.weight(1f), size = 16.sp, weight = FontWeight.Medium)
        Lbl("$count", size = 14.sp, color = LocalPal.current.sub)
    }
}

/** A widget by its name, under its app. */
@Composable
private fun NameLine(name: String, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().height(42.dp).clickable(interactionSource = null, indication = null, onClick = onClick).padding(start = SIDE + 44.dp, end = SIDE), verticalAlignment = Alignment.CenterVertically) {
        Lbl(name, Modifier.weight(1f), size = 15.sp)
        Glyph("chevron_right", size = 19.dp, color = pal.sub)
    }
}

/** The app's logo. Apps that aren't in the drawer get theirs read here, drawn the same way. */
@Composable
fun SourceMark(s: Source) {
    val pal = LocalPal.current
    if (s.app != null) return Logo(s.app, 26.dp)
    val ctx = LocalContext.current
    val themed = LocalIconStyle.current >= 1
    val pic by produceState<ImageBitmap?>(null, s.pkg, themed) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val px = 144
                val icon: Drawable = ctx.packageManager.getApplicationIcon(s.pkg)
                (if (themed) (Icons.monochrome(icon, px) ?: Icons.autoMonochrome(icon, px))?.takeUnless(::isBlob) else icon.toBitmap(px, px))?.asImageBitmap()
            }.getOrNull()
        }
    }
    val p = pic
    when {
        p == null -> Glyph("widgets", size = 24.dp, color = pal.acc)
        themed -> Mark(p, "widgets/" + s.pkg, 26.dp, pal.acc)
        else -> Image(p, null, Modifier.size(28.dp))
    }
}

/** Whether a symbol fills its square so much that there's nothing to recognise. */
private fun isBlob(b: Bitmap): Boolean {
    val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
    var full = 0
    var all = 0
    for (y in 0 until soft.height step 6) for (x in 0 until soft.width step 6) { all++; if (soft.getPixel(x, y) ushr 24 > 40) full++ }
    return full > all * 0.72f
}

// ---------------------------------------------------------------- an app's widgets

@Composable
private fun offers(st: HomeState, ui: Ui, s: Source, forFeed: Boolean): List<Offer> {
    val ctx = LocalContext.current
    return remember(s, forFeed, ui.screen) {
        val cols = gridCols(ui.screen)
        val rows = gridRows(ui.screen)
        s.widgets.mapIndexed { i, info ->
            val (w, h) = AppWidgets.spans(info, ctx, ui.cellWdp, ui.cellHdp, ui.screen)
            val sizes = if (forFeed) listOf(Triple("Half", 1, h), Triple("Full", 2, h)) else buildList {
                // Its own size first, then wider and taller when it can stretch.
                add(w to h)
                if (info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0) add(cols to h)
                if (info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0 && h < rows) add(w to h + 1)
            }.distinct().map { (a, b) -> Triple("$a × $b", a, b) }
            Offer(s.names[i], sizes, if (forFeed && w * 2 > cols) 1 else 0, { Picture(info) }) { a, b ->
                ui.close()
                AppWidgets.add(info, ui.screen, maxOf(ui.page, 0), a, b, feed = forFeed)
            }
        }
    }
}

/** Ninomae's own widgets for the home screen, shown live. */
@Composable
private fun ownOffers(st: HomeState, ui: Ui): List<Offer> = remember(ui.screen) {
    ninomaeWidgets.map { (kind, name, _) ->
        val sizes = when (kind) {
            "clock" -> listOf(2 to 1, gridCols(ui.screen) to 1)
            "photos" -> listOf(4 to 2, 2 to 2, 4 to 3)
            "next" -> listOf(2 to 1, 4 to 2)
            else -> listOf(ninomaeSize(kind, ui.screen))
        }
        Offer(name, sizes.map { (w, h) -> Triple("$w × $h", w, h) }, 0, {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val (w, h) = sizes[0]
                val ww = ((if (ui.cellWdp > 0f) ui.cellWdp else 90f) * w - 8).dp
                val wh = ((if (ui.cellHdp > 0f) ui.cellHdp else 100f) * h - 8).dp
                val k = minOf(maxWidth / ww, maxHeight / wh, 1f)
                Box(Modifier.requiredSize(ww, wh).graphicsLayer { scaleX = k; scaleY = k }, contentAlignment = Alignment.Center) { NinomaeWidget(st, ui, kind, preview = true) }
            }
        }) { w, h ->
            st.addNinomaeWidget(kind, ui.screen, maxOf(ui.page, 0), w to h)
            ui.close()
        }
    }
}

/** One app's widgets as cards to swipe through, then the shown one's name, its size and Add. */
@Composable
private fun Cards(source: Source?, offers: List<Offer>, start: Int, onBack: () -> Unit) {
    val pal = LocalPal.current
    val pager = rememberPagerState(start.coerceIn(0, offers.lastIndex.coerceAtLeast(0))) { offers.size }
    val offer = offers.getOrNull(pager.currentPage) ?: return
    var size by remember(pager.currentPage) { mutableIntStateOf(offer.first) }
    Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = SIDE, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) { Glyph("arrow_back", size = 23.dp) }
            Spacer(Modifier.width(4.dp))
            if (source != null) SourceMark(source) else Glyph("widgets", size = 25.dp, color = pal.acc)
            Spacer(Modifier.width(13.dp))
            Lbl(source?.label ?: "Ninomae", Modifier.weight(1f), size = 18.sp, weight = FontWeight.SemiBold)
            if (offers.size > 1) Lbl("${pager.currentPage + 1} of ${offers.size}", size = 14.sp, color = pal.sub)
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().height(204.dp), contentPadding = PaddingValues(horizontal = if (offers.size > 1) 44.dp else SIDE), pageSpacing = 10.dp, beyondViewportPageCount = 1) { i ->
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(pal.fg.copy(alpha = 0.06f)).padding(16.dp), contentAlignment = Alignment.Center) {
                offers[i].picture()
                // It's only to look at: this lies on top and keeps the taps.
                Box(Modifier.fillMaxSize().pointerInput(Unit) { })
            }
        }
        if (offers.size in 2..12) Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            offers.indices.forEach { i ->
                val w by animateDpAsState(if (i == pager.currentPage) 14.dp else 6.dp, label = "dot")
                Box(Modifier.size(w, 6.dp).clip(CircleShape).background(if (i == pager.currentPage) pal.acc else pal.fg.copy(alpha = 0.25f)))
            }
        }
        Lbl(offer.name, Modifier.fillMaxWidth().padding(horizontal = SIDE, vertical = 14.dp), size = 17.sp, weight = FontWeight.SemiBold, align = TextAlign.Center)
        Row(Modifier.fillMaxWidth().padding(horizontal = SIDE - 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (offer.sizes.size > 1) Choice(offer.sizes.map { it.first }, size.coerceIn(0, offer.sizes.lastIndex), Modifier.weight(1f)) { size = it }
            else Lbl(offer.sizes[0].first, Modifier.weight(1f).padding(start = 4.dp), size = 15.sp, color = pal.sub)
            Box(
                Modifier.width(108.dp).height(42.dp).clip(CircleShape).background(pal.acc).clickable { offer.sizes[size.coerceIn(0, offer.sizes.lastIndex)].let { offer.add(it.second, it.third) } },
                contentAlignment = Alignment.Center,
            ) { Lbl("Add", size = 15.sp, color = pal.ink, weight = FontWeight.SemiBold) }
        }
    }
}

/** The app's own picture of the widget. Apps without one often ship a sample of the widget itself; failing both, the app's icon. */
@Composable
private fun Picture(info: AppWidgetProviderInfo) {
    val ctx = LocalContext.current
    val dpi = LocalConfiguration.current.densityDpi
    // null while it's being read, then the picture or that there's none.
    val pic by produceState<Pair<ImageBitmap?, Boolean>?>(null, info.provider) {
        value = withContext(Dispatchers.IO) {
            fun Drawable.shot() = toBitmap(intrinsicWidth.coerceIn(1, 900), intrinsicHeight.coerceIn(1, 900)).asImageBitmap()
            val own = runCatching { info.loadPreviewImage(ctx, dpi)?.shot() }.getOrNull()
            if (own != null) own to false else runCatching { info.loadIcon(ctx, dpi)?.shot() }.getOrNull() to true
        }
    }
    val (img, isIcon) = pic ?: return
    val sample = remember(info.provider, isIcon) {
        if (!isIcon || info.previewLayout == 0) null
        else sampleOf(ctx, info)
    }
    when {
        sample != null -> BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val density = LocalDensity.current
            // Its own size where it has one, else the smallest it goes. Samsung's leave that out, theirs are square.
            val lp = sample.layoutParams
            val w = with(density) { (if (lp.width > 0) lp.width else info.minWidth).toDp() }.let { if (it < 40.dp) 164.dp else it.coerceIn(120.dp, 380.dp) }
            val h = with(density) { (if (lp.height > 0) lp.height else info.minHeight).toDp() }.let { if (it < 40.dp) 164.dp else it.coerceIn(56.dp, 380.dp) }
            val k = minOf(maxWidth / w, maxHeight / h, 1.6f)
            AndroidView({ sample }, Modifier.requiredSize(w, h).graphicsLayer { scaleX = k; scaleY = k; clip = true; shape = RoundedCornerShape(22.dp / k) })
        }
        img != null -> Image(img, null, if (isIcon) Modifier.size(72.dp) else Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else -> Glyph("widgets", size = 40.dp, color = LocalPal.current.sub)
    }
}

/** The sample an app ships of its widget, drawn with that app's own theme (many take their sizes from it) and none of its code. */
@SuppressLint("ResourceType")
private fun sampleOf(ctx: Context, info: AppWidgetProviderInfo): View? = runCatching {
    val theirs = ctx.createPackageContext(info.provider.packageName, Context.CONTEXT_RESTRICTED)
    theirs.setTheme(theirs.applicationInfo.theme)
    LayoutInflater.from(theirs).cloneInContext(theirs).inflate(info.previewLayout, FrameLayout(theirs), false)
}.onFailure { android.util.Log.w("NinomaeWidgets", info.provider.shortClassName + ": " + it.toString().take(300)) }.getOrNull()
