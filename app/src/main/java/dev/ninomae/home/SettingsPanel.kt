package dev.ninomae.home

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** How far in from the sides everything sits. */
private val PAD = 24.dp
private val PREVIEW_H = 184.dp
/** An app in the edge sidebar's list. */
private val APP_H = 46.dp

private data class Category(val id: String, val glyph: String, val title: String)

private val CATS = listOf(
    Category("look", "palette", "Look"),
    Category("home", "grid_view", "Home screen"),
    Category("gestures", "swipe", "Gestures"),
    Category("edge", "view_sidebar", "Edge sidebar"),
    Category("photos", "photo_library", "Photos"),
    Category("search", "search", "Search"),
    Category("glance", "event", "At a glance"),
    Category("bar", "smartphone", "Status bar"),
    Category("hidden", "visibility_off", "Hidden apps"),
    Category("access", "verified_user", "Access"),
    Category("backup", "backup", "Backup"),
)

/** Every setting by name, for search: its page, symbol, name and words people might type. */
private data class Entry(val page: String, val glyph: String, val title: String, val words: String = "")

private val INDEX = listOf(
    Entry("look", "wallpaper", "Wallpaper", "background picture glass frosted"),
    Entry("look", "palette", "Colours", "color theme accent swatch samsung"),
    Entry("look", "apps", "App icons", "themed tint original icon"),
    Entry("look", "style", "Icon pack", "icons pack"),
    Entry("look", "rounded_corner", "Icon shape", "circle round square squircle"),
    Entry("look", "blur_on", "Glass", "frost blur tint dark transparent strength"),
    Entry("home", "person", "Your name", "greeting"),
    Entry("home", "grid_view", "Grid size", "columns rows across down layout"),
    Entry("home", "schedule", "Clock drawer", "time weather hours next event top cover"),
    Entry("home", "label", "App names", "labels text"),
    Entry("home", "circle_notifications", "Notification dots", "badges"),
    Entry("home", "view_agenda", "Widgets page", "today feed left page calendar"),
    Entry("home", "history", "Recent apps in the dock", "dock recents"),
    Entry("home", "lock", "Lock the layout", "lock"),
    Entry("home", "edit", "Edit the home screen", "widgets move"),
    Entry("gestures", "swipe_down", "Swipe down", "controls notifications panel deck"),
    Entry("gestures", "swipe_up", "Swipe up", "drawer all apps"),
    Entry("gestures", "touch_app", "Double-tap to lock", "lock screen off"),
    Entry("edge", "view_sidebar", "Edge sidebar", "side edge slide shortcuts favourites rail"),
    Entry("edge", "swap_horiz", "Edge sidebar side", "left right"),
    Entry("photos", "photo_library", "Photos", "immich memories on this day favourites pictures gallery widget"),
    Entry("photos", "key", "Immich API key", "server key photos"),
    Entry("search", "calculate", "Sums and conversions", "maths calculator units"),
    Entry("search", "person_search", "Contacts in search", "people call text"),
    Entry("search", "event", "Calendar in search", "events appointments"),
    Entry("search", "description", "Files in search", "documents pdf photos downloads"),
    Entry("search", "settings", "Android settings in search", "wifi battery"),
    Entry("glance", "event", "Next event", "calendar"),
    Entry("glance", "partly_cloudy_day", "Weather", "temperature location"),
    Entry("bar", "smartphone", "Status bar", "cover inner samsung ninomae bar"),
    Entry("hidden", "visibility_off", "Hidden apps", "hide show"),
    Entry("access", "verified_user", "Access", "permissions home app notification accessibility"),
    Entry("backup", "backup", "Backup", "save restore export import"),
)

/**
 * Settings: a quiet list of pages with what each is set to, and a search for any setting near the thumb. A page is plain
 * lines. The ones that change how something looks keep a preview of it on top while the lines scroll.
 */
@Composable
fun SettingsPanel(st: HomeState, ui: Ui, compact: Boolean, modifier: Modifier) {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    LaunchedEffect(ui.layer) {
        if (ui.layer != Layer.Settings) { page = null; q = "" }
        else ui.settingsPage?.let { page = it; ui.settingsPage = null }
    }
    BackHandler(enabled = page != null && ui.layer == Layer.Settings) { page = null }

    Box(modifier) {
        GlassBackdrop(st, wash = 0.86f) { ui.settings }
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val e = FastOutSlowInEasing.transform(((ui.settings - 0.12f) / 0.88f).coerceIn(0f, 1f))
                    alpha = e
                    translationY = (1f - e) * 40.dp.toPx()
                }
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
            contentAlignment = Alignment.TopCenter,
        ) {
            AnimatedContent(
                page,
                // The inner screen keeps the lines short enough to read across.
                Modifier.widthIn(max = 520.dp).fillMaxSize(),
                transitionSpec = {
                    val forward = targetState != null
                    (slideInHorizontally { if (forward) it / 5 else -it / 5 } + fadeIn()) togetherWith
                        (slideOutHorizontally { if (forward) -it / 5 else it / 5 } + fadeOut())
                },
                label = "settings",
            ) { p ->
                if (p == null) Front(st, ui, compact, q, { q = it }) { page = it; q = "" }
                else Page(st, ui, p) { page = null }
            }
        }
    }
}

