package dev.ninomae.home

import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * An open folder: a small panel that grows out of the folder and holds only its apps, with the name as one
 * quiet line over them (tap it to rename) and ＋ in the next free spot. The folder's own icon lifts
 * above the dim with an accent bar under it, and tapping it closes the folder.
 */
@Composable
fun FolderPopup(st: HomeState, ui: Ui, progress: () -> Float, lift: () -> Float, modifier: Modifier) {
    val pal = LocalPal.current
    val density = LocalDensity.current
    val folder = st.home.firstOrNull { it.id == ui.folderId && it.type == "folder" } ?: return
    val waiting by NotifService.badged.collectAsState()
    val badged = if (st.dots) waiting else emptySet()
    var adding by remember(folder.id) { mutableStateOf(false) }
    LaunchedEffect(ui.inFolder) { if (!ui.inFolder) adding = false }
    // Where it grows from: the folder's icon if it was tapped, else its cell.
    val cell = Rect(
        ui.gridRect.left + folder.x * ui.cellW, ui.gridRect.top + folder.y * ui.cellH,
        ui.gridRect.left + (folder.x + folder.w) * ui.cellW, ui.gridRect.top + (folder.y + folder.h) * ui.cellH,
    )
    val lifted = ui.folderIcon
    val icon = lifted ?: cell
    BoxWithConstraints(modifier) {
        val sw = constraints.maxWidth.toFloat()
        val sh = constraints.maxHeight.toFloat()
        // As full a block as its apps and the ＋ after them make.
        val cols = when (folder.apps.size + 1) { 4 -> 2; in 0..6, 9 -> 3; else -> 4 }
        val cardW = if (adding) minOf(maxWidth - 32.dp, 360.dp) else TILE_W * cols + 16.dp
        val cardWpx = with(density) { cardW.toPx() }
        val margin = with(density) { 16.dp.toPx() }
        // Room for the lifted icon and its rose bar.
        val gap = with(density) { if (lifted != null) 18.dp.toPx() else 10.dp.toPx() }
        val topLimit = with(density) { 64.dp.toPx() }
        var cardH by remember { mutableFloatStateOf(0f) }
        val above = icon.top - gap - cardH > topLimit
        // Lined up with the folder's edge on its side of the screen, centred on it in the middle.
        val x = when {
            icon.center.x > sw * 0.62f -> icon.right + margin * 0.25f - cardWpx
            icon.center.x < sw * 0.38f -> icon.left - margin * 0.25f
            else -> icon.center.x - cardWpx / 2
        }.coerceIn(margin, sw - cardWpx - margin)
        val y = if (above) icon.top - gap - cardH else minOf(icon.bottom + gap * 1.4f, sh - cardH - margin)
        Column(
            Modifier
                .offset { IntOffset(x.toInt(), y.toInt()) }
                .width(cardW)
                .onSizeChanged { cardH = it.height.toFloat() }
                .graphicsLayer {
                    val e = progress()
                    alpha = e.coerceIn(0f, 1f)
                    val k = 0.82f + 0.18f * e
                    scaleX = k; scaleY = k
                    transformOrigin = TransformOrigin(((icon.center.x - x) / cardWpx).coerceIn(0f, 1f), if (above) 1f else 0f)
                }
                .panel(st)
                .holdTaps()
                .padding(8.dp),
        ) {
            FolderCaption(st, folder, adding) { adding = false }
            if (adding) FolderPicker(st, ui, folder)
            else Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            ) {
                // null is the ＋.
                (folder.apps + null).chunked(cols).forEach { row ->
                    Row { row.forEach { key -> if (key != null) FolderTile(st, ui, folder, key, badged) else AddTile { adding = true } } }
                }
            }
        }

        // The folder itself, lifted over the dim with a rose bar under it. Tap it to close.
        if (lifted != null) {
            val w = with(density) { lifted.width.toDp() }
            val liftShape = iconShape(w)
            Box(
                Modifier
                    .offset { IntOffset(lifted.left.toInt(), lifted.top.toInt()) }
                    .graphicsLayer {
                        val e = lift()
                        val k = 1f + 0.1f * e
                        scaleX = k; scaleY = k
                        translationY = -4.dp.toPx() * e
                        shadowElevation = 14.dp.toPx() * e
                        this.shape = liftShape
                        clip = false
                    }
                    .clickable(interactionSource = null, indication = null) { ui.close() },
            ) { FolderIcon(st, folder, w) }
            Box(
                Modifier
                    .offset {
                        IntOffset((lifted.center.x - 11.dp.toPx()).toInt(), (lifted.bottom + 7.dp.toPx()).toInt())
                    }
                    .graphicsLayer { alpha = lift(); scaleX = lift() }
                    .size(22.dp, 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(pal.acc),
            )
        }
    }
}

private val TILE_W = 88.dp
val TILE_H = 90.dp

/** The name, small (tap it to rename), and Done while picking apps. */
@Composable
private fun FolderCaption(st: HomeState, folder: HomeItem, adding: Boolean, onDone: () -> Unit) {
    val pal = LocalPal.current
    var name by remember(folder.id) { mutableStateOf(folder.name) }
    // Saved once, when the folder closes, rather than rewriting the whole home layout on every key.
    androidx.compose.runtime.DisposableEffect(folder.id) {
        onDispose { if (name != folder.name && st.home.any { it.id == folder.id }) st.renameFolder(folder.id, name) }
    }
    Row(Modifier.fillMaxWidth().height(if (adding) 50.dp else 30.dp).padding(start = 12.dp, end = 1.dp, bottom = if (adding) 6.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            name, { name = it.take(24) },
            Modifier.weight(1f),
            singleLine = true,
            textStyle = TextStyle(color = pal.sub, fontSize = 13.sp, fontFamily = Sans, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(pal.acc),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (name.isEmpty()) Lbl("Folder", size = 13.sp, color = pal.dim, weight = FontWeight.Medium); inner() } },
        )
        if (adding) PanelWord("Done", onClick = onDone)
    }
}

