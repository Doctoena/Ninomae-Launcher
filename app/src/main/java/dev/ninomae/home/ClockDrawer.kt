package dev.ninomae.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
 * The top of the cover screen: the clock drawer, with Android's status bar over its glass. It has the time, the next
 * hours of weather and what's next. [open] (0..1) is how far it's out: it slides up on other pages and under other drawers.
 * Swipe sideways on it for the pages. Pulled down (or tapped)
 * it opens to your week, and further to the month.
 */
@Composable
fun CoverTop(st: HomeState, ui: Ui, barH: Dp, open: () -> Float, modifier: Modifier) {
    val pager = ui.pager
    val out = { if (st.clockDrawer) open().coerceIn(0f, 1f) else 0f }
    val shown = clockShown(ui)
    Column(
        modifier.fillMaxWidth().graphicsLayer { alpha = barGlass(out()) }
            .edgeGlass(st, r = { lerp(0.dp, DRAWER_R, out()) })
            .then(
                if (pager != null) Modifier.scrollable(pager, Orientation.Horizontal, enabled = ui.layer == Layer.None, reverseDirection = true, flingBehavior = PagerDefaults.flingBehavior(pager))
                else Modifier,
            )
            .then(if (ui.editing || !st.clockDrawer) Modifier else Modifier.pullWeek(ui))
            // Holding the glass edits the home screen, as on the wallpaper.
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { if (!ui.editing && st.clockDrawer) ui.toggle(Layer.Day) },
                    onLongPress = { if (!st.locked && ui.layer == Layer.None) ui.editing = true },
                )
            },
    ) {
        Spacer(Modifier.height(barH))
        if (st.clockDrawer) Column(
            Modifier.clipToBounds().layout { m, c ->
                val p = m.measure(c)
                if (!ui.dayShown) ui.clockPx = p.height
                val h = (p.height * out()).roundToInt()
                layout(p.width, h) { p.place(0, h - p.height) }
            }.graphicsLayer { alpha = ((out() - 0.3f) / 0.7f).coerceIn(0f, 1f) * shown.value },
        ) {
            ClockBody(ui = ui)
            // Only there while it's open or being pulled, so the calendar isn't read for nothing.
            if (ui.dayShown) Box(
                Modifier.clipToBounds().layout { m, c ->
                    val p = m.measure(c)
                    // How far a pull to the first stop goes: the week without the month, less the piece that folds away.
                    ui.dayPx = (p.height - ui.dayMore * ui.morePx - ui.nextPx).coerceAtLeast(1f)
                    layout(p.width, (p.height * ui.day.coerceIn(0f, 1f)).roundToInt()) { p.place(0, 0) }
                },
            ) { WeekBody(ui) }
        }
    }
}

/**
 * How much glass is behind Android's status bar: all of it with the clock drawer out ([out]), none
 * otherwise, so other pages have the plain bar.
 */
fun barGlass(out: Float): Float = (out * 3f).coerceIn(0f, 1f)

/** The time with the weather beside it, then the next hours and what's next. [brief] leaves out all but the first line. With [ui], what's next folds away as the drawer opens, since the list has it. */
@Composable
fun ClockBody(brief: Boolean = false, ui: Ui? = null) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    val w = Glance.weather
    val ev = Glance.event
    val alarmSoon = nextAlarm()?.takeIf { Duration.between(now, at(it)).toHours() < 20 }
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
                Lbl(now.format(DateTimeFormatter.ofPattern("EEE d MMM")), size = 14.sp, weight = FontWeight.SemiBold)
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
        val folded by remember { derivedStateOf { ui != null && ui.day > 0.5f } }
        if (!next) SideEffect { ui?.nextPx = 0f }
        if (hours.isNotEmpty()) Row(Modifier.fillMaxWidth().height(78.dp).flat(stackEnds(true, !next || folded)).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            hours.forEach { h ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Lbl(h.at.ifEmpty { "Now" }, size = 11.5.sp, color = if (h.at.isEmpty()) pal.acc else pal.sub)
                    Glyph(h.glyph, size = 20.dp, color = pal.acc, fill = true)
                    Lbl(h.temp, size = 13.sp, weight = FontWeight.SemiBold)
                }
            }
        }
        if (next) Column(
            if (ui == null) Modifier else Modifier.clipToBounds().layout { m, c ->
                val p = m.measure(c)
                ui.nextPx = p.height.toFloat()
                layout(p.width, (p.height * (1f - ui.day.coerceIn(0f, 1f))).roundToInt()) { p.place(0, 0) }
            }.graphicsLayer { alpha = (1f - ui.day * 2f).coerceIn(0f, 1f) },
        ) {
            if (hours.isNotEmpty()) Spacer(Modifier.height(GAP))
            val first = hours.isEmpty()
            if (ev != null) {
                val day = if (at(ev.begin).toLocalDate() != now.toLocalDate()) "Tomorrow, " else ""
                NextPiece(ev.title, day + timeText(ctx, ev.begin) + (if (ev.place.isEmpty()) "" else " · ${ev.place}"), until(now, at(ev.begin)), stackEnds(first, true)) { Actions.calendar(ctx) }
            } else if (alarmSoon != null) NextPiece("Alarm", timeText(ctx, alarmSoon), until(now, at(alarmSoon)), stackEnds(first, true)) { Actions.clock(ctx) }
        }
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