// ---------------------------------------------------------------- the front page

@Composable
private fun Front(st: HomeState, ui: Ui, compact: Boolean, q: String, onType: (String) -> Unit, open: (String) -> Unit) {
    val pal = LocalPal.current
    Column(Modifier.fillMaxSize()) {
        Lbl("Settings", Modifier.padding(start = PAD, top = 22.dp, bottom = 16.dp), size = 30.sp, weight = FontWeight.SemiBold)
        Box(Modifier.weight(1f)) {
            if (q.isBlank()) Column(Modifier.fillMaxSize().fadeEnds().verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
                CATS.forEach { c ->
                    val (state, ask) = stateOf(st, c.id, compact)
                    Line(c.glyph, c.title, height = 56.dp, onClick = { open(c.id) }) {
                        Lbl(state, size = 14.sp, color = if (ask) pal.acc else pal.sub, weight = if (ask) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            } else Results(q, open)
        }
        Row(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp).fillMaxWidth().height(54.dp).frosted(st, CircleShape, wash = 0.78f, edge = 0.09f)
                .padding(start = 20.dp, end = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph("search", size = 22.dp, color = pal.acc)
            Spacer(Modifier.width(14.dp))
            TextLine(q, "Search settings", Modifier.weight(1f), size = 16.sp, onChange = onType)
            Tap("close") { if (q.isEmpty()) ui.close() else onType("") }
        }
    }
}

/** What a page is set to, in a word or two, and whether it needs something from you. */
@Composable
private fun stateOf(st: HomeState, page: String, compact: Boolean): Pair<String, Boolean> {
    val ctx = LocalContext.current
    fun list(vararg on: Pair<String, Boolean>) = on.filter { it.second }.joinToString(", ") { it.first }.replaceFirstChar { it.uppercase() }.ifEmpty { "Off" }
    return when (page) {
        "look" -> if (st.glassStale) "Pick your wallpaper" to true else when (st.colourSource) {
            0 -> "Samsung's colours"
            1 -> "Wallpaper colours"
            else -> swatches.firstOrNull { it.first == st.swatch }?.second ?: "Your colour"
        } to false
        "home" -> (if (compact) "${GridSize.coverCols} × ${GridSize.coverRows}" else "${GridSize.innerCols} × ${GridSize.innerRows}") to false
        "gestures" -> list("drawer" to true, "controls" to ((if (compact) st.swipeDown else st.swipeDownInner) == 0), "lock" to st.doubleTapLock) to false
        "edge" -> (if (!st.edgeOn) "Off" else (if (st.edgeRight) "Right" else "Left") + " · " + st.edgeList().size.let { if (it == 1) "1 app" else "$it apps" }) to false
        "photos" -> (if (!Photos.configured(st)) "Not connected" else PHOTO_MODES[st.immichMode.coerceIn(0, 2)]) to false
        "search" -> list(
            "apps" to true, "people" to (st.searchContacts && Search.canReadContacts(ctx)),
            "events" to (st.searchCalendar && Search.canReadCalendar(ctx)), "files" to (st.searchFiles && Search.canReadFiles()),
        ) to false
        "glance" -> list("calendar" to st.glanceCalendar, "weather" to st.glanceWeather) to false
        "bar" -> (if (if (compact) st.barCover else st.barInner) "Ninomae" else "Samsung") to false
        "hidden" -> (if (st.hidden.isEmpty()) "None" else "${st.hidden.size}") to false
        "access" -> listOf(st.isDefaultHome, st.notifAccess, st.a11yOn, st.canWrite).count { !it }.let { if (it == 0) "All on" to false else "$it off" to true }
        else -> "" to false
    }
}

private val PHOTO_MODES = listOf("On this day", "Favourites", "Random")

/** Settings that match, the first one nearest the search. */
@Composable
private fun Results(q: String, onOpen: (String) -> Unit) {
    val pal = LocalPal.current
    val t = q.trim().lowercase()
    val hits = INDEX.filter { e ->
        val cat = CATS.first { it.id == e.page }.title
        e.title.lowercase().contains(t) || e.words.contains(t) || cat.lowercase().contains(t)
    }.sortedByDescending { it.title.lowercase().startsWith(t) }
    LazyColumn(Modifier.fillMaxSize().fadeEnds(), reverseLayout = true, contentPadding = PaddingValues(vertical = 10.dp)) {
        if (hits.isEmpty()) item { Lbl("No setting matches “${q.trim()}”", Modifier.padding(horizontal = PAD, vertical = 14.dp), size = 15.sp, color = pal.sub, maxLines = 2) }
        items(hits) { e ->
            Line(e.glyph, e.title, onClick = { onOpen(e.page) }) {
                val cat = CATS.first { it.id == e.page }.title
                if (cat != e.title) Lbl(cat, size = 14.sp, color = pal.sub)
            }
        }
    }
}

// ---------------------------------------------------------------- pages

@Composable
private fun Page(st: HomeState, ui: Ui, p: String, back: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 12.dp, top = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Tap("arrow_back", size = 24.dp, color = LocalPal.current.fg, onClick = back)
            Spacer(Modifier.width(8.dp))
            Lbl(CATS.first { it.id == p }.title, size = 28.sp, weight = FontWeight.SemiBold)
        }
        when (p) {
            "look" -> LookPreview(st)
            "home" -> GridPreview(st)
            "glance" -> GlancePreview(st)
            "edge" -> EdgePreview(st)
            "bar" -> BarPreview(st)
            // Only once there's a picture to show.
            "photos" -> if (Photos.configured(st) && Photos.photos.isNotEmpty())
                PhotoWidget(st, ui, Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(PREVIEW_H + 40.dp).untouched())
        }
        Column(Modifier.weight(1f).fillMaxWidth().fadeEnds().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 24.dp)) {
            when (p) {
                "look" -> LookPage(st, ui)
                "home" -> HomePage(st, ui)
                "edge" -> EdgePage(st)
                "photos" -> PhotosPage(st)
                "gestures" -> {
                    Titled("Swipe down on the cover") { Choice(listOf("Controls", "Samsung", "Off"), st.swipeDown) { st.updateSwipeDown(true, it) } }
                    Titled("Swipe down on the inner screen") { Choice(listOf("Controls", "Samsung", "Off"), st.swipeDownInner) { st.updateSwipeDown(false, it) } }
                    Spacer(Modifier.height(8.dp))
                    Line("swipe_up", "Swipe up") { Value("All apps") }
                    Switch("touch_app", "Double-tap to lock", st.doubleTapLock, "Uses accessibility") { st.updateDoubleTapLock(!st.doubleTapLock) }
                }
                "search" -> {
                    Line("calculate", "Sums and conversions", "12*7, 15% of 80, 5 km to mi") { Value("Always on") }
                    Asking("person_search", "Contacts", "Call or text from search", st.searchContacts, Search.canReadContacts(ctx), { ui.askPermissions(arrayOf(Manifest.permission.READ_CONTACTS)) }) { st.updateSearchContacts(!st.searchContacts) }
                    Asking("event", "Calendar", "A month back to a year ahead", st.searchCalendar, Search.canReadCalendar(ctx), { ui.askPermissions(arrayOf(Manifest.permission.READ_CALENDAR)) }) { st.updateSearchCalendar(!st.searchCalendar) }
                    Asking("description", "Files", "By name, newest first", st.searchFiles, Search.canReadFiles(), { Search.allowFiles(ctx) }) { st.updateSearchFiles(!st.searchFiles) }
                    Line("settings", "Android settings") { Value("Always on") }
                    Line("travel_explore", "Web and Play Store") { Value("Always on") }
                }
                "glance" -> {
                    Asking("event", "Next event", "The next 24 hours", st.glanceCalendar, Glance.has(ctx, Manifest.permission.READ_CALENDAR), { ui.askPermissions(arrayOf(Manifest.permission.READ_CALENDAR)) }) { st.updateGlance(!st.glanceCalendar, st.glanceWeather) }
                    Switch("partly_cloudy_day", "Weather", st.glanceWeather, "Sends your rough location, about 1 km, to Open-Meteo every 30 minutes") {
                        val on = !st.glanceWeather
                        st.updateGlance(st.glanceCalendar, on)
                        if (on && !Glance.has(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)) ui.askPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                }
                "bar" -> {
                    Titled("Cover screen") { Choice(listOf("Ninomae", "Samsung"), if (st.barCover) 0 else 1) { st.updateBar(true, it == 0) } }
                    Titled("Inner screen") { Choice(listOf("Ninomae", "Samsung"), if (st.barInner) 0 else 1) { st.updateBar(false, it == 0) } }
                    Note("On the inner screen Ninomae's bar holds your pairs and the player.")
                }
                "hidden" -> {
                    val hidden = st.hidden.mapNotNull { st.app(it) }
                    if (hidden.isEmpty()) Note("Nothing hidden. Hold an app and pick Hide to keep it out of the drawer and search.")
                    hidden.forEach { app -> AppLine(app) { Word("Show") { st.setHidden(app.key, false) } } }
                }
                "access" -> {
                    Access("home", "Home app", "Needed for app shortcuts", st.isDefaultHome) { Actions.homeSettings(ctx) }
                    Access("notifications", "Notification access", "Notifications, dots and the player", st.notifAccess) { Actions.openListenerSettings(ctx) }
                    Access("splitscreen_left", "Accessibility", "Split screen, pairs, lock, screenshot, power menu", st.a11yOn) { Actions.openAccessibility(ctx) }
                    Access("brightness_6", "Change system settings", "Brightness and auto-rotate", st.canWrite) { Actions.openWriteSettings(ctx) }
                }
                "backup" -> {
                    Act("save", "Save a backup", "Your layout, dock, pairs, folders and settings, as a file", "Save") { ui.backup() }
                    Act("settings_backup_restore", "Restore one", "Widgets come back only on this phone", "Open") { ui.restore() }
                }
            }
        }
    }
}

@Composable
private fun LookPage(st: HomeState, ui: Ui) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val packs = remember { Icons.packs(ctx) }
    val shared = remember(st.colourSource) { wallpaperSeed(ctx) != null }
    Titled("Colours") {
        Choice(listOf("Wallpaper", "Swatch", "Samsung"), listOf(1, 2, 0).indexOf(st.colourSource)) { st.updateColourSource(listOf(1, 2, 0)[it]) }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.SpaceBetween) {
            swatches.forEach { (c, _) ->
                // A ring round the one in use.
                val on = st.swatch == c && st.colourSource == 2
                Box(
                    Modifier.size(38.dp).clip(CircleShape).then(if (on) Modifier.border(2.dp, pal.fg, CircleShape) else Modifier)
                        .clickable { st.updateSwatch(c); st.updateColourSource(2) }.padding(5.dp).clip(CircleShape).background(Color(c)),
                )
            }
        }
        if (st.colourSource == 1 && !shared && st.wallSeed == 0) {
            Spacer(Modifier.height(8.dp))
            Lbl("Pick your wallpaper below to take its colours. Until then it's your swatch.", size = 13.sp, color = pal.sub, maxLines = 3)
        }
    }
    Titled("App icons") {
        Choice(listOf("Original", "Themed", "Coloured"), st.iconStyle) { st.updateIcons(it, st.iconPack) }
        Spacer(Modifier.height(8.dp))
        Choice(listOf("Squircle", "Circle", "Rounded", "Square"), st.iconShape) { st.updateIconShape(it) }
    }
    Titled("Glass") {
        Choice(listOf("Light", "Medium", "Heavy"), st.glassFrost) { st.updateGlassFrost(it) }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Lbl("Tint", Modifier.padding(start = 4.dp).width(48.dp), size = 15.sp)
            // 0.5× (lighter) to 1.6× (darker) the designed wash; 1 sits near the middle.
            val f = ((st.glassTint - 0.5f) / 1.1f).coerceIn(0f, 1f)
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().slideToSet { v -> st.updateGlassTint(0.5f + 1.1f * v) }, contentAlignment = Alignment.CenterStart) {
                val knob = 20.dp
                val x = (maxWidth - knob) * f
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(pal.fg.copy(alpha = 0.16f)))
                Box(Modifier.width(x + knob / 2).height(6.dp).clip(CircleShape).background(pal.acc))
                Box(Modifier.offset(x = x).size(knob).clip(CircleShape).background(pal.fg))
            }
            Word("Reset") { st.updateGlassTint(1f) }
        }
        if (st.glassFrost == 0 && !Glass.canLighten(ctx)) Lbl("Light shows once the wallpaper is picked here again.", size = 13.sp, color = pal.sub, maxLines = 2)
    }
    Spacer(Modifier.height(6.dp))
    Act(
        "wallpaper", "Wallpaper",
        when {
            st.glass != null -> ""
            st.glassStale -> "It changed outside Ninomae. Pick it here again to frost the glass"
            else -> "Samsung won't share yours. Pick it here and the glass frosts it"
        },
        if (st.glass != null) "Change" else "Pick",
    ) { ui.pickWallpaper() }
    // Packs open under their line.
    var showPacks by remember { mutableStateOf(false) }
    val chosen = packs.firstOrNull { it.pkg == st.iconPack }
    if (packs.isEmpty()) Line("style", "Icon pack", "Install one from the Play Store and it shows here") { Value("None") }
    else Line("style", "Icon pack", onClick = { showPacks = !showPacks }) {
        Value(chosen?.label ?: "None")
        Spacer(Modifier.width(6.dp))
        Glyph(if (showPacks) "expand_less" else "expand_more", size = 20.dp, color = pal.sub)
    }
    AnimatedVisibility(showPacks) {
        Column {
            (listOf<IconPack?>(null) + packs).forEach { p ->
                val on = st.iconPack == p?.pkg
                Row(
                    Modifier.fillMaxWidth().height(44.dp).quietTap { st.updateIcons(st.iconStyle, p?.pkg) }.padding(start = PAD + 40.dp, end = PAD),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Lbl(p?.label ?: "None, the apps' own", Modifier.weight(1f), size = 15.sp, color = if (on) pal.fg else pal.sub)
                    if (on) Glyph("check", size = 20.dp, color = pal.acc)
                }
            }
        }
    }
}

