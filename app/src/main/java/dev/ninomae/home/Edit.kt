package dev.ninomae.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** What's open under the page in edit mode. */
enum class Tray { None, Add, Grid }

/** Around the neighbours: the gap between two pages (in the page's own size) and how much smaller they are. */
val PAGE_GAP_INNER = 49.dp
val PAGE_GAP_COVER = 31.dp
private const val SHRINK = 0.09f
private val CARD_R = 40.dp

/** Under the page: room for the words, or for the things to add. */
private fun roomDp(cover: Boolean, adding: Boolean) = if (cover) (if (adding) 349f else 176f) else (if (adding) 229f else 129f)
private fun topDp(cover: Boolean) = if (cover) 54f else 46f

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** How big the page is drawn: 1 normally, less as it steps back in edit mode. */
val Ui.pageK: Float get() {
    if (editFade <= 0f || screenHpx <= 0f) return 1f
    val h = screenHpx / dpPx
    fun fit(adding: Boolean) = minOf((h - topDp(screen == 1) - roomDp(screen == 1, adding)) / h, 0.8f)
    val w = screenWpx / dpPx
    val back = minOf(mix(fit(false), fit(true), addFade), (w - 2 * (if (screen == 1) 49f else 70f)) / w)
    return mix(1f, back, editFade)
}

/** Where page [i] is on screen as a whole, wallpaper, clock and dock included. The page you're on fills the screen outside edit mode. */
fun Ui.cardRect(i: Int): Rect {
    val k = pageK
    val gap = if (editShown) (if (screen == 1) PAGE_GAP_COVER else PAGE_GAP_INNER).value * dpPx else 0f
    val d = i - pos
    val cx = screenWpx / 2 + d * (screenWpx + gap) * k
    val cy = topDp(screen == 1) * dpPx * editFade + screenHpx * k / 2
    val own = k * neighbourK(d)
    return Rect(cx - screenWpx * own / 2, cy - screenHpx * own / 2, cx + screenWpx * own / 2, cy + screenHpx * own / 2)
}

/** A page's own scale, [d] pages from the one you're on. */
fun Ui.neighbourK(d: Float) = 1f - SHRINK * abs(d).coerceAtMost(1f) * editFade

/** The bottom of the page on screen: past it, dropping something takes it off. */
val Ui.cardBottom: Float get() = topDp(screen == 1) * dpPx * editFade + screenHpx * pageK

/** Back, or a tap on the page: whatever is picked or open goes first, then edit mode itself. */
fun Ui.editBack() {
    when {
        selected != null -> selected = null
        tray != Tray.None -> tray = Tray.None
        else -> editing = false
    }
}

/** Where the wallpaper a piece of glass lies on is drawn, when that isn't the whole screen (edit mode draws one on each page). */
val LocalWallRect = staticCompositionLocalOf<() -> Rect?> { { null } }

/** A tap anywhere on this is [onTap], and nothing under it gets it. Drags go through. */
fun Modifier.takeTaps(onTap: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        while (true) {
            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            if (!c.pressed) {
                c.consume()
                if (c.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) onTap()
                break
            }
        }
    }
}

/**
 * Behind the pages in edit mode: a plain backdrop with each page as a rounded card. With a sharp copy of the
 * wallpaper every card has it whole. Without one the backdrop is left open there, so Android's own shows through.
 */
@Composable
fun EditBackdrop(st: HomeState, ui: Ui, modifier: Modifier) {
    val pal = LocalPal.current
    val back = pal.l4
    val fresh = pal.fg.copy(alpha = 0.08f)
    Box(
        modifier.fillMaxSize().graphicsLayer { alpha = 1f - ui.settings }.drawBehind {
            val e = ui.editFade
            val wall = st.wall
            val r = CornerRadius(CARD_R.toPx() * minOf(1f, e * 3f))
            val last = st.pageCount(ui.screen)
            val cards = ((if (st.feedOn) -1 else 0)..last).map { it to ui.cardRect(it) }.filter { (_, c) -> c.right > 0f && c.left < size.width }
            // Plain rounded rectangles throughout: any other shape this big is slow to draw every frame.
            drawRect(back)
            cards.forEach { (i, c) ->
                val away = abs(i - ui.pos).coerceAtMost(1f)
                val hide = away * ui.addFade
                // Fully covered: not drawn at all, or its edge would show as a hairline.
                if (hide > 0.995f) return@forEach
                if (i == last) {
                    drawRoundRect(fresh, c.topLeft, c.size, r, alpha = (1f - hide) * e)
                    // The ＋ sits in the part that shows at the side, and in the middle once you're there.
                    val x = mix(c.center.x, (c.left + size.width) / 2, away)
                    val arm = 7.dp.toPx()
                    val o = Offset(x, c.center.y)
                    // Out of the way while something is being put there.
                    val ink = pal.fg.copy(alpha = if (ui.drag != null && away < 0.5f) 0f else 0.8f * (1f - hide) * e)
                    drawLine(ink, o - Offset(arm, 0f), o + Offset(arm, 0f), 2.dp.toPx(), StrokeCap.Round)
                    drawLine(ink, o - Offset(0f, arm), o + Offset(0f, arm), 2.dp.toPx(), StrokeCap.Round)
                } else {
                    if (wall == null) drawRoundRect(Color.Black, c.topLeft, c.size, r, blendMode = BlendMode.Clear)
                    else clipPath(Path().apply { addRoundRect(RoundRect(c, r)) }) {
                        drawImage(
                            wall, dstOffset = IntOffset(c.left.roundToInt(), c.top.roundToInt()),
                            dstSize = IntSize(c.width.roundToInt(), c.height.roundToInt()), filterQuality = FilterQuality.Medium,
                        )
                    }
                }
            }
        },
    )
}

