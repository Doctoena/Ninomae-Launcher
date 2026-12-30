package dev.ninomae.home

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

enum class Layer { None, Apps, Menu, PairMenu, FolderMenu, PairMaker, Settings, Widgets, Folder, Rename, FolderName, Tags, TagEdit, Edge, Day, Beside }

/** Panels that float at the foot of the screen, over the dock. */
private val FLOATING = setOf(Layer.PairMaker, Layer.Tags, Layer.TagEdit, Layer.Rename, Layer.FolderName)

/** What all pages share (the dock, the page dots) steps out between two pages in edit mode, where each page is a card of its own. */
val Ui.sharedAlpha: Float get() = 1f - (kotlin.math.abs(pos - pos.roundToInt()) * 3f).coerceAtMost(1f) * editFade

/** Which overlay is open, what's being held or dragged, and where the grid and dock sit. */
class Ui {
    var layer by mutableStateOf(Layer.None)
    var editing by mutableStateOf(false)
    /** 0..1 as edit mode fades in; read only in graphicsLayer. */
    var editFade by mutableFloatStateOf(0f)
    /** 0..1 as the things to add open under the page, which steps back further. */
    var addFade by mutableFloatStateOf(0f)
    val editShown by androidx.compose.runtime.derivedStateOf { editing || editFade > 0.001f }
    /** What's open under the page in edit mode. */
    var tray by mutableStateOf(Tray.None)
    /** Opens the widget picker straight on one app's widgets: its package, and which one. */
    var pickOpen by mutableStateOf<Pair<String, Int>?>(null)
    /** The home item picked in edit mode: it gets handles, and the words under the page become its own. */
    var selected by mutableStateOf<String?>(null)
    /** The widget picker was opened from the widgets page: what's picked goes there. */
    var pickForFeed by mutableStateOf(false)
    /** The widgets page is being edited, and its list of pieces to add is open. */
    var feedEditing by mutableStateOf(false)
    var feedAdding by mutableStateOf(false)
    /** Edit the widgets page once it's reached. */
    var feedNext = false
    fun feedDone() { feedEditing = false; feedAdding = false }

    /** How far the app sheet is raised (0..1); it follows the finger. */
    var sheet by mutableFloatStateOf(0f)
    /** How far the clock drawer is pulled open for the month and your day (0..1), and how much taller that makes it (px). */
    var day by mutableFloatStateOf(0f)
    var dayPx by mutableFloatStateOf(700f)
    /** On the cover it opens in two stops, the week and then the month: how far it's between them (0..1), the month's extra height, and whether that's the stop it's at. */
    var dayMore by mutableFloatStateOf(0f)
    var morePx by mutableFloatStateOf(500f)
    var dayFull by mutableStateOf(false)
    /** How tall the next event's piece under the cover's clock is, which folds away as the drawer opens (px). */
    var nextPx = 0f
    val dayShown by androidx.compose.runtime.derivedStateOf { day > 0.001f || layer == Layer.Day }
    /** How far settings has faded in (0..1). */
    var settings by mutableFloatStateOf(0f)
    var gesturing by mutableStateOf(false)
    var screenHpx by mutableFloatStateOf(2000f)
    var screenWdp by mutableFloatStateOf(400f)
    var screenWpx by mutableFloatStateOf(1000f)
    var dpPx by mutableFloatStateOf(1f)
    /** Set by the activity: ask Android for permissions, and bumped when the answer comes back. */
    var askPermissions: (Array<String>) -> Unit = {}
    var permissionTick by mutableIntStateOf(0)
    var backup: () -> Unit = {}
    var pickWallpaper: () -> Unit = {}
    var restore: () -> Unit = {}

    /** Open settings on one page (the photo widget sends you to Photos). */
    var settingsPage by mutableStateOf<String?>(null)
    fun openSettings(page: String) { settingsPage = page; layer = Layer.Settings }

    /** A short note above the dock ("The dock is full"), cleared after a moment. */
    var dockNote by mutableStateOf<String?>(null)
        private set
    private var noteStamp by mutableIntStateOf(0)
    /** Show [text] above the dock; showing it again starts its timer over. */
    fun note(text: String) { offer = null; dockNote = text; noteStamp++ }
    val noteKey get() = noteStamp
    fun clearNote() { dockNote = null }

    /** The bar above the dock with something to undo or keep. */
    var offer by mutableStateOf<BarOffer?>(null)
        private set
    /** Show [o] in place of any other. [before] is how things stood, whose widgets have to stay for as long as it can be undone. */
    fun show(st: HomeState, o: BarOffer, before: Snap? = null) { dockNote = null; offer = o; st.dropWidgets(before) }
    fun dropOffer(st: HomeState, o: BarOffer) { if (offer === o) { offer = null; st.dropWidgets() } }

