package dev.ninomae.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * The top of the cover screen: the bar and the clock drawer as one piece of glass. The bar has the day, what's
 * waiting and the phone's state; the drawer under it the time, the next hours of weather and what's next.
 * [open] (0..1) is how far the drawer is out: it slides up into the bar on other pages and under other drawers.
 * Swipe sideways on it for the pages, down for the controls.
 */
@Composable
fun CoverTop(st: HomeState, ui: Ui, own: Boolean, barH: Dp, open: () -> Float, inkAlpha: () -> Float, modifier: Modifier) {
    val pager = ui.pager
    Column(
        modifier.fillMaxWidth()
            .edgeGlass(st, fromTop = true, r = { lerp(0.dp, DRAWER_R, open().coerceIn(0f, 1f)) })
            .then(
                if (pager != null) Modifier.scrollable(pager, Orientation.Horizontal, reverseDirection = true, flingBehavior = PagerDefaults.flingBehavior(pager))
                else Modifier,
            )
            .pullDeck(ui)
            // Holding the glass edits the home screen, as on the wallpaper.
            .pointerInput(Unit) { detectTapGestures(onLongPress = { if (!st.locked && ui.layer == Layer.None) ui.editing = true }) },
    ) {
        Box(Modifier.fillMaxWidth().height(barH).graphicsLayer { alpha = inkAlpha() }) { if (own) CoverBar(ui) }
        if (st.clockDrawer) Box(
            Modifier.clipToBounds().layout { m, c ->
                val p = m.measure(c)
                ui.clockPx = p.height
                val h = (p.height * open().coerceIn(0f, 1f)).roundToInt()
                layout(p.width, h) { p.place(0, h - p.height) }
            }.graphicsLayer { alpha = ((open() - 0.3f) / 0.7f).coerceIn(0f, 1f) },
        ) { ClockBody(showDate = !own) }
    }
}

/** Pull the control deck down from here, whatever swiping down on the wallpaper does. */
private fun Modifier.pullDeck(ui: Ui): Modifier = pointerInput(Unit) {
    val vt = VelocityTracker()
    detectVerticalDragGestures(
        onDragStart = { vt.resetTracking(); ui.gesturing = true },
        onDragEnd = { ui.settleDeck(vt.calculateVelocity().y) },
        onDragCancel = { ui.settleDeck(0f) },
    ) { c, dy ->
        vt.addPosition(c.uptimeMillis, c.position)
        ui.deck = (ui.deck + dy / (ui.screenHpx * 0.5f)).coerceIn(0f, 1f)
    }
}

/** The day and how many notifications on the left of the camera, the phone's state on the right. Tap either for the controls. */
@Composable
private fun CoverBar(ui: Ui) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val notes by NotifService.notes.collectAsState()
    Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).clickable { Actions.calendar(ctx) }.padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) { Lbl(rememberNow().format(DateTimeFormatter.ofPattern("EEE d MMM")), size = 14.sp, weight = FontWeight.SemiBold) }
        if (notes.isNotEmpty()) Box(
            Modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).clickable { ui.toggle(Layer.Deck) }.padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) { CountChip(notes.size) }
        Spacer(Modifier.weight(1f))
        PhoneState(Modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).clickable { ui.toggle(Layer.Deck) }.padding(horizontal = 8.dp))
    }
}

/** A bell and how many notifications are waiting. */
@Composable
fun CountChip(n: Int) {
    val pal = LocalPal.current
    Row(
        Modifier.height(22.dp).clip(RoundedCornerShape(11.dp)).background(pal.acc.copy(alpha = 0.22f)).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Glyph("notifications", size = 14.dp, color = pal.acc, fill = true)
        Lbl("$n", size = 12.sp, weight = FontWeight.SemiBold)
    }
}

/** Silent, Do not disturb, Wi-Fi, signal and the battery: only what applies. */
@Composable
fun PhoneState(modifier: Modifier) {
    val pal = LocalPal.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (Status.dnd) Glyph("do_not_disturb_on", size = 16.dp, color = pal.acc, fill = true)
        else if (Status.silent) Glyph("volume_off", size = 17.dp, color = pal.sub, fill = true)
        if (Status.wifi) Glyph("wifi", size = 18.dp)
        val bars = when (Status.signal) {
            0 -> "signal_cellular_0_bar"
            1 -> "signal_cellular_1_bar"
            2 -> "signal_cellular_2_bar"
            3 -> "signal_cellular_3_bar"
            4 -> "signal_cellular_4_bar"
            else -> null
        }
        if (bars != null) Glyph(bars, size = 16.dp) else if (!Status.wifi) Glyph("wifi_off", size = 18.dp, color = pal.sub)
        Spacer(Modifier.width(1.dp))
        Battery()
        Lbl("${Status.battery}%", size = 14.sp, weight = FontWeight.SemiBold)
    }
}