/** Over the pages beside the one you're on: darker, and gone while there are things to add. */
@Composable
fun EditShade(st: HomeState, ui: Ui, modifier: Modifier) {
    val back = LocalPal.current.l4
    Box(
        modifier.fillMaxSize().graphicsLayer { alpha = 1f - ui.settings }.drawBehind {
            val e = ui.editFade
            val r = CornerRadius(CARD_R.toPx() * minOf(1f, e * 3f))
            for (i in (if (st.feedOn) -1 else 0) until st.pageCount(ui.screen)) {
                val away = abs(i - ui.pos).coerceAtMost(1f)
                val c = ui.cardRect(i)
                if (away * ui.addFade > 0.995f || away <= 0f || c.right <= 0f || c.left >= size.width) continue
                drawRoundRect(Color.Black, c.topLeft, c.size, r, alpha = 0.45f * away * e)
                if (ui.addFade > 0f) drawRoundRect(back, c.topLeft, c.size, r, alpha = away * ui.addFade)
            }
        },
    )
}

// ---------------------------------------------------------------- under the page

/** Red enough to say it removes, quiet enough to sit among the words. */
private val Danger = Color(0xFFE8A39B)

/** Whether letting go under the page takes what's dragged off (new things just go back). */
fun DragSrc.removable() = !fresh && (item != null || fromDock || folderId != null)

/** What's under the page in edit mode: a line of words, what you can do with a picked item, the things to add, or the grid. */
@Composable
fun BoxScope.EditTools(st: HomeState, ui: Ui, cover: Boolean) {
    val picked = ui.selected?.takeIf { id -> st.home.any { it.id == id } }
    val shown = when {
        ui.drag?.src?.removable() == true -> "drop"
        picked != null -> "pick:$picked"
        ui.tray == Tray.Add -> "add"
        ui.tray == Tray.Grid -> "grid"
        else -> "words"
    }
    val adding = ui.tray == Tray.Add
    AnimatedContent(
        shown,
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(roomDp(cover, adding).dp)
            .graphicsLayer { alpha = ui.editFade * (1f - ui.settings) },
        transitionSpec = { fadeIn(tween(200, 60)) togetherWith fadeOut(tween(90)) },
        contentAlignment = Alignment.TopCenter,
        label = "editTools",
    ) { what ->
        // The bar that undoes something comes between the page and the words, which make room.
        val down by animateFloatAsState(if (ui.offer != null && what != "add") OFFER_H.value - 4f else 0f, spring(1f, 420f), label = "wordsDown")
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = down * density }, contentAlignment = Alignment.TopCenter) {
            when {
                what == "drop" -> DropWord(ui, cover)
                what.startsWith("pick:") -> st.home.firstOrNull { it.id == what.drop(5) }?.let { PickedWords(st, ui, it, cover) }
                what == "add" -> AddTray(st, ui, cover)
                what == "grid" -> GridTray(st, ui, cover)
                else -> Row(Modifier.padding(top = 21.dp)) {
                    Word("Add", cover) { ui.tray = Tray.Add }
                    Word("Wallpaper", cover) { ui.pickWallpaper() }
                    Word("Grid", cover) { ui.tray = Tray.Grid }
                    Word("Settings", cover) { ui.layer = Layer.Settings }
                    Word("Done", cover, LocalPal.current.acc, bold = true) { ui.editing = false }
                }
            }
        }
    }
}