@Composable
private fun HomePage(st: HomeState, ui: Ui) {
    val pal = LocalPal.current
    GridLine("Cover", 4..5, GridSize.coverCols, 5..7, GridSize.coverRows) { c, r -> st.updateGrid(1, c, r) }
    GridLine("Inner", 6..9, GridSize.innerCols, 4..6, GridSize.innerRows) { c, r -> st.updateGrid(0, c, r) }
    Spacer(Modifier.height(6.dp))
    Switch("schedule", "Clock drawer", st.clockDrawer, "On the cover") { st.updateClockDrawer(!st.clockDrawer) }
    Switch("label", "App names", st.labels) { st.updateLabels(!st.labels) }
    Switch("circle_notifications", "Notification dots", st.dots) { st.updateDots(!st.dots) }
    Switch("view_agenda", "Widgets page", st.feedOn, "Left of your first page, hold it to edit") { st.updateFeedOn(!st.feedOn) }
    Switch("history", "Recent apps in the dock", st.dockRecentsOn, "On the inner screen") { st.updateDockRecents(!st.dockRecentsOn) }
    Switch("lock", "Lock the layout", st.locked) { st.updateLocked(!st.locked) }
    Line("person", "Your name") {
        BasicTextField(
            st.name, { st.updateName(it.take(20)) }, Modifier.width(150.dp), singleLine = true,
            textStyle = TextStyle(color = pal.acc, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sans, textAlign = TextAlign.End),
            cursorBrush = SolidColor(pal.acc),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterEnd) { if (st.name.isEmpty()) Lbl("Add", size = 15.sp, color = pal.acc, weight = FontWeight.SemiBold); inner() } },
        )
    }
    Act("edit", "Edit the home screen", "Or hold an empty spot", "Edit") { ui.close(); ui.editing = true }
}

