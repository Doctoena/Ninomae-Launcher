package dev.ninomae.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Make or edit a pair, in a panel floating where the app drawer does. On top the two halves of the screen as they'll
 * open (tap one to pick its app, the round button between them swaps), the pair's name, then your apps, most used
 * first, and at the thumb search and Save.
 */
@Composable
fun PairMaker(st: HomeState, ui: Ui, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val key = ui.openCount
    // Kept as it was while the panel fades out.
    val editing = remember(key) { ui.pair }
    // A name it was given by itself goes with its apps when they change.
    var name by remember(key) { mutableStateOf(editing?.let { p -> p.name.takeIf { it != autoName(st.app(p.left), st.app(p.right)) } } ?: "") }
    var left by remember(key) { mutableStateOf(editing?.left ?: ui.seedLeft) }
    var right by remember(key) { mutableStateOf(editing?.right) }
    var slot by remember(key) { mutableIntStateOf(if (left == null || editing != null) 0 else 1) }
    var openNow by remember(key) { mutableStateOf(editing == null) }
    var q by remember(key) { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(q) { list.scrollToItem(0) }
    val a = st.app(left)
    val b = st.app(right)
    val apps = remember(st.apps, st.hidden, st.launches, q) {
        val t = q.trim()
        st.apps.filter { it.key !in st.hidden && (t.isEmpty() || it.label.contains(t, ignoreCase = true)) }
            .sortedWith(compareByDescending<AppEntry> { st.launches[it.key] ?: 0 }.thenBy { it.label.lowercase() })
    }
    val canSave = a != null && b != null && left != right
    fun save() {
        if (!canSave) return
        val p = AppPair(editing?.id ?: st.newPairId(), name.ifBlank { autoName(a, b) ?: "Pair" }, left!!, right!!)
        st.savePair(p)
        ui.close()
        if (openNow) Actions.openPair(ctx, st, p)
    }

    Column(modifier.float(st).holdTaps().padding(top = 10.dp, bottom = 12.dp)) {
        PanelTitle(if (editing != null) "Edit pair" else "New pair") {
            if (editing != null) PanelWord("Delete", DangerRed) { ui.change(st, editing.name, "deleted", glyph = "join") { st.deletePair(editing.id) }; ui.close() }
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { ui.close() }, contentAlignment = Alignment.Center) { Glyph("close", size = 22.dp, color = pal.sub) }
        }

        // ---------- the screen as it will be ----------
        Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp).fillMaxWidth().height(124.dp)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Half(a, slot == 0, RoundedCornerShape(26.dp, 8.dp, 8.dp, 26.dp)) { slot = 0 }
                Half(b, slot == 1, RoundedCornerShape(8.dp, 26.dp, 26.dp, 8.dp)) { slot = 1 }
            }
            Box(
                Modifier.align(Alignment.Center).size(40.dp).clip(CircleShape).background(pal.acc)
                    .clickable { val t = left; left = right; right = t },
                contentAlignment = Alignment.Center,
            ) { Glyph("swap_horiz", size = 21.dp, color = pal.ink) }
        }

        // ---------- its name, once it has both ----------
        Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 26.dp, end = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canSave) {
                Glyph("edit", size = 20.dp, color = pal.acc)
                Spacer(Modifier.width(13.dp))
                TextLine(name, autoName(a, b) ?: "Name it", Modifier.weight(1f)) { name = it.take(18) }
                Spacer(Modifier.width(12.dp))
                Lbl("Open now", size = 14.sp, color = pal.sub)
                Spacer(Modifier.width(10.dp))
                Toggle(openNow) { openNow = !openNow }
            } else Lbl(if (left != null && left == right) "Pick two different apps" else "Tap the app for the " + if (slot == 0) "left" else "right", size = 14.sp, color = pal.sub)
        }
        PanelLine()

        // ---------- the apps ----------
        LazyColumn(Modifier.weight(1f).fillMaxWidth().fadeEnds(), list, PaddingValues(vertical = 8.dp)) {
            items(apps, key = { it.key }) { app ->
                val side = when (app.key) { left -> "Left"; right -> "Right"; else -> null }
                Row(
                    Modifier.fillMaxWidth().height(44.dp).clickable(interactionSource = null, indication = null) {
                        if (slot == 0) { left = app.key; if (right == null) slot = 1 } else right = app.key
                    }.padding(horizontal = 26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Logo(app, 26.dp)
                    Spacer(Modifier.width(18.dp))
                    Lbl(app.label, Modifier.weight(1f), size = 16.sp, weight = FontWeight.Medium)
                    if (side != null) Lbl(side, size = 13.sp, color = pal.acc, weight = FontWeight.SemiBold)
                }
            }
            if (apps.isEmpty()) item { Lbl("No app matches “${q.trim()}”", Modifier.padding(horizontal = 26.dp, vertical = 12.dp), size = 15.sp, color = pal.sub, maxLines = 2) }
        }

        // ---------- search and Save, at the thumb ----------
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp).height(54.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.weight(1f).fillMaxHeight().frosted(st, CircleShape, wash = 0.78f, edge = 0.09f).padding(start = 20.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph("search", size = 21.dp, color = pal.acc)
                Spacer(Modifier.width(13.dp))
                TextLine(q, "Find an app", Modifier.weight(1f)) { q = it }
                if (q.isNotEmpty()) Box(Modifier.size(44.dp).clip(CircleShape).clickable { q = "" }, contentAlignment = Alignment.Center) { Glyph("close", size = 20.dp, color = pal.sub) }
            }
            Box(
                Modifier.width(90.dp).fillMaxHeight().flat(CircleShape, if (canSave) Tone.Solid else Tone.Plain).clickable(enabled = canSave) { save() },
                contentAlignment = Alignment.Center,
            ) { Lbl("Save", size = 15.sp, color = if (canSave) pal.ink else pal.dim, weight = FontWeight.SemiBold) }
        }
    }
}

/** One half of the screen: its app big, or ＋ to choose. Outlined while it's the side being picked. */
@Composable
private fun RowScope.Half(app: AppEntry?, selected: Boolean, shape: Shape, onClick: () -> Unit) {
    val pal = LocalPal.current
    Column(
        Modifier.weight(1f).fillMaxHeight().flat(shape, if (selected) Tone.Lit else Tone.Plain)
            .then(if (selected) Modifier.border(1.5.dp, pal.acc, shape) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { if (app != null) Logo(app, 46.dp) else Glyph("add", size = 34.dp, color = pal.acc) }
        Spacer(Modifier.height(10.dp))
        Lbl(app?.label ?: "Choose", size = 15.sp, color = if (app != null) pal.fg else pal.sub, weight = FontWeight.SemiBold)
    }
}

internal fun autoName(a: AppEntry?, b: AppEntry?): String? {
    if (a == null || b == null) return null
    fun short(s: String) = s.substringBefore(' ').take(8)
    return "${short(a.label)} & ${short(b.label)}"
}
