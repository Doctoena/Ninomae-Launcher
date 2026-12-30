package dev.ninomae.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/** One tab at the top: a list of apps, or while you type a kind of result. */
private class Tab(val id: String, val name: String, val glyph: String? = null, val empty: Boolean = false)

/** How far everything keeps from the drawer's sides. */
private val SIDE = 24.dp
/** Between the panel's edge and the bars in it. */
private val BAR_PAD = 12.dp
/** Round enough to run even with the bars in its corners. */
private val PANEL_R = 38.dp
/** Between the panel and what's around it. */
private val PANEL_GAP = 8.dp
private val TABS_H = 46.dp
private val MOST_H = 50.dp
private val FIELD_H = 54.dp
private val LINE_H = 44.dp
/** A line's logo, and the space between it and the name. */
private val LOGO = 26.dp
private val LOGO_GAP = 18.dp

/** How much of the screen the keyboard took the last time (px), so the panel opens at the size it will have. */
private var lastKeyboard by mutableIntStateOf(0)

/**
 * The app drawer: a floating panel with every app as a logo and a name, the search field at the bottom by your thumb
 * and a row of your most used apps over it. It opens with the keyboard up, taking the clock's place. Scroll and the
 * keyboard goes, the panel stands under the clock and the letters show down its side. A tag shrinks it to the tag's logos. Typing turns it into results, the best one nearest the field.
 * The tabs at the top (or a swipe across) switch to one of your tags, and while you type to one kind of result. Swipe down to close it.
 *
 * How far it's up (ui.sheet) is only read while placing it, so opening and closing don't recompose it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Sheet(st: HomeState, ui: Ui, compact: Boolean, barH: Dp, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var view by remember { mutableStateOf("all") }
    var kind by remember { mutableStateOf("s-all") }
    /** Choosing what's in the open tag. */
    var picking by remember(view) { mutableStateOf(false) }
    val list = rememberLazyListState()
    val found = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val focus = remember { FocusRequester() }
    val waiting by NotifService.badged.collectAsState()
    val badged = if (st.dots) waiting else emptySet()

    // Opening focuses search (keyboard up); closing clears it and goes back to everything.
    LaunchedEffect(ui.inApps) {
        if (ui.inApps) {
            runCatching { focus.requestFocus() }
            keyboard?.show()
        } else {
            focusManager.clearFocus()
            keyboard?.hide()
            // Only once it's gone, so the panel doesn't change size on its way out.
            snapshotFlow { ui.sheet }.first { it < 0.01f }
            q = ""
            view = "all"
        }
    }
    LaunchedEffect(view, q.isBlank()) { list.scrollToItem(0) }
    LaunchedEffect(q, kind) { found.scrollToItem(0) }
    LaunchedEffect(q.isBlank()) { kind = "s-all" }
    // A deleted (or cancelled) tag, or the last pair gone: back to everything.
    LaunchedEffect(st.tags, st.pairs.size, view) {
        if (view.startsWith("t-") && st.tags.none { "t-${it.id}" == view } || view == "pairs" && st.pairs.isEmpty()) view = "all"
    }

    val density = LocalDensity.current
    var typed by remember { mutableStateOf(false) }
    val keyboardUp = WindowInsets.isImeVisible
    // Hiding the keyboard with Back also takes the cursor out of the field. (Not out of a panel's over it: a new tag's name.)
    var wasUp by remember { mutableStateOf(false) }
    LaunchedEffect(keyboardUp) {
        if (wasUp && !keyboardUp && ui.layer == Layer.Apps) focusManager.clearFocus()
        wasUp = keyboardUp
    }
    BackHandler(enabled = ui.layer == Layer.Apps && view != "all" && q.isBlank()) { if (picking) picking = false else view = "all" }

    val visible = remember(st.apps, st.hidden) { st.apps.filter { it.key !in st.hidden } }
    // What matches: names that start with it first, the ones you open most before the others.
    val shown = remember(visible, q, st.launches) {
        if (q.isBlank()) visible else {
            val t = q.trim()
            visible.filter { it.label.contains(t, ignoreCase = true) || initialsOf(it.label).startsWith(t, ignoreCase = true) }
                .sortedWith(compareByDescending<AppEntry> { it.label.startsWith(t, ignoreCase = true) }.thenByDescending { st.launches[it.key] ?: 0 })
        }
    }
    val keys = remember(visible) { visible.associateBy { it.key } }
    // The apps you open most that aren't already in the dock: the first is the one Enter opens.
    val most = remember(visible, st.launches, st.recent, st.pinned.toList()) {
        (visible.filter { (st.launches[it.key] ?: 0) > 0 }.sortedByDescending { st.launches[it.key] ?: 0 } +
            st.recent.mapNotNull { keys[it] }).distinctBy { it.key }.filter { it.key !in st.pinned }.take(6)
    }
    // Your own tags, each with its apps A–Z.
    val tagged = remember(st.tags, keys) { st.tags.map { t -> t to t.apps.mapNotNull { keys[it] }.sortedBy { it.label.lowercase() } } }
    val calc = remember(q) { Search.calc(q) ?: Search.convert(q) }
    val settingsHits = remember(q) { Search.settings(q) }
    val contacts by androidx.compose.runtime.produceState(emptyList<Answer.Contact>(), q, ui.permissionTick) {
        val t = q.trim()
        value = if (t.length < 2) emptyList() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Search.contacts(ctx, t) }
    }
    // Calendar events and files (files need All files access), looked up as you type.
    val stamp = Glance.stamp
    val events by androidx.compose.runtime.produceState(emptyList<Answer.Event>(), q, ui.permissionTick, stamp) {
        val t = q.trim()
        value = if (t.length < 2 || !st.searchCalendar || !Search.canReadCalendar(ctx)) emptyList()
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Search.events(ctx, t) }
    }
    val files by androidx.compose.runtime.produceState(emptyList<Answer.File>(), q, stamp) {
        val t = q.trim()
        value = if (t.length < 2 || !st.searchFiles || !Search.canReadFiles()) emptyList()
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Search.files(ctx, t) }
    }
    val byLetter = remember(visible) { visible.groupBy { letterOf(it.label) }.toSortedMap() }

    val tabs = if (q.isBlank()) listOf(Tab("all", "All", "apps")) + tagged.map { (t, _) -> Tab("t-${t.id}", t.name, t.glyph) } +
        (if (st.pairs.isEmpty()) emptyList() else listOf(Tab("pairs", "Pairs", "splitscreen_left")))
    else listOf(
        Tab("s-all", "All"), Tab("s-apps", "Apps", empty = shown.isEmpty()), Tab("s-people", "People", empty = contacts.isEmpty()),
        Tab("s-settings", "Settings", empty = settingsHits.isEmpty()), Tab("s-events", "Events", empty = events.isEmpty()), Tab("s-files", "Files", empty = files.isEmpty()),
    )
    val tab = if (q.isBlank()) view else kind
    fun go(id: String) { if (q.isBlank()) { typed = true; focusManager.clearFocus(); view = id } else kind = id }
    val step by rememberUpdatedState { by: Int -> tabs.getOrNull(tabs.indexOfFirst { it.id == tab } + by)?.let { go(it.id) } }

    // How much of the bottom the keyboard takes, or will: until it has been up once, what it took last time.
    val keyboardPx = WindowInsets.imeAnimationTarget.getBottom(density)
    LaunchedEffect(keyboardPx, ui.inApps) { if (keyboardPx > 0) { lastKeyboard = keyboardPx; typed = true } else if (!ui.inApps) typed = false }
    val under = if (keyboardPx > 0) keyboardPx else if (typed) 0 else lastKeyboard
    SideEffect { ui.sheetCrowds = ui.inApps && under > 0 }

    // The list's height: up to the clock, or with the keyboard up to the status bar.
    val screenH = with(density) { ui.screenHpx.toDp() }
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val most0 = if (most.isEmpty() || q.isNotEmpty()) 0.dp else MOST_H
    val frame = BAR_PAD + TABS_H + most0 + 6.dp + FIELD_H + BAR_PAD + PANEL_GAP
    val clock = if (!st.clockDrawer) 0.dp else if (compact) with(density) { ui.clockPx.toDp() } else INNER_CLOCK_H
    val browsing = (screenH - barH - clock - PANEL_GAP - nav - frame).coerceIn(200.dp, 470.dp)
    val typing = (screenH - barH - 4.dp - with(density) { under.toDp() } - frame).coerceIn(120.dp, 470.dp)
    // Kept while it closes, when the keyboard is on its way down too.
    val kept = remember { arrayOf(0.dp) }
    if (ui.inApps || ui.gesturing || kept[0] == 0.dp) kept[0] = if (under > 0) typing else browsing
    val room = kept[0]

    val travel = with(density) { (browsing + frame + nav).toPx() }
    val closer = remember(ui) { SheetCloser(ui) }
    closer.travel = travel
    closer.onScroll = { if (q.isBlank()) { typed = true; focusManager.clearFocus() } }
    fun open(app: AppEntry) { Actions.open(ctx, st, app); ui.close() }

    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)).padding(bottom = PANEL_GAP)
                .then(if (compact) Modifier.padding(horizontal = 14.dp).fillMaxWidth() else Modifier.width(420.dp))
                .layout { m, c ->
                    val it = m.measure(c)
                    layout(it.width, it.height) { it.place(0, ((1f - ui.sheet) * travel).roundToInt()) }
                }
                .frosted(st, RoundedCornerShape(PANEL_R), wash = 0.86f, edge = 0.09f)
                // Taps between the lines stay here rather than closing the drawer.
                .holdTaps()
                .nestedScroll(closer),
        ) {
            // ---------- tabs ----------
            Tabs(
                tabs, tab, Modifier.sheetDrag(ui, travel).padding(start = BAR_PAD, end = BAR_PAD, top = BAR_PAD).fillMaxWidth().height(TABS_H).frosted(st, CircleShape, wash = 0.78f, edge = 0.09f).padding(5.dp),
                onNew = if (q.isBlank()) ({ val id = st.newTag(); go("t-$id"); ui.editTag(id, fresh = true) }) else null,
            ) { go(it) }

            // The panel grows and shrinks to fit: from its foot for results, which sit on the field, otherwise from its top.
            Box(
                Modifier.fillMaxWidth().animateContentSize(spring(0.9f, 420f), if (q.isBlank()) Alignment.TopStart else Alignment.BottomStart)
                    .then(if (q.isBlank() && (view == "all" || picking)) Modifier.height(room) else Modifier.heightIn(max = room)).swipeAcross { step(it) },
            ) {
                val pad = PaddingValues(top = 8.dp, bottom = 6.dp)
                when {
                    // ---------- results, from the field upwards ----------
                    q.isNotBlank() -> LazyColumn(Modifier.fillMaxWidth().fadeEnds(), found, pad, reverseLayout = true) {
                        val t = q.trim()
                        val all = kind == "s-all"
                        val apps = all || kind == "s-apps"
                        if (all && calc != null) item(key = "calc") { CalcLine(calc) }
                        if (apps) {
                            shown.firstOrNull()?.let { best -> item(key = "best") { Best(st, ui, best, t) { open(best) } } }
                            items(shown.drop(1), key = { "s" + it.key }) { AppLine(st, ui, it, it.pkg in badged, match = t) }
                        }
                        if (all && (calc != null || shown.isNotEmpty())) item(key = "line") { Hairline() }
                        if (all) item(key = "web") {
                            ResultLine("travel_explore", if (shown.isEmpty()) "Search the web for “$t”" else "Search the web") { Actions.webSearch(ctx, t); ui.close() }
                        }
                        if (apps && shown.isEmpty() && calc == null) item(key = "store") { ResultLine("shop", "Look in the Play Store") { Actions.playStore(ctx, t); ui.close() } }
                        if (all || kind == "s-people") {
                            itemsIndexed(contacts, key = { i, _ -> "c$i" }) { _, c -> ContactLine(c) { ui.close() } }
                            if (t.length >= 2 && st.searchContacts && !Search.canReadContacts(ctx)) item(key = "ask") {
                                ResultLine("person_search", "Search your contacts too") { ui.askPermissions(arrayOf(android.Manifest.permission.READ_CONTACTS)) }
                            } else if (!all && contacts.isEmpty()) item(key = "none") { Hint("Nobody matches “$t”") }
                        }
                        if (all || kind == "s-settings") {
                            itemsIndexed(settingsHits, key = { i, _ -> "h$i" }) { _, h -> ResultLine(h.glyph, h.name, "Android settings") { Search.openSetting(ctx, h); ui.close() } }
                            if (!all && settingsHits.isEmpty()) item(key = "none") { Hint("No settings match “$t”") }
                        }
                        if (all || kind == "s-events") {
                            itemsIndexed(events, key = { i, _ -> "e$i" }) { _, e -> ResultLine("event", e.title, e.note) { Search.openEvent(ctx, e); ui.close() } }
                            if (!all && events.isEmpty()) item(key = "none") {
                                if (st.searchCalendar && !Search.canReadCalendar(ctx)) ResultLine("event", "Search your calendar too") { ui.askPermissions(arrayOf(android.Manifest.permission.READ_CALENDAR)) }
                                else Hint("No events match “$t”")
                            }
                        }
                        if (all || kind == "s-files") {
                            itemsIndexed(files, key = { i, _ -> "f$i" }) { _, f -> ResultLine(Search.fileGlyph(f.mime), f.name, f.note) { Search.openFile(ctx, f); ui.close() } }
                            if (!all && files.isEmpty()) item(key = "none") {
                                if (st.searchFiles && !Search.canReadFiles()) ResultLine("folder_open", "Search your files too", "Needs All files access") { Search.allowFiles(ctx) }
                                else Hint("No files match “$t”")
                            }
                        }
                    }

                    // ---------- every app ----------
                    view == "all" -> {
                        LazyColumn(Modifier.fillMaxSize().fadeEnds(), list, pad) {
                            byLetter.forEach { (c, apps) ->
                                itemsIndexed(apps, key = { _, a -> "a" + a.key }) { i, a ->
                                    AppLine(st, ui, a, a.pkg in badged, letter = if (i == 0) c else ' ')
                                }
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            !keyboardUp && byLetter.size > 3 && ui.layer == Layer.Apps, Modifier.align(Alignment.CenterEnd), enter = fadeIn(), exit = fadeOut(),
                        ) {
                            Letters(byLetter.keys.toList()) { c ->
                                var index = 0
                                for ((k, apps) in byLetter) { if (k == c) break; index += apps.size }
                                scope.launch { list.scrollToItem(index) }
                            }
                        }
                    }

                    view == "pairs" -> LazyColumn(Modifier.fillMaxWidth().fadeEnds(), list, pad) {
                        items(st.pairs, key = { it.id }) { PairLine(st, ui, it) }
                        item { ActLine("add", "New pair") { ui.newPair() } }
                    }

                    // ---------- one of your tags ----------
                    else -> tagged.firstOrNull { "t-${it.first.id}" == view }?.let { (tag, apps) ->
                        if (picking) LazyColumn(Modifier.fillMaxSize().fadeEnds(), list, pad) {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) { ActLine("tune", "Name, symbol or delete") { ui.editTag(tag.id) } }
                                    Word("Done") { picking = false }
                                    Spacer(Modifier.width(BAR_PAD))
                                }
                            }
                            items(visible, key = { it.key }) { PickLine(it, it.key in tag.apps) { st.toggleTag(tag.id, it.key) } }
                        } else LazyColumn(Modifier.fillMaxWidth().fadeEnds(), list, pad) {
                            // Logos as in a folder, with Edit in the spot after the last.
                            items((0..apps.size).chunked(4)) { line ->
                                Row(Modifier.fillMaxWidth().padding(horizontal = BAR_PAD - 4.dp)) {
                                    line.forEach { i ->
                                        val spot = Modifier.weight(1f)
                                        if (i < apps.size) TagApp(st, ui, apps[i], apps[i].pkg in badged, spot)
                                        else AddTile(spot, "edit", "Edit") { picking = true }
                                    }
                                    repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }

            // ---------- most used, bare, then the field in the dock's bar ----------
            Column(Modifier.fillMaxWidth().sheetDrag(ui, travel).padding(bottom = BAR_PAD)) {
                AnimatedVisibility(q.isEmpty() && most.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().height(MOST_H).padding(horizontal = BAR_PAD - 2.dp)) {
                        most.forEach { MostUsed(st, ui, it, it.pkg in badged, Modifier.weight(1f)) }
                    }
                }
                Row(
                    Modifier.padding(start = BAR_PAD, end = BAR_PAD, top = 6.dp).fillMaxWidth().height(FIELD_H)
                        .frosted(st, CircleShape, wash = 0.78f, edge = 0.09f).padding(start = 20.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph("search", size = 21.dp, color = pal.acc)
                    Spacer(Modifier.width(13.dp))
                    BasicTextField(
                        q, { q = it },
                        Modifier.weight(1f).focusRequester(focus),
                        singleLine = true,
                        textStyle = TextStyle(color = pal.fg, fontSize = 16.5.sp, fontFamily = Sans),
                        cursorBrush = SolidColor(pal.acc),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { (if (q.isNotBlank()) shown.firstOrNull() else most.firstOrNull())?.let { open(it) } }),
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                                if (q.isEmpty()) Lbl(if (keyboardUp) "Search apps, people, settings" else "Search", size = 15.5.sp, color = pal.sub)
                                inner()
                            }
                        },
                    )
                    Box(
                        Modifier.size(46.dp).clip(CircleShape)
                            .semantics { contentDescription = if (q.isNotEmpty()) "Clear" else "Launcher settings" }
                            .clickable { if (q.isNotEmpty()) q = "" else ui.toggle(Layer.Settings) },
                        contentAlignment = Alignment.Center,
                    ) { Glyph(if (q.isNotEmpty()) "close" else "tune", size = 21.dp, color = if (q.isNotEmpty()) pal.fg else pal.acc) }
                }
            }
        }
    }
}