/** A screen's grid: how many across, then how many down. */
@Composable
private fun GridLine(name: String, across: IntRange, cols: Int, down: IntRange, rows: Int, onPick: (Int, Int) -> Unit) {
    val cell = 33.dp
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = PAD), verticalAlignment = Alignment.CenterVertically) {
        Lbl(name, Modifier.weight(1f), size = 16.sp, weight = FontWeight.Medium)
        Choice(across.map { "$it" }, cols - across.first, Modifier.width(cell * across.count() + 8.dp)) { onPick(across.first + it, rows) }
        Lbl("×", Modifier.padding(horizontal = 7.dp), size = 14.sp, color = LocalPal.current.sub)
        Choice(down.map { "$it" }, rows - down.first, Modifier.width(cell * down.count() + 8.dp)) { onPick(cols, down.first + it) }
    }
}

/** The edge sidebar's page: the switch, which side and where it opens, then its apps (drag the handle to reorder, × to take one off) and a picker. */
@Composable
private fun EdgePage(st: HomeState) {
    val pal = LocalPal.current
    var adding by remember { mutableStateOf(false) }
    Switch("view_sidebar", "Edge sidebar", st.edgeOn, "Slide up along the edge, glide onto an app and lift") { st.updateEdgeOn(!st.edgeOn) }
    Titled("Side") { Choice(listOf("Left", "Right"), if (st.edgeRight) 1 else 0) { st.updateEdgeRight(it == 1) } }
    Titled("Opens") { Choice(listOf("At your thumb", "In the middle"), if (st.edgeMiddle) 1 else 0) { st.updateEdgeMiddle(it == 1) } }
    Spacer(Modifier.height(10.dp))

    val apps = st.edgeList()
    val step = with(LocalDensity.current) { APP_H.toPx() }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    apps.forEach { app -> key(app.key) {
        val dragging = dragKey == app.key
        AppLine(app, Modifier.zIndex(if (dragging) 1f else 0f).graphicsLayer { if (dragging) { translationY = dragY; scaleX = 1.03f; scaleY = 1.03f } }) {
            Tap("close", size = 18.dp) { st.toggleEdge(app.key) }
            Box(
                Modifier.size(40.dp, APP_H).pointerInput(app.key) {
                    detectVerticalDragGestures(
                        onDragStart = { dragKey = app.key; dragY = 0f },
                        onDragEnd = { dragKey = null; dragY = 0f },
                        onDragCancel = { dragKey = null; dragY = 0f },
                    ) { c, dy ->
                        c.consume()
                        dragY += dy
                        // Past half a line: it swaps with its neighbour and the offset carries on from there.
                        if (dragY > step / 2) { st.moveEdge(app.key, 1); dragY -= step }
                        if (dragY < -step / 2) { st.moveEdge(app.key, -1); dragY += step }
                    }
                },
                contentAlignment = Alignment.Center,
            ) { Glyph("drag_handle", size = 21.dp, color = if (dragging) pal.acc else pal.sub) }
        }
    } }
    Line(if (adding) "check" else "add", if (adding) "Done" else "Add apps", color = pal.acc, onClick = { adding = !adding }) {}
    if (adding) {
        val all = remember(st.apps, st.hidden) { st.apps.filter { it.key !in st.hidden } }
        all.forEach { app -> PickLine(app, st.isOnEdge(app.key)) { st.toggleEdge(app.key) } }
    }
}

