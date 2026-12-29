package dev.ninomae.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import androidx.compose.ui.graphics.graphicsLayer
import java.time.format.DateTimeFormatter
import androidx.compose.ui.unit.Dp
/**
 * The bar across the top of the inner screen, one strip of glass from edge to edge: your pairs, the player in the
 * middle, then the phone's state before the camera and the time after it. Drawers hang from it.
 */
@Composable
fun InnerBar(st: HomeState, ui: Ui, own: Boolean, barH: Dp, inkAlpha: () -> Float, modifier: Modifier) {
    val view = LocalView.current
    val density = LocalDensity.current
    var bar by remember { mutableStateOf(Rect.Zero) }
    // The camera hole, in the same (window) coordinates as boundsInRoot.
    val hole = remember(bar) {
        val reported = (view.rootWindowInsets?.displayCutout ?: view.display?.cutout)?.boundingRects.orEmpty()
            .filter { it.width() > 0 && it.height() > 0 }
            .map { Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
        reported.ifEmpty { listOfNotNull(knownCamera(view.rootView.width.toFloat(), density.density)) }
            // Any hole the bar runs over (the inner screen's camera floats a few dp below the edge).
            .firstOrNull { bar != Rect.Zero && it.left > bar.left && it.right < bar.right && it.top < bar.bottom && it.bottom > bar.top }
    }
    Row(
        modifier.fillMaxWidth().height(barH).edgeGlass(st, fromTop = true, rim = false, r = { 0.dp })
            .onGloballyPositioned { bar = it.boundsInRoot() }.graphicsLayer { alpha = inkAlpha() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!own) return@Row
        // Everything but the time stops before the camera.
        val before = hole?.let { with(density) { (it.left - bar.left).toDp() } - 8.dp }
        Row((if (before != null) Modifier.width(before) else Modifier.weight(1f)).fillMaxHeight().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Pairs(st, ui)
            Player(ui, Modifier.weight(1f).padding(horizontal = 16.dp))
            val notes by NotifService.notes.collectAsState()
            Row(
                Modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).clickable { ui.toggle(Layer.Deck) }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (notes.isNotEmpty()) CountChip(notes.size)
                PhoneState(Modifier)
            }
        }
        if (hole != null) Spacer(Modifier.weight(1f))
        BarClock()
        Spacer(Modifier.width(12.dp))
    }
}

/**
 * Cameras a phone doesn't report. Samsung hides the inner screen's camera from apps (the cutout is null),
 * so it's listed here from the phone's own cutout spec: x from the screen's middle, in dp.
 */
private fun knownCamera(widthPx: Float, density: Float): Rect? {
    val model = android.os.Build.MODEL ?: return null
    val (dx, top, size) = when {
        model.startsWith("SM-F966") -> Triple(190.857f, 6.857f, 26.667f) // Galaxy Z Fold 7, inner screen
        else -> return null
    }
    val cx = widthPx / 2 + dx * density
    val r = size * density / 2
    return Rect(cx - r, top * density, cx + r, top * density + 2 * r)
}

/** Saved pairs as joined pieces (the one that's open lit), then ＋ for a new one. */
@Composable
private fun Pairs(st: HomeState, ui: Ui) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(GAP), verticalAlignment = Alignment.CenterVertically) {
        val pairs = st.pairs.take(4)
        pairs.forEachIndexed { i, p ->
            var rect by remember { mutableStateOf(Rect.Zero) }
            Row(
                Modifier.height(30.dp).onGloballyPositioned { rect = it.boundsInRoot() }
                    .flat(rowEnds(i == 0, false, 14.dp), if (st.activePair == p.id) Tone.Lit else Tone.Plain)
                    .press(onLong = { ui.showPairMenu(p, rect, above = false) }) { Actions.openPair(ctx, st, p) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                listOf(p.left, p.right).forEach { k -> st.app(k)?.let { PieceIcon(it, 17.dp) } }
            }
        }
        Row(
            Modifier.height(30.dp).flat(rowEnds(pairs.isEmpty(), true, 14.dp)).clickable { ui.newPair() }.padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph("add", size = 17.dp)
            if (pairs.isEmpty()) {
                Spacer(Modifier.width(5.dp))
                Lbl("New pair", size = 13.sp)
            }
        }
    }
}

/** What's playing: a round cover, title and artist, and pause. Tap it for the controls. Empty space when nothing plays. */
@Composable
private fun Player(ui: Ui, modifier: Modifier) {
    val media by Media.now.collectAsState()
    val pal = LocalPal.current
    Row(
        modifier.fillMaxHeight().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, enabled = media != null) { ui.toggle(Layer.Deck) },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val m = media ?: return@Row
        Cover(m.art, 26.dp, Modifier.clip(CircleShape))
        Spacer(Modifier.width(9.dp))
        Lbl(m.title, Modifier.weight(1f, fill = false), size = 13.5.sp, weight = FontWeight.SemiBold)
        if (m.artist.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Lbl(m.artist, Modifier.weight(1f, fill = false), size = 12.5.sp, color = pal.sub)
        }
        Spacer(Modifier.width(9.dp))
        Box(Modifier.size(28.dp).clip(CircleShape).clickable { Media.toggle() }, contentAlignment = Alignment.Center) {
            Glyph(if (m.playing) "pause" else "play_arrow", size = 19.dp, color = pal.acc, fill = true)
        }
    }
}

/** The time, then the day. */
@Composable
private fun BarClock() {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    Row(
        Modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).clickable { Actions.clock(ctx) }.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Lbl(clockText(now), size = 15.sp, weight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        Lbl(now.format(DateTimeFormatter.ofPattern("EEE d MMM")), size = 12.5.sp, color = pal.sub)
    }
}

/** A small horizontal battery like the shell's: outline, fill by level, a bolt when charging. */
@Composable
fun Battery() {
    val pal = LocalPal.current
    val low = Status.battery <= 15 && !Status.charging
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp, 12.dp).border(1.5.dp, pal.fg.copy(alpha = 0.8f), RoundedCornerShape(3.5.dp)).padding(2.dp),
        ) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth((Status.battery / 100f).coerceIn(0.06f, 1f))
                    .clip(RoundedCornerShape(1.5.dp)).background(if (low) pal.acc else pal.fg),
            )
            if (Status.charging) Glyph("bolt", Modifier.align(Alignment.Center), size = 12.dp, color = pal.l3, fill = true)
        }
        Box(Modifier.padding(start = 1.dp).size(2.dp, 5.dp).clip(RoundedCornerShape(1.dp)).background(pal.fg.copy(alpha = 0.8f)))
    }
}