    /** An app is being dragged at the unfolded screen's edge, so its two sides show. */
    var sides by mutableStateOf(false)
    var beside by mutableStateOf<Beside?>(null)
    /** Two apps just opened from there, and when. */
    var opened: Pair<String, String>? = null
    var openedAt = 0L

    /** Ask for a picture for an icon, and the one that was picked. */
    var pickPicture: () -> Unit = {}
    var picked by mutableStateOf<String?>(null)

    /** The edge sidebar: where its top sits (root px) and the icon under the finger (-1 for none). */
    var edgeTop by mutableFloatStateOf(0f)
    var edgeSel by mutableIntStateOf(-1)

    /** Which widget each stack is showing (for taking one out). */
    val stackPage = androidx.compose.runtime.mutableStateMapOf<String, Int>()

    /** Let go of the clock drawer's month and day: a flick or past two fifths opens it, otherwise it slides back. */
    fun settleDay(velocityY: Float) {
        val open = velocityY > 900f || (velocityY > -900f && day > 0.4f)
        layer = if (open) Layer.Day else if (layer == Layer.Day) Layer.None else layer
        gesturing = false
    }

    /** The cover's, with its two stops: a flick goes on to the next one, and so does a pull a quarter of the way there. */
    fun settleWeek(velocityY: Float) {
        val y = day * dayPx + dayMore * morePx
        val stops = listOf(0f, dayPx, dayPx + morePx)
        val from = if (layer != Layer.Day) 0 else if (dayFull) 2 else 1
        val near = stops.indices.minBy { kotlin.math.abs(stops[it] - y) }
        val to = when {
            velocityY > 700f -> stops.indexOfFirst { it > y + 1f }.let { if (it < 0) 2 else it }
            velocityY < -700f -> stops.indexOfLast { it < y - 1f }.coerceAtLeast(0)
            near != from -> near
            from < 2 && y > stops[from] + (stops[from + 1] - stops[from]) * 0.25f -> from + 1
            from > 0 && y < stops[from] - (stops[from] - stops[from - 1]) * 0.25f -> from - 1
            else -> from
        }
        dayFull = to == 2
        layer = if (to > 0) Layer.Day else if (layer == Layer.Day) Layer.None else layer
        gesturing = false
    }

    fun settleSheet(velocityY: Float) {
        val open = velocityY < -1400f || (velocityY < 1400f && sheet > 0.33f)
        layer = if (open) Layer.Apps else if (layer == Layer.Apps) Layer.None else layer
        gesturing = false
    }

    var menuApp by mutableStateOf<AppEntry?>(null)
    var menuFromDock by mutableStateOf(false)
    var menuHomeId by mutableStateOf<String?>(null)
    var menuFolderId by mutableStateOf<String?>(null)
    var anchor by mutableStateOf(Rect.Zero)
    var above by mutableStateOf(true)
    var pair by mutableStateOf<AppPair?>(null)
    var seedLeft by mutableStateOf<String?>(null)
    var openCount by mutableIntStateOf(0)
    var folderId by mutableStateOf<String?>(null)
    var renameKey by mutableStateOf<String?>(null)

    // drag
    var hold by mutableStateOf<Hold?>(null)
    var drag by mutableStateOf<Hold?>(null)
    var dragPos by mutableStateOf(Offset.Zero)

    // geometry, written by the grid and dock
    var screen by mutableIntStateOf(0)
    var page by mutableIntStateOf(0)
    var jumpToPage by mutableStateOf<Int?>(null)
    var gridRect by mutableStateOf(Rect.Zero)
    /** A cell as it is on screen, so smaller while the page is stepped back. */
    val cellW get() = gridRect.width / gridCols(screen)
    val cellH get() = gridRect.height / gridRows(screen)
    var cellWdp by mutableFloatStateOf(90f)
    var cellHdp by mutableFloatStateOf(130f)
    /** The home pages. */
    var pager by mutableStateOf<androidx.compose.foundation.pager.PagerState?>(null)
    /** How many pages come before the first home page in [pager], and which one shows right now, as they move (the first is 0, the widgets page -1). */
    var pagerOff by mutableIntStateOf(0)
    val pos: Float get() = pager?.let { it.currentPage + it.currentPageOffsetFraction - pagerOff } ?: 0f
    /** Where the grid starts on the page (dp). */
    var gridTopDp by mutableFloatStateOf(48f)
    /** How many rows at the grid's top the clock drawer covers on this page. */
    var heldNow by mutableIntStateOf(0)
    val heldPx get() = cellH * heldNow
    /** How tall the clock drawer is under the bar when it's out (px). */
    var clockPx by mutableIntStateOf(0)
    /** The app drawer needs the clock's room (the keyboard is up), so the clock steps aside. */
    var sheetCrowds by mutableStateOf(false)
    var dockRect by mutableStateOf(Rect.Zero)
    var pinRect by mutableStateOf(Rect.Zero)
    var dockSlotPx by mutableFloatStateOf(1f)
    var dockPadPx by mutableFloatStateOf(0f)

