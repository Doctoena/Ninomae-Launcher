package dev.ninomae.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** The clock drawer's height under the inner screen's status bar, before it's pulled further. */
val INNER_CLOCK_H = 144.dp
private val HOUR_W = 48.dp
private const val HOURS = 5

/**
 * The top of the inner screen: the clock drawer, as wide as the screen, with Android's status bar over its glass.
 * [open] (0..1) is how far the drawer is out, as on the cover. Pulled down (or tapped) it opens further, by
 * [Ui.day], for the month and what's coming up.
 */
@Composable
fun InnerTop(st: HomeState, ui: Ui, barH: Dp, open: () -> Float, modifier: Modifier) {
    val pager = ui.pager
    val out = { if (st.clockDrawer) open().coerceIn(0f, 1f) else 0f }
    val shown = clockShown(ui)
    Column(
        modifier.fillMaxWidth().graphicsLayer { alpha = barGlass(out()) }
            .edgeGlass(st, r = { lerp(0.dp, DRAWER_R, out()) })
            .then(
                if (pager != null && st.clockDrawer) Modifier.scrollable(
                    pager, Orientation.Horizontal, enabled = ui.layer == Layer.None, reverseDirection = true, flingBehavior = PagerDefaults.flingBehavior(pager),
                ) else Modifier,
            ),
    ) {
        Spacer(Modifier.height(barH))
        if (st.clockDrawer) Column(
            Modifier.clipToBounds().layout { m, c ->
                val p = m.measure(c)
                val h = (p.height * out()).roundToInt()
                layout(p.width, h) { p.place(0, h - p.height) }
            }
                .graphicsLayer { alpha = ((out() - 0.3f) / 0.7f).coerceIn(0f, 1f) * shown.value }
                .then(if (ui.editing) Modifier else Modifier.pullDay(ui))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { if (!ui.editing) ui.toggle(Layer.Day) },
                        onLongPress = { if (!st.locked && ui.layer == Layer.None) ui.editing = true },
                    )
                },
        ) {
            ClockRow(ui)
            // Only there while it's open or being pulled, so the calendar isn't read for nothing.
            if (ui.dayShown) Box(
                Modifier.clipToBounds().layout { m, c ->
                    val p = m.measure(c)
                    ui.dayPx = p.height.toFloat()
                    layout(p.width, (p.height * ui.day.coerceIn(0f, 1f)).roundToInt()) { p.place(0, 0) }
                },
            ) { DayBody(ui) }
        }
    }
}

/** Pull the drawer further open, or push it back, under the finger. */
private fun Modifier.pullDay(ui: Ui): Modifier = pointerInput(Unit) {
    val vt = VelocityTracker()
    detectVerticalDragGestures(
        onDragStart = { vt.resetTracking(); ui.gesturing = true },
        onDragEnd = { ui.settleDay(vt.calculateVelocity().y) },
        onDragCancel = { ui.settleDay(0f) },
    ) { c, dy ->
        vt.addPosition(c.uptimeMillis, c.position)
        ui.day = (ui.day + dy / ui.dayPx).coerceIn(0f, 1f)
    }
}

/** The time, the next hours of weather and what's next. The weather moves to the side as the drawer opens and what's next joins the list below. */
@Composable
private fun ClockRow(ui: Ui) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    val hours = Glance.weather?.hours.orEmpty().take(HOURS)
    val shut = ui.layer != Layer.Day
    BoxWithConstraints(Modifier.fillMaxWidth().height(INNER_CLOCK_H)) {
        val side = maxWidth * 0.655f
        Column(Modifier.padding(start = 24.dp, top = 10.dp)) {
            BasicText(
                clockText(now),
                Modifier.clickable(null, null) { Actions.clock(ctx) },
                style = TextStyle(
                    color = pal.fg, fontSize = 84.sp, lineHeight = 84.sp, fontFamily = ClockFont, fontWeight = FontWeight.Light, letterSpacing = (-1).sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                ),
                maxLines = 1,
            )
            Lbl(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), Modifier.padding(start = 3.dp), size = 14.sp, color = pal.sub)
        }
        if (hours.isNotEmpty()) {
            val w = HOUR_W * hours.size
            val near = side - 14.dp - w
            val far = maxWidth - 18.dp - w
            Row(Modifier.offset { IntOffset(lerp(near, far, ui.day.coerceIn(0f, 1f)).roundToPx(), 32.dp.roundToPx()) }) {
                hours.forEach { h ->
                    Column(Modifier.width(HOUR_W), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Lbl(h.at.ifEmpty { "Now" }, size = 11.5.sp, color = if (h.at.isEmpty()) pal.acc else pal.sub)
                        Glyph(h.glyph, size = 21.dp, color = pal.acc, fill = true)
                        Lbl(h.temp, size = 13.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
        val fade = Modifier.graphicsLayer { alpha = (1f - ui.day * 2.5f).coerceIn(0f, 1f) }
        if (hours.isNotEmpty()) Box(fade.offset(side, 28.dp).size(1.dp, 88.dp).background(pal.fg.copy(alpha = 0.14f)))
        Column(fade.padding(start = side + 20.dp, end = 24.dp).fillMaxHeight().padding(bottom = 4.dp), verticalArrangement = Arrangement.Center) {
            NextLines(ui, enabled = shut)
            nextAlarm()?.let {
                Spacer(Modifier.height(14.dp))
                AlarmLine(it, Modifier, enabled = shut)
            }
        }
    }
}

/**
 * The next alarm, read again each minute (Android shares it with any app). Samsung's calendar sets its reminders as
 * alarms too, and those aren't one you set.
 */
@Composable
fun nextAlarm(): Long? {
    val ctx = LocalContext.current
    val now = rememberNow()
    return remember(now.minute, now.hour) { ctx.getSystemService(android.app.AlarmManager::class.java)?.nextAlarmClock?.takeUnless { it.showIntent?.creatorPackage.orEmpty().contains("calendar") }?.triggerTime }
}

/** An alarm glyph and when it rings, with the day unless it's today. */
@Composable
fun AlarmLine(ms: Long, modifier: Modifier, enabled: Boolean = true) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val t = at(ms)
    val day = if (t.toLocalDate() == rememberNow().toLocalDate()) "" else t.format(DateTimeFormatter.ofPattern("EEE ")).toString()
    Row(modifier.clickable(null, null, enabled = enabled) { Actions.clock(ctx) }, verticalAlignment = Alignment.CenterVertically) {
        Glyph("alarm", size = 18.dp, color = pal.acc, fill = true)
        Spacer(Modifier.width(8.dp))
        Lbl(day + timeText(ctx, ms), size = 13.5.sp, color = pal.sub)
    }
}

/** What the drawer opens to: the month, and the days that have something on. */
@Composable
private fun DayBody(ui: Ui) {
    val line = LocalPal.current.fg.copy(alpha = 0.14f)
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(horizontal = 24.dp).fillMaxWidth().height(1.dp).background(line))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 10.dp)) {
            CalendarPiece(month = true, Modifier.weight(0.47f).padding(start = 6.dp))
            Box(Modifier.padding(vertical = 20.dp).width(1.dp).fillMaxHeight().background(line))
            DayList(ui, Modifier.weight(0.53f).fillMaxHeight().padding(start = 22.dp, end = 24.dp, top = 20.dp, bottom = 12.dp))
        }
    }
}
