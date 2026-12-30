package dev.ninomae.home

import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectDragGestures
import android.accessibilityservice.AccessibilityService
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter

/** How far past the screen's sides the pager is laid out. */
private val PAGER_MORE = 190.dp

/** Pages of apps, folders and widgets between the bar and the dock. */
@Composable
fun HomeGrid(st: HomeState, ui: Ui, compact: Boolean, modifier: Modifier) {
    val screen = if (compact) 1 else 0
    val cols = gridCols(screen)
    val rows = gridRows(screen)
    val dragging = ui.drag != null
    // The widgets page sits left of the first home page (not while editing), so home pages shift by [off].
    val off = if (st.feedOn && !ui.editing) 1 else 0
    val pages = off + st.pageCount(screen) + if (dragging || ui.editing) 1 else 0
    val pager = rememberPagerState(initialPage = off, pageCount = { pages })
    val density = LocalDensity.current
    val badged by NotifService.badged.collectAsState()

    SideEffect {
        ui.screen = screen
        st.lastScreen = screen
    }
    // Folding or unfolding: each screen goes back to the page it was on (its own layout); on the widgets page,
    // which both screens share, you stay there.
    val pageOn = remember { mutableMapOf<Int, Int>() }
    var shownScreen by remember { mutableIntStateOf(screen) }
    LaunchedEffect(screen) {
        if (shownScreen == screen) return@LaunchedEffect
        val onFeed = off == 1 && pager.currentPage == 0
        shownScreen = screen
        pager.scrollToPage((if (onFeed) 0 else pageOn[screen] ?: off).coerceIn(0, pages - 1))
    }
    // The clock drawer follows the pages: out on the first one, tucked away on the others.
    SideEffect { ui.pager = pager; ui.pagerOff = off }
    LaunchedEffect(pager.currentPage, off) {
        if (shownScreen == screen) pageOn[screen] = pager.currentPage
        ui.page = pager.currentPage - off
        ui.selected = null
    }
    // Turning the widgets page on or off, or entering edit mode, keeps you on the same home page.
    // Done in the same frame (requestScrollToPage, from a SideEffect), so the pager never shows the shifted page.
    val lastOff = remember { intArrayOf(off) }
    SideEffect {
        if (off != lastOff[0]) {
            pager.requestScrollToPage((pager.currentPage + off - lastOff[0]).coerceIn(0, pages - 1))
            lastOff[0] = off
        }
    }
    // The wallpaper stays centred on every page (the user doesn't want it spanning across pages).
    val view = androidx.compose.ui.platform.LocalView.current
    val ctx = LocalContext.current
    LaunchedEffect(view.windowToken) {
        val wm = android.app.WallpaperManager.getInstance(ctx)
        runCatching { wm.setWallpaperOffsetSteps(0f, 0f) }
        view.windowToken?.let { runCatching { wm.setWallpaperOffsets(it, 0.5f, 0.5f) } }
    }
    LaunchedEffect(ui.jumpToPage) {
        ui.jumpToPage?.let { pager.animateScrollToPage((it + off).coerceIn(0, pages - 1)) }
        ui.jumpToPage = null
    }
    // Hold a drag at the left or right edge to turn the page. Unfolded, outside edit mode, an app gets the two sides of the screen to open on there.
    LaunchedEffect(dragging, compact) {
        var dwell = 0
        val edge = with(density) { 32.dp.toPx() }
        while (ui.drag != null) {
            delay(100)
            val p = ui.dragPos
            val r = ui.gridRect
            if (ui.sides) {
                // Over the clock or the dock it's an ordinary drag again.
                if (p.y < ui.sidesRect.top || p.y > ui.sidesRect.bottom) ui.sides = false
                dwell = 0
                continue
            }
            val dir = when {
                p.y !in r.top..r.bottom -> 0
                p.x < r.left + edge -> -1
                p.x > r.right - edge -> 1
                else -> 0
            }
            if (dir == 0) dwell = 0
            else if (!compact && !ui.editing && ui.drag?.src?.app != null) {
                if (++dwell >= 4 && p.y >= ui.sidesRect.top) { dwell = 0; ui.beside = null; ui.sides = true }
            } else if (++dwell >= 6) {
                dwell = 0
                val t = pager.currentPage + dir
                if (t in 0 until pager.pageCount) pager.animateScrollToPage(t)
            }
        }
    }

    Column(modifier) {
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { ui.gridRect = it.boundsInRoot() },
        ) {
            val cw = maxWidth / cols
            val ch = maxHeight / rows
            SideEffect {
                ui.cellWdp = cw.value
                ui.cellHdp = ch.value
                ui.heldNow = st.heldRows(screen, pager.currentPage - off)
            }
            // The pager reaches past the screen's sides, so in edit mode the pages next to this one show there with all that's on them.
            HorizontalPager(
                pager,
                Modifier.fillMaxSize().layout { m, c ->
                    val more = PAGER_MORE.roundToPx()
                    val p = m.measure(c.copy(minWidth = c.maxWidth + more * 2, maxWidth = c.maxWidth + more * 2))
                    layout(c.maxWidth, p.height) { p.place(-more, 0) }
                },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = PAGER_MORE),
                // The grid is 8 dp narrower than the page it's on.
                pageSpacing = if (ui.editShown) (if (compact) PAGE_GAP_COVER else PAGE_GAP_INNER) + 8.dp else 0.dp,
                userScrollEnabled = !dragging,
            ) { pagerPage ->
                val page = pagerPage - off
                val gridTop = ui.gridTopDp
                val step = Modifier.fillMaxSize().graphicsLayer {
                    val d = page - ui.pos
                    val away = kotlin.math.abs(d).coerceAtMost(1f)
                    val k = ui.neighbourK(d)
                    scaleX = k; scaleY = k
                    // Around the middle of the whole page, not just the grid's.
                    transformOrigin = TransformOrigin(0.5f, (ui.screenHpx / 2 - gridTop * ui.dpPx) / size.height)
                    alpha = 1f - away * maxOf(ui.addFade, (ui.settings * 5f).coerceAtMost(1f))
                }
                if (pagerPage < off) { Box(step) { FeedPage(st, ui) }; return@HorizontalPager }
                val wall = remember(page) { { if (st.wall != null && ui.editShown) ui.cardRect(page) else null } }
                androidx.compose.runtime.CompositionLocalProvider(LocalWallRect provides wall) { Box(step.desktopGestures(st, ui, page)) {
                    val items = st.home.filter { it.screen == screen && it.page == page && !st.underDrawer(it) }
                    if (!compact) SideStrips(st, items, cw, ch)
                    items.forEach { item ->
                        key(item.id) { ItemView(st, ui, item, cw, ch, badged) }
                    }
                    if (dragging && !ui.sides && ui.page == page) DropHint(st, ui, cw, ch)
                } }
            }
        }
        Box(Modifier.fillMaxWidth().height(18.dp).graphicsLayer { alpha = if (ui.offer != null && !ui.editing) 0f else ui.sharedAlpha }, contentAlignment = Alignment.Center) {
            if (pages > 1) PageDots(pages, pager.currentPage)
        }
    }
}

