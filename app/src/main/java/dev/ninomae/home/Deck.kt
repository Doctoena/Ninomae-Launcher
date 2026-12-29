package dev.ninomae.home

import android.accessibilityservice.AccessibilityService
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The controls: a drawer pulled out of the bar. On the cover it's the full width, with notifications first, then the
 * player, the sliders and the switches by your thumb; unfolded it hangs on the right as the desktop's sidebar does,
 * the switches on top. [p] is how far it's pulled (0 closed, 1 open), read only while placing it.
 */
@Composable
fun Deck(st: HomeState, ui: Ui, p: () -> Float, compact: Boolean, barH: Dp, modifier: Modifier) {
    val media by Media.now.collectAsState()
    Box(modifier.padding(top = barH).clipToBounds(), contentAlignment = Alignment.TopEnd) {
        Column(
            Modifier.then(if (compact) Modifier.fillMaxWidth() else Modifier.width(352.dp + FLARE))
                .heightIn(max = with(LocalDensity.current) { ui.screenHpx.toDp() } - barH - 56.dp)
                .layout { m, c ->
                    val it = m.measure(c)
                    layout(it.width, it.height) { it.place(0, -((1f - p()) * it.height).roundToInt()) }
                }
                .edgeGlass(st, fromTop = true, flareStart = if (compact) 0.dp else FLARE)
                .deckDrag(ui)
                .padding(start = if (compact) 12.dp else FLARE + 12.dp, end = 12.dp, top = 8.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val notes: @Composable () -> Unit = { Box(Modifier.weight(1f, fill = false)) { Notifications(st, ui) } }
            if (compact) {
                notes()
                media?.let { PlayerPieces(it) { ui.close() } }
                Sliders(st)
                Switches(st, ui)
            } else {
                Switches(st, ui)
                Sliders(st)
                media?.let { PlayerPieces(it) { ui.close() } }
                notes()
            }
        }
    }
}

/** Drag the open drawer up to put it away. */
private fun Modifier.deckDrag(ui: Ui): Modifier = pointerInput(Unit) {
    val vt = androidx.compose.ui.input.pointer.util.VelocityTracker()
    detectVerticalDragGestures(
        onDragStart = { vt.resetTracking(); ui.gesturing = true },
        onDragEnd = { ui.settleDeck(vt.calculateVelocity().y) },
        onDragCancel = { ui.settleDeck(0f) },
    ) { c, dy ->
        // Its own movement is taken back out, so the speed is the finger's.
        vt.addPosition(c.uptimeMillis, c.position + Offset(0f, (ui.deck - 1f) * size.height))
        ui.deck = (ui.deck + dy / size.height).coerceIn(0f, 1f)
    }
}

// ---------------------------------------------------------------- sliders and switches

@Composable
private fun Sliders(st: HomeState) {
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
        if (st.canWrite) SliderPieces("brightness_6", Status.brightness, "${(Status.brightness * 100).roundToInt()}%") { Actions.setBrightness(ctx, it) }
        else Row(
            Modifier.fillMaxWidth().height(44.dp).flat(rowEnds(true, true)).clickable { Actions.openWriteSettings(ctx) }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph("brightness_6", size = 20.dp, color = LocalPal.current.acc, fill = true)
            Spacer(Modifier.width(12.dp))
            Lbl("Allow changing the brightness", size = 13.5.sp)
        }
        SliderPieces(if (Status.volume < 0.01f) "volume_off" else "volume_up", Status.volume, "${(Status.volume * 100).roundToInt()}%") { Actions.setVolume(ctx, it) }
    }
}

/** An icon, a track and a figure as three joined pieces. Drag or tap anywhere on the track. */
@Composable
private fun SliderPieces(glyph: String, value: Float, figure: String, onChange: (Float) -> Unit) {
    val pal = LocalPal.current
    val v by animateFloatAsState(value.coerceIn(0f, 1f), spring(stiffness = 1400f), label = "slider")
    Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
        Box(Modifier.width(48.dp).fillMaxHeight().flat(rowEnds(true, false)), contentAlignment = Alignment.Center) { Glyph(glyph, size = 20.dp, color = pal.acc, fill = true) }
        Box(Modifier.weight(1f).fillMaxHeight().flat(rowEnds(false, false)).padding(horizontal = 8.dp)) {
            Canvas(Modifier.fillMaxSize().slideToSet(onChange).padding(horizontal = 8.dp)) {
                val y = size.height / 2
                val w = 6.dp.toPx()
                val x = size.width * v
                drawLine(pal.fg.copy(alpha = 0.14f), Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round)
                drawLine(pal.acc, Offset(0f, y), Offset(x, y), w, StrokeCap.Round)
                drawCircle(pal.fg, 8.dp.toPx(), Offset(x, y))
            }
        }
        Box(Modifier.width(60.dp).fillMaxHeight().flat(rowEnds(false, true)), contentAlignment = Alignment.Center) { Lbl(figure, size = 13.sp, weight = FontWeight.SemiBold) }
    }
}

