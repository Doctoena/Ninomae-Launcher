package dev.ninomae.home

import androidx.compose.ui.input.pointer.PointerEventPass
import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/*
 * The widgets page: floating pieces you arrange yourself. Nothing moves on its own: a piece stays where it was put, and the
 * player keeps its spot while nothing plays.
 */

/** A piece reuses HomeItem: y is the order, w is 1 (half width) or 2 (full), h the height in rows of [FEED_ROW] dp for the ones that have one. */
private const val FEED_ROW = 92
val PIECE_R = 34.dp
private val HALF_H = 124.dp
val BAR_H = 64.dp
private val BETWEEN = 8.dp
/** The buttons on a piece while editing: its handle, then its cross at the end. */
private val TOOL = 44.dp
private val TOOL_INSET = 10.dp
/** The pieces shaped like the dock. */
private val BARS = setOf("player", "yours", "jump")

private data class Piece(val kind: String, val glyph: String, val name: String)

/** Ninomae's own pieces. */
private val PIECES = listOf(
    Piece("date", "today", "Date"),
    Piece("weather", "partly_cloudy_day", "Weather"),
    Piece("next", "event", "Next"),
    Piece("calendar", "calendar_month", "Calendar"),
    Piece("player", "play_circle", "Player"),
    Piece("yours", "apps", "Your apps"),
    Piece("jump", "history", "Recent apps"),
    Piece("photos", "photo_library", "Photos"),
)

private const val MAX_APPS = 6

