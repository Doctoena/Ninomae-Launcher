package dev.ninomae.home

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What you've put where, as it was at one moment. */
data class Snap(
    val home: List<HomeItem>, val feed: List<HomeItem>, val pinned: List<String>, val hidden: Set<String>,
    val edge: List<String>, val pairs: List<AppPair>, val tags: List<DrawerTag>, val same: Triple<Boolean, Boolean, Boolean>,
)

/** A bar above the dock with one thing to do, for a few seconds: [text], a name perhaps, then [tail]. [after] is how things stood: once they change it no longer holds. */
class BarOffer(val text: String, val app: AppEntry?, val glyph: String, val word: String, val millis: Int, val after: Snap?, val tail: String = "", val go: () -> Unit) {
    private val end = SystemClock.elapsedRealtime() + millis
    val left get() = (end - SystemClock.elapsedRealtime()).coerceAtLeast(0)
}

val OFFER_H = 46.dp

/** Do [act] and offer to undo it. [done] says what happened to [name], unless it happened on both screens. */
fun Ui.change(st: HomeState, name: String, done: String, app: AppEntry? = null, glyph: String = "delete", act: () -> Unit) {
    val before = st.snap()
    act()
    val after = st.snap()
    if (after == before) return
    val text = if (done == "removed" && (0..1).all { placed(before.home, it) != placed(after.home, it) }) "off both screens" else done
    show(st, BarOffer(name, app, glyph, "Undo", 6000, after, text) { st.restore(before) }, before)
}

/** Do [act], which puts [name] on this screen. Only when it went on the other one too is there something to say. */
fun Ui.adding(st: HomeState, name: String, app: AppEntry? = null, glyph: String = "add", act: () -> Unit) {
    val before = st.snap()
    act()
    val after = st.snap()
    if ((0..1).all { placed(before.home, it) != placed(after.home, it) })
        show(st, BarOffer(name, app, glyph, "Undo", 6000, after, "added to both") { st.restore(before) }, before)
}

/** What's on a screen, wherever it sits. */
internal fun placed(items: List<HomeItem>, screen: Int): Set<HomeItem> =
    items.filter { it.screen == screen }.mapTo(HashSet()) { it.copy(page = 0, x = 0, y = 0, w = 1, h = 1, link = "") }

/** Takes the bar away when its time is up, or once something else was changed: undoing it then would undo that too. */
@Composable
fun OfferTimer(st: HomeState, ui: Ui) {
    val offer = ui.offer ?: return
    LaunchedEffect(offer) {
        if (offer.after != null) launch { snapshotFlow { st.snap() }.first { it != offer.after }; ui.dropOffer(st, offer) }
        delay(offer.left)
        ui.dropOffer(st, offer)
    }
}

/** The bar: what happened, the word that undoes it, and a ring running out. */
@Composable
fun OfferBar(st: HomeState, ui: Ui, offer: BarOffer, wide: Dp, modifier: Modifier) {
    val pal = LocalPal.current
    val left = remember(offer) { Animatable(offer.left / offer.millis.toFloat()) }
    LaunchedEffect(offer) { left.animateTo(0f, tween(offer.left.toInt(), easing = LinearEasing)) }
    Row(
        modifier.widthIn(min = minOf(wide, 334.dp), max = wide).height(OFFER_H).panel(st, CircleShape).holdTaps().padding(start = 20.dp, end = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                if (offer.app != null) Logo(offer.app, 21.dp) else Glyph(offer.glyph, size = 21.dp, color = pal.acc)
            }
            Spacer(Modifier.width(16.dp))
            Lbl(offer.text, Modifier.weight(1f, fill = false), size = 14.5.sp, weight = FontWeight.Medium)
            // A long name is cut short before what happened to it is.
            if (offer.tail.isNotEmpty()) Lbl(offer.tail, Modifier.padding(start = 4.dp), size = 14.5.sp, weight = FontWeight.Medium)
        }
        Row(
            Modifier.fillMaxHeight().padding(vertical = 4.dp).clip(CircleShape).clickable { offer.go(); ui.dropOffer(st, offer) }.padding(start = 16.dp, end = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Lbl(offer.word, size = 14.5.sp, color = pal.acc, weight = FontWeight.SemiBold)
            Spacer(Modifier.width(12.dp))
            Canvas(Modifier.size(18.dp)) {
                val w = 2.dp.toPx()
                val box = Size(size.width - w, size.height - w)
                drawArc(pal.fg.copy(alpha = 0.14f), 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                drawArc(pal.acc, -90f, -360f * left.value, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
    }
}