/** One app in a folder: tap to open, hold for its menu or to drag it out. */
@Composable
private fun FolderTile(st: HomeState, ui: Ui, folder: HomeItem, key: String, badged: Set<String>) {
    val ctx = LocalContext.current
    val app = st.app(key)
    var rect by remember { mutableStateOf(Rect.Zero) }
    val held = ui.layer == Layer.Menu && ui.menuFolderId == folder.id && ui.menuApp?.key == key
    Column(
        Modifier.size(TILE_W, TILE_H)
            .onGloballyPositioned { rect = it.boundsInRoot() }
            .pressScale()
            .then(if (held) Modifier.flat(RoundedCornerShape(OUTER), Tone.Lit) else Modifier.clip(RoundedCornerShape(OUTER)))
            .holdable(
                onTap = { if (app != null) { Actions.open(ctx, st, app); ui.close() } },
                onHold = { pos ->
                    ui.hold = Hold(DragSrc(appKey = key, folderId = folder.id), pos)
                    if (app != null) ui.showMenu(app, rect, above = false, fromDock = false, folderId = folder.id)
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
            if (app != null) PieceIcon(app, 46.dp) else AppIcon(null, 46.dp)
            if (app != null && app.pkg in badged) NoteBar()
        }
        Spacer(Modifier.height(8.dp))
        Lbl(app?.label ?: "Missing", Modifier.padding(horizontal = 3.dp), size = 12.sp, align = TextAlign.Center)
    }
}

/** A button in the spot after the last app of a folder or tag: Add, to pick what's in it, unless told otherwise. */
@Composable
fun AddTile(modifier: Modifier = Modifier.width(TILE_W), glyph: String = "add", word: String = "Add", onClick: () -> Unit) {
    val pal = LocalPal.current
    Column(
        modifier.height(TILE_H).pressScale().clip(RoundedCornerShape(OUTER)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(50.dp).clip(CircleShape).background(pal.fg.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) { Glyph(glyph, size = 23.dp, color = pal.acc) }
        Spacer(Modifier.height(8.dp))
        Lbl(word, size = 12.sp, color = pal.sub)
    }
}

/** Pick what's in the folder: every app, with a check on the ones in it. */
@Composable
private fun FolderPicker(st: HomeState, ui: Ui, folder: HomeItem) {
    val pal = LocalPal.current
    var q by remember { mutableStateOf("") }
    val apps = remember(st.apps, st.hidden, q) {
        st.apps.filter { it.key !in st.hidden && (q.isBlank() || it.label.contains(q.trim(), ignoreCase = true)) }
            .sortedBy { it.label.lowercase() }
    }
    Column {
        Row(
            Modifier.padding(horizontal = 4.dp).fillMaxWidth().height(50.dp).frosted(st, CircleShape, wash = 0.78f, edge = 0.09f).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph("search", size = 21.dp, color = pal.acc)
            Spacer(Modifier.width(13.dp))
            TextLine(q, "Find an app to add", Modifier.weight(1f)) { q = it }
        }
        LazyColumn(Modifier.heightIn(max = 316.dp).fadeEnds(), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(apps, key = { it.key }) { app ->
                val inside = app.key in folder.apps
                PickLine(app, inside) {
                    if (inside) {
                        // A folder needs two apps; taking out the second-last turns it back into an app.
                        if (folder.apps.size <= 2) ui.close()
                        st.removeFromFolder(folder.id, app.key)
                    } else st.mergeInto(folder, app.key, null)
                }
            }
            if (apps.isEmpty()) item { Lbl("No app matches “${q.trim()}”", Modifier.padding(horizontal = 22.dp, vertical = 12.dp), size = 15.sp, color = pal.sub, maxLines = 2) }
        }
    }
}

/** Rename an app, over the keyboard: its name in a field, and a word to put its own back. Empty does that too. */
@Composable
fun RenamePanel(st: HomeState, ui: Ui, modifier: Modifier) {
    val app = st.app(ui.renameKey) ?: return
    var text by remember(ui.openCount) { mutableStateOf(TextFieldValue(app.label, TextRange(0, app.label.length))) }
    fun save() { st.rename(app.key, text.text.trim().takeIf { it.isNotEmpty() && it != app.original }); ui.close() }
    Column(modifier.float(st).holdTaps().padding(vertical = 10.dp)) {
        PanelTitle("Rename") {
            if (text.text != app.original) PanelWord("Use its own name") { text = TextFieldValue(app.original, TextRange(app.original.length)) }
        }
        NameField(st, text, app.original, 30, "check", true, focus = true, lead = { Logo(app, 27.dp) }, onDone = { save() }) { text = it }
        Lbl("Its own name is ${app.original}", Modifier.padding(start = 26.dp, end = 26.dp, top = 10.dp, bottom = 6.dp), size = 13.sp, color = LocalPal.current.sub)
    }
}