/** The page as it was left. The first time, it's set up with a few pieces, over any Android widgets and photos already there. */
fun loadFeed(prefs: SharedPreferences): List<HomeItem> {
    val items = loadHome(prefs, "feedItems")
    if (prefs.getBoolean("feedPieces", false)) return items
    fun keys(name: String) = prefs.getString(name, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
    val docked = keys("pinned").toSet()
    val fresh = listOf(
        piece("next", 0), piece("calendar", 1), piece("player", 2),
        piece("yours", 3).copy(apps = keys("recent").filter { it !in docked }.take(5)),
    )
    val kept = items.filter { it.type == "widget" || it.kind == "photos" }.map { if (prefs.getBoolean("feedWidths", false)) it else it.copy(w = 2) }
    val all = (fresh + kept).mapIndexed { i, it -> it.copy(y = i) }
    prefs.edit().putString("feedItemsBefore", prefs.getString("feedItems", null)).putString("feedItems", homeToJson(all)).putBoolean("feedPieces", true).apply()
    return all
}

private fun piece(kind: String, y: Int) =
    HomeItem("p-$kind-${System.nanoTime()}", -1, 0, 0, y, if (kind == "date" || kind == "weather") 1 else 2, if (kind == "photos") 3 else 1, type = "nwidget", kind = kind)

fun HomeState.saveFeed() = prefs.edit().putString("feedItems", homeToJson(feed)).apply()

private fun HomeState.commitFeed(items: List<HomeItem>) {
    feed = items.mapIndexed { i, it -> it.copy(y = i) }
    saveFeed()
}

fun HomeState.addFeedAndroidWidget(widgetId: Int, w: Int, rows: Int) =
    commitFeed(feed + HomeItem(newId(), -1, 0, 0, feed.size, w.coerceIn(1, 2), rows.coerceIn(1, 5), type = "widget", widgetId = widgetId))

private fun HomeState.addPiece(kind: String) = commitFeed(feed + piece(kind, feed.size))

private fun HomeState.changePiece(item: HomeItem) = commitFeed(feed.map { if (it.id == item.id) item else it })

private fun HomeState.removePiece(item: HomeItem) {
    letGo(item)
    commitFeed(feed.filter { it.id != item.id })
}

/** Half-width pieces next to each other share a row; everything else gets its own. */
private fun feedRows(items: List<HomeItem>): List<List<HomeItem>> {
    val out = mutableListOf<List<HomeItem>>()
    var i = 0
    while (i < items.size) {
        val a = items[i]
        val b = items.getOrNull(i + 1)
        if (a.w == 1 && b != null && b.w == 1) { out += listOf(a, b); i += 2 } else { out += listOf(a); i++ }
    }
    return out
}

/** The order with [id] moved to where [at], the middle of it, is held, or null when it belongs where it is. */
private fun reordered(items: List<HomeItem>, id: String, at: Offset, spots: Map<String, Rect>): List<HomeItem>? {
    val from = items.indexOfFirst { it.id == id }
    if (from < 0) return null
    val me = items[from]
    val row = feedRows(items).firstOrNull { r -> spots[r.first().id]?.let { at.y in it.top..it.bottom } == true || spots[r.last().id]?.let { at.y in it.top..it.bottom } == true } ?: return null
    val over = (if (row.size == 2) row.firstOrNull { spots[it.id]?.let { s -> at.x in s.left..s.right } == true } else row.first()) ?: return null
    if (over.id == id) return null
    val spot = spots[over.id] ?: return null
    val on = items.indexOf(over) > from
    // Only once it's past the middle, so two pieces of different heights don't keep trading places.
    if (on != (if (me in row) at.x > spot.center.x else at.y > spot.center.y)) return null
    // A full-width piece goes round a pair, never between the two.
    val to = items.indexOf(if (me.w == 2 && row.size == 2) (if (on) row.last() else row.first()) else over)
    return items.toMutableList().apply { removeAt(from); add(to, me) }
}

// ---------------------------------------------------------------- the page

@Composable
fun FeedPage(st: HomeState, ui: Ui) {
    val editing = ui.feedEditing
    val adding = ui.feedAdding
    // The piece whose choices are open.
    var tapped by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(editing, adding) { if (!editing || adding) tapped = null }
    LaunchedEffect(ui.page) { if (ui.page >= 0) ui.feedDone() else if (ui.feedNext) { ui.feedNext = false; ui.feedEditing = true } }
    // Something was added: back to the page to see it.
    LaunchedEffect(st.feed.size) { ui.feedAdding = false }
    LaunchedEffect(st.locked) { if (st.locked) ui.feedDone() }
    BackHandler(ui.page < 0 && ui.layer == Layer.None && (editing || adding)) {
        if (adding) ui.feedAdding = false else if (tapped != null) tapped = null else ui.feedDone()
    }

    Box(Modifier.fillMaxSize().holdAnywhere(!editing && !st.locked) { ui.feedEditing = true }, contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxSize().padding(horizontal = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Head(st)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val away by animateFloatAsState(if (adding) 1f else 0f, label = "pieces")
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - away }) {
                    Pieces(st, ui, editing, tapped, { tapped = it }, onEdit = { ui.feedEditing = true; tapped = it })
                }
                // Holds what's under the list while it's open.
                if (adding) Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { ui.feedAdding = false })
                androidx.compose.animation.AnimatedVisibility(adding, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it / 8 }, exit = fadeOut() + slideOutVertically { it / 8 }) {
                    AddPanel(st, onClose = { ui.feedAdding = false }, onOther = { ui.feedAdding = false; ui.pickForFeed = true; ui.layer = Layer.Widgets }) { st.addPiece(it); ui.feedAdding = false }
                }
            }
            // Nothing here yet, so nothing shows how to start.
            if (st.feed.isEmpty() && !editing && !st.locked) Box(Modifier.padding(bottom = 10.dp).height(48.dp).frosted(st, CircleShape, wash = 0.78f, edge = 0.09f).clickable { ui.feedEditing = true; ui.feedAdding = true }.padding(horizontal = 20.dp), contentAlignment = Alignment.Center) { AddWord(0f) }
        }
    }
}

@Composable
private fun AddWord(turn: Float) = Row(verticalAlignment = Alignment.CenterVertically) {
    Glyph("add", Modifier.graphicsLayer { rotationZ = turn }, size = 24.dp, color = LocalPal.current.acc)
    Spacer(Modifier.width(10.dp))
    Lbl("Add a piece", size = 16.sp, weight = FontWeight.SemiBold)
}

/** While the widgets page is being edited, the dock's own bar holds these in place of the apps. */
@Composable
fun FeedTools(st: HomeState, ui: Ui) {
    val turn by animateFloatAsState(if (ui.feedAdding) 45f else 0f, label = "add")
    Row(Modifier.dockBar(st), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.fillMaxHeight().clickable(interactionSource = null, indication = null) { ui.feedAdding = !ui.feedAdding }.padding(start = 16.dp, end = 18.dp), contentAlignment = Alignment.Center) { AddWord(turn) }
        BarLine()
        Box(Modifier.width(62.dp).fillMaxHeight().pressScale().clickable(interactionSource = null, indication = null) { ui.feedDone() }, contentAlignment = Alignment.Center) {
            Glyph("check", size = 30.dp, color = LocalPal.current.acc)
        }
    }
}