/** Lines fade out under the tabs and just over the field instead of being cut. */
fun Modifier.fadeEnds(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val t = 10.dp.toPx()
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, endY = t), size = size.copy(height = t), blendMode = BlendMode.DstIn)
    val b = 14.dp.toPx()
    drawRect(
        Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - b, endY = size.height),
        Offset(0f, size.height - b), size.copy(height = b), blendMode = BlendMode.DstIn,
    )
}

/** Swiping sideways goes a tab on (1) or back (-1), once per swipe. */
fun Modifier.swipeAcross(onStep: (Int) -> Unit): Modifier = pointerInput(Unit) {
    var gone = 0f
    detectHorizontalDragGestures(
        onDragStart = { gone = 0f },
        onDragEnd = { if (abs(gone) > 56.dp.toPx()) onStep(if (gone < 0f) 1 else -1) },
    ) { c, dx -> c.consume(); gone += dx }
}

/**
 * The tabs, in a bar like the search field's: a lit capsule slides to the open one, and ones with nothing in them are
 * faint. They share the bar's width, or scroll once they don't fit.
 */
@Composable
private fun Tabs(tabs: List<Tab>, on: String, modifier: Modifier, onNew: (() -> Unit)?, onPick: (String) -> Unit) {
    val pal = LocalPal.current
    val at = tabs.indexOfFirst { it.id == on }.coerceAtLeast(0)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // Your tags and the kinds of result each start with the capsule in place.
        key(onNew != null) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().clip(CircleShape)) {
                val room = constraints.maxWidth
                val scroll = rememberScrollState()
                val spot = animateFloatAsState(at.toFloat(), spring(0.82f, 420f), label = "tab")
                // Where each tab starts, and where the last one ends (px).
                val edges = remember { mutableStateOf(IntArray(0)) }
                LaunchedEffect(at, tabs.size, edges.value) {
                    val e = edges.value
                    if (at + 1 < e.size) scroll.animateScrollTo(((e[at] + e[at + 1] - room) / 2).coerceAtLeast(0))
                }
                Layout(
                    modifier = Modifier.fillMaxHeight().horizontalScroll(scroll),
                    content = {
                        Box(Modifier.flat(CircleShape, Tone.Lit))
                        tabs.forEachIndexed { i, t ->
                            val ink by animateColorAsState(if (i == at) pal.fg else if (t.empty) pal.sub.copy(alpha = 0.45f) else pal.sub, label = "ink")
                            Row(
                                Modifier.clip(CircleShape).clickable(interactionSource = null, indication = null) { onPick(t.id) }.padding(horizontal = if (t.glyph != null) 14.dp else 8.dp),
                                Arrangement.Center, Alignment.CenterVertically,
                            ) {
                                if (t.glyph != null) {
                                    Glyph(t.glyph, size = 18.dp, color = if (i == at) pal.acc else pal.sub)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Lbl(t.name, size = 14.sp, color = ink, weight = FontWeight.SemiBold)
                            }
                        }
                    },
                ) { parts, c ->
                    val h = c.maxHeight
                    val own = parts.drop(1).map { it.maxIntrinsicWidth(h) }
                    val spare = ((room - own.sum()) / own.size).coerceAtLeast(0)
                    val e = IntArray(own.size + 1)
                    own.forEachIndexed { i, w -> e[i + 1] = e[i] + w + spare }
                    if (!e.contentEquals(edges.value)) edges.value = e
                    val placed = parts.drop(1).mapIndexed { i, p -> p.measure(Constraints.fixed(e[i + 1] - e[i], h)) }
                    // The capsule, between two tabs while it slides.
                    val s = spot.value.coerceIn(0f, own.lastIndex.toFloat())
                    val i = s.toInt()
                    val n = (i + 1).coerceAtMost(own.lastIndex)
                    fun between(a: Int, b: Int) = (a + (b - a) * (s - i)).roundToInt()
                    val left = between(e[i], e[n])
                    val lit = parts[0].measure(Constraints.fixed((between(e[i + 1], e[n + 1]) - left).coerceAtLeast(0), h))
                    layout(e.last(), h) {
                        lit.place(left, 0)
                        placed.forEachIndexed { k, p -> p.place(e[k], 0) }
                    }
                }
            }
        }
        onNew?.let {
            Box(
                Modifier.size(38.dp).clip(CircleShape).semantics { contentDescription = "New tag" }.clickable(onClick = it),
                contentAlignment = Alignment.Center,
            ) { Glyph("add", size = 20.dp, color = pal.sub) }
        }
    }
}

