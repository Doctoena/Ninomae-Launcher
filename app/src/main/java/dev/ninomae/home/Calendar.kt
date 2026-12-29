package dev.ninomae.home

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Date
import java.util.Locale

/* The calendar widget: a month on glass, with your next events joined under it as rows. */

private data class CalEvent(val id: Long, val title: String, val day: LocalDate, val time: String, val begin: Long = 0, val allDay: Boolean = false)

private object CalData {
    private val cols = arrayOf(
        CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
    )

    /** All-day events are stored at UTC midnight, so their day is read in UTC; timed ones in local time. */
    private fun dayOf(begin: Long, allDay: Boolean): LocalDate =
        Instant.ofEpochMilli(begin).atZone(if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()).toLocalDate()

    /** The days of [ym] that have something on. */
    fun busyDays(ctx: Context, ym: YearMonth): Set<Int> = runCatching {
        val zone = ZoneId.systemDefault()
        val from = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 24 * 3600_000L
        val to = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() + 24 * 3600_000L
        val out = mutableSetOf<Int>()
        CalendarContract.Instances.query(ctx.contentResolver, cols, from, to)?.use { c ->
            while (c.moveToNext()) {
                val allDay = c.getInt(4) == 1
                val d = dayOf(c.getLong(2), allDay)
                if (YearMonth.from(d) == ym) out += d.dayOfMonth
            }
        }
        out
    }.getOrDefault(emptySet())

    /** The next [n] events that haven't ended, from now until [until] (a day, not included). */
    fun upcoming(ctx: Context, until: LocalDate, n: Int): List<CalEvent> = runCatching {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val end = until.atStartOfDay(zone).toInstant().toEpochMilli()
        val fmt = DateFormat.getTimeFormat(ctx)
        val today = LocalDate.now()
        val all = mutableListOf<Pair<Long, CalEvent>>()
        val from = now
        CalendarContract.Instances.query(ctx.contentResolver, cols, from - 24 * 3600_000L, end + 24 * 3600_000L)?.use { c ->
            while (c.moveToNext()) {
                val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                val begin = c.getLong(2)
                val allDay = c.getInt(4) == 1
                val day = dayOf(begin, allDay)
                if (day >= until) continue
                if (allDay) { if (day < today) continue } else if (c.getLong(3) < now) continue
                // All-day events sort to the start of their day.
                val key = if (allDay) day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() else begin
                all += key to CalEvent(c.getLong(0), title, day, if (allDay) "All day" else fmt.format(Date(begin)), begin, allDay)
            }
        }
        all.sortedBy { it.first }.map { it.second }.take(n)
    }.getOrDefault(emptyList())
}

private fun openDay(ctx: Context, day: LocalDate) {
    val t = day.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    runCatching {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(t.toString()).build())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { Actions.calendar(ctx) }
}