    fun close() {
        layer = Layer.None
        menuParent = Layer.None
    }

    /** What a hold menu was opened over (the drawer or a folder), so it can close back to it. */
    var menuParent by mutableStateOf(Layer.None)
    private val menuOpen get() = layer == Layer.Menu || layer == Layer.PairMenu || layer == Layer.Tags || layer == Layer.TagEdit
    /** The drawer is up: on its own, or under a menu opened from it. */
    val inApps get() = layer == Layer.Apps || (menuOpen && menuParent == Layer.Apps)
    /** A folder is open: on its own, or under a menu opened from it. */
    val inFolder get() = layer == Layer.Folder || (menuOpen && menuParent == Layer.Folder)

    /** Back or a tap outside: a menu over the drawer or a folder goes back to it, anything else closes. */
    fun back() {
        if (menuOpen && menuParent != Layer.None) {
            layer = menuParent
            menuParent = Layer.None
        } else close()
    }

    fun toggle(l: Layer) {
        layer = if (layer == l) Layer.None else l
    }

    fun beginDrag(at: Offset) {
        drag = hold
        dragPos = at
        layer = Layer.None
        menuParent = Layer.None
    }

    fun showMenu(app: AppEntry, rect: Rect, above: Boolean, fromDock: Boolean, homeId: String? = null, folderId: String? = null) {
        menuApp = app
        anchor = rect
        this.above = above
        menuFromDock = fromDock
        menuHomeId = homeId
        menuFolderId = folderId
        menuParent = if (layer == Layer.Apps || layer == Layer.Folder) layer else Layer.None
        layer = Layer.Menu
    }

    fun showPairMenu(p: AppPair, rect: Rect, above: Boolean) {
        pair = p
        anchor = rect
        this.above = above
        menuParent = if (layer == Layer.Apps || layer == Layer.Folder) layer else Layer.None
        layer = Layer.PairMenu
    }

    /** Held folder on the home screen, which is [folderId]. */
    fun showFolderMenu(id: String, rect: Rect, icon: Rect?) {
        folderId = id
        folderIcon = icon
        anchor = rect
        above = rect.center.y > gridRect.center.y
        layer = Layer.FolderMenu
    }

    fun nameFolder() {
        openCount++
        layer = Layer.FolderName
    }

    fun newPair(leftKey: String? = null) {
        pair = null
        seedLeft = leftKey
        openCount++
        layer = Layer.PairMaker
    }

    fun editPair(p: AppPair) {
        pair = p
        seedLeft = null
        openCount++
        layer = Layer.PairMaker
    }

    /** The folder's icon on screen when it was opened from it, so the icon can lift over the dim. */
    var folderIcon by mutableStateOf<Rect?>(null)

    fun openFolder(id: String, icon: Rect? = null) {
        folderId = id
        folderIcon = icon
        layer = Layer.Folder
    }

    /** The app whose tags are being picked, and the tag being edited. */
    var tagApp by mutableStateOf<String?>(null)
    var tagId by mutableStateOf<String?>(null)

    /** Pick [key]'s drawer tags; over the drawer if that's where it was held. */
    fun pickTags(key: String) {
        tagApp = key
        openCount++
        layer = Layer.Tags
    }

    /** The tag being edited was just made: Cancel throws it away. */
    var tagFresh by mutableStateOf(false)

    /** Edit a drawer tag, over the drawer. */
    fun editTag(id: String, fresh: Boolean = false) {
        tagId = id
        tagFresh = fresh
        openCount++
        if (layer == Layer.Apps) menuParent = Layer.Apps
        layer = Layer.TagEdit
    }