/** Empty desktop: swipe up for all apps, swipe down for the notification panel, double-tap to lock, hold to edit. */
private fun Modifier.desktopGestures(st: HomeState, ui: Ui, page: Int): Modifier = composed {
    val ctx = LocalContext.current
    this
        .pointerInput(Unit) {
            detectTapGestures(
                onDoubleTap = { if (st.doubleTapLock && !ui.editing) Actions.global(ctx, AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) },
                onLongPress = {
                    if (ui.editing) Unit
                    else if (st.locked) android.widget.Toast.makeText(ctx, "The home screen is locked. Unlock it in settings.", android.widget.Toast.LENGTH_SHORT).show()
                    else ui.editing = true
                },
                onTap = { if (ui.editing) { if (page != ui.page) ui.jumpToPage = page else ui.editBack() } },
            )
        }
        .then(if (ui.editing) Modifier else Modifier.pointerInput(Unit) {
            // Swiping up raises the sheet under the finger, swiping down asks for the notification panel.
            val vt = androidx.compose.ui.input.pointer.util.VelocityTracker()
            var mode = 0
            detectVerticalDragGestures(
                onDragStart = { vt.resetTracking(); mode = 0 },
                onDragEnd = {
                    val v = vt.calculateVelocity().y
                    when (mode) {
                        -1 -> ui.settleSheet(v)
                        1 -> Actions.global(ctx, AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
                    }
                    mode = 0
                },
                onDragCancel = {
                    if (mode == -1) ui.settleSheet(0f)
                    mode = 0
                },
            ) { c, dy ->
                vt.addPosition(c.uptimeMillis, c.position)
                if (mode == 0) {
                    mode = if (dy < 0) -1 else if (if (ui.screen == 1) st.swipeDown else st.swipeDownInner) 1 else 2
                    if (mode == -1) ui.gesturing = true
                }
                // It keeps up with the finger: it's most of the screen tall.
                if (mode == -1) ui.sheet = (ui.sheet - dy / (ui.screenHpx * 0.7f)).coerceIn(0f, 1f)
            }
        })
}

@Composable
private fun ItemView(st: HomeState, ui: Ui, item: HomeItem, cw: Dp, ch: Dp, badged: Set<String>) {
    val ctx = LocalContext.current
    val beingDragged = ui.drag?.src?.item?.id == item.id
    val held = (ui.layer == Layer.Menu && ui.menuHomeId == item.id) || (ui.layer == Layer.FolderMenu && ui.folderId == item.id)
    val lift by androidx.compose.animation.core.animateFloatAsState(if (held) 1f else 0f, androidx.compose.animation.core.spring(0.6f, 500f), label = "lift")
    var rect by remember { mutableStateOf(Rect.Zero) }
    var iconRect by remember { mutableStateOf<Rect?>(null) }
    Box(
        Modifier
            .offset(cw * item.x, ch * item.y)
            .width(cw * item.w)
            .height(ch * item.h)
            .alpha(if (beingDragged) 0f else 1f)
            .graphicsLayer { val k = 1f + 0.08f * lift; scaleX = k; scaleY = k }
            .padding(4.dp)
            .onGloballyPositioned { rect = it.boundsInRoot() },
    ) {
        val hold: (Offset) -> Unit = { pos -> ui.hold = Hold(DragSrc(item = item), pos) }
        val holdFolder: (Offset) -> Unit = { pos ->
            hold(pos)
            if (!ui.editing) ui.showFolderMenu(item.id, rect, iconRect.takeIf { item.w < 2 })
        }
        when (item.type) {
            "app" -> {
                val app = st.app(item.app)
                if (lift > 0.01f) Box(
                    Modifier.align(Alignment.TopCenter).padding(top = (ch - 92.dp) / 2).size(72.dp)
                        .graphicsLayer { alpha = lift }.clip(RoundedCornerShape(24.dp))
                        .background(LocalPal.current.acc.copy(alpha = 0.3f)),
                )
                HomeIcon(
                    st, app?.label ?: "Missing", app != null && st.dots && app.pkg in badged,
                    Modifier.pressScale().holdable(
                        onTap = { if (!ui.editing && app != null) Actions.open(ctx, st, app) },
                        onHold = { pos ->
                            hold(pos)
                            if (!ui.editing && app != null) ui.showMenu(app, rect, above = rect.center.y > ui.gridRect.center.y, fromDock = false, homeId = item.id)
                        },
                    ),
                ) { AppIcon(app, 56.dp) }
            }
            "folder" -> if (item.w >= 2 && item.h >= 2) BigFolder(st, ui, item, badged, holdFolder)
            else if (item.w >= 2) FolderPill(st, ui, item, badged, holdFolder)
            else HomeIcon(
                st, item.name.ifBlank { "Folder" },
                st.dots && item.apps.any { st.app(it)?.pkg in badged },
                Modifier.holdable(onTap = { if (!ui.editing) ui.openFolder(item.id, iconRect) }, onHold = holdFolder),
            ) {
                // While it's open, the folder layer draws it lifted over the dim, in this same spot.
                Box(
                    Modifier.onGloballyPositioned { iconRect = it.boundsInRoot() }
                        .alpha(if (ui.inFolder && ui.folderId == item.id && ui.folderIcon != null) 0f else 1f),
                ) { FolderIcon(st, item, 56.dp) }
            }
            "shortcut" -> {
                val info = remember(item.shortcutId) { Shortcuts.find(ctx, item.pkg, item.shortcutId, item.userSerial) }
                val icon = remember(info) { info?.let { Shortcuts.icon(ctx, it) } }
                HomeIcon(
                    st, item.name, false,
                    Modifier.holdable(onTap = { if (!ui.editing) Shortcuts.start(ctx, item.pkg, item.shortcutId, item.userSerial) }, onHold = hold),
                ) {
                    Box {
                        if (icon != null) androidx.compose.foundation.Image(icon, item.name, Modifier.size(56.dp))
                        else AppIcon(st.byPkg[item.pkg], 56.dp)
                        AppIcon(st.byPkg[item.pkg], 20.dp, Modifier.align(Alignment.BottomEnd))
                    }
                }
            }
            "widget" -> AndroidWidget(item.widgetId, cw.value * item.w - 8, ch.value * item.h - 8, Modifier.clip(RoundedCornerShape(OUTER)))
            "nwidget" -> NinomaeWidget(st, ui, item.kind)
            "stack" -> WidgetStack(st, ui, item, cw.value * item.w - 8, ch.value * item.h - 8)
        }
        if (ui.editing) Box(Modifier.fillMaxSize().graphicsLayer { alpha = ui.editFade }) { EditLayer(st, ui, item, cw, ch, hold) }
    }
}

@Composable
private fun HomeIcon(st: HomeState, label: String, badge: Boolean, modifier: Modifier, icon: @Composable () -> Unit) {
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            icon()
            if (badge) NoteBar()
        }
        if (st.labels) {
            Spacer(Modifier.height(10.dp))
            BasicText(
                label,
                Modifier.padding(horizontal = 2.dp),
                style = TextStyle(
                    color = Color.White,
                    fontSize = 12.sp,
                    fontFamily = Sans,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1.5f), 6f),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun FolderIcon(st: HomeState, item: HomeItem, size: Dp) {
    val shape = iconShape(size)
    val apps = item.apps.take(4).map { st.app(it) }
    // Two apps side by side, bigger; three or four in a 2 × 2, all centred on a square of dark glass.
    val cell = if (apps.size <= 2) size * 0.4f else size * 0.31f
    val gap = size * 0.04f
    // Frosted like the dock: the blurred wallpaper behind it reads clearly against the sharp one around it.
    Box(
        Modifier.size(size).frosted(st, shape, wash = 0.74f, edge = 0.10f),
        contentAlignment = Alignment.Center,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            apps.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { a -> if (a != null) PieceIcon(a, cell) else AppIcon(null, cell) }
                }
            }
        }
    }
}