/** Holding anywhere, whatever is under the finger. What's there doesn't get the touch as a tap afterwards. */
private fun Modifier.holdAnywhere(on: Boolean, onHold: () -> Unit): Modifier = if (!on) this else composed {
    val haptic = LocalHapticFeedback.current
    val hold by rememberUpdatedState(onHold)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val moved = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull { it.id == down.id }
                    if (c == null || !c.pressed || e.changes.size > 1 || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                }
            }
            if (moved != null) return@awaitEachGesture
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            hold()
            do { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
        }
    }
}

/** The day and the weather straight on the wallpaper, each only until there's a piece for it. */
@Composable
private fun Head(st: HomeState) {
    val pal = LocalPal.current
    val date = st.feed.none { it.kind == "date" }
    val w = Glance.weather?.takeIf { st.feed.none { it.kind == "weather" } }
    if (!date && w == null) return
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (date) Shadowed(rememberNow().format(DateTimeFormatter.ofPattern("EEEE d")), 28.sp, pal.fg, FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        if (w != null) {
            Glyph(w.glyph, size = 24.dp, color = pal.acc)
            Spacer(Modifier.width(9.dp))
            Shadowed(w.temp, 20.sp, pal.fg, FontWeight.SemiBold)
        }
    }
}

/**
 * The pieces, resting at the bottom when there's room. While editing, the handle (or holding a piece) drags it to its place,
 * the cross takes it off and a tap opens its choices under it.
 */
