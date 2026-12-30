package dev.ninomae.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** An app let go on a side of the unfolded screen, waiting for one to go beside it. */
data class Beside(val key: String, val right: Boolean)

/** Where the two sides are: under the clock and over the dock. */
val Ui.sidesRect: Rect get() = Rect(gridRect.left, gridRect.top + heldPx, gridRect.right, gridRect.bottom)
val Ui.overSide: Boolean get() = sides && sidesRect.contains(dragPos)
val Ui.overRight: Boolean get() = dragPos.x > sidesRect.center.x

/** What's dragged, if it's an app (which can go to a side). */
val DragSrc.app: String? get() = appKey ?: item?.takeIf { it.type == "app" }?.app

/**
 * The two sides of the unfolded screen. While an app is dragged they show where it would open. Let go on one, and the
 * other shows your apps to pick what opens beside it. On the cover, where Android splits it across, they're over each
 * other and only for the picking.
 */
@Composable
fun Sides(st: HomeState, ui: Ui, cover: Boolean) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val picking = ui.layer == Layer.Beside
    val fade by animateFloatAsState(if (ui.sides || picking) 1f else 0f, label = "sides")
    if (fade <= 0.001f) return
    val r = ui.sidesRect
    val density = LocalDensity.current
    // Which side the finger is over, so only crossing over draws them again.
    val over by remember(ui) { derivedStateOf { if (ui.overSide) ui.overRight else null } }
    val chosen = st.app(ui.beside?.key).takeIf { !ui.sides }
    val w = with(density) { r.width.toDp() }
    val h = with(density) { r.height.toDp() }
    val all = Modifier.offset { IntOffset(r.left.toInt(), r.top.toInt()) }.size(w, h).graphicsLayer { alpha = fade }.padding(horizontal = 10.dp, vertical = 8.dp)
    val side = @Composable { right: Boolean, place: Modifier ->
        val here = chosen != null && ui.beside?.right == right
        val on = here || over == right
        val shape = RoundedCornerShape(DRAWER_R)
        val lit by animateColorAsState(pal.acc.copy(alpha = if (on) 0.22f else 0f), label = "side")
        val rim by animateColorAsState(if (on) pal.acc else Color.Transparent, label = "rim")
        Box(
            place.frosted(st, shape, wash = 0.72f, edge = 0.09f).background(lit).border(1.5.dp, rim, shape).then(if (picking) Modifier.holdTaps() else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            when {
                here -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Logo(chosen, if (cover) 44.dp else 60.dp)
                    Spacer(Modifier.height(if (cover) 11.dp else 16.dp))
                    Lbl(chosen.label, size = 17.sp, weight = FontWeight.SemiBold)
                }
                chosen != null -> Column(Modifier.fillMaxSize().padding(top = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Lbl("Now one for here", size = 16.sp, weight = FontWeight.SemiBold)
                    // The ones you open most first, then the rest A–Z.
                    val apps = remember(st.apps, st.hidden, chosen.key) {
                        st.apps.filter { it.key !in st.hidden && it.key != chosen.key }
                            .sortedWith(compareByDescending<AppEntry> { st.launches[it.key] ?: 0 }.thenBy { it.label.lowercase() })
                    }
                    LazyVerticalGrid(
                        GridCells.Fixed(if (cover) 4 else 3), Modifier.padding(top = 10.dp).weight(1f).fillMaxWidth().fadeEnds(),
                        contentPadding = PaddingValues(horizontal = if (cover) 10.dp else 18.dp, vertical = 10.dp),
                    ) {
                        items(apps, key = { it.key }) { app ->
                            Column(
                                Modifier.fillMaxWidth().height(TILE_H).pressScale().clip(RoundedCornerShape(OUTER)).clickable {
                                    val (a, b) = if (right) chosen to app else app to chosen
                                    ui.close()
                                    ui.together(st, a, b)
                                    Actions.split(ctx, st, a, b)
                                },
                                Arrangement.Center, Alignment.CenterHorizontally,
                            ) {
                                Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) { PieceIcon(app, 42.dp) }
                                Spacer(Modifier.height(8.dp))
                                Lbl(app.label, Modifier.padding(horizontal = 4.dp), size = 12.sp, align = TextAlign.Center)
                            }
                        }
                    }
                }
                else -> Lbl(if (right) "Right side" else "Left side", size = 16.sp, color = if (on) pal.fg else pal.sub, weight = FontWeight.SemiBold)
            }
        }
    }
    if (cover) Column(all, Arrangement.spacedBy(10.dp)) {
        side(false, Modifier.fillMaxWidth().weight(0.55f))
        side(true, Modifier.fillMaxWidth().weight(1.45f))
    } else Row(all, Arrangement.spacedBy(12.dp)) {
        side(false, Modifier.weight(1f).fillMaxHeight())
        side(true, Modifier.weight(1f).fillMaxHeight())
    }
}

/** Open [app] in split screen: pick what goes beside it. */
fun Ui.splitWith(app: AppEntry) {
    close()
    beside = Beside(app.key, right = false)
    layer = Layer.Beside
}

/** [a] and [b] are opening side by side: back home, offer to keep them, unless they're a pair already. */
private fun Ui.together(st: HomeState, a: AppEntry, b: AppEntry) {
    if (st.pairs.any { setOf(it.left, it.right) == setOf(a.key, b.key) }) return
    opened = a.key to b.key
    openedAt = android.os.SystemClock.elapsedRealtime()
}

/** Home again after opening two apps side by side. */
fun Ui.askToKeep(st: HomeState) {
    val (l, r) = opened ?: return
    // While they're still opening, home can come up for a moment.
    if (android.os.SystemClock.elapsedRealtime() - openedAt < 4000) return
    opened = null
    val a = st.app(l) ?: return
    val b = st.app(r) ?: return
    val name = autoName(a, b) ?: "Pair"
    show(st, BarOffer("Keep $name", null, "join", "Keep", 10_000, null, "as a pair?") {
        st.savePair(AppPair(st.newPairId(), name, l, r))
        note("Saved with your pairs in the app drawer")
    })
}