    fun rename(key: String) {
        renameKey = key
        openCount++
        layer = Layer.Rename
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Home(st: HomeState, ui: Ui) {
    val ctxRoot = LocalContext.current
    val tick = rememberTick()
    BoxWithConstraints(Modifier.fillMaxSize().dragTracker(st, ui).edgeTracker(st, ui, tick) { Actions.open(ctxRoot, st, it) }) {
        val compact = maxWidth < 600.dp
        val screenH = maxHeight
        val screenW = maxWidth
        val density = LocalDensity.current
        val screenHpx = with(density) { screenH.toPx() }
        SideEffect { ui.screenHpx = screenHpx; ui.screenWdp = screenW.value; ui.screenWpx = with(density) { screenW.toPx() }; ui.dpPx = density.density }

        // What a finger pulls follows it; otherwise it springs to wherever the layer says.
        LaunchedEffect(ui.layer, ui.gesturing) {
            if (!ui.gesturing) animate(ui.day, if (ui.layer == Layer.Day) 1f else 0f, animationSpec = spring(1f, 380f)) { v, _ -> ui.day = v }
        }
        LaunchedEffect(ui.layer, ui.dayFull, ui.gesturing) {
            if (ui.gesturing) return@LaunchedEffect
            if (ui.layer != Layer.Day) ui.dayFull = false
            animate(ui.dayMore, if (ui.layer == Layer.Day && ui.dayFull) 1f else 0f, animationSpec = spring(1f, 380f)) { v, _ -> ui.dayMore = v }
        }
        // Each screen has its own: folding or unfolding the phone closes it.
        LaunchedEffect(compact) { ui.sides = false; if (ui.layer == Layer.Day || ui.layer == Layer.Beside) ui.close() }
        LaunchedEffect(ui.layer) {
            animate(ui.settings, if (ui.layer == Layer.Settings) 1f else 0f, animationSpec = spring(1f, 380f)) { v, _ -> ui.settings = v }
        }
        LaunchedEffect(ui.layer, ui.gesturing) {
            if (!ui.gesturing) animate(ui.sheet, if (ui.inApps) 1f else 0f, animationSpec = spring(1f, 380f)) { v, _ -> ui.sheet = v }
        }

        // Edit mode: the page steps back, once its wallpaper is there to step back with it.
        LaunchedEffect(ui.editing, compact, st.glass) {
            if (ui.editing) st.loadWall(if (compact) 1 else 0) else { ui.selected = null; ui.tray = Tray.None }
            animate(ui.editFade, if (ui.editing) 1f else 0f, animationSpec = spring(1f, 320f)) { v, _ -> ui.editFade = v.coerceIn(0f, 1f) }
            if (!ui.editing) st.dropWall()
        }
        LaunchedEffect(ui.editing && ui.tray == Tray.Add) {
            animate(ui.addFade, if (ui.editing && ui.tray == Tray.Add) 1f else 0f, animationSpec = spring(1f, 320f)) { v, _ -> ui.addFade = v.coerceIn(0f, 1f) }
        }

        val open = ui.layer != Layer.None
        val floating = ui.layer == Layer.Menu || ui.layer == Layer.PairMenu || ui.layer == Layer.FolderMenu
        val edge = ui.layer == Layer.Edge
        val panel = open && !floating && !edge && ui.layer != Layer.Day && ui.layer != Layer.Apps && ui.layer != Layer.Settings && ui.layer != Layer.Widgets
        val panelDim by animateFloatAsState(if (ui.inFolder) 0.22f else if (panel) 0.4f else if (floating) 0.3f else if (edge) 0.14f else 0f, label = "dim")
        val dim = maxOf(panelDim, ui.sheet * 0.45f, ui.day * 0.3f)
        val covered by animateFloatAsState(if (ui.layer in FLOATING) 1f else 0f, spring(1f, 420f), label = "covered")

        // Android's status bar; everything starts under it.
        val barH = with(density) { WindowInsets.statusBarsIgnoringVisibility.getTop(this).toDp() }.coerceAtLeast(40.dp)

        // ---------- desktop (eases back under settings, and further in edit mode) ----------
        if (ui.editShown) EditBackdrop(st, ui, Modifier.zIndex(-3f))
        // The glass on a page lies on that page's own wallpaper while each has one.
        val onDock = remember(st, ui) { { if (st.wall != null && ui.editShown) ui.cardRect(ui.pos.roundToInt()) else null } }
        val onFirst = remember(st, ui) { { if (st.wall != null && ui.editShown) ui.cardRect(0) else null } }
        Column(
            Modifier.zIndex(-2f).fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .graphicsLayer {
                    val s = 1f - 0.06f * ui.settings
                    val k = ui.pageK * s
                    scaleX = k; scaleY = k
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    translationY = ui.cardBottom - ui.pageK * size.height + size.height * (ui.pageK - k) / 2
                    alpha = (1f - (if (st.glass == null) 0.8f else 1f) * ui.settings).coerceAtLeast(0f)
                },
        ) {
            Spacer(Modifier.height(barH + 8.dp))
            SideEffect { ui.gridTopDp = barH.value + 8f }
            HomeGrid(st, ui, compact, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp))
            // The app drawer takes the dock's place, and so do the panels that open there.
            Box(Modifier.fillMaxWidth().padding(top = 8.dp).graphicsLayer { alpha = (1f - maxOf(ui.sheet, covered)) * ui.sharedAlpha }, contentAlignment = Alignment.BottomCenter) {
                // Crossfade between the dock and the widgets page's bar, both kept centred (Crossfade's own box pinned them left).
                androidx.compose.animation.AnimatedContent(
                    ui.feedEditing && !ui.editing,
                    transitionSpec = {
                        androidx.compose.animation.fadeIn(tween(220)) togetherWith androidx.compose.animation.fadeOut(tween(160)) using
                            androidx.compose.animation.SizeTransform(clip = false)
                    },
                    contentAlignment = Alignment.BottomCenter,
                    label = "editBar",
                ) { bar ->
                    if (bar) FeedTools(st, ui) else androidx.compose.runtime.CompositionLocalProvider(LocalWallRect provides onDock) { Dock(st, ui, compact, Modifier) }
                }
            }
        }

        // ---------- the clock drawer, behind the status bar ----------
        // Drawers grow out of its glass, so while one is out it sits above the dim with it.
        val barUp = ui.dayShown
        // In edit mode it's part of the first page, and goes where that goes.
        val barAt = Modifier.zIndex(if (barUp) 1f else -1f).graphicsLayer {
            alpha = 1f - ui.settings
            if (ui.editShown) {
                val r = ui.cardRect(0)
                val k = r.width / ui.screenWpx
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = k; scaleY = k
                translationX = r.left; translationY = r.top
                val c = CornerRadius(40.dp.toPx() * minOf(1f, ui.editFade * 3f) / k)
                // Only the top corners show: the lower ones are past its end.
                shape = object : androidx.compose.ui.graphics.Shape {
                    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density) =
                        androidx.compose.ui.graphics.Outline.Rounded(RoundRect(Rect(0f, 0f, size.width, size.height + c.y), c))
                }
                clip = true
            }
        }.then(if (ui.editing) Modifier.takeTaps { ui.editBack() } else Modifier)
        val aside by animateFloatAsState(if (ui.inApps && ui.sheetCrowds) 1f else 0f, spring(1f, 380f), label = "clockAside")
        val clockOut = { maxOf((1f - kotlin.math.abs(ui.pos)).coerceIn(0f, 1f), ui.editFade) * (1f - aside) }
        androidx.compose.runtime.CompositionLocalProvider(LocalWallRect provides onFirst) {
            if (compact) CoverTop(st, ui, barH, clockOut, barAt)
            else InnerTop(st, ui, barH, clockOut, barAt)
        }

        // ---------- edit mode: what's under the page ----------
        if (ui.editShown) {
            EditShade(st, ui, Modifier)
            // The widgets page peeks in on the left: tap it to edit that instead.
            if (ui.editing && st.feedOn && ui.page == 0 && ui.tray != Tray.Add) Box(
                Modifier.width(if (compact) 40.dp else 60.dp).fillMaxHeight(0.8f)
                    .clickable(interactionSource = null, indication = null) { ui.editing = false; ui.jumpToPage = -1; ui.feedNext = true },
            )
            EditTools(st, ui, compact)
        }

        // ---------- dim + tap outside to close ----------
        if (open || dim > 0.001f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dim))
                    .then(if (open) Modifier.pointerInput(Unit) { detectTapGestures { ui.back() } } else Modifier),
            )
        }

        // ---------- the app drawer ----------
        if (ui.sheet > 0.001f || ui.inApps) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
                Sheet(st, ui, compact, barH, Modifier.fillMaxSize())
            }
            // Under a menu opened from it the drawer darkens, all but what's held, and a tap closes the menu.
            val over = ui.inApps && ui.layer != Layer.Apps
            val shade by animateFloatAsState(if (over) 0.55f else 0f, tween(180), label = "shade")
            if (shade > 0f) Box(
                Modifier.fillMaxSize()
                    .then(if (over) Modifier.pointerInput(Unit) { detectTapGestures { ui.back() } } else Modifier)
                    .drawBehind {
                        // A line's highlight stops short of the panel's sides, a logo's fills its spot.
                        val a = if (ui.anchor.width > 240.dp.toPx()) Rect(ui.anchor.left + 10.dp.toPx(), ui.anchor.top, ui.anchor.right - 10.dp.toPx(), ui.anchor.bottom) else ui.anchor
                        val held = Path().apply { addRoundRect(RoundRect(a, CornerRadius(minOf(a.height / 2, 22.dp.toPx())))) }
                        if (floating) clipPath(held, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = shade)) } else drawRect(Color.Black.copy(alpha = shade))
                    },
            )
        }

        // ---------- settings: full screen, on the same glass ----------
        if (ui.settings > 0.001f || ui.layer == Layer.Settings) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
                SettingsPanel(st, ui, compact, Modifier.fillMaxSize())
            }
        }

        // ---------- widget picker: full screen, on the same glass ----------
        val widgetsP by animateFloatAsState(if (ui.layer == Layer.Widgets) 1f else 0f, spring(1f, 380f), label = "widgets")
        if (widgetsP > 0.001f) WidgetPicker(st, ui, { widgetsP }, Modifier.fillMaxSize())

        // ---------- the edge sidebar ----------
        val edgeP by animateFloatAsState(if (edge) 1f else 0f, spring(0.86f, 600f), label = "edge")
        if (edgeP > 0.001f) EdgePanel(st, ui, { edgeP }) { Actions.open(ctxRoot, st, it) }

        // ---------- panels, floating where the app drawer does and riding up on the keyboard ----------
        Box(
            Modifier.fillMaxSize().padding(top = barH + 4.dp)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(bottom = 8.dp),
        ) {
            val wide = if (compact) Modifier.padding(horizontal = 14.dp).fillMaxWidth() else Modifier.width(420.dp)
            Raised(ui.layer == Layer.PairMaker) { PairMaker(st, ui, wide.heightIn(max = 640.dp).fillMaxHeight()) }
            Raised(ui.layer == Layer.Tags) { TagsPanel(st, ui, wide) }
            Raised(ui.layer == Layer.TagEdit) { TagEditPanel(st, ui, wide) }
            Raised(ui.layer == Layer.Rename) { NameIconPanel(st, ui, wide) }
            Raised(ui.layer == Layer.FolderName) { FolderNamePanel(st, ui, wide) }
        }
        // A new tag that wasn't saved goes again, however its panel was closed.
        LaunchedEffect(ui.layer) { if (ui.layer != Layer.TagEdit && ui.tagFresh) { ui.tagFresh = false; ui.tagId?.let { st.deleteTag(it) } } }

        // ---------- the wallpaper changed elsewhere: a one-time note above the dock ----------
        if (st.glassNote && ui.offer == null && ui.layer == Layer.None && !ui.editing && ui.drag == null) {
            GlassNote(
                st, ui,
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 92.dp).width(minOf(screenW - 32.dp, 440.dp)),
            )
        }

        // ---------- a short note above the dock ----------
        ui.dockNote?.let { note ->
            LaunchedEffect(ui.noteKey) { kotlinx.coroutines.delay(2600); ui.clearNote() }
            Row(
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 92.dp)
                    .height(46.dp).panel(st, RoundedCornerShape(23.dp)).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph("keep", size = 18.dp, color = LocalPal.current.acc)
                Spacer(Modifier.width(10.dp))
                Lbl(note, size = 13.5.sp)
            }
        }

        // ---------- an open folder: glass grown out of its icon ----------
        val folderP by animateFloatAsState(if (ui.inFolder) 1f else 0f, spring(0.82f, 520f), label = "folder")
        // The folder's icon lifts on its own soft spring (no bounce), drawn from the first frame so it never blinks.
        val folderLift by animateFloatAsState(if (ui.inFolder) 1f else 0f, spring(1f, 300f), label = "folderLift")
        if (ui.inFolder || folderP > 0.001f || folderLift > 0.001f) FolderPopup(st, ui, { folderP }, { folderLift }, Modifier.fillMaxSize())

        // ---------- menus, grown out of what was held ----------
        if (ui.layer == Layer.Menu) {
            Anchored(ui.anchor, ui.above, if (ui.menuFromDock) 18f else 10f) { GrowIn(ui.above) { AppMenu(st, ui) } }
        }
        if (ui.layer == Layer.PairMenu) {
            Anchored(ui.anchor, ui.above, 10f) { GrowIn(ui.above) { PairMenu(st, ui) } }
        }
        if (ui.layer == Layer.FolderMenu) {
            Anchored(ui.anchor, ui.above, 10f) { GrowIn(ui.above) { FolderMenu(st, ui) } }
        }

        // ---------- open two apps side by side ----------
        Sides(st, ui, compact)

        // ---------- something to undo: above the dock, or between the page and the words in edit mode ----------
        OfferTimer(st, ui)
        // Out of the way of a panel or picker opened meanwhile.
        AnimatedVisibility(
            ui.offer != null && ui.layer in setOf(Layer.None, Layer.Apps, Layer.Folder, Layer.Settings),
            if (ui.editing) Modifier.align(Alignment.TopCenter).offset { IntOffset(0, (ui.cardBottom + (if (ui.tray == Tray.Add) -(OFFER_H + 8.dp) else 10.dp).toPx()).roundToInt()) }
            else Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)).padding(bottom = 86.dp),
            enter = fadeIn() + androidx.compose.animation.slideInVertically(spring(1f, 420f)) { it / 2 },
            exit = fadeOut(),
        ) {
            // Kept while it fades out.
            val last = remember { arrayOfNulls<BarOffer>(1) }
            ui.offer?.let { last[0] = it }
            last[0]?.let { OfferBar(st, ui, it, minOf(screenW - 32.dp, 480.dp), Modifier) }
        }

        // ---------- dragging ----------
        if (ui.drag != null) {
            if (!ui.editing) RemoveZone(st, ui, Modifier.align(Alignment.TopCenter).padding(top = barH))
            Ghost(st, ui)
        }
    }
}