@Composable
private fun Pieces(st: HomeState, ui: Ui, editing: Boolean, tapped: String?, onTapped: (String?) -> Unit, onEdit: (String) -> Unit) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scroll = rememberScrollState()
    // Where each piece was last placed, in the page's own space.
    val spots = remember { HashMap<String, Rect>() }
    val placed = remember { booleanArrayOf(true) }
    var held by remember { mutableStateOf<String?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var grab by remember { mutableStateOf(Offset.Zero) }
    val small by animateFloatAsState(if (editing) 0.94f else 1f, spring(0.85f, 500f), label = "edit")
    val tap by rememberUpdatedState(onTapped)
    val open by rememberUpdatedState(tapped)

    fun follow() {
        val id = held ?: return
        val spot = spots[id] ?: return
        if (!placed[0]) return
        reordered(st.feed, id, finger - grab + Offset(spot.width / 2, spot.height / 2), spots)?.let { st.feed = it; placed[0] = false; haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val room = constraints.maxHeight
        // Holding a piece near the top or bottom scrolls the page under it.
        LaunchedEffect(held) {
            val edge = with(density) { 72.dp.toPx() }
            val pace = with(density) { 7.dp.toPx() }
            while (held != null) {
                withFrameNanos { }
                val y = finger.y - scroll.value
                val by = if (y < edge) -pace else if (y > room - edge) pace else 0f
                if (by != 0f) { val went = scroll.scrollBy(by); if (went != 0f) { finger += Offset(0f, went); follow() } }
            }
        }
        LaunchedEffect(st.feed.size) { if (editing) scroll.animateScrollTo(scroll.maxValue) }

        val rows = feedRows(st.feed)
        val order = buildList {
            rows.forEach { row -> addAll(row); row.firstOrNull { editing && it.id == tapped }?.let { add(it.copy(id = "choices", w = 2)) } }
        }
        Layout(
            // Taller than the screen: the ends fade where it's cut.
            modifier = Modifier.fillMaxWidth().then(if (scroll.canScrollForward || scroll.canScrollBackward) Modifier.fadeEnds() else Modifier).verticalScroll(scroll)
                .graphicsLayer { scaleX = small; scaleY = small; transformOrigin = TransformOrigin(0.5f, 1f) }
                .pointerInput(editing) {
                    if (!editing) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val (id, spot) = spots.entries.firstOrNull { (k, r) -> r.contains(down.position) && st.feed.any { it.id == k } } ?: return@awaitEachGesture
                        val tools = TOOL.toPx()
                        val fromRight = spot.right - TOOL_INSET.toPx() - down.position.x
                        val onTools = kotlin.math.abs(down.position.y - spot.center.y) < tools / 2
                        if (onTools && fromRight < tools) return@awaitEachGesture
                        if (!(onTools && fromRight < tools * 2)) {
                            var up = false
                            val waited = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { up = waitForUpOrCancellation() != null; true } == null
                            if (!waited) { if (up) tap(if (open == id) null else id); return@awaitEachGesture }
                        }
                        tap(null)
                        grab = down.position - spot.topLeft
                        finger = down.position
                        held = id
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        drag(down.id) { finger = it.position; it.consume(); follow() }
                        held = null
                        st.saveFeed()
                    }
                },
            content = {
                order.forEach { item ->
                    key(item.id) {
                        val mine = held == item.id
                        val lift by animateFloatAsState(if (mine) 1.03f else 1f, label = "lift")
                        Box(
                            Modifier.zIndex(if (mine) 1f else 0f).glide { if (held == item.id) finger - grab else null }.graphicsLayer { scaleX = lift; scaleY = lift },
                        ) {
                            if (item.id == "choices") st.feed.firstOrNull { it.id == tapped }?.let { Choices(st, it) }
                            else {
                                PieceBody(st, ui, item) { onEdit(item.id) }
                                androidx.compose.animation.AnimatedVisibility(editing, Modifier.matchParentSize(), enter = fadeIn(), exit = fadeOut()) {
                                    // Over the piece, so its own buttons don't get the taps, and darker behind the tools.
                                    val shape = if (item.kind in BARS) CircleShape else RoundedCornerShape(PIECE_R)
                                    val dark = LocalPal.current.l0
                                    Box(
                                        Modifier.fillMaxSize().clip(shape).pointerInput(Unit) { }
                                            .background(Brush.horizontalGradient(0.3f to dark.copy(alpha = 0f), (if (item.w == 1) 0.5f else 0.68f) to dark.copy(alpha = 0.985f))),
                                    ) { Tools(Modifier.align(Alignment.CenterEnd)) { onTapped(null); ui.change(st, PIECES.firstOrNull { it.kind == item.kind }?.name ?: st.nameOf(item), "removed", glyph = PIECES.firstOrNull { it.kind == item.kind }?.glyph ?: "widgets") { st.removePiece(item) } } }
                                }
                            }
                        }
                    }
                }
            },
        ) { parts, c ->
            val gap = BETWEEN.roundToPx()
            val half = (c.maxWidth - gap) / 2
            val sizes = parts.mapIndexed { i, m -> val w = if (order[i].w == 1) half else c.maxWidth; m.measure(Constraints.fixedWidth(w)) }
            // Two halves in a row, then on to the next.
            val at = ArrayList<IntOffset>(sizes.size)
            var y = 0
            var i = 0
            while (i < sizes.size) {
                val pair = order[i].w == 1 && i + 1 < sizes.size && order[i + 1].w == 1
                at += IntOffset(0, y)
                if (pair) at += IntOffset(half + gap, y)
                y += maxOf(sizes[i].height, if (pair) sizes[i + 1].height else 0) + gap
                i += if (pair) 2 else 1
            }
            val used = (y - gap).coerceAtLeast(0)
            // Room for the faded ends once it scrolls.
            val foot = if (used > room) 14.dp.roundToPx() else 0
            val height = if (used > room) used + 2 * foot else room
            layout(c.maxWidth, height) {
                val top = height - used - foot
                spots.clear()
                sizes.forEachIndexed { k, p ->
                    val o = at[k] + IntOffset(0, top)
                    spots[order[k].id] = Rect(o.x.toFloat(), o.y.toFloat(), (o.x + p.width).toFloat(), (o.y + p.height).toFloat())
                    p.place(o)
                }
                placed[0] = true
            }
        }
    }
}