/**
 * Edit mode on one item: nothing to see until you tap it; tapped, it lights up with handles on
 * its edges to drag to a new size, and the words under the page become its own. Hold still drags it.
 */
@Composable
private fun EditLayer(st: HomeState, ui: Ui, item: HomeItem, cw: Dp, ch: Dp, hold: (Offset) -> Unit) {
    val pal = LocalPal.current
    val sel = ui.selected == item.id
    val shape = RoundedCornerShape(if (item.isWidget || item.type == "folder" && (item.w > 1 || item.h > 1)) DRAWER_R else OUTER)
    Box(
        Modifier.fillMaxSize()
            .then(
                if (sel) Modifier.border(2.dp, pal.acc, shape).clip(shape).background(pal.acc.copy(alpha = 0.08f))
                else Modifier,
            )
            .holdable(onTap = { ui.selected = if (sel) null else item.id }, onHold = hold),
    )
    if (sel && item.resizable) {
        val density = LocalDensity.current
        val cwPx = with(density) { cw.toPx() }
        val chPx = with(density) { ch.toPx() }
        Box(Modifier.fillMaxSize()) {
            EdgeHandle(Modifier.align(Alignment.TopCenter), Alignment.TopCenter, false, chPx) { d -> st.reshape(item.id, 0, d, 0, -d) }
            EdgeHandle(Modifier.align(Alignment.BottomCenter), Alignment.BottomCenter, false, chPx) { d -> st.reshape(item.id, 0, 0, 0, d) }
            EdgeHandle(Modifier.align(Alignment.CenterStart), Alignment.CenterStart, true, cwPx) { d -> st.reshape(item.id, d, 0, -d, 0) }
            EdgeHandle(Modifier.align(Alignment.CenterEnd), Alignment.CenterEnd, true, cwPx) { d -> st.reshape(item.id, 0, 0, d, 0) }
        }
    }
}