/** Pops in from the side it's attached to: a quick spring in scale and fade. */
@Composable
fun GrowIn(fromBottom: Boolean, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 520f)) }
    Box(
        Modifier.graphicsLayer {
            alpha = a.value.coerceIn(0f, 1f)
            val k = 0.86f + 0.14f * a.value
            scaleX = k
            scaleY = k
            transformOrigin = TransformOrigin(0.2f, if (fromBottom) 1f else 0f)
        },
    ) { content() }
}

@Composable
private fun BoxScope.Raised(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible,
        Modifier.align(Alignment.BottomCenter),
        enter = fadeIn() + androidx.compose.animation.slideInVertically(spring(1f, 420f)) { it / 6 },
        exit = fadeOut() + androidx.compose.animation.slideOutVertically { it / 8 },
    ) { content() }
}

/** What a home item is called, under the page in edit mode and while it's dragged. */
fun itemName(st: HomeState, ctx: android.content.Context, item: HomeItem): String = when (item.type) {
    "app" -> st.app(item.app)?.label ?: "App"
    "folder" -> item.name.ifBlank { "Folder" }
    "shortcut" -> item.name
    "nwidget" -> ninomaeWidgets.firstOrNull { it.first == item.kind }?.second ?: "Widget"
    "stack" -> "Widget stack"
    else -> AppWidgets.info(item.widgetId)?.loadLabel(ctx.packageManager) ?: "Widget"
}