/** Slides to a new place rather than jumping there. While [held] gives a place, it's there instead. */
private fun Modifier.glide(held: () -> Offset?): Modifier = composed {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf(IntOffset.Zero) }
    var moving by remember { mutableStateOf<Animatable<IntOffset, AnimationVector2D>?>(null) }
    val last = remember { arrayOfNulls<IntOffset>(1) }
    onPlaced { target = it.positionInParent().round() }.offset {
        val at = held()?.round()
        if (at != null) { last[0] = at; at - target }
        else {
            val a = last[0]?.let { from -> last[0] = null; Animatable(from, IntOffset.VectorConverter).also { moving = it } }
                ?: moving ?: Animatable(target, IntOffset.VectorConverter).also { moving = it }
            if (a.targetValue != target) scope.launch { a.animateTo(target, spring(0.85f, 500f)) }
            a.value - target
        }
    }
}

/** A piece's handle and cross. The page itself watches the handle, since the piece moves under the finger. */
@Composable
private fun Tools(modifier: Modifier, onRemove: () -> Unit) {
    Row(modifier.padding(end = TOOL_INSET)) {
        Box(Modifier.size(TOOL), contentAlignment = Alignment.Center) { Glyph("drag_handle", size = 23.dp) }
        Box(Modifier.size(TOOL).clickable(onClick = onRemove), contentAlignment = Alignment.Center) { Glyph("close", size = 20.dp) }
    }
}

/** What can be changed about a piece, under it. */
@Composable
private fun Choices(st: HomeState, item: HomeItem) {
    val show = remember { BringIntoViewRequester() }
    LaunchedEffect(item.id) { withFrameNanos { }; show.bringIntoView() }
    Column(
        Modifier.fillMaxWidth().bringIntoViewRequester(show).frosted(st, RoundedCornerShape(PIECE_R), wash = 0.86f, edge = 0.16f).padding(horizontal = if (item.kind == "yours") 0.dp else 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val side = if (item.kind == "yours") 24.dp else 10.dp
        val name = if (item.type == "widget") AppWidgets.info(item.widgetId)?.loadLabel(LocalContext.current.packageManager) ?: "Widget" else PIECES.firstOrNull { it.kind == item.kind }?.name.orEmpty()
        Lbl(name, Modifier.padding(start = side, top = 2.dp, bottom = 2.dp), size = 16.sp, weight = FontWeight.SemiBold)
        when {
            item.kind == "calendar" -> Choice(listOf("Week", "Month"), if (item.name == "month") 1 else 0) { st.changePiece(item.copy(name = if (it == 1) "month" else "")) }
            item.kind == "yours" -> {
                val apps = remember(st.apps, st.hidden) { val on = item.apps.toSet(); st.apps.filter { it.key !in st.hidden }.sortedByDescending { it.key in on } }
                LazyColumn(Modifier.fillMaxWidth().height(264.dp).fadeEnds(), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(apps, key = { it.key }) { app ->
                        val on = app.key in item.apps
                        PickLine(app, on) { if (on) st.changePiece(item.copy(apps = item.apps - app.key)) else if (item.apps.size < MAX_APPS) st.changePiece(item.copy(apps = item.apps + app.key)) }
                    }
                }
                Lbl("${item.apps.size} of $MAX_APPS", Modifier.padding(start = side), size = 13.sp, color = LocalPal.current.sub)
            }
            item.kind == "player" || item.kind == "jump" -> Lbl("Nothing to change. Drag it to its place or take it off.", Modifier.padding(start = side, bottom = 4.dp), size = 14.sp, color = LocalPal.current.sub, maxLines = 2)
            else -> {
                Choice(listOf("Half", "Full width"), item.w - 1) { st.changePiece(item.copy(w = it + 1)) }
                if (item.type == "widget" || item.kind == "photos") Choice(listOf("Low", "2", "3", "4", "Tall"), item.h - 1) { st.changePiece(item.copy(h = it + 1)) }
            }
        }
    }
}

/** Everything that can be put on the page. */
@Composable
private fun AddPanel(st: HomeState, onClose: () -> Unit, onOther: () -> Unit, onAdd: (String) -> Unit) {
    val pal = LocalPal.current
    @Composable
    fun line(glyph: String, name: String, end: String, on: Boolean, onClick: () -> Unit) = Row(
        Modifier.fillMaxWidth().height(48.dp).clickable(enabled = !on, interactionSource = null, indication = null, onClick = onClick).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(glyph, size = 22.dp, color = if (on) pal.sub else pal.acc)
        Spacer(Modifier.width(18.dp))
        Lbl(name, Modifier.weight(1f), size = 16.sp, color = if (on) pal.sub else pal.fg, weight = FontWeight.Medium)
        if (on) Lbl("On the page", size = 13.sp, color = pal.sub) else Glyph(end, size = 22.dp, color = pal.acc)
    }
    Column(Modifier.fillMaxWidth().frosted(st, RoundedCornerShape(38.dp), wash = 0.86f, edge = 0.09f).holdTaps().verticalScroll(rememberScrollState()).padding(vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Lbl("Add a piece", Modifier.weight(1f), size = 20.sp, weight = FontWeight.SemiBold)
            Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) { Glyph("close", size = 21.dp, color = pal.sub) }
        }
        PIECES.forEach { p -> line(p.glyph, p.name, "add", st.feed.any { it.kind == p.kind }) { onAdd(p.kind) } }
        Box(Modifier.padding(horizontal = 24.dp, vertical = 8.dp).fillMaxWidth().height(1.dp).background(pal.fg.copy(alpha = 0.12f)))
        line("widgets", "Other apps' widgets", "chevron_right", false, onOther)
    }
}