@Composable
private fun Switches(st: HomeState, ui: Ui) {
    val ctx = LocalContext.current
    val view = LocalView.current
    fun tick() = view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
        Row(Modifier.fillMaxWidth().height(60.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            BigSwitch("wifi", "Internet", if (Status.wifi) "Wi-Fi" else if (Status.signal >= 0) "Mobile data" else "Off", Status.wifi, corners(OUTER, INNER, INNER, INNER)) { tick(); Actions.wifi(ctx) }
            BigSwitch("bluetooth", "Bluetooth", if (Status.bt) "On" else "Off", Status.bt, corners(INNER, OUTER, INNER, INNER)) { tick(); Actions.bluetooth(ctx) }
        }
        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            listOf<Triple<String, Boolean, () -> Unit>>(
                Triple("do_not_disturb_on", Status.dnd) { Actions.toggleDnd(ctx) },
                Triple("flashlight_on", Status.torch) { Actions.toggleTorch(ctx) },
                Triple("screen_rotation", Status.rotate) { Actions.toggleRotate(ctx) },
                Triple("location_on", Status.location) { Actions.location(ctx) },
                Triple("screenshot_region", false) { ui.close(); Actions.global(ctx, AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, 550) },
                Triple("lock", false) { ui.close(); Actions.global(ctx, AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, 250) },
            ).forEach { (glyph, on, go) ->
                IconPiece(glyph, rowEnds(false, false), Modifier.weight(1f).fillMaxHeight(), if (on) Tone.Solid else Tone.Plain) { tick(); go() }
            }
        }
        Row(Modifier.fillMaxWidth().height(42.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            WordPiece("tune", "Launcher", corners(INNER, INNER, INNER, OUTER)) { ui.layer = Layer.Settings }
            WordPiece("settings", "Phone", rowEnds(false, false)) { ui.close(); Actions.androidSettings(ctx) }
            WordPiece("power_settings_new", "Power", corners(INNER, INNER, OUTER, INNER)) { ui.close(); Actions.global(ctx, AccessibilityService.GLOBAL_ACTION_POWER_DIALOG) }
        }
    }
}

@Composable
private fun RowScope.BigSwitch(glyph: String, name: String, state: String, on: Boolean, shape: Shape, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(
        Modifier.weight(1f).fillMaxHeight().flat(shape, if (on) Tone.Lit else Tone.Plain).clickable(onClick = onClick).padding(start = 11.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Disc(glyph, on)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Lbl(name, size = 14.sp, weight = FontWeight.SemiBold)
            Lbl(state, size = 12.sp, color = pal.sub)
        }
        Glyph("chevron_right", size = 18.dp, color = pal.sub)
    }
}

@Composable
private fun RowScope.WordPiece(glyph: String, word: String, shape: Shape, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).fillMaxHeight().flat(shape).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(glyph, size = 17.dp, color = LocalPal.current.acc)
        Spacer(Modifier.width(7.dp))
        Lbl(word, size = 13.sp, weight = FontWeight.Medium)
    }
}

// ---------------------------------------------------------------- the player

/** Cover and names, then previous, pause and next, with the song's place under them. */
@Composable
fun PlayerPieces(m: MediaNow, first: Boolean = true, last: Boolean = true, slim: Boolean = false, opened: () -> Unit = {}) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
        // Slim (on a widget): the song's place is a line under its name instead of a piece of its own.
        val long = m.duration > 0 && !slim
        val foot = if (long || !last) INNER else OUTER
        val top = if (first) OUTER else INNER
        Row(Modifier.fillMaxWidth().height(if (slim) 68.dp else 58.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            Row(
                Modifier.weight(1f).fillMaxHeight().flat(corners(top, INNER, INNER, foot))
                    .clickable(enabled = m.controller.sessionActivity != null) { m.controller.sessionActivity?.let { opened(); NotifService.sendPending(ctx, it) } }
                    .padding(start = 8.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(m.art, 42.dp, Modifier.clip(RoundedCornerShape(13.dp)))
                Spacer(Modifier.width(11.dp))
                Column {
                    Lbl(m.title, size = 14.sp, weight = FontWeight.SemiBold)
                    Lbl(m.artist.ifBlank { m.app }, size = 12.sp, color = pal.sub)
                    if (slim && m.duration > 0) SongLine(m)
                }
            }
            IconPiece("skip_previous", rowEnds(false, false), Modifier.width(48.dp).fillMaxHeight(), size = 22.dp, fill = true) { Media.prev() }
            IconPiece(if (m.playing) "pause" else "play_arrow", rowEnds(false, false), Modifier.width(54.dp).fillMaxHeight(), Tone.Solid, 24.dp) { Media.toggle() }
            IconPiece("skip_next", corners(INNER, top, foot, INNER), Modifier.width(48.dp).fillMaxHeight(), size = 22.dp, fill = true) { Media.next() }
        }
        if (long) SongPlace(m, last)
    }
}