fun itemGlyph(item: HomeItem): String = when (item.type) {
    "folder" -> "folder"
    "shortcut" -> "shortcut"
    "stack" -> "layers"
    "nwidget" -> when (item.kind) { "clock" -> "schedule"; "calendar" -> "calendar_month"; "player" -> "music_note"; "greeting" -> "waving_hand"; "jump" -> "history"; "photos" -> "photo_library"; "next" -> "event"; else -> "widgets" }
    else -> "widgets"
}

private val RemoveRed = Color(0xFF96302A)

/** A red pill at the top while dragging, with a line saying what letting go there does. */
@Composable
private fun RemoveZone(st: HomeState, ui: Ui, modifier: Modifier) {
    val src = ui.drag?.src ?: return
    val (text, hint) = when {
        src.item != null -> "Remove" to "Let go to take it off home"
        src.folderId != null -> "Take out" to "Let go to take it out of the folder"
        src.fromDock -> "Unpin" to "Let go to take it off the dock"
        else -> return
    }
    val over = overRemoveZone(ui)
    val k by animateFloatAsState(if (over) 1.08f else 1f, spring(0.6f, 600f), label = "remove")
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.graphicsLayer { scaleX = k; scaleY = k }.height(44.dp)
                .then(if (over) Modifier.clip(shape).background(Color(0xFFB8463E)) else Modifier.frosted(st, shape, wash = 0.78f, edge = 0.09f).background(RemoveRed.copy(alpha = 0.55f)))
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(if (src.item != null) "delete" else "remove_circle", size = 20.dp, color = Color(0xFFFFDAD5))
            Spacer(Modifier.width(8.dp))
            Lbl(text, size = 15.sp, color = Color(0xFFFFE6E2), weight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(6.dp))
        androidx.compose.foundation.text.BasicText(
            hint,
            style = androidx.compose.ui.text.TextStyle(
                color = Color.White, fontSize = 12.sp, fontFamily = Sans,
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 1.5f), 6f),
            ),
        )
    }
}