@Composable
private fun Hint(text: String) = Lbl(text, Modifier.padding(horizontal = SIDE, vertical = 12.dp), size = 15.sp, color = LocalPal.current.sub, maxLines = 2)

@Composable
private fun Hairline() = Box(Modifier.padding(horizontal = SIDE, vertical = 9.dp).fillMaxWidth().height(1.dp).background(LocalPal.current.fg.copy(alpha = 0.12f)))

/** Something to do, as a word in the accent. */
@Composable
fun Word(text: String, onClick: () -> Unit) {
    Box(Modifier.clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp)) {
        Lbl(text, size = 14.sp, color = LocalPal.current.acc, weight = FontWeight.SemiBold)
    }
}

/** An app's name, with the letters that match what's typed in the accent. */
@Composable
private fun AppName(text: String, match: String, size: androidx.compose.ui.unit.TextUnit, modifier: Modifier) {
    val pal = LocalPal.current
    val at = if (match.isEmpty()) -1 else text.indexOf(match, ignoreCase = true)
    val shown = remember(text, match, pal.acc) {
        buildAnnotatedString {
            append(text)
            if (at >= 0) addStyle(SpanStyle(color = pal.acc, fontWeight = FontWeight.Bold), at, (at + match.length).coerceAtMost(text.length))
        }
    }
    BasicText(shown, modifier, TextStyle(color = pal.fg, fontSize = size, fontWeight = FontWeight.Medium, fontFamily = Sans), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/**
 * An app: its logo and name. Hold for the menu, then drag it out to the home screen. With [letter] it's a line of
 * the A to Z, set in to leave room for its letter: the first of each has it and a gap above, the others a space.
 */
@Composable
private fun AppLine(st: HomeState, ui: Ui, app: AppEntry, badge: Boolean, match: String = "", letter: Char? = null) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    var rect by remember { mutableStateOf(Rect.Zero) }
    val held = ui.layer == Layer.Menu && ui.menuApp?.key == app.key
    Row(
        Modifier.padding(top = if (letter != null && letter != ' ') 12.dp else 0.dp).fillMaxWidth().height(LINE_H).onGloballyPositioned { rect = it.boundsInRoot() }
            .then(if (held) Modifier.padding(start = 10.dp, end = 10.dp).flat(CircleShape, Tone.Lit).padding(start = SIDE - 10.dp, end = 12.dp) else Modifier.padding(horizontal = SIDE))
            .holdable(
                onTap = { Actions.open(ctx, st, app); ui.close() },
                onHold = { pos ->
                    ui.hold = Hold(DragSrc(appKey = app.key), pos)
                    ui.showMenu(app, rect, above = rect.center.y > ui.screenHpx / 2, fromDock = false)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (letter != null) Lbl(letter.toString(), Modifier.width(32.dp), size = 15.sp, color = pal.acc, weight = FontWeight.SemiBold)
        Logo(app, LOGO)
        Spacer(Modifier.width(LOGO_GAP))
        AppName(app.label, match, 16.sp, Modifier.weight(1f, fill = false))
        if (badge) { Spacer(Modifier.width(10.dp)); Dot(size = 7.dp) }
        if (letter != null) Spacer(Modifier.width(22.dp))
    }
}

/** The app Enter opens, a little larger, with its own shortcuts and Split as words underneath. */
@Composable
private fun Best(st: HomeState, ui: Ui, app: AppEntry, match: String, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    var rect by remember { mutableStateOf(Rect.Zero) }
    val shortcuts = remember(app.key) { Shortcuts.forApp(ctx, app).take(2) }
    Column(Modifier.fillMaxWidth().onGloballyPositioned { rect = it.boundsInRoot() }.padding(horizontal = SIDE)) {
        Row(
            Modifier.fillMaxWidth().height(46.dp).holdable(
                onTap = onOpen,
                onHold = { pos ->
                    ui.hold = Hold(DragSrc(appKey = app.key), pos)
                    ui.showMenu(app, rect, above = true, fromDock = false)
                },
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(app, 32.dp)
            Spacer(Modifier.width(12.dp))
            AppName(app.label, match, 19.sp, Modifier.weight(1f))
        }
        val acts = shortcuts.map { s -> (s.shortLabel ?: s.longLabel ?: "").toString() to { ui.close(); Shortcuts.start(ctx, s) } } +
            ("Split" to { ui.close(); Actions.split(ctx, st, app, null) })
        // Set in so the first word lines up with the name.
        Row(Modifier.padding(start = 32.dp)) {
            acts.forEachIndexed { i, (name, go) -> Box(if (i < acts.lastIndex) Modifier.weight(1f, fill = false) else Modifier) { Word(name, go) } }
        }
    }
}

/** One of the most used apps: its logo alone, and the app's menu when held. */
@Composable
private fun MostUsed(st: HomeState, ui: Ui, app: AppEntry, badge: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    var rect by remember { mutableStateOf(Rect.Zero) }
    val held = ui.layer == Layer.Menu && ui.menuApp?.key == app.key
    Box(
        modifier.fillMaxHeight().onGloballyPositioned { rect = it.boundsInRoot() }.pressScale().semantics { contentDescription = app.label }
            .then(if (held) Modifier.padding(vertical = 6.dp, horizontal = 2.dp).flat(CircleShape, Tone.Lit) else Modifier)
            .holdable(
                onTap = { Actions.open(ctx, st, app); ui.close() },
                onHold = { pos ->
                    ui.hold = Hold(DragSrc(appKey = app.key), pos)
                    ui.showMenu(app, rect, above = true, fromDock = false)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Logo(app, 28.dp)
        if (badge) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(12.dp, 3.dp).clip(CircleShape).background(LocalPal.current.acc))
    }
}

/** An app in a tag: its logo and name, as in a folder. */
@Composable
private fun TagApp(st: HomeState, ui: Ui, app: AppEntry, badge: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    var rect by remember { mutableStateOf(Rect.Zero) }
    val held = ui.layer == Layer.Menu && ui.menuApp?.key == app.key
    Column(
        modifier.height(TILE_H).onGloballyPositioned { rect = it.boundsInRoot() }.pressScale()
            .then(if (held) Modifier.flat(RoundedCornerShape(OUTER), Tone.Lit) else Modifier)
            .holdable(
                onTap = { Actions.open(ctx, st, app); ui.close() },
                onHold = { pos ->
                    ui.hold = Hold(DragSrc(appKey = app.key), pos)
                    ui.showMenu(app, rect, above = true, fromDock = false)
                },
            ),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
            Logo(app, 44.dp)
            if (badge) Dot(Modifier.align(Alignment.TopEnd), size = 7.dp)
        }
        Spacer(Modifier.height(8.dp))
        Lbl(app.label, Modifier.padding(horizontal = 3.dp), size = 12.sp)
    }
}

/** An app to put in a tag or take out of it. */
@Composable
fun PickLine(app: AppEntry, on: Boolean, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().height(LINE_H).clickable(interactionSource = null, indication = null, onClick = onClick).padding(horizontal = SIDE), verticalAlignment = Alignment.CenterVertically) {
        Logo(app, LOGO)
        Spacer(Modifier.width(LOGO_GAP))
        Lbl(app.label, Modifier.weight(1f), size = 16.sp, color = if (on) pal.fg else pal.sub, weight = FontWeight.Medium)
        Glyph(if (on) "check" else "add", size = 20.dp, color = if (on) pal.acc else pal.sub.copy(alpha = 0.6f))
    }
}

/** Two apps that open side by side. Hold to edit. */
@Composable
private fun PairLine(st: HomeState, ui: Ui, p: AppPair) {
    val ctx = LocalContext.current
    var rect by remember { mutableStateOf(Rect.Zero) }
    Row(
        Modifier.fillMaxWidth().height(LINE_H).onGloballyPositioned { rect = it.boundsInRoot() }.padding(horizontal = SIDE)
            .holdable(onTap = { ui.close(); Actions.openPair(ctx, st, p) }, onHold = { ui.showPairMenu(p, rect, above = rect.center.y > ui.screenHpx / 2) }),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(p.left, p.right).forEach { k -> st.app(k)?.let { Logo(it, LOGO) } }
        Lbl(p.name, Modifier.weight(1f).padding(start = 12.dp), size = 16.sp, weight = FontWeight.Medium)
    }
}

/** Something to do at the end of a list. */
@Composable
private fun ActLine(glyph: String, name: String, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().height(LINE_H).clickable(interactionSource = null, indication = null, onClick = onClick).padding(horizontal = SIDE), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(LOGO), contentAlignment = Alignment.Center) { Glyph(glyph, size = 21.dp, color = pal.acc) }
        Spacer(Modifier.width(LOGO_GAP))
        Lbl(name, size = 15.sp, color = pal.acc, weight = FontWeight.Medium)
    }
}

/**
 * Letters down the side: slide along them to jump. They swell towards the thumb and lean out from under it,
 * worked out while drawing, so a slide only moves pixels.
 */
@Composable
private fun Letters(letters: List<Char>, onLetter: (Char) -> Unit) {
    val pal = LocalPal.current
    val haptics = LocalHapticFeedback.current
    val pick by rememberUpdatedState(onLetter)
    var current by remember { mutableIntStateOf(-1) }
    var at by remember { mutableFloatStateOf(0f) }
    val swell = animateFloatAsState(if (current >= 0) 1f else 0f, spring(0.8f, 600f), label = "swell")
    Column(
        Modifier.fillMaxHeight(0.92f).wrapContentHeight().heightIn(max = 32.dp * letters.size).fillMaxHeight().width(40.dp)
            .pointerInput(letters) {
                awaitEachGesture {
                    fun move(y: Float) {
                        val slot = size.height / letters.size.toFloat()
                        at = (y / slot - 0.5f).coerceIn(0f, letters.lastIndex.toFloat())
                        val i = at.roundToInt()
                        if (i != current) {
                            current = i
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            pick(letters[i])
                        }
                    }
                    val down = awaitFirstDown()
                    down.consume()
                    move(down.position.y)
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        c.consume()
                        move(c.position.y)
                    }
                    current = -1
                }
            },
    ) {
        letters.forEachIndexed { i, c ->
            Box(
                Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                    val near = (abs(i - at) / 3f).coerceAtMost(1f)
                    val k = swell.value * (cos(near * PI.toFloat()) + 1f) / 2f
                    scaleX = 1f + 1.1f * k
                    scaleY = scaleX
                    translationX = -40.dp.toPx() * k
                },
                contentAlignment = Alignment.Center,
            ) { Lbl(c.toString(), size = 13.5.sp, color = if (i == current) pal.acc else pal.sub, weight = FontWeight.SemiBold) }
        }
    }
}