/** How far into the song it is, as a thin line. Only the line's drawing follows the time. */
@Composable
private fun SongLine(m: MediaNow) {
    val pal = LocalPal.current
    val pos = rememberPosition(m)
    Canvas(Modifier.padding(top = 7.dp).fillMaxWidth().height(3.dp)) {
        val y = size.height / 2
        drawLine(pal.fg.copy(alpha = 0.14f), Offset(y, y), Offset(size.width - y, y), size.height, StrokeCap.Round)
        drawLine(pal.acc, Offset(y, y), Offset((size.width * (pos.value.toFloat() / m.duration).coerceIn(0f, 1f)).coerceAtLeast(y), y), size.height, StrokeCap.Round)
    }
}

/** Where the song is, ticking once a second while it plays (only this redraws). Drag to seek. */
@Composable
private fun SongPlace(m: MediaNow, last: Boolean) {
    val pal = LocalPal.current
    var seekTo by remember(m) { mutableLongStateOf(-1L) }
    val ticking by rememberPosition(m)
    val pos = if (seekTo >= 0) seekTo else ticking
    Row(Modifier.fillMaxWidth().height(34.dp).flat(stackEnds(false, last)).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Lbl(mmss(pos), size = 12.sp, color = pal.sub)
        Canvas(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 6.dp).slideToSet { v -> val t = (v * m.duration).toLong(); seekTo = t; Media.seek(t) }.padding(horizontal = 6.dp)) {
            val y = size.height / 2
            drawLine(pal.fg.copy(alpha = 0.14f), Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(pal.acc, Offset(0f, y), Offset(size.width * (pos.toFloat() / m.duration).coerceIn(0f, 1f), y), 4.dp.toPx(), StrokeCap.Round)
        }
        Lbl(mmss(m.duration), size = 12.sp, color = pal.sub)
    }
}

// ---------------------------------------------------------------- notifications

/**
 * One joined stack, newest first: a header with how many and a clear button, the newest one lit and open with what
 * you can do about it, the rest a line each. Tap a line to open it up, swipe any of them away.
 */