/** What's under the finger while dragging: an app's icon, or a widget lifted as a panel with its name and size. */
@Composable
private fun Ghost(st: HomeState, ui: Ui) {
    val pal = LocalPal.current
    val density = LocalDensity.current
    val ctx = LocalContext.current
    val src = ui.drag?.src ?: return
    val item = src.item
    val span = item?.takeIf { it.isWidget || it.w * it.h > 1 }
    // A big widget follows the finger at most a little wider than a phone row, so it doesn't cover the grid.
    val wDp = if (span != null) minOf(ui.cellWdp * span.w, 340f).dp else 60.dp
    val hDp = if (span != null) minOf(ui.cellHdp * span.h, 118f).coerceAtLeast(84f).dp else 60.dp
    val wPx = with(density) { wDp.toPx() }
    val hPx = with(density) { hDp.toPx() }
    val shape = RoundedCornerShape(PIECE_R)
    Box(
        Modifier
            .offset { IntOffset((ui.dragPos.x - wPx / 2).roundToInt(), (ui.dragPos.y - hPx / 2).roundToInt()) }
            .size(wDp, hDp)
            .scale(1.04f * ui.pageK),
        contentAlignment = Alignment.Center,
    ) {
        when {
            span != null -> Row(
                Modifier.fillMaxSize().shadow(18.dp, shape).panel(st, shape).padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(itemGlyph(span), size = 28.dp, color = pal.acc)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Lbl(itemName(st, ctx, span), size = 16.sp, weight = FontWeight.SemiBold)
                    Lbl("${span.w} × ${span.h}", size = 13.sp, color = pal.sub)
                }
            }
            item?.type == "folder" -> FolderIcon(st, item, 58.dp)
            item?.type == "shortcut" -> AppIcon(st.byPkg[item.pkg], 58.dp)
            else -> AppIcon(st.app(src.appKey ?: item?.app), 58.dp)
        }
    }
}

