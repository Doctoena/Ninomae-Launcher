package dev.ninomae.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val CELL = 46.dp

/**
 * An app's name and icon: its name in a field, where the icon comes from (its own, its own in colour, a letter, a picture),
 * and under that symbols, or an icon pack's icons, with a search at the thumb. Done keeps it, closing it any other way doesn't.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NameIconPanel(st: HomeState, ui: Ui, modifier: Modifier) {
    val app = st.app(ui.renameKey) ?: return
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val style = LocalIconStyle.current
    val key = ui.openCount
    var text by remember(key) { mutableStateOf(TextFieldValue(app.label, TextRange(app.label.length))) }
    var look by remember(key) { mutableStateOf(st.looks[app.key]) }
    var picture by remember(key) { mutableStateOf(look.takeIf { Looks.isPicture(it) }) }
    var q by remember(key) { mutableStateOf("") }
    var naming by remember(key) { mutableStateOf(false) }
    var finding by remember(key) { mutableStateOf(false) }

    // The keyboard went away: neither field is being typed in any more.
    val typing = WindowInsets.isImeVisible
    LaunchedEffect(typing) { if (!typing) focus.clearFocus() }
    LaunchedEffect(ui.picked) { ui.picked?.let { picture = it; look = it; ui.picked = null } }

    val packs = remember { Icons.packs(ctx) }
    // Null for symbols, otherwise which pack.
    var pack by remember(key) { mutableStateOf<Int?>(null) }

    // Of the name only its first letter shows in an icon.
    val initial = text.text.ifBlank { app.original }.trim().take(2)
    val plain = remember(app.key, initial, style) { st.plain(app).copy(label = initial) }
    val letter = remember(plain) { Looks.wear(ctx, plain, Looks.LETTER) }
    val now = remember(plain, look) { Looks.wear(ctx, plain, look) }
    fun save() { st.dress(app.key, text.text.trim().takeIf { it.isNotEmpty() && it != app.original }, look); ui.close() }

    Column(modifier.float(st).holdTaps().padding(vertical = 10.dp)) {
        PanelTitle("Name and icon") {
            if (naming && text.text != app.original) PanelWord("Use its own name") { text = TextFieldValue(app.original, TextRange(app.original.length)) }
            PanelWord("Done") { save() }
        }
        NameField(st, text, app.original, 30, null, true, Modifier.onFocusChanged { naming = it.hasFocus }, lead = { Logo(now, 27.dp) }, onDone = { save() }) { text = it }

        if (!(typing && finding)) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Source("Its own", look == null, { look = null }) { PieceIcon(plain, 38.dp) }
                // Without themed icons its own is in colour already.
                if (style >= 1 && plain.mono != null) Source("In colour", look == Looks.COLOUR, { look = Looks.COLOUR }) { AppIcon(plain.copy(mono = null), 38.dp) }
                Source("Letter", look == Looks.LETTER, { look = Looks.LETTER }) { Logo(letter, 27.dp) }
                val shot = remember(plain, picture) { picture?.let { Looks.wear(ctx, plain, it) } }
                // Tapped again it opens your pictures again.
                Source("A picture", Looks.isPicture(look), { if (picture == null || Looks.isPicture(look)) ui.pickPicture() else look = picture }) {
                    if (shot != null) AppIcon(shot, 38.dp) else Glyph("add_photo_alternate", size = 25.dp, color = pal.acc)
                }
            }
        }
        // Typing the name, the keyboard needs this room.
        if (!(typing && naming)) {
            val icons by produceState<List<PackIcon>?>(null, pack) { value = pack?.let { packs.getOrNull(it) }?.let { p -> withContext(Dispatchers.IO) { Icons.packIcons(ctx, p.pkg) } } }
            val named = q.isNotBlank()
            if (!finding || !typing) { Spacer(Modifier.height(12.dp)); PanelLine() }
            Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Shelf(if (named && pack == null) "Matches" else "Symbols", pack == null) { pack = null }
                Spacer(Modifier.weight(1f))
                // With several packs, tapping again goes on to the next.
                Shelf(pack?.let { packs.getOrNull(it)?.label } ?: "Icon pack", pack != null) { pack = pack?.let { if (packs.isEmpty()) 0 else (it + 1) % packs.size } ?: 0 }
            }
            val rows = Modifier.fillMaxWidth().height(if (typing) CELL + 10.dp else CELL * 2 + 18.dp).padding(horizontal = 14.dp).fadeEnds()
            val which = pack
            if (which == null) {
                val names = remember(q, app.key) { if (named) Symbols.find(q) else Symbols.forApp(app) }
                if (names.isEmpty()) Nothing("No symbol matches “${q.trim()}”", rows)
                else {
                    val at = rememberLazyGridState(if (named) 0 else (names.indexOfFirst { look == Looks.symbol(it) } / 7 * 7).coerceAtLeast(0))
                    LaunchedEffect(q) { if (named) at.scrollToItem(0) }
                    LazyVerticalGrid(GridCells.Fixed(7), rows, at) {
                        items(names, key = { it }) { n -> Choose(look == Looks.symbol(n), { look = Looks.symbol(n) }) { on -> Glyph(n, size = 24.dp, color = if (on) pal.ink else pal.fg) } }
                    }
                }
            } else if (packs.isEmpty()) Nothing("Install an icon pack from the Play Store and its icons show here", rows)
            else {
                val found = remember(icons, q) { icons?.filter { !named || it.name.replace('_', ' ').contains(q.trim(), ignoreCase = true) } }
                if (found?.isEmpty() == true) Nothing("No icon matches “${q.trim()}”", rows)
                else LazyVerticalGrid(GridCells.Fixed(7), rows) {
                    items(found.orEmpty(), key = { it.name }) { i ->
                        val art by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, i) { value = withContext(Dispatchers.IO) { PackArt.of(ctx, i, 108) } }
                        Choose(look == Looks.pack(i), { look = Looks.pack(i) }) { on -> art?.let { Image(it, i.name, Modifier.size(if (on) 28.dp else 34.dp)) } }
                    }
                }
            }
            Row(
                Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 2.dp).fillMaxWidth().height(52.dp).frosted(st, CircleShape, wash = 0.78f, edge = 0.09f).padding(start = 21.dp, end = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph("search", size = 21.dp, color = pal.acc)
                Spacer(Modifier.width(18.dp))
                TextLine(q, if (pack == null) "Find a symbol" else "Find an icon", Modifier.weight(1f).onFocusChanged { finding = it.isFocused }, size = 15.5.sp) { q = it }
                if (q.isNotEmpty()) Box(Modifier.size(42.dp).clip(CircleShape).clickable { q = "" }, contentAlignment = Alignment.Center) { Glyph("close", size = 20.dp, color = pal.sub) }
            }
        }
    }
}

/** Where the icon can come from: a rounded square, outlined when it's the one, with its name under it. */
@Composable
private fun Source(name: String, on: Boolean, onClick: () -> Unit, mark: @Composable () -> Unit) {
    val pal = LocalPal.current
    val shape = RoundedCornerShape(OUTER)
    Column(Modifier.width(78.dp).clickable(interactionSource = null, indication = null, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(56.dp).pressScale().flat(shape, if (on) Tone.Lit else Tone.Plain).then(if (on) Modifier.border(1.5.dp, pal.acc, shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) { mark() }
        Spacer(Modifier.height(7.dp))
        Lbl(name, size = 12.sp, color = if (on) pal.fg else pal.sub, weight = if (on) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@Composable
private fun Shelf(text: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxHeight().widthIn(max = 180.dp).clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Lbl(text, size = 13.5.sp, color = if (on) LocalPal.current.fg else LocalPal.current.sub, weight = if (on) FontWeight.SemiBold else FontWeight.Medium)
    }
}

/** One in the grid, on a solid disc when it's chosen. */
@Composable
private fun Choose(on: Boolean, onClick: () -> Unit, mark: @Composable (Boolean) -> Unit) {
    Box(Modifier.fillMaxWidth().height(CELL), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(42.dp).pressScale().clip(CircleShape).then(if (on) Modifier.background(LocalPal.current.acc) else Modifier).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { mark(on) }
    }
}

@Composable
private fun Nothing(text: String, modifier: Modifier) =
    Box(modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) { Lbl(text, size = 14.5.sp, color = LocalPal.current.sub, maxLines = 2) }