/** A plain word to tap. */
@Composable
private fun Word(text: String, cover: Boolean, color: Color = LocalPal.current.fg, bold: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.height(48.dp).pressScale().clickable(interactionSource = null, indication = null, onClick = onClick).padding(horizontal = if (cover) 11.dp else 20.dp),
        contentAlignment = Alignment.Center,
    ) { Lbl(text, size = if (cover) 16.sp else 17.sp, color = color, weight = if (bold) FontWeight.SemiBold else FontWeight.Medium) }
}

/** A word that can be the chosen one: in the accent, with a short line under it. */
@Composable
private fun Tab(text: String, on: Boolean, side: Int = 12, onClick: () -> Unit) {
    val pal = LocalPal.current
    val ink by animateColorAsState(if (on) pal.acc else pal.sub, label = "tab")
    val line by animateFloatAsState(if (on) 1f else 0f, spring(0.8f, 500f), label = "tabLine")
    Box(Modifier.height(48.dp).clickable(interactionSource = null, indication = null, onClick = onClick).padding(horizontal = side.dp), contentAlignment = Alignment.Center) {
        Lbl(text, size = 16.sp, color = ink, weight = FontWeight.Medium)
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).graphicsLayer { scaleX = line; alpha = line }.size(18.dp, 3.dp).clip(CircleShape).background(pal.acc))
    }
}

@Composable
private fun DropWord(ui: Ui, cover: Boolean) {
    val src = ui.drag?.src
    val over = ui.drag != null && overRemoveZone(ui)
    val k by animateFloatAsState(if (over) 1.12f else 1f, spring(0.6f, 600f), label = "drop")
    val word = remember { if (src?.folderId != null) "Drop here to take it out" else if (src?.fromDock == true) "Drop here to unpin" else "Drop here to remove" }
    Box(Modifier.padding(top = 21.dp).height(48.dp).graphicsLayer { scaleX = k; scaleY = k }, contentAlignment = Alignment.Center) {
        Lbl(word, size = if (cover) 16.sp else 17.sp, color = if (over) Color(0xFFFFC2BA) else Danger, weight = FontWeight.SemiBold)
    }
}

/** The picked item's name and size, and what you can do with it. */
@Composable
private fun PickedWords(st: HomeState, ui: Ui, item: HomeItem, cover: Boolean) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val app = if (item.type == "app") st.app(item.app) else null
    Column(Modifier.padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Lbl(itemName(st, ctx, item) + if (item.resizable) ", ${item.w} × ${item.h}" else "", size = 13.sp, color = pal.sub)
        Row {
            if (app != null) Word("Name and icon", cover) { ui.selected = null; ui.rename(app.key) }
            if (item.type == "folder") Word("Open", cover) { ui.selected = null; ui.openFolder(item.id) }
            if (item.type == "stack") Word("Unstack", cover) {
                val i = (ui.stackPage[item.id] ?: 0).coerceIn(0, item.apps.lastIndex)
                st.unstack(item.id, item.apps[i])
            }
            Word("Remove", cover, Danger) { ui.selected = null; ui.change(st, itemName(st, ctx, item), "removed", app, itemGlyph(item)) { st.removeItem(item.id) } }
            Word("Done", cover, pal.acc, bold = true) { ui.selected = null }
        }
    }
}

/** How many across and down, seen on the page as you change it. */
@Composable
private fun GridTray(st: HomeState, ui: Ui, cover: Boolean) {
    val screen = if (cover) 1 else 0
    val cols = gridCols(screen)
    val rows = gridRows(screen)
    val across = @Composable {
        Lbl("Across", Modifier.padding(end = 6.dp), size = 14.sp, color = LocalPal.current.sub)
        (if (cover) 4..5 else 6..9).forEach { n -> Tab("$n", n == cols) { st.updateGrid(screen, n, rows) } }
    }
    val down = @Composable {
        Lbl("Down", Modifier.padding(end = 6.dp), size = 14.sp, color = LocalPal.current.sub)
        (if (cover) 5..7 else 4..6).forEach { n -> Tab("$n", n == rows) { st.updateGrid(screen, cols, n) } }
    }
    Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 16.dp, top = 21.dp), verticalAlignment = Alignment.CenterVertically) {
        across()
        Spacer(Modifier.width(if (cover) 14.dp else 40.dp))
        down()
        Spacer(Modifier.weight(1f))
        if (!cover) Tab("Back", false) { ui.tray = Tray.None }
    }
    if (cover) Box(Modifier.fillMaxWidth().padding(top = 73.dp), contentAlignment = Alignment.TopCenter) { Tab("Back", false) { ui.tray = Tray.None } }
}