/** The time with the weather beside it, then the next hours and what's next. [brief] leaves out all but the first line. */
@Composable
fun ClockBody(showDate: Boolean, brief: Boolean = false) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    val w = Glance.weather
    val ev = Glance.event
    // Android shares the next alarm with any app; read it again each minute.
    val alarm = remember(now.minute) { ctx.getSystemService(android.app.AlarmManager::class.java)?.nextAlarmClock?.triggerTime }
    val alarmSoon = alarm?.takeIf { Duration.between(now, at(it)).toHours() < 20 }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                clockText(now),
                Modifier.clickable(remember { MutableInteractionSource() }, null) { Actions.clock(ctx) },
                style = TextStyle(
                    color = pal.fg, fontSize = 72.sp, lineHeight = 72.sp, fontFamily = ClockFont, fontWeight = FontWeight.Light, letterSpacing = (-1).sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                ),
                maxLines = 1,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (showDate) Lbl(now.format(DateTimeFormatter.ofPattern("EEE d MMM")), size = 14.sp, weight = FontWeight.SemiBold)
                if (w != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph(w.glyph, size = 22.dp, color = pal.acc, fill = true)
                        Spacer(Modifier.width(7.dp))
                        Lbl(w.temp, size = 20.sp, weight = FontWeight.SemiBold)
                    }
                    Lbl(w.text + (w.low?.let { ", low $it" } ?: ""), size = 12.5.sp, color = pal.sub)
                }
                // The alarm is a line here while an event has the piece below.
                if (alarmSoon != null && ev != null) Row(
                    Modifier.clickable(remember { MutableInteractionSource() }, null) { Actions.clock(ctx) }, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph("alarm", size = 14.dp, color = pal.acc, fill = true)
                    Spacer(Modifier.width(4.dp))
                    Lbl(timeText(ctx, alarmSoon), size = 12.5.sp, color = pal.sub)
                }
            }
        }
        if (brief) return@Column
        Spacer(Modifier.height(10.dp))
        val hours = w?.hours.orEmpty()
        val next = ev != null || alarmSoon != null
        if (hours.isNotEmpty()) Row(Modifier.fillMaxWidth().height(78.dp).flat(stackEnds(true, !next)).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            hours.forEach { h ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Lbl(h.at.ifEmpty { "Now" }, size = 11.5.sp, color = if (h.at.isEmpty()) pal.acc else pal.sub)
                    Glyph(h.glyph, size = 20.dp, color = pal.acc, fill = true)
                    Lbl(h.temp, size = 13.sp, weight = FontWeight.SemiBold)
                }
            }
        }
        if (hours.isNotEmpty() && next) Spacer(Modifier.height(GAP))
        val first = hours.isEmpty()
        if (ev != null) {
            val day = if (at(ev.begin).toLocalDate() != now.toLocalDate()) "Tomorrow, " else ""
            NextPiece(ev.title, day + timeText(ctx, ev.begin) + (if (ev.place.isEmpty()) "" else " · ${ev.place}"), until(now, at(ev.begin)), stackEnds(first, true)) { Actions.calendar(ctx) }
        } else if (alarmSoon != null) NextPiece("Alarm", timeText(ctx, alarmSoon), until(now, at(alarmSoon)), stackEnds(first, true)) { Actions.clock(ctx) }
    }
}

/** The one thing coming up: lit, with how long until then. */
@Composable
fun NextPiece(title: String, sub: String, pill: String?, shape: Shape, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(
        modifier.height(58.dp).flat(shape, Tone.Lit).clickable(onClick = onClick).padding(start = 15.dp, end = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(3.dp, 30.dp).clip(RoundedCornerShape(2.dp)).background(pal.acc))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Lbl(title, size = 15.sp, weight = FontWeight.SemiBold)
            Lbl(sub, size = 12.5.sp, color = pal.sub)
        }
        if (pill != null) { Spacer(Modifier.width(10.dp)); Pill(pill) }
    }
}

/** A solid accent pill with a word or two in it. */
@Composable
fun Pill(text: String, height: Dp = 30.dp, onClick: (() -> Unit)? = null) {
    val pal = LocalPal.current
    Box(
        Modifier.height(height).clip(RoundedCornerShape(height / 2)).background(pal.acc)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = height * 0.42f),
        contentAlignment = Alignment.Center,
    ) { Lbl(text, size = 13.sp, color = pal.ink, weight = FontWeight.SemiBold) }
}

fun at(ms: Long): LocalDateTime = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime()

fun timeText(ctx: android.content.Context, ms: Long): String = android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date(ms))

fun until(now: LocalDateTime, t: LocalDateTime): String {
    val m = Duration.between(now, t).toMinutes()
    return when {
        m < 1 -> "now"
        m < 60 -> "in $m min"
        else -> "in ${(m / 60f).roundToInt()} h"
    }
}
