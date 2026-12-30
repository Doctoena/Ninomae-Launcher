package dev.ninomae.home

import androidx.compose.ui.platform.LocalConfiguration
import android.Manifest
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

private val WEEK_H = 40.dp
private val MONTH_HEAD = 40.dp
private const val EVENTS = 3
private val EVENT_H = 48.dp

/** Pull the cover's clock drawer open under the finger: first your week, then the month. */
fun Modifier.pullWeek(ui: Ui): Modifier = pointerInput(Unit) {
    val vt = VelocityTracker()
    detectVerticalDragGestures(
        onDragStart = { vt.resetTracking(); ui.gesturing = true },
        onDragEnd = { ui.settleWeek(vt.calculateVelocity().y) },
        onDragCancel = { ui.settleWeek(0f) },
    ) { c, dy ->
        vt.addPosition(c.uptimeMillis, c.position)
        val y = (ui.day * ui.dayPx + ui.dayMore * ui.morePx + dy).coerceIn(0f, ui.dayPx + ui.morePx)
        ui.day = (y / ui.dayPx).coerceIn(0f, 1f)
        ui.dayMore = ((y - ui.dayPx) / ui.morePx).coerceIn(0f, 1f)
    }
}

/** Under the cover's clock while it's open: this week and what's next. [Ui.dayMore] opens the week into its month. */
@Composable
fun WeekBody(ui: Ui) {
    val pal = LocalPal.current
    val now = rememberNow()
    val today = now.toLocalDate()
    // The week shown is the one with this day in it, the month likewise.
    var focus by remember { mutableStateOf(today) }
    val full = ui.dayFull
    // Read as it's called: the swipe below keeps the first one of these it's given.
    fun step(by: Int) {
        val day = LocalDate.now()
        focus = if (ui.dayFull) YearMonth.from(focus).plusMonths(by.toLong()).let { if (it == YearMonth.from(day)) day else it.atDay(1) }
        else focus.plusWeeks(by.toLong()).let { if (weekOf(it) == weekOf(day)) day else it }
    }
    Column(Modifier.fillMaxWidth()) {
        AnimatedContent(
            focus, Modifier.swipeAcross { step(it) },
            transitionSpec = {
                val side = if (targetState > initialState) 1 else -1
                (fadeIn() + slideInHorizontally { it / 3 * side }) togetherWith (fadeOut() + slideOutHorizontally { -it / 3 * side }) using SizeTransform(clip = false)
            },
            label = "week",
        ) { day -> WeekOrMonth(ui, day, today, ::step) { focus = today } }
        Box(Modifier.padding(horizontal = 24.dp).padding(top = 8.dp).fillMaxWidth().height(1.dp).background(pal.fg.copy(alpha = 0.14f)))
        Events(ui, focus, today, full)
        // Pulling does the same. This is for seeing that there's more, and for tapping.
        Box(
            Modifier.fillMaxWidth().height(26.dp).semantics { contentDescription = if (full) "Show the week" else "Show the month" }
                .clickable(null, null, enabled = ui.layer == Layer.Day) { ui.dayFull = !ui.dayFull },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(36.dp, 4.dp).clip(CircleShape).background(pal.fg.copy(alpha = 0.28f))) }
    }
}