/**
 * Photos: your Immich server and API key for the photo widget, what it shows, and a connection check.
 * The key stays on the phone and is left out of backups.
 */
@Composable
private fun PhotosPage(st: HomeState) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(st.immichUrl) }
    var key by remember { mutableStateOf(st.immichKey) }
    var showKey by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    LaunchedEffect(st.immichMode) { Photos.refresh(st) }
    // Saved when you leave the page (not on every key), then the widget reloads.
    DisposableEffect(Unit) {
        onDispose { if (url.trim() != st.immichUrl || key.trim() != st.immichKey) st.updateImmich(url = url.trim(), key = key.trim()) }
    }
    fun test() {
        st.updateImmich(url = url.trim(), key = key.trim())
        testing = true
        scope.launch {
            status = Photos.test(st)
            testing = false
            Photos.refresh(st, force = true)
        }
    }
    Field("link", "Immich server", url, "https://photos.example.com", false, { url = it }) {}
    Field("key", "API key", key, "Paste the key you made in Immich", !showKey, { key = it }) {
        Tap(if (showKey) "visibility_off" else "visibility") { showKey = !showKey }
    }
    val ok = status != null && !status!!.startsWith("Not connected")
    Act(
        if (ok) "check_circle" else if (status != null) "cloud_off" else "sync",
        if (testing) "Checking…" else if (ok) "Connected" else if (status != null) "Not connected" else "Check the connection",
        status?.removePrefix("Not connected: ")?.replaceFirstChar { it.uppercase() } ?: "", "Test",
    ) { if (!testing) test() }
    Titled("Show") { Choice(PHOTO_MODES, st.immichMode) { st.updateImmich(mode = it) } }
    Note(
        "Make a key in Immich: Account settings → API keys. Give it access to assets and memories. " +
            "At home, the server's address on your network works too (http://server.lan:2283). " +
            "The key stays on this phone and isn't saved in backups.",
    )
}