// ---------------------------------------------------------------- the pieces

@Composable
private fun PieceBody(st: HomeState, ui: Ui, item: HomeItem, onSetUp: () -> Unit) {
    val half = item.w == 1
    val shape = RoundedCornerShape(PIECE_R)
    val tall = (FEED_ROW * item.h).dp
    when {
        item.type == "widget" -> BoxWithConstraints(Modifier.fillMaxWidth().height(tall).panel(st, shape)) { AndroidWidget(item.widgetId, maxWidth.value, maxHeight.value, Modifier.clip(shape), fill = true) }
        item.kind == "next" -> NextPieces(ui, half, Modifier.fillMaxWidth().then(if (half) Modifier.height(HALF_H) else Modifier).panel(st, shape))
        item.kind == "calendar" -> CalendarPiece(month = item.name == "month", Modifier.fillMaxWidth().panel(st, shape))
        item.kind == "date" -> DatePiece(Modifier.fillMaxWidth().height(if (half) HALF_H else 88.dp).panel(st, shape))
        item.kind == "weather" -> WeatherPiece(ui, half, Modifier.fillMaxWidth().then(if (half) Modifier.height(HALF_H) else Modifier).panel(st, shape))
        item.kind == "player" -> PlayerBar(st, Modifier.fillMaxWidth().height(BAR_H).panel(st, CircleShape))
        item.kind == "yours" -> AppsBar(st, item.apps.mapNotNull { st.app(it) }, "Pick your apps", onSetUp, Modifier.fillMaxWidth().height(BAR_H).panel(st, CircleShape))
        item.kind == "jump" -> AppsBar(st, st.recent.mapNotNull { st.app(it) }.filter { it.key !in st.hidden }.take(5), "Apps you open show up here", {}, Modifier.fillMaxWidth().height(BAR_H).panel(st, CircleShape))
        item.kind == "photos" -> PhotoWidget(st, ui, Modifier.fillMaxWidth().height(tall))
    }
}

@Composable
private fun DatePiece(modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    Row(modifier.clickable { Actions.calendar(ctx) }.padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Lbl("${now.dayOfMonth}", size = 50.sp, weight = FontWeight.Light, family = ClockFont)
        Spacer(Modifier.width(10.dp))
        Column {
            Lbl(now.format(DateTimeFormatter.ofPattern("EEEE")), size = 14.sp, weight = FontWeight.SemiBold)
            Lbl(now.format(DateTimeFormatter.ofPattern("MMMM")), size = 13.sp, color = pal.sub)
        }
    }
}