/** One result that isn't an app: a symbol, the name and a note. */
@Composable
private fun ResultLine(glyph: String, text: String, note: String? = null, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().height(if (note == null) LINE_H else 52.dp).clickable(interactionSource = null, indication = null, onClick = onClick).padding(horizontal = SIDE), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(LOGO), contentAlignment = Alignment.Center) { Glyph(glyph, size = 21.dp, color = pal.acc) }
        Spacer(Modifier.width(LOGO_GAP))
        Column(Modifier.weight(1f)) {
            Lbl(text, size = 15.sp, weight = FontWeight.Medium)
            note?.let { Lbl(it, size = 12.5.sp, color = pal.sub) }
        }
    }
}

/** The answer to a sum or a conversion, big, tap to copy. */
@Composable
private fun CalcLine(a: Answer) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val (sum, result) = when (a) {
        is Answer.Calc -> a.expr to a.value
        is Answer.Convert -> a.from to a.to
        else -> return
    }
    Row(
        Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) { Search.copy(ctx, result.substringBefore(' ')) }.padding(horizontal = SIDE, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Lbl(sum, size = 14.sp, color = pal.sub)
            Lbl(result, size = 27.sp, weight = FontWeight.SemiBold)
        }
        Glyph("content_copy", size = 20.dp, color = pal.acc)
    }
}