/** Something to type in, under its name. */
@Composable
private fun Field(glyph: String, title: String, value: String, hint: String, hidden: Boolean, onChange: (String) -> Unit, trailing: @Composable () -> Unit) {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = PAD, end = PAD - 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(glyph, size = 22.dp, color = pal.acc)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Lbl(title, size = 16.sp, weight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            BasicTextField(
                value, { onChange(it.trim()) }, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = TextStyle(color = pal.fg, fontSize = 14.sp, fontFamily = Sans),
                cursorBrush = SolidColor(pal.acc),
                visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (hidden) KeyboardType.Password else KeyboardType.Uri, autoCorrectEnabled = false),
                decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Lbl(hint, size = 14.sp, color = pal.sub); inner() } },
            )
        }
        trailing()
    }
}

// ---------------------------------------------------------------- previews

/** Where a page's preview is drawn: a rounded piece of your wallpaper. It's only a picture, so taps on it do nothing. */
@Composable
private fun Preview(st: HomeState, content: @Composable BoxScope.() -> Unit) {
    val pal = LocalPal.current
    val pic = st.wallPreview ?: st.glass
    val shape = RoundedCornerShape(30.dp)
    Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(PREVIEW_H).clip(shape).background(pal.l0).untouched()) {
        if (pic != null) Image(pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.1f), filterQuality = FilterQuality.High)
        content()
        Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.12f), shape))
    }
}