/**
 * A glowing bar on one edge of the picked item. Dragging it steps the size a cell at a time
 * ([onStep] gets +1 or -1 along its axis, + meaning right or down).
 */
@Composable
private fun EdgeHandle(modifier: Modifier, side: Alignment, vertical: Boolean, cellPx: Float, onStep: (Int) -> Unit) {
    val pal = LocalPal.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(
        modifier
            // The touch area stays inside the item (touches outside a layout never reach it).
            .size(if (vertical) 36.dp else 72.dp, if (vertical) 72.dp else 36.dp)
            .pointerInput(cellPx) {
                var acc = 0f
                detectDragGestures(onDragStart = { acc = 0f }) { c, d ->
                    c.consume()
                    acc += if (vertical) d.x else d.y
                    val step = cellPx * 0.6f
                    while (acc > step) { acc -= cellPx; onStep(1); haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
                    while (acc < -step) { acc += cellPx; onStep(-1); haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
                }
            },
        contentAlignment = side,
    ) {
        Box(
            Modifier.offset(
                x = if (side == Alignment.CenterStart) (-7).dp else if (side == Alignment.CenterEnd) 7.dp else 0.dp,
                y = if (side == Alignment.TopCenter) (-7).dp else if (side == Alignment.BottomCenter) 7.dp else 0.dp,
            ).size(if (vertical) 14.dp else 42.dp, if (vertical) 42.dp else 14.dp).clip(RoundedCornerShape(7.dp))
                .background(pal.acc.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(if (vertical) 6.dp else 34.dp, if (vertical) 34.dp else 6.dp).clip(RoundedCornerShape(3.dp)).background(pal.acc)) }
    }
}

/** Unfolded, icons one above the other along the left edge share a strip of glass, as a dock standing up. */
@Composable
private fun SideStrips(st: HomeState, items: List<HomeItem>, cw: Dp, ch: Dp) {
    val rows = items.filter { it.x == 0 && it.w == 1 && it.h == 1 && !it.isWidget }.map { it.y }.sorted()
    var from = 0
    for (i in rows.indices) {
        if (i < rows.lastIndex && rows[i + 1] == rows[i] + 1) continue
        if (i > from) Box(
            Modifier.offset(4.dp, ch * rows[from] + 4.dp).size(cw - 8.dp, ch * (i - from + 1) - 8.dp)
                .frosted(st, RoundedCornerShape(DRAWER_R), wash = 0.72f, edge = 0.09f),
        )
        from = i + 1
    }
}

/** While something is moved: a few dots where there's room, brightest around the finger. */
@Composable
private fun FreeDots(st: HomeState, ui: Ui) {
    val cols = gridCols(ui.screen)
    val rows = gridRows(ui.screen)
    val skip = ui.drag?.src?.item?.id
    val free = remember(st.home, ui.screen, ui.page, skip, cols, rows) {
        (0 until rows).flatMap { y -> (0 until cols).map { x -> x to y } }
            .filter { (x, y) -> y >= st.heldRows(ui.screen, ui.page) && st.itemAt(ui.screen, ui.page, x, y, ignore = skip) == null }
    }
    Box(
        Modifier.fillMaxSize().drawBehind {
            if (ui.cellW <= 0f) return@drawBehind
            val fx = (ui.dragPos.x - ui.gridRect.left) / ui.cellW
            val fy = (ui.dragPos.y - ui.gridRect.top) / ui.cellH
            free.forEach { (x, y) ->
                val near = 1f - kotlin.math.hypot(x + 0.5f - fx, y + 0.5f - fy) / 2.4f
                if (near > 0f) drawCircle(Color.White, 3.dp.toPx(), Offset((x + 0.5f) * size.width / cols, (y + 0.5f) * size.height / rows), alpha = near.coerceAtMost(0.75f))
            }
        },
    )
}

@Composable
private fun DropHint(st: HomeState, ui: Ui, cw: Dp, ch: Dp) {
    val pal = LocalPal.current
    val src = ui.drag?.src ?: return
    FreeDots(st, ui)
    val w = src.item?.w ?: 1
    val h = src.item?.h ?: 1
    val under = cellUnderFinger(ui) ?: return
    val key = src.appKey ?: src.item?.takeIf { it.type == "app" }?.app
    val target = st.itemAt(ui.screen, ui.page, under.first, under.second, ignore = src.item?.id)
    val stacking = src.item?.isWidget == true && target?.isWidget == true
    if (target != null && (stacking || (key != null && (target.type == "folder" || target.type == "app")))) {
        Box(
            Modifier.offset(cw * target.x, ch * target.y).size(cw * target.w, ch * target.h).padding(4.dp)
                .clip(RoundedCornerShape(OUTER)).background(pal.acc.copy(alpha = 0.34f)),
            contentAlignment = Alignment.Center,
        ) {
            if (stacking) Pill("Stack")
        }
        return
    }
    val (x, y) = dropCell(ui, w, h) ?: return
    if (!st.fits(ui.screen, ui.page, x, y, w, h, ignore = src.item?.id)) return
    val ox by animateDpAsState(cw * x, label = "hx")
    val oy by animateDpAsState(ch * y, label = "hy")
    Box(
        // One cell is taller than it's wide: a single icon gets a square around where it goes.
        Modifier.offset { IntOffset(ox.roundToPx(), oy.roundToPx()) }.size(cw * w, ch * h).then(if (w == 1 && h == 1) Modifier.wrapContentSize().size(76.dp) else Modifier.padding(4.dp))
            .clip(RoundedCornerShape(OUTER)).background(pal.acc.copy(alpha = 0.36f)),
    )
}

@Composable
private fun PageDots(count: Int, current: Int) {
    val pal = LocalPal.current
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val w by animateDpAsState(if (i == current) 16.dp else 6.dp, label = "dot")
            Box(Modifier.width(w).height(6.dp).clip(CircleShape).background(if (i == current) pal.acc else Color.White.copy(alpha = 0.5f)))
        }
    }
}