@Composable
private fun ContactLine(c: Answer.Contact, onDone: () -> Unit) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().height(56.dp).clickable(interactionSource = null, indication = null) { Search.openContact(ctx, c); onDone() }.padding(start = SIDE, end = SIDE - 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(LOGO).clip(CircleShape).background(pal.acc.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Lbl(c.name.take(1).uppercase(), size = 13.sp, color = pal.acc, weight = FontWeight.Bold)
        }
        Spacer(Modifier.width(LOGO_GAP))
        Column(Modifier.weight(1f)) {
            Lbl(c.name, size = 15.sp, weight = FontWeight.Medium)
            c.number?.let { Lbl(it, size = 12.5.sp, color = pal.sub) }
        }
        if (c.number != null) {
            IconButton("chat", 40.dp, pal.acc) { Search.text(ctx, c); onDone() }
            IconButton("call", 40.dp, pal.acc) { Search.call(ctx, c); onDone() }
        }
    }
}

/** Swipe down on the field to close; let go and it settles open or shut. */
fun Modifier.sheetDrag(ui: Ui, travel: Float): Modifier = pointerInput(travel) {
    val vt = androidx.compose.ui.input.pointer.util.VelocityTracker()
    detectVerticalDragGestures(
        onDragStart = { vt.resetTracking(); ui.gesturing = true },
        onDragEnd = { ui.settleSheet(vt.calculateVelocity().y) },
        onDragCancel = { ui.settleSheet(0f) },
    ) { c, dy ->
        c.consume()
        // The drawer moves under the finger, so its own movement is added back for the speed.
        vt.addPosition(c.uptimeMillis, c.position + Offset(0f, (1f - ui.sheet) * travel))
        ui.sheet = (ui.sheet - dy / travel).coerceIn(0f, 1f)
    }
}

/**
 * Swipe down on the list once it's at the top and the sheet follows your finger down;
 * swipe back up and it opens again before the list scrolls. Letting go settles it by speed or distance.
 */
private class SheetCloser(private val ui: Ui) : NestedScrollConnection {
    var travel = 1f
    /** Called as the list starts to scroll up. */
    var onScroll: () -> Unit = {}

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (ui.gesturing && available.y < 0 && ui.sheet < 1f) {
            ui.sheet = (ui.sheet - available.y / travel).coerceIn(0f, 1f)
            return Offset(0f, available.y)
        }
        if (source == NestedScrollSource.UserInput && available.y < 0f) onScroll()
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y > 0f) {
            ui.gesturing = true
            ui.sheet = (ui.sheet - available.y / travel).coerceIn(0f, 1f)
            return Offset(0f, available.y)
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!ui.gesturing) return Velocity.Zero
        ui.settleSheet(available.y)
        return available
    }
}

private fun letterOf(label: String): Char = label.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.let { if (it.isDigit()) '#' else it } ?: '#'
private fun initialsOf(s: String) = s.split(' ', '-', '_').filter { it.isNotEmpty() }.joinToString("") { it.take(1) }