/** Keeps every touch from what's inside. */
private fun Modifier.untouched(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/** Lays its content out at full size, then draws it [k] times as big. */
private fun Modifier.shrunk(k: Float): Modifier = layout { m, c ->
    val p = m.measure(Constraints(maxWidth = (c.maxWidth / k).roundToInt()))
    layout((p.width * k).roundToInt(), (p.height * k).roundToInt()) {
        p.placeWithLayer(0, 0) { scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0f, 0f) }
    }
}

/** The clock and your dock, in the colours, icons and glass picked below. */
@Composable
private fun LookPreview(st: HomeState) = Preview(st) {
    Box(Modifier.align(Alignment.TopCenter).shrunk(0.86f).fillMaxWidth().edgeGlass(st, fromTop = true)) { ClockBody(showDate = true, brief = true) }
    MiniDock(st, 48.dp, 4, Modifier.align(Alignment.BottomCenter))
}

/** Both grids, with what's on their first page filled in. */
@Composable
private fun GridPreview(st: HomeState) = Preview(st) {
    Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(30.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(1, 0).forEach { screen ->
            val cols = gridCols(screen)
            val rows = gridRows(screen)
            val taken = remember(st.home, cols, rows) {
                st.home.filter { it.screen == screen && it.page == 0 }.flatMap { i -> (0 until i.h).flatMap { y -> (0 until i.w).map { x -> (i.y + y) * cols + i.x + x } } }.toSet()
            }
            Column(Modifier.frosted(st, RoundedCornerShape(18.dp), wash = 0.6f, edge = 0.12f).padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(rows) { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(cols) { c ->
                            Box(Modifier.size(15.dp).clip(RoundedCornerShape(5.dp)).background(if (r * cols + c in taken) LocalPal.current.acc else LocalPal.current.fg.copy(alpha = 0.16f)))
                        }
                    }
                }
            }
        }
    }
}

/** Your own clock drawer, with the parts that are on. */
@Composable
private fun GlancePreview(st: HomeState) = Preview(st) {
    Box(Modifier.align(Alignment.TopCenter).shrunk(0.7f).width(411.dp).edgeGlass(st, fromTop = true)) { ClockBody(showDate = true) }
}

/** The sidebar on its side with its first apps, and the slide that opens it. Faint while it's off. */
@Composable
private fun EdgePreview(st: HomeState) = Preview(st) {
    val apps = st.edgeList().take(3)
    val right = st.edgeRight
    Row(
        Modifier.align(if (right) Alignment.CenterEnd else Alignment.CenterStart).graphicsLayer { alpha = if (st.edgeOn) 1f else 0.35f; translationY = if (st.edgeMiddle) 0f else 20.dp.toPx() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val finger = @Composable {
            Box(Modifier.padding(horizontal = 12.dp).size(44.dp).frosted(st, CircleShape, wash = 0.78f, edge = 0.09f), contentAlignment = Alignment.Center) {
                Glyph("swipe_up", size = 22.dp, color = LocalPal.current.acc)
            }
        }
        if (right) finger()
        Column(Modifier.shrunk(0.68f).width(70.dp).sideGlass(st, right).padding(vertical = FLARE + 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (apps.isEmpty()) Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) { Glyph("add", size = 26.dp, color = LocalPal.current.sub) }
            apps.forEach { Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) { PieceIcon(it, 34.dp) } }
        }
        if (!right) finger()
    }
}

/** The top of each screen, with the bar it's set to. */
@Composable
private fun BarPreview(st: HomeState) {
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BarStrip(st, "Cover", st.barCover)
        BarStrip(st, "Inner", st.barInner)
    }
}

@Composable
private fun BarStrip(st: HomeState, screen: String, own: Boolean) {
    val pic = st.wallPreview ?: st.glass
    val shape = RoundedCornerShape(24.dp)
    val now = rememberNow()
    Box(Modifier.fillMaxWidth().height(84.dp).clip(shape).background(LocalPal.current.l0).untouched()) {
        if (pic != null) Image(pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.1f), filterQuality = FilterQuality.High)
        Row(
            Modifier.fillMaxWidth().height(40.dp).then(if (own) Modifier.edgeGlass(st, fromTop = true, r = { 0.dp }) else Modifier).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Lbl(if (own) now.format(DateTimeFormatter.ofPattern("EEE d MMM")) else clockText(now), Modifier.weight(1f), size = 14.sp, color = if (own) LocalPal.current.fg else Color.White, weight = FontWeight.SemiBold)
            if (own) PhoneState(Modifier)
            else {
                Glyph("wifi", size = 16.dp, color = Color.White)
                Spacer(Modifier.width(6.dp))
                Lbl("${Status.battery}%", size = 13.sp, color = Color.White, weight = FontWeight.SemiBold)
            }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 9.dp).frosted(st, CircleShape, wash = 0.78f, edge = 0.09f).padding(horizontal = 11.dp, vertical = 4.dp)) {
            Lbl(screen, size = 12.sp, weight = FontWeight.Medium)
        }
        Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.12f), shape))
    }
}