private fun openEvent(ctx: Context, id: Long) = runCatching {
    ctx.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.onFailure { Actions.calendar(ctx) }

private fun newEvent(ctx: Context) = runCatching {
    ctx.startActivity(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.onFailure { Actions.calendar(ctx) }

private const val CELL = 34
private const val ROW = 44

/** On the home grid: the month keeps its size and as many event rows as fit go under it. */
@Composable
fun CalendarWidget(st: HomeState, ui: Ui, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    val today = now.toLocalDate()
    var shown by remember { mutableStateOf(YearMonth.from(today)) }
    val allowed = Glance.has(ctx, Manifest.permission.READ_CALENDAR)
    val stamp = Glance.stamp
    val busy by produceState(emptySet<Int>(), shown, allowed, stamp, today) {
        value = if (allowed) withContext(Dispatchers.IO) { CalData.busyDays(ctx, shown) } else emptySet()
    }
    // The list is this week and next week only (weeks start on the locale's first day).
    val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val weekStart = today.minusDays(((today.dayOfWeek.value - first.value + 7) % 7).toLong())
    val events by produceState(emptyList<CalEvent>(), allowed, stamp, now.hour, today) {
        value = if (allowed) withContext(Dispatchers.IO) { CalData.upcoming(ctx, weekStart.plusDays(14), 6) } else emptyList()
    }
    val lead = (shown.atDay(1).dayOfWeek.value - first.value + 7) % 7
    val weeks = (lead + shown.lengthOfMonth() + 6) / 7
    val monthH = 8 + 36 + 8 + 16 + 4 + weeks * CELL + 8

    BoxWithConstraints(modifier) {
        val room = ((maxHeight.value - monthH - 5) / (ROW + 3)).toInt().coerceIn(0, 6)
        // null = the "allow" row, an empty list = nothing coming up, else the events.
        val rows: List<CalEvent?> = when {
            !allowed -> listOf(null)
            events.isEmpty() -> listOf(CalEvent(-1, "", today, ""))
            else -> events
        }.take(room)

        Column(Modifier.fillMaxWidth().panel(st).padding(8.dp)) {
            // The month (tap to come back to this one), then ‹ when looking ahead, ›, and ＋.
            Row(Modifier.height(36.dp).padding(start = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val title = if (shown.year == today.year) shown.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
                else shown.format(DateTimeFormatter.ofPattern("LLLL yyyy"))
                Lbl(title, Modifier.weight(1f).clickable { shown = YearMonth.from(today) }, size = 17.sp, weight = FontWeight.SemiBold)
                if (shown != YearMonth.from(today)) GlassButton("chevron_left", 34.dp) { shown = shown.minusMonths(1) }
                GlassButton("chevron_right", 34.dp) { shown = shown.plusMonths(1) }
                Box(Modifier.size(34.dp).clip(CircleShape).background(pal.acc).clickable { newEvent(ctx) }, contentAlignment = Alignment.Center) { Glyph("add", size = 19.dp, color = pal.ink) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(16.dp)) {
                repeat(7) { i ->
                    Lbl(first.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), size = 11.sp,
                        color = pal.sub.copy(alpha = 0.8f), weight = FontWeight.SemiBold, align = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            Spacer(Modifier.height(4.dp))
            repeat(weeks) { w ->
                Row(Modifier.fillMaxWidth().height(CELL.dp)) {
                    repeat(7) { c ->
                        val d = w * 7 + c - lead + 1
                        Box(Modifier.weight(1f).height(CELL.dp), contentAlignment = Alignment.Center) {
                            if (d in 1..shown.lengthOfMonth()) Day(shown.atDay(d), today, d in busy)
                        }
                    }
                }
            }
            if (rows.isNotEmpty()) Spacer(Modifier.height(8.dp))
            rows.forEachIndexed { i, e ->
                if (i > 0) Spacer(Modifier.height(GAP))
                val m = Modifier.fillMaxWidth().height(ROW.dp).flat(stackEnds(i == 0, i == rows.lastIndex), if (e != null && e.id >= 0 && e.day == today) Tone.Lit else Tone.Plain)
                when {
                    e == null -> Row(m.clickable { ui.askPermissions(arrayOf(Manifest.permission.READ_CALENDAR)) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph("event", size = 16.dp, color = pal.acc)
                        Spacer(Modifier.width(10.dp))
                        Lbl("Show your events", Modifier.weight(1f), size = 14.sp, weight = FontWeight.Medium)
                        Lbl("Allow", size = 12.5.sp, color = pal.acc, weight = FontWeight.SemiBold)
                    }
                    e.id < 0 -> Row(m.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { Lbl("Nothing else this week or next", size = 14.sp, color = pal.sub) }
                    else -> Row(m.clickable { openEvent(ctx, e.id) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        val label = when (e.day) {
                            today -> "Today"
                            today.plusDays(1) -> "Tmrw"
                            else -> e.day.format(DateTimeFormatter.ofPattern("EEE d"))
                        }
                        Lbl(label, Modifier.width(62.dp), size = 12.5.sp, color = pal.acc, weight = FontWeight.SemiBold)
                        Lbl(e.title, Modifier.weight(1f), size = 14.sp, weight = FontWeight.Medium)
                        Spacer(Modifier.width(8.dp))
                        Lbl(e.time, size = 12.5.sp, color = pal.sub)
                    }
                }
            }
        }
    }
}

/** A day's number, today's on a solid disc, with a dot under it when something is on. Tap it for the calendar. */
@Composable
private fun BoxScope.Day(date: LocalDate, today: LocalDate, busy: Boolean) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val isToday = date == today
    val past = date < today
    Box(
        Modifier.align(Alignment.Center).size(32.dp).clip(CircleShape).then(if (isToday) Modifier.background(pal.acc) else Modifier).clickable { openDay(ctx, date) },
        contentAlignment = Alignment.Center,
    ) {
        Lbl("${date.dayOfMonth}", size = 14.sp, color = when { isToday -> pal.ink; past -> pal.sub.copy(alpha = 0.55f); else -> pal.fg }, weight = if (isToday) FontWeight.SemiBold else FontWeight.Medium)
    }
    if (!isToday && busy) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp).size(4.dp).clip(CircleShape).background(if (past) pal.sub.copy(alpha = 0.5f) else pal.acc))
}

private val firstDay get() = WeekFields.of(Locale.getDefault()).firstDayOfWeek

/** The widgets page's calendar: this week in a line, or a whole month. */
@Composable
fun CalendarPiece(month: Boolean, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val today = rememberNow().toLocalDate()
    val allowed = Glance.has(ctx, Manifest.permission.READ_CALENDAR)
    var shown by remember { mutableStateOf(YearMonth.from(today)) }
    val weekStart = today.minusDays(((today.dayOfWeek.value - firstDay.value + 7) % 7).toLong())
    val from = if (month) shown.atDay(1).let { it.minusDays(((it.dayOfWeek.value - firstDay.value + 7) % 7).toLong()) } else weekStart
    val weeks = if (month) ((java.time.temporal.ChronoUnit.DAYS.between(from, shown.atEndOfMonth()) + 7) / 7).toInt() else 1
    val busy by produceState(emptySet<LocalDate>(), from, weeks, allowed, Glance.stamp) {
        value = if (!allowed) emptySet() else withContext(Dispatchers.IO) {
            setOf(YearMonth.from(from), shown, YearMonth.from(from.plusDays(weeks * 7L - 1))).flatMap { ym -> CalData.busyDays(ctx, ym).map { ym.atDay(it) } }.toSet()
        }
    }
    Column(modifier.padding(start = 12.dp, end = 12.dp, top = if (month) 12.dp else 18.dp, bottom = 12.dp)) {
        if (month) Row(Modifier.height(40.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Lbl(shown.format(DateTimeFormatter.ofPattern(if (shown.year == today.year) "LLLL" else "LLLL yyyy")), Modifier.weight(1f).clickable(interactionSource = null, indication = null) { shown = YearMonth.from(today) }, size = 17.sp, weight = FontWeight.SemiBold)
            listOf(Triple("chevron_left", pal.sub) { shown = shown.minusMonths(1) }, Triple("chevron_right", pal.sub) { shown = shown.plusMonths(1) }, Triple("add", pal.acc) { newEvent(ctx); Unit }).forEach { (g, c, go) ->
                Box(Modifier.size(40.dp).clip(CircleShape).clickable { go() }, contentAlignment = Alignment.Center) { Glyph(g, size = 23.dp, color = c) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            repeat(7) { i ->
                Lbl(firstDay.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), size = 12.sp, color = pal.sub, weight = FontWeight.SemiBold, align = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        repeat(weeks) { w ->
            Row(Modifier.fillMaxWidth().height(if (month) 38.dp else 44.dp)) {
                repeat(7) { c ->
                    val date = from.plusDays(w * 7L + c)
                    Box(Modifier.weight(1f).fillMaxHeight()) { if (!month || YearMonth.from(date) == shown) Day(date, today, date in busy) }
                }
            }
        }
    }
}

/**
 * The next thing in your calendar, large, with how long until then. Under it, what's on all day today and what comes after.
 * Half as wide it's just the event.
 */
@Composable
fun NextPieces(st: HomeState, ui: Ui, half: Boolean, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    val today = now.toLocalDate()
    val allowed = Glance.has(ctx, Manifest.permission.READ_CALENDAR)
    val list by produceState<List<CalEvent>?>(null, allowed, Glance.stamp, now.minute) {
        value = if (allowed) withContext(Dispatchers.IO) { CalData.upcoming(ctx, today.plusDays(14), 8) } else emptyList()
    }
    // Something at a time, today or tomorrow, goes before what's on all day.
    val next = list?.let { l -> l.firstOrNull { !it.allDay && it.day <= today.plusDays(1) } ?: l.firstOrNull() }
    fun day(d: LocalDate) = when (d) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> d.format(DateTimeFormatter.ofPattern(if (half) "EEE d" else "EEEE d"))
    }
    val title = when { list == null -> ""; !allowed -> "Show your events"; next == null -> "Nothing coming up"; else -> next.title }
    val sub = when { list == null -> ""; !allowed -> "Tap to allow the calendar"; next == null -> "This week or next"; next.allDay -> day(next.day) + ", all day"; else -> day(next.day) + ", " + next.time }
    Column(
        modifier.clickable { if (!allowed) ui.askPermissions(arrayOf(Manifest.permission.READ_CALENDAR)) else if (next != null) openEvent(ctx, next.id) else newEvent(ctx) }
            .padding(horizontal = if (half) 22.dp else 24.dp, vertical = 18.dp),
    ) {
        Lbl("Next", size = if (half) 13.sp else 14.sp, color = pal.acc, weight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().then(if (half) Modifier.weight(1f) else Modifier.padding(top = 3.dp)), verticalAlignment = Alignment.CenterVertically) {
            Lbl(title, Modifier.weight(1f), size = if (half) 20.sp else 25.sp, weight = FontWeight.SemiBold)
            if (!half && next != null && !next.allDay) {
                Spacer(Modifier.width(12.dp))
                Box(Modifier.height(34.dp).flat(CircleShape, Tone.Lit).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Lbl(until(now, at(next.begin)), size = 14.sp, weight = FontWeight.SemiBold) }
            }
        }
        Lbl(sub, size = if (half) 13.sp else 14.sp, color = pal.sub)
        if (!half && next != null) {
            val rest = list.orEmpty() - next
            val lines = listOf(
                "Today" to rest.filter { it.allDay && it.day == today },
                "Then" to rest.filter { !(it.allDay && it.day == today) }.take(2),
            ).filter { it.second.isNotEmpty() }
            if (lines.isNotEmpty()) Box(Modifier.padding(top = 14.dp, bottom = 10.dp).fillMaxWidth().height(1.dp).background(pal.fg.copy(alpha = 0.12f)))
            lines.forEach { (word, events) ->
                Row(Modifier.height(26.dp), verticalAlignment = Alignment.CenterVertically) {
                    Lbl(word, Modifier.width(54.dp), size = 14.sp, color = pal.sub)
                    Lbl(events.joinToString(", ") { it.title }, Modifier.weight(1f), size = 15.sp, weight = FontWeight.Medium)
                }
            }
        }
    }
}
