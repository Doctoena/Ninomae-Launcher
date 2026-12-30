package dev.ninomae.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.format.DateTimeFormatter

/** The Ninomae stack: the greeting, the player and your pairs and recent apps, a bar each. Nothing moves when the music stops. */
@Composable
fun Widgets(st: HomeState) {
    val bar = Modifier.fillMaxWidth().height(BAR_H).panel(st, CircleShape)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Greeting(st, bar)
        PlayerBar(st, bar)
        JumpBar(st, bar)
    }
}

/** Good morning (and your name), the full date, and the weather on the right. Tap it for the calendar. */
@Composable
fun Greeting(st: HomeState, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    Row(modifier.clickable { Actions.calendar(ctx) }.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Lbl(greeting(now, st.name), size = 16.sp, weight = FontWeight.SemiBold)
            Lbl(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), size = 13.sp, color = pal.sub)
        }
        Glance.weather?.let { w ->
            Glyph(w.glyph, size = 23.dp, color = pal.acc)
            Spacer(Modifier.width(8.dp))
            Lbl(w.temp, size = 18.sp, weight = FontWeight.SemiBold)
        }
    }
}

/** Your pairs, then the apps you opened last: bare logos in a bar like the dock. */
@Composable
fun JumpBar(st: HomeState, modifier: Modifier) {
    val ctx = LocalContext.current
    val pairs = st.pairs.filter { st.app(it.left) != null && st.app(it.right) != null }.sortedByDescending { it.id == st.activePair }.take(2)
    val apps = st.recent.mapNotNull { st.app(it) }.filter { it.key !in st.hidden }.take(5 - pairs.size)
    if (pairs.isEmpty() && apps.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) { Lbl("Apps you open show up here", size = 15.sp, color = LocalPal.current.sub) }
        return
    }
    Row(modifier.padding(horizontal = 8.dp)) {
        val spot = Modifier.weight(1f).fillMaxHeight().pressScale()
        pairs.forEach { p ->
            Row(
                spot.clickable(interactionSource = null, indication = null) { Actions.openPair(ctx, st, p) },
                Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
            ) { listOf(p.left, p.right).forEach { k -> st.app(k)?.let { Logo(it, 24.dp) } } }
        }
        apps.forEach { app ->
            Box(spot.clickable(interactionSource = null, indication = null) { Actions.open(ctx, st, app) }, contentAlignment = Alignment.Center) { Logo(app, 34.dp) }
        }
    }
}