// ---------------------------------------------------------------- lines and controls

private fun Modifier.quietTap(onClick: () -> Unit): Modifier = clickable(interactionSource = null, indication = null, onClick = onClick)

/** A line: its symbol, name, a word more if it needs one, and what's at the end. */
@Composable
private fun Line(glyph: String, title: String, sub: String = "", height: Dp = 52.dp, color: Color? = null, onClick: (() -> Unit)? = null, end: @Composable RowScope.() -> Unit) {
    val pal = LocalPal.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = height).then(if (onClick != null) Modifier.quietTap(onClick) else Modifier).padding(horizontal = PAD, vertical = if (sub.isEmpty()) 0.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(glyph, size = 22.dp, color = pal.acc)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Lbl(title, size = 16.sp, weight = FontWeight.Medium, color = color ?: pal.fg)
            if (sub.isNotEmpty()) Lbl(sub, size = 13.sp, color = pal.sub, maxLines = 3)
        }
        Spacer(Modifier.width(12.dp))
        end()
    }
}

@Composable
private fun Value(text: String) = Lbl(text, size = 14.sp, color = LocalPal.current.sub)

@Composable
private fun Switch(glyph: String, title: String, on: Boolean, sub: String = "", onClick: () -> Unit) =
    Line(glyph, title, sub, onClick = onClick) { Toggle(on, onClick) }

/** A switch that needs Android's permission first: while it's on without it, the end of the line asks. */
@Composable
private fun Asking(glyph: String, title: String, sub: String, on: Boolean, can: Boolean, ask: () -> Unit, onClick: () -> Unit) =
    if (on && !can) Act(glyph, title, "Needs your permission", "Allow", ask) else Switch(glyph, title, on, sub, onClick)

/** Something to do: the whole line does it, the word at its end says what. */
@Composable
private fun Act(glyph: String, title: String, sub: String, word: String, onClick: () -> Unit) =
    Line(glyph, title, sub, onClick = onClick) { Lbl(word, size = 15.sp, color = LocalPal.current.acc, weight = FontWeight.SemiBold) }

@Composable
private fun Access(glyph: String, title: String, sub: String, granted: Boolean, onClick: () -> Unit) =
    if (granted) Line(glyph, title, sub) { Value("On") } else Act(glyph, title, sub, "Allow", onClick)

@Composable
private fun AppLine(app: AppEntry, modifier: Modifier = Modifier, end: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().height(APP_H).padding(start = PAD, end = PAD - 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(app, 26.dp)
        Spacer(Modifier.width(16.dp))
        Lbl(app.label, Modifier.weight(1f), size = 16.sp, weight = FontWeight.Medium)
        end()
    }
}

/** A name with its choices under it. */
@Composable
private fun Titled(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = PAD - 4.dp, vertical = 7.dp)) {
        Lbl(title, Modifier.padding(start = 4.dp, bottom = 8.dp), size = 15.sp, weight = FontWeight.Medium)
        content()
    }
}

@Composable
private fun Note(text: String) = Lbl(text, Modifier.padding(horizontal = PAD, vertical = 10.dp), size = 13.sp, color = LocalPal.current.sub, maxLines = 8)

/** A small symbol to tap. */
@Composable
private fun Tap(glyph: String, size: Dp = 20.dp, color: Color? = null, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Glyph(glyph, size = size, color = color ?: LocalPal.current.sub) }
}

/** Choices in a bar shaped like the dock: a lit capsule slides to the one that's on. */
@Composable
fun Choice(options: List<String>, chosen: Int, modifier: Modifier = Modifier.fillMaxWidth(), onPick: (Int) -> Unit) {
    val pal = LocalPal.current
    val st = HomeState.get(LocalContext.current)
    val at = animateFloatAsState(chosen.toFloat(), spring(0.82f, 420f), label = "choice")
    Box(modifier.height(42.dp).frosted(st, CircleShape, wash = 0.62f, edge = 0.10f).padding(4.dp)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(1f / options.size).graphicsLayer { translationX = at.value * size.width }.flat(CircleShape, Tone.Lit))
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, o ->
                val ink by animateColorAsState(if (i == chosen) pal.fg else pal.sub, label = "ink")
                Box(Modifier.weight(1f).fillMaxHeight().quietTap { onPick(i) }, contentAlignment = Alignment.Center) {
                    Lbl(o, size = 14.sp, color = ink, weight = if (i == chosen) FontWeight.SemiBold else FontWeight.Medium)
                }
            }
        }
    }
}