/** The weather now, and across the full width the next hours too. */
@Composable
private fun WeatherPiece(ui: Ui, half: Boolean, modifier: Modifier) {
    val pal = LocalPal.current
    val w = Glance.weather
    if (w == null) {
        Row(modifier.clickable { ui.openSettings("glance") }.padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph("partly_cloudy_day", size = 26.dp, color = pal.sub)
            Spacer(Modifier.width(14.dp))
            Lbl("No weather yet", size = 15.sp, color = pal.sub, maxLines = 2)
        }
        return
    }
    val words = w.text + (w.low?.let { ", low $it" } ?: "")
    if (half) Column(modifier.padding(horizontal = 22.dp, vertical = 18.dp)) {
        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Glyph(w.glyph, size = 34.dp, color = pal.acc)
            Spacer(Modifier.weight(1f))
            Lbl(w.temp, size = 30.sp)
        }
        Lbl(words, size = 13.sp, color = pal.sub)
    } else Column(modifier.padding(vertical = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(w.glyph, size = 30.dp, color = pal.acc)
            Spacer(Modifier.width(12.dp))
            Lbl(w.temp, Modifier.weight(1f), size = 24.sp, weight = FontWeight.Medium)
            Lbl(words, size = 14.sp, color = pal.sub)
        }
        if (w.hours.isNotEmpty()) {
            Box(Modifier.padding(horizontal = 24.dp, vertical = 14.dp).fillMaxWidth().height(1.dp).background(pal.fg.copy(alpha = 0.12f)))
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                w.hours.forEach { h ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Lbl(h.at.ifEmpty { "Now" }, size = 12.sp, color = if (h.at.isEmpty()) pal.acc else pal.sub)
                        Glyph(h.glyph, size = 22.dp, color = pal.acc)
                        Lbl(h.temp, size = 14.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** What's playing, or that nothing is: the bar stays either way. Play picks up where the last app left off. */
@Composable
fun PlayerBar(st: HomeState, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val m by Media.now.collectAsState()
    val now = m
    @Composable
    fun button(glyph: String, size: Dp, color: Color, onClick: () -> Unit) =
        Box(Modifier.size(42.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Glyph(glyph, size = size, color = color, fill = true) }
    Row(modifier.padding(start = 9.dp, end = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = null, indication = null) {
                if (now != null) now.controller.sessionActivity?.let { NotifService.sendPending(ctx, it) } else if (!st.notifAccess) Actions.openListenerSettings(ctx)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val art = now?.art
            Box(Modifier.size(46.dp).clip(CircleShape).background(pal.fg.copy(alpha = 0.09f)), contentAlignment = Alignment.Center) {
                if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Glyph("music_note", size = 22.dp, color = pal.sub)
            }
            Spacer(Modifier.width(14.dp))
            if (now != null) Column {
                Lbl(now.title, size = 15.sp, weight = FontWeight.SemiBold)
                Lbl(now.artist.ifBlank { now.app }, size = 13.sp, color = pal.sub)
            } else Lbl(if (st.notifAccess) "Nothing playing" else "Allow notification access", size = 15.sp, color = pal.sub)
        }
        if (now != null) button("skip_previous", 24.dp, pal.sub) { Media.prev() }
        button(if (now?.playing == true) "pause" else "play_arrow", 28.dp, pal.acc) { if (now != null) Media.toggle() else Media.resume(ctx) }
        if (now != null) button("skip_next", 24.dp, pal.sub) { Media.next() }
    }
}

/** Bare logos in a bar like the dock. */
@Composable
private fun AppsBar(st: HomeState, apps: List<AppEntry>, hint: String, onHint: () -> Unit, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    if (apps.isEmpty()) {
        Box(modifier.clickable(onClick = onHint), contentAlignment = Alignment.Center) { Lbl(hint, size = 15.sp, color = pal.sub) }
        return
    }
    Row(modifier.padding(horizontal = 8.dp)) {
        apps.forEach { app ->
            Box(Modifier.weight(1f).fillMaxHeight().pressScale().clickable(interactionSource = null, indication = null) { Actions.open(ctx, st, app) }, contentAlignment = Alignment.Center) { Logo(app, 34.dp) }
        }
    }
}

/** Text straight on the wallpaper, with a soft shadow so it reads on light and dark parts. */
@Composable
private fun Shadowed(text: String, size: TextUnit, color: Color, weight: FontWeight) {
    androidx.compose.foundation.text.BasicText(
        text,
        style = TextStyle(
            color = color, fontSize = size, fontWeight = weight, fontFamily = Sans,
            shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1.5f), 8f),
        ),
        maxLines = 1,
    )
}