// ---------- Ninomae widgets ----------

/** One of Ninomae's own widgets. [preview] is the widget picker's copy. */
@Composable
fun NinomaeWidget(st: HomeState, ui: Ui, kind: String, preview: Boolean = false) {
    val piece = RoundedCornerShape(PIECE_R)
    val bar = Modifier.fillMaxWidth().height(BAR_H).panel(st, CircleShape)
    // A bar is less tall than a row: it sits in the middle of it.
    @Composable
    fun middle(content: @Composable () -> Unit) = Box(if (preview) Modifier else Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    when (kind) {
        "stack" -> middle { Widgets(st) }
        "greeting" -> middle { Greeting(st, bar) }
        "player" -> middle { PlayerBar(st, bar) }
        "jump" -> middle { JumpBar(st, bar) }
        "clock" -> ClockSlab(st)
        "next" -> BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val half = maxWidth < 260.dp
            NextPieces(ui, half, Modifier.fillMaxWidth().then(if (half) Modifier.fillMaxHeight() else Modifier).panel(st, piece))
        }
        "calendar" -> CalendarWidget(st, ui, Modifier.fillMaxSize())
        "photos" -> PhotoWidget(st, ui, Modifier.fillMaxSize())
    }
}

/** Several widgets in one spot: swipe up and down through them, dots show which. */
@Composable
private fun WidgetStack(st: HomeState, ui: Ui, item: HomeItem, wDp: Float, hDp: Float) {
    val pal = LocalPal.current
    val pager = androidx.compose.foundation.pager.rememberPagerState(pageCount = { item.apps.size })
    LaunchedEffect(pager.currentPage) { ui.stackPage[item.id] = pager.currentPage }
    Box(Modifier.fillMaxSize()) {
        androidx.compose.foundation.pager.VerticalPager(pager, Modifier.fillMaxSize().clip(RoundedCornerShape(OUTER)), userScrollEnabled = !ui.editing) { i ->
            val part = item.apps[i]
            Box(Modifier.fillMaxSize()) {
                if (part.startsWith("w:")) AndroidWidget(part.drop(2).toIntOrNull() ?: 0, wDp, hDp, Modifier.clip(RoundedCornerShape(OUTER)))
                else NinomaeWidget(st, ui, part.drop(2))
            }
        }
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 3.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(item.apps.size) { i ->
                val h by animateDpAsState(if (i == pager.currentPage) 14.dp else 5.dp, label = "sd")
                Box(Modifier.size(5.dp, h).clip(CircleShape).background(if (i == pager.currentPage) pal.acc else Color.White.copy(alpha = 0.5f)))
            }
        }
    }
}