/** The month around [day], closed down to its week until it's pulled open. */
@Composable
private fun WeekOrMonth(ui: Ui, day: LocalDate, today: LocalDate, step: (Int) -> Unit, back: () -> Unit) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val month = YearMonth.from(day)
    val from = weekOf(month.atDay(1))
    val weeks = ((ChronoUnit.DAYS.between(from, month.atEndOfMonth()) + 7) / 7).toInt()
    val row = (ChronoUnit.DAYS.between(from, day) / 7).toInt()
    val allowed = Glance.has(ctx, Manifest.permission.READ_CALENDAR)
    val busy by produceState(emptySet<LocalDate>(), month, allowed, Glance.stamp) {
        value = if (!allowed) emptySet() else withContext(Dispatchers.IO) {
            listOf(month.minusMonths(1), month, month.plusMonths(1)).flatMap { ym -> CalData.busyDays(ctx, ym).map { ym.atDay(it) } }.toSet()
        }
    }
    val more = with(LocalDensity.current) { (MONTH_HEAD + WEEK_H * (weeks - 1)).toPx() }
    SideEffect { ui.morePx = more }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Box(
            Modifier.clipToBounds().layout { m, c ->
                val p = m.measure(c)
                val h = (p.height * ui.dayMore).roundToInt()
                layout(p.width, h) { p.place(0, h - p.height) }
            }.graphicsLayer { alpha = ui.dayMore },
        ) {
            Row(Modifier.fillMaxWidth().height(MONTH_HEAD).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Lbl(
                    month.format(DateTimeFormatter.ofPattern(if (month.year == today.year) "LLLL" else "LLLL yyyy")),
                    Modifier.weight(1f).clickable(null, null, onClick = back), size = 17.sp, weight = FontWeight.SemiBold,
                )
                listOf(Triple("chevron_left", pal.sub) { step(-1) }, Triple("chevron_right", pal.sub) { step(1) }, Triple("add", pal.acc) { newEvent(ctx); Unit }).forEach { (g, c, go) ->
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable { go() }, contentAlignment = Alignment.Center) { Glyph(g, size = 23.dp, color = c) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            repeat(7) { i ->
                Lbl(firstDay.plus(i.toLong()).getDisplayName(TextStyle.NARROW, LocalConfiguration.current.locales[0]), Modifier.weight(1f), size = 12.sp, color = pal.sub, weight = FontWeight.SemiBold, align = TextAlign.Center)
            }
        }
        // The rows of the month, seen through a gap that's one week tall and grows to all of them.
        Column(
            Modifier.clipToBounds().layout { m, c ->
                val p = m.measure(c)
                val one = WEEK_H.toPx()
                layout(p.width, (one + (p.height - one) * ui.dayMore).roundToInt()) { p.place(0, (-row * one * (1f - ui.dayMore)).roundToInt()) }
            },
        ) {
            repeat(weeks) { w ->
                Row(Modifier.fillMaxWidth().height(WEEK_H)) {
                    repeat(7) { i ->
                        val date = from.plusDays(w * 7L + i)
                        val other = YearMonth.from(date) != month
                        // Days of the months next to it belong to the week, not to the month.
                        Box(Modifier.weight(1f).fillMaxHeight().graphicsLayer { if (other) alpha = 1f - ui.dayMore }) {
                            if (!other || w == row) Day(date, today, date in busy)
                        }
                    }
                }
            }
        }
    }
}

/** What's next, or what's on in the week or month shown once that's another one. */
@Composable
private fun Events(ui: Ui, focus: LocalDate, today: LocalDate, full: Boolean) {
    val ctx = LocalContext.current
    val now = rememberNow()
    val allowed = Glance.has(ctx, Manifest.permission.READ_CALENDAR)
    val here = if (full) YearMonth.from(focus) == YearMonth.from(today) else weekOf(focus) == weekOf(today)
    val start = if (full) YearMonth.from(focus).atDay(1) else weekOf(focus)
    val end = if (full) start.plusMonths(1) else start.plusWeeks(1)
    val list by produceState<List<CalEvent>?>(null, allowed, Glance.stamp, now.minute, here, start, end) {
        value = if (!allowed) emptyList() else withContext(Dispatchers.IO) {
            if (here) CalData.upcoming(ctx, today.plusDays(DAYS_AHEAD), EVENTS) else CalData.upcoming(ctx, end, EVENTS, since = start)
        }
    }
    val all = list
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp).animateContentSize(spring(1f, 420f))
            // Keeps its room while the calendar is read, so the drawer doesn't grow under the finger.
            .then(if (all == null) Modifier.height(EVENT_H * EVENTS) else Modifier).padding(horizontal = 24.dp),
    ) {
        when {
            all == null -> Unit
            !allowed -> Line("Show your events", "Tap to allow the calendar", null) { ui.askPermissions(arrayOf(Manifest.permission.READ_CALENDAR)) }
            all.isEmpty() -> Line(if (here) "Nothing coming up" else if (full) "Nothing this month" else "Nothing this week", if (here) "In the next two weeks" else "Tap to add something", null) { newEvent(ctx) }
            else -> all.forEach { e ->
                val day = when {
                    e.day == today -> "Today"
                    e.day == today.plusDays(1) -> "Tomorrow"
                    e.day > today && e.day < today.plusDays(7) -> e.day.format(DateTimeFormatter.ofPattern("EEEE"))
                    else -> e.day.format(DateTimeFormatter.ofPattern("EEEE d MMM"))
                }
                val soon = e.day == today && !e.allDay
                Line(e.title, day + ", " + if (e.allDay) "all day" else e.time, if (soon) until(now, at(e.begin)) else null) { openEvent(ctx, e.id) }
            }
        }
    }
}

@Composable
private fun Line(title: String, sub: String, chip: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(EVENT_H).clickable(null, null, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Lbl(title, size = 16.sp, weight = FontWeight.SemiBold)
            Lbl(sub, size = 13.sp, color = LocalPal.current.sub)
        }
        if (chip != null) { Spacer(Modifier.width(10.dp)); UntilChip(chip) }
    }
}