/** Something to put on the page: tap it, or hold and drag it to its place. */
private class Addable(val key: String, val name: String, val tap: () -> Unit, val src: (() -> DragSrc)?, val mark: @Composable () -> Unit)

/** Apps, widgets or a new folder, lined up under the page. */
@Composable
private fun AddTray(st: HomeState, ui: Ui, cover: Boolean) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf(emptyList<String>()) }
    val screen = if (cover) 1 else 0
    val page = ui.page.coerceAtLeast(0)
    val here = remember(st.home, screen) { st.home.filter { it.screen == screen && it.type == "app" }.mapNotNull { it.app }.toSet() }
    // The ones you open most first, then the rest A–Z.
    val apps = remember(st.apps, st.hidden) {
        val all = st.apps.filter { it.key !in st.hidden }
        val most = all.filter { (st.launches[it.key] ?: 0) > 0 }.sortedByDescending { st.launches[it.key] ?: 0 }.take(if (cover) 8 else 7)
        most + (all - most.toSet()).sortedBy { it.label.lowercase() }
    }
    val sources by produceState(emptyList<Source>(), st.apps) { value = withContext(Dispatchers.IO) { sources(ctx, st) } }
    fun openPicker(pkg: String, i: Int) { ui.pickOpen = pkg to i; ui.layer = Layer.Widgets }

    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = if (cover) 14.dp else 22.dp)) {
            listOf("Apps", "Widgets", "Folder").forEachIndexed { i, t -> Tab(t, tab == i) { tab = i; chosen = emptyList() } }
            Spacer(Modifier.weight(1f))
            if (tab == 2 && chosen.size > 1) Box(Modifier.height(48.dp).clickable(interactionSource = null, indication = null) {
                st.addFolder(chosen, screen, page)
                chosen = emptyList()
            }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { Lbl("Make", size = 16.sp, color = pal.acc, weight = FontWeight.SemiBold) }
            Tab("Back", false) { ui.tray = Tray.None }
        }
        val things = when (tab) {
            1 -> ninomaeWidgets.mapIndexed { i, (kind, name, _) ->
                val (w, h) = ninomaeSize(kind, screen)
                val item = HomeItem("new", screen, page, 0, 0, w, h, type = "nwidget", kind = kind)
                Addable("own/$kind", name, { openPicker(OWN, i) }, { DragSrc(item = item.copy(id = st.newId()), fresh = true) }) { Glyph(itemGlyph(item), size = 32.dp, color = pal.acc, fill = true) }
            } + sources.map { s -> Addable(s.pkg, s.label, { openPicker(s.pkg, 0) }, null) { Box(Modifier.graphicsLayer { scaleX = 1.3f; scaleY = 1.3f }) { SourceMark(s) } } }
            else -> apps.filter { tab == 2 || it.key !in here }.map { app ->
                Addable(app.key, app.label, {
                    if (tab == 0) ui.adding(st, app.label, app) { st.addAppToHome(app.key, screen, page) }
                    else chosen = if (app.key in chosen) chosen - app.key else chosen + app.key
                }, if (tab == 0) ({ DragSrc(appKey = app.key, fresh = true) }) else null) { PieceIcon(app, 40.dp) }
            }
        }
        // Each tab starts at its beginning.
        androidx.compose.runtime.key(tab) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val side = if (cover) 10.dp else 18.dp
                val w = (maxWidth - side * 2) / (if (cover) 4 else 8)
                LazyHorizontalGrid(GridCells.Fixed(if (cover) 2 else 1), Modifier.fillMaxWidth().height(if (cover) 204.dp else 102.dp), contentPadding = PaddingValues(horizontal = side)) {
                    items(things, key = { it.key }) { t ->
                        val on = tab == 2 && t.key in chosen
                        Column(
                            Modifier.width(w).height(102.dp).pressScale().holdable(onTap = t.tap, onHold = { at -> t.src?.let { ui.hold = Hold(it(), at) } }),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                Modifier.size(56.dp).then(if (on) Modifier.clip(iconShape(56.dp)).background(pal.acc.copy(alpha = 0.28f)) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) { t.mark() }
                            Spacer(Modifier.height(4.dp))
                            Lbl(t.name, Modifier.fillMaxWidth().padding(horizontal = 4.dp), size = 12.sp, color = if (on) pal.acc else pal.fg, align = TextAlign.Center)
                        }
                    }
                }
            }
        }
        if (tab == 2) Lbl(if (chosen.isEmpty()) "Pick the apps to go in it" else "${chosen.size} picked", Modifier.fillMaxWidth(), size = 13.sp, color = pal.sub, align = TextAlign.Center)
    }
}