/**
 * A folder stretched to 2 × 1: a bar like the dock with its name, a fine line, then its apps. When they don't all fit, the last spot says how many more.
 * Tap to open it, hold for its menu or to move it.
 */
@Composable
private fun FolderPill(st: HomeState, ui: Ui, item: HomeItem, badged: Set<String>, hold: (Offset) -> Unit) {
    val pal = LocalPal.current
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val nameMax = maxWidth * 0.4f
        val icon = 28.dp
        val gap = 14.dp
        Row(
            Modifier.fillMaxWidth().height(minOf(maxHeight, BAR_H)).panel(st, CircleShape)
                .holdable(onTap = { if (!ui.editing) ui.openFolder(item.id) }, onHold = hold).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Lbl(item.name.ifBlank { "Folder" }, Modifier.widthIn(max = nameMax), size = 14.5.sp, weight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            BarLine()
            Spacer(Modifier.width(8.dp))
            BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                val slots = ((maxWidth + gap) / (icon + gap)).toInt().coerceAtLeast(1)
                val apps = item.apps
                val shown = if (apps.size <= slots) apps else apps.take(slots - 1)
                Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                    shown.forEach { k ->
                        val app = st.app(k)
                        Box {
                            if (app != null) Logo(app, icon) else AppIcon(null, icon)
                            if (st.dots && app != null && app.pkg in badged) NoteBar()
                        }
                    }
                    if (apps.size > shown.size) Lbl("+${apps.size - shown.size}", Modifier.width(icon), size = 13.sp, color = pal.acc, weight = FontWeight.SemiBold, align = TextAlign.Center)
                }
            }
        }
    }
}

