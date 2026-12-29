package dev.ninomae.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.format.DateTimeFormatter

/**
 * The Ninomae stack: one panel of joined pieces. A greeting with the date and the weather, the player,
 * then your pairs and recent apps. Without music (or without apps) the rest closes up around it.
 */
@Composable
fun Widgets(st: HomeState, ui: Ui, modifier: Modifier) {
    val media by Media.now.collectAsState()
    val jump = jumpItems(st)
    Column(modifier.panel(st).padding(8.dp), verticalArrangement = Arrangement.spacedBy(GAP)) {
        Greeting(st, Modifier.fillMaxWidth().height(60.dp).flat(stackEnds(true, media == null && jump.isEmpty())).clickable { ui.toggle(Layer.Deck) })
        media?.let { PlayerPieces(it, first = false, last = jump.isEmpty(), slim = true) }
        if (jump.isNotEmpty()) JumpBack(st, jump, Modifier.height(82.dp), first = false)
    }
}

/** Good morning (and your name), the full date, and the weather on the right. */
@Composable
fun Greeting(st: HomeState, modifier: Modifier) {
    val pal = LocalPal.current
    val now = rememberNow()
    Row(modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Lbl(greeting(now, st.name), size = 16.sp, weight = FontWeight.SemiBold)
            Lbl(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), size = 12.5.sp, color = pal.sub)
        }
        Glance.weather?.let { w ->
            Glyph(w.glyph, size = 23.dp, color = pal.acc, fill = true)
            Spacer(Modifier.width(8.dp))
            Lbl(w.temp, size = 17.sp, weight = FontWeight.SemiBold)
        }
    }
}

sealed interface Jump {
    data class P(val pair: AppPair) : Jump
    data class A(val app: AppEntry) : Jump
}

@Composable
fun jumpItems(st: HomeState): List<Jump> {
    val pairs = st.pairs.sortedByDescending { it.id == st.activePair }.take(2).map { Jump.P(it) }
    val apps = st.recent.mapNotNull { st.app(it) }.filter { it.key !in st.hidden }.take(5 - pairs.size).map { Jump.A(it) }
    return pairs + apps
}

/** Your pairs and recent apps, a joined piece each. */
@Composable
fun JumpBack(st: HomeState, items: List<Jump>, modifier: Modifier, first: Boolean = true) {
    val ctx = LocalContext.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
        items.forEachIndexed { i, item ->
            val (label, click) = when (item) {
                is Jump.P -> item.pair.name to { Actions.openPair(ctx, st, item.pair) }
                is Jump.A -> item.app.label to { Actions.open(ctx, st, item.app) }
            }
            Column(
                Modifier.weight(1f).fillMaxHeight().pressScale().flat(gridEnds(i, items.size, items.size, first = first)).clickable { click() },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                when (item) {
                    is Jump.P -> PairIcon(st.app(item.pair.left), st.app(item.pair.right), 38.dp)
                    is Jump.A -> PieceIcon(item.app, 38.dp)
                }
                Spacer(Modifier.height(7.dp))
                Lbl(label, Modifier.padding(horizontal = 4.dp), size = 11.5.sp, align = TextAlign.Center)
            }
        }
    }
}
