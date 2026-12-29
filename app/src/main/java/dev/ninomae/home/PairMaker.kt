package dev.ninomae.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Make or edit a pair, full screen on the drawer's glass. The two halves big at the top (tap one to
 * pick its app, the round button between them swaps), then the name and "Open now" joined in one
 * strip, the apps (most used first) and, at the thumb, search and Save.
 */
@Composable
fun PairMaker(st: HomeState, ui: Ui, compact: Boolean, progress: () -> Float, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val editing = ui.pair
    val key = ui.openCount
    var name by remember(key) { mutableStateOf(editing?.name ?: "") }
    var left by remember(key) { mutableStateOf(editing?.left ?: ui.seedLeft) }
    var right by remember(key) { mutableStateOf(editing?.right) }
    var slot by remember(key) { mutableIntStateOf(if (left == null || editing != null) 0 else 1) }
    var openNow by remember(key) { mutableStateOf(editing == null) }
    var q by remember(key) { mutableStateOf("") }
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

    Box(modifier) {
        GlassBackdrop(st, progress = progress)
        Column(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val e = FastOutSlowInEasing.transform(((progress() - 0.12f) / 0.88f).coerceIn(0f, 1f))
                    alpha = e
                    translationY = (1f - e) * 40.dp.toPx()
                }
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(horizontal = 12.dp).padding(top = 10.dp),
        ) {
            PageHead(if (editing != null) "Edit pair" else "New pair") {
                if (editing != null) GlassButton("delete", 44.dp) { st.deletePair(editing.id); ui.close() }
                GlassButton("close", 44.dp) { ui.close() }
            }
            Spacer(Modifier.height(10.dp))

            // ---------- the two halves, with what the pair is called under them ----------
            Box(Modifier.fillMaxWidth().height(if (compact) 146.dp else 166.dp)) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    Half(a, "Left · opens first", slot == 0, corners(OUTER, INNER, INNER, INNER)) { slot = 0 }
                    Half(b, "Right · joins it", slot == 1, corners(INNER, OUTER, INNER, INNER)) { slot = 1 }
                }
                Box(
                    Modifier.align(Alignment.Center).size(40.dp).clip(CircleShape).background(pal.acc)
                        .clickable { val t = left; left = right; right = t },
                    contentAlignment = Alignment.Center,
                ) { Glyph("swap_horiz", size = 21.dp, color = pal.ink) }
            }
            Spacer(Modifier.height(GAP))
            Row(Modifier.fillMaxWidth().height(50.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                Row(Modifier.weight(3f).fillMaxHeight().flat(corners(INNER, INNER, INNER, OUTER)).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph("edit", size = 18.dp, color = pal.acc)
                    Spacer(Modifier.width(11.dp))
                    TextLine(name, autoName(a, b) ?: "Name it", Modifier.weight(1f), 14.sp) { name = it.take(18) }
                }
                Row(Modifier.weight(2f).fillMaxHeight().flat(corners(INNER, INNER, OUTER, INNER)).clickable { openNow = !openNow }.padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Lbl("Open now", Modifier.weight(1f))
                    Toggle(openNow) { openNow = !openNow }
                }
            }

            // ---------- the apps ----------
            Row(Modifier.padding(start = 6.dp, top = 18.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Lbl(if (slot == 0) "Left side" else "Right side", size = 15.sp, weight = FontWeight.SemiBold)
                Spacer(Modifier.width(9.dp))
                Lbl("most used first", size = 12.5.sp, color = pal.sub)
            }
            val cols = if (compact) 4 else 6
            LazyVerticalGrid(
                GridCells.Fixed(cols),
                Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(OUTER)),
                verticalArrangement = Arrangement.spacedBy(GAP),
                horizontalArrangement = Arrangement.spacedBy(GAP),
            ) {
                itemsIndexed(apps, key = { _, it -> it.key }) { i, app ->
                    val side = when (app.key) { left -> "L"; right -> "R"; else -> null }
                    Column(
                        Modifier.height(86.dp).pressScale().flat(gridEnds(i, apps.size, cols), if (side != null) Tone.Lit else Tone.Plain).clickable {
                            if (slot == 0) { left = app.key; if (right == null) slot = 1 } else right = app.key
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box {
                            PieceIcon(app, 40.dp)
                            if (side != null) Box(
                                Modifier.align(Alignment.TopEnd).offset(9.dp, (-6).dp).size(20.dp).clip(CircleShape).background(pal.acc),
                                contentAlignment = Alignment.Center,
                            ) { Lbl(side, size = 11.sp, color = pal.ink, weight = FontWeight.Bold) }
                        }
                        Spacer(Modifier.height(8.dp))
                        Lbl(app.label, Modifier.padding(horizontal = 6.dp), size = 12.sp, align = TextAlign.Center)
                    }
                }
            }

            // ---------- search and Save, at the thumb ----------
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp).height(56.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                Row(Modifier.weight(1f).fillMaxHeight().flat(rowEnds(true, false)).padding(start = 16.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph("search", size = 20.dp, color = pal.acc)
                    Spacer(Modifier.width(12.dp))
                    TextLine(q, "Find an app", Modifier.weight(1f)) { q = it }
                    if (q.isNotEmpty()) GlassButton("close", 34.dp) { q = "" }
                }
                Box(
                    Modifier.width(92.dp).fillMaxHeight().flat(rowEnds(false, true), if (canSave) Tone.Solid else Tone.Plain).clickable(enabled = canSave) { save() },
                    contentAlignment = Alignment.Center,
                ) { Lbl("Save", size = 15.sp, color = if (canSave) pal.ink else pal.dim, weight = FontWeight.SemiBold) }
            }
        }
    }
}

/** One half of the pair: its app big, or ＋ to choose. Lit when it's the side being picked. */
@Composable
private fun RowScope.Half(app: AppEntry?, note: String, selected: Boolean, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    val pal = LocalPal.current
    Column(
        Modifier.weight(1f).fillMaxHeight().flat(shape, if (selected) Tone.Lit else Tone.Plain).clickable(onClick = onClick).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) { if (app != null) PieceIcon(app, 50.dp) else Disc("add", false, 50.dp) }
        Spacer(Modifier.height(11.dp))
        Lbl(app?.label ?: "Choose", size = 15.sp, weight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Lbl(note, size = 12.sp, color = if (selected) pal.acc else pal.sub)
    }
}

private fun autoName(a: AppEntry?, b: AppEntry?): String? {
    if (a == null || b == null) return null
    fun short(s: String) = s.substringBefore(' ').take(8)
    return "${short(a.label)} & ${short(b.label)}"
}