/** A folder big enough to show its apps: a panel with its name on top (tap it to open), then its apps. */
@Composable
private fun BigFolder(st: HomeState, ui: Ui, item: HomeItem, badged: Set<String>, hold: (Offset) -> Unit) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().panel(st, RoundedCornerShape(PIECE_R)).padding(10.dp)) {
        Row(
            Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(14.dp)).holdable(onTap = { if (!ui.editing) ui.openFolder(item.id) }, onHold = hold).padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Lbl(item.name.ifBlank { "Folder" }, Modifier.weight(1f, fill = false), size = 15.sp, weight = FontWeight.SemiBold)
            Lbl("${item.apps.size}", Modifier.padding(start = 9.dp).weight(1f), size = 13.sp, color = pal.sub)
            Glyph("open_in_full", size = 16.dp, color = pal.acc)
        }
        Spacer(Modifier.height(5.dp))
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val cols = ((maxWidth + GAP) / (68.dp + GAP)).toInt().coerceAtLeast(2)
            val rows = ((maxHeight + GAP) / (80.dp + GAP)).toInt().coerceAtLeast(1)
            val shown = item.apps.take(cols * rows)
            Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                shown.chunked(cols).forEach { line ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        line.forEach { k ->
                            val app = st.app(k)
                            Column(
                                Modifier.weight(1f).fillMaxHeight().pressScale().clip(RoundedCornerShape(OUTER))
                                    .holdable(onTap = { if (!ui.editing && app != null) Actions.open(ctx, st, app) }, onHold = hold),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                            ) {
                                Box {
                                    if (app != null) Logo(app, 38.dp) else AppIcon(null, 38.dp)
                                    if (st.dots && app?.pkg in badged) NoteBar()
                                }
                                Spacer(Modifier.height(8.dp))
                                Lbl(app?.label ?: "Missing", Modifier.padding(horizontal = 5.dp), size = 11.5.sp, align = TextAlign.Center)
                            }
                        }
                        repeat(cols - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/**
 * The clock as a widget: one panel. The time and date on the left; on the
 * right plain lines of what's next: calendar event, alarm, weather. Anything missing drops
 * out, and with nothing to show the time has the slab to itself.
 */
@Composable
private fun ClockSlab(st: HomeState) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    val ev = Glance.event
    val w = Glance.weather
    val alarm = nextAlarm()
    BoxWithConstraints(Modifier.fillMaxSize().panel(st, RoundedCornerShape(PIECE_R))) {
        val wide = maxWidth > 300.dp
        val agendaW = if (wide) 150.dp else 100.dp
        val lines = buildList {
            if (ev != null) {
                val begin = at(ev.begin)
                val mins = java.time.Duration.between(now, begin).toMinutes()
                val whenText = when {
                    mins < 1 -> "now"
                    mins < 60 -> if (wide) "in $mins min" else "$mins min"
                    begin.toLocalDate() == now.toLocalDate() -> timeText(ctx, ev.begin)
                    else -> if (wide) "tomorrow " + timeText(ctx, ev.begin) else "tomorrow"
                }
                add(AgendaLine("event", ev.title, whenText, false) { Actions.calendar(ctx) })
            }
            if (alarm != null) {
                val at = java.time.Instant.ofEpochMilli(alarm).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()
                val time = android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date(alarm))
                val soon = java.time.Duration.between(now, at).toHours() < 20
                add(AgendaLine("alarm", if (wide) "Alarm" else time, if (wide) (if (soon) time else at.format(DateTimeFormatter.ofPattern("EEE ")) + time) else "", false) { Actions.clock(ctx) })
            }
            if (w != null) add(AgendaLine(w.glyph, if (wide) "${w.temp} ${w.text}" else w.temp, "", true) {})
        }
        val showAgenda = lines.isNotEmpty() && maxWidth > 200.dp
        val leftW = if (showAgenda) maxWidth - agendaW - 12.dp else maxWidth
        val timeSize = with(LocalDensity.current) { minOf(maxHeight * 0.48f, leftW * 0.3f).toSp() }
        Column(
            Modifier.align(if (showAgenda) Alignment.CenterStart else Alignment.Center).width(leftW).padding(start = if (showAgenda) 20.dp else 0.dp),
            horizontalAlignment = if (showAgenda) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            BasicText(
                clockText(now),
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { Actions.clock(ctx) },
                style = TextStyle(color = pal.fg, fontSize = timeSize, fontFamily = ClockFont, fontWeight = FontWeight.Light),
                maxLines = 1,
            )
            Lbl(
                now.format(DateTimeFormatter.ofPattern(if (wide) "EEEE d MMMM" else "EEE d MMM")),
                Modifier.padding(start = 3.dp).clip(RoundedCornerShape(8.dp)).clickable { Actions.calendar(ctx) },
                size = 13.sp, color = pal.sub,
            )
        }
        if (showAgenda) Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 16.dp).width(agendaW),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            lines.forEach { l ->
                Row(Modifier.fillMaxWidth().height(28.dp).clickable(interactionSource = null, indication = null, onClick = l.go), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(l.glyph, size = 18.dp, color = pal.acc, fill = l.fill)
                    Spacer(Modifier.width(9.dp))
                    Lbl(l.text, Modifier.weight(1f, fill = false), size = 13.sp, weight = FontWeight.Medium)
                    if (l.note.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Lbl(l.note, size = 13.sp, color = pal.sub)
                    }
                }
            }
        }
    }
}

private class AgendaLine(val glyph: String, val text: String, val note: String, val fill: Boolean, val go: () -> Unit)