/** The wallpaper was changed in another app, so the glass went plain. Once, above the dock. */
@Composable
private fun GlassNote(st: HomeState, ui: Ui, modifier: Modifier) {
    val pal = LocalPal.current
    Row(
        modifier.height(BAR_H).panel(st, CircleShape).padding(start = 22.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph("wallpaper", size = 24.dp, color = pal.acc)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Lbl("New wallpaper", size = 15.sp, weight = FontWeight.SemiBold)
            Lbl("Pick it here to frost the glass", size = 12.sp, color = pal.sub)
        }
        Pill("Pick", 36.dp) { st.dismissGlassNote(); ui.pickWallpaper() }
        Spacer(Modifier.width(4.dp))
        Box(Modifier.size(36.dp).clip(CircleShape).clickable { st.dismissGlassNote() }, contentAlignment = Alignment.Center) {
            Glyph("close", size = 20.dp, color = pal.sub)
        }
    }
}

/** Places the menu above or below [anchor] (root coordinates), kept on screen and off the keyboard. */
@Composable
fun Anchored(anchor: Rect, above: Boolean, gapDp: Float, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.ime)) { measurables, c ->
        val p = measurables.first().measure(Constraints(maxWidth = c.maxWidth, maxHeight = c.maxHeight))
        val m = 8.dp.roundToPx()
        val gap = (gapDp * density).roundToInt()
        layout(c.maxWidth, c.maxHeight) {
            val x = anchor.left.roundToInt().coerceIn(m, (c.maxWidth - p.width - m).coerceAtLeast(m))
            val y = if (above) anchor.top.roundToInt() - gap - p.height else anchor.bottom.roundToInt() + gap
            p.place(x, y.coerceIn(m, (c.maxHeight - p.height - m).coerceAtLeast(m)))
        }
    }
}

// ---------- time and text helpers ----------

/** One minute clock for everything on screen. It ticks on the minute, and again on resume (timers stop in deep sleep). */
object Clock {
    var now by mutableStateOf(LocalDateTime.now())
        private set
    private var job: kotlinx.coroutines.Job? = null

    fun tick() { now = LocalDateTime.now() }

    fun start() {
        if (job?.isActive == true) return
        job = kotlinx.coroutines.MainScope().launch {
            while (true) {
                tick()
                delay(60_000 - System.currentTimeMillis() % 60_000 + 50)
            }
        }
    }

    fun stop() { job?.cancel(); job = null }
}

fun rememberNow(): LocalDateTime = Clock.now

@Composable
fun clockText(now: LocalDateTime): String {
    val ctx = LocalContext.current
    val fmt = if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm"
    return now.format(DateTimeFormatter.ofPattern(fmt))
}

fun greeting(now: LocalDateTime, name: String): String {
    val part = when (now.hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    return if (name.isBlank()) part else "$part, $name"
}