@Composable
private fun Notifications(st: HomeState, ui: Ui) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val notes by NotifService.notes.collectAsState()
    var picked by remember { mutableStateOf<String?>(null) }
    val open = picked?.takeIf { k -> notes.any { it.key == k } } ?: notes.firstOrNull()?.key
    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
        Row(Modifier.fillMaxWidth().height(42.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            Row(
                Modifier.weight(1f).fillMaxHeight().flat(corners(OUTER, if (notes.isEmpty()) OUTER else INNER, INNER, INNER)).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Lbl("Notifications", size = 14.sp, weight = FontWeight.SemiBold)
                if (notes.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.height(20.dp).clip(CircleShape).background(pal.fg.copy(alpha = 0.12f)).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Lbl("${notes.size}", size = 12.sp)
                    }
                }
            }
            if (notes.isNotEmpty()) IconPiece("clear_all", corners(INNER, OUTER, INNER, INNER), Modifier.width(50.dp).fillMaxHeight()) { NotifService.clearAll() }
        }
        when {
            !st.notifAccess -> Column(
                Modifier.fillMaxWidth().flat(stackEnds(false, true), Tone.Lit).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Lbl("Notification access lets Ninomae Launcher show notifications and what's playing here", size = 13.5.sp, maxLines = 2)
                Pill("Allow", 34.dp) { Actions.openListenerSettings(ctx) }
            }
            notes.isEmpty() -> Row(
                Modifier.fillMaxWidth().height(48.dp).flat(stackEnds(false, true)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph("done_all", size = 18.dp, color = pal.acc)
                Spacer(Modifier.width(12.dp))
                Lbl("All caught up", size = 13.5.sp, color = pal.sub)
            }
            else -> LazyColumn(Modifier.clip(corners(INNER, INNER, OUTER, OUTER)), verticalArrangement = Arrangement.spacedBy(GAP)) {
                itemsIndexed(notes, key = { _, n -> n.key }) { i, n ->
                    Box(Modifier.animateItem()) {
                        SwipeAway(onGone = { NotifService.dismiss(n) }) {
                            val shape = stackEnds(false, i == notes.lastIndex)
                            if (n.key == open) OpenNote(st, ui, n, shape) else NoteLine(st, n, shape) { picked = n.key }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteIcon(st: HomeState, n: Note, size: Dp) {
    val app = st.byPkg[n.pkg]
    if (app != null) GlassIcon(app, size)
    else if (n.icon != null) androidx.compose.foundation.Image(n.icon, null, Modifier.size(size).clip(iconShape(size)))
    else AppIcon(null, size)
}

@Composable
private fun NoteLine(st: HomeState, n: Note, shape: Shape, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(
        Modifier.fillMaxWidth().height(48.dp).flat(shape).clickable(onClick = onClick).padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NoteIcon(st, n, 28.dp)
        Spacer(Modifier.width(11.dp))
        Lbl(n.title, Modifier.weight(1f, fill = false), size = 13.5.sp, weight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        Lbl(n.text.replace('\n', ' '), Modifier.weight(1f), size = 13.sp, color = pal.sub)
        Spacer(Modifier.width(8.dp))
        Lbl(ago(n.time), size = 12.sp, color = pal.sub)
    }
}

/** The open notification: who and what in full, then its actions as joined pieces. Reply turns them into a field. */
@Composable
private fun OpenNote(st: HomeState, ui: Ui, n: Note, shape: Shape) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    var replying by remember(n.key) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().flat(shape, Tone.Lit).clickable { ui.close(); NotifService.open(ctx, n) }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NoteIcon(st, n, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Lbl(n.title, Modifier.weight(1f, fill = false), size = 14.5.sp, weight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Lbl(if (n.title == n.app) ago(n.time) else "${n.app} · ${ago(n.time)}", size = 12.sp, color = pal.sub)
                }
                if (n.text.isNotBlank()) Lbl(n.text, size = 13.5.sp, maxLines = 3)
            }
        }
        if (replying && n.reply != null) ReplyField(n.reply) { replying = false }
        else {
            val acts = buildList<Pair<String, () -> Unit>> {
                n.reply?.let { r -> add(r.title to { replying = true }) }
                n.actions.take(if (n.reply != null) 2 else 3).forEach { (title, intent) -> add(title to { NotifService.sendPending(ctx, intent) }) }
            }
            if (acts.isNotEmpty()) Row(Modifier.fillMaxWidth().height(36.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                acts.forEachIndexed { i, (title, go) ->
                    Box(Modifier.weight(1f).fillMaxHeight().flat(rowEnds(i == 0, i == acts.lastIndex, 16.dp)).clickable(onClick = go).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Lbl(title, size = 13.sp, weight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyField(r: Reply, onDone: () -> Unit) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun send() {
        if (text.isBlank()) { onDone(); return }
        if (NotifService.answer(ctx, r, text.trim())) onDone()
        else android.widget.Toast.makeText(ctx, "Couldn't send it", android.widget.Toast.LENGTH_SHORT).show()
    }
    Row(Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
        Box(Modifier.weight(1f).fillMaxHeight().flat(rowEnds(true, false, 16.dp)).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                textStyle = TextStyle(color = pal.fg, fontSize = 14.sp, fontFamily = Sans),
                cursorBrush = SolidColor(pal.acc),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, capitalization = KeyboardCapitalization.Sentences),
                keyboardActions = KeyboardActions(onSend = { send() }),
                decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (text.isEmpty()) Lbl("Reply", color = pal.sub); inner() } },
            )
        }
        IconPiece(if (text.isBlank()) "close" else "send", rowEnds(false, true, 16.dp), Modifier.width(48.dp).fillMaxHeight(), if (text.isBlank()) Tone.Plain else Tone.Solid, 18.dp) { send() }
    }
}

/** Swipe sideways to throw it away; let go early and it springs back. */
@Composable
fun SwipeAway(onGone: () -> Unit, content: @Composable () -> Unit) {
    val gone by rememberUpdatedState(onGone)
    val x = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var w by remember { mutableStateOf(1f) }
    Box(
        Modifier
            .graphicsLayer {
                translationX = x.value
                alpha = 1f - (abs(x.value) / w).coerceIn(0f, 1f) * 0.8f
            }
            .pointerInput(Unit) {
                w = size.width.toFloat()
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (abs(x.value) > w * 0.35f) {
                                x.animateTo(if (x.value > 0) w * 1.2f else -w * 1.2f, spring(stiffness = 500f))
                                gone()
                            } else {
                                x.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 600f))
                            }
                        }
                    },
                ) { c, dx ->
                    c.consume()
                    scope.launch { x.snapTo(x.value + dx) }
                }
            },
    ) { content() }
}

/** Squeeze a little while pressed. */
fun Modifier.pressScale(amount: Float = 0.94f): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (pressed) amount else 1f, spring(dampingRatio = 0.6f, stiffness = 900f), label = "press")
    this
        .graphicsLayer { scaleX = s; scaleY = s }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    pressed = e.changes.any { it.pressed }
                }
            }
        }
}
