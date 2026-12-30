package dev.ninomae.home

import androidx.compose.ui.platform.LocalConfiguration
import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.Dp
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

data class CalEvent(val id: Long, val title: String, val day: LocalDate, val time: String, val begin: Long = 0, val allDay: Boolean = false)

internal object CalData {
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

    /** The next [n] events that haven't ended, from now until [until] (a day, not included). With [since], the first ones from that day on, ended or not. */
    fun upcoming(ctx: Context, until: LocalDate, n: Int, since: LocalDate? = null): List<CalEvent> = runCatching {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val end = until.atStartOfDay(zone).toInstant().toEpochMilli()
        val fmt = DateFormat.getTimeFormat(ctx)
        val today = LocalDate.now()
        val all = mutableListOf<Pair<Long, CalEvent>>()
        val from = since?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: now
        CalendarContract.Instances.query(ctx.contentResolver, cols, from - 24 * 3600_000L, end + 24 * 3600_000L)?.use { c ->
            while (c.moveToNext()) {
                val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                val begin = c.getLong(2)
                val allDay = c.getInt(4) == 1
                val day = dayOf(begin, allDay)
                if (day >= until) continue
                if (since != null) { if (day < since) continue } else if (allDay) { if (day < today) continue } else if (c.getLong(3) < now) continue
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

fun openEvent(ctx: Context, id: Long) = runCatching {
    ctx.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.onFailure { Actions.calendar(ctx) }

fun newEvent(ctx: Context) = runCatching {
    ctx.startActivity(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.onFailure { Actions.calendar(ctx) }

private const val ROW = 44

/** On the home grid: the month, and under it as many of the next two weeks' events as fit. */
@Composable
fun CalendarWidget(st: HomeState, ui: Ui, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    val today = now.toLocalDate()
    val allowed = Glance.has(ctx, Manifest.permission.READ_CALENDAR)
    // This week and next week only (weeks start on the locale's first day).
    val events by produceState<List<CalEvent>?>(null, allowed, Glance.stamp, now.hour, today) {
        value = if (allowed) withContext(Dispatchers.IO) { CalData.upcoming(ctx, weekOf(today).plusDays(14), 6) } else emptyList()
    }
    BoxWithConstraints(modifier) {
        val tight = maxHeight < 316.dp
        Column(Modifier.fillMaxWidth().panel(st, RoundedCornerShape(PIECE_R))) {
            CalendarPiece(month = true, Modifier.fillMaxWidth(), if (tight) 34.dp else 38.dp)
            // What's left over: the month takes a row more in some months.
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                val room = ((maxHeight.value - 17) / ROW).toInt()
                val list = events
                if (room >= 1 && list != null) Column(Modifier.padding(bottom = 10.dp)) {
                    PanelLine()
                    Spacer(Modifier.height(6.dp))
                    val row = Modifier.fillMaxWidth().height(ROW.dp)
                    when {
                        !allowed -> Row(row.clickable { ui.askPermissions(arrayOf(Manifest.permission.READ_CALENDAR)) }.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                            Lbl("Show your events", Modifier.weight(1f), size = 15.sp, weight = FontWeight.Medium)
                            Lbl("Allow", size = 14.sp, color = pal.acc, weight = FontWeight.SemiBold)
                        }
                        list.isEmpty() -> Row(row.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) { Lbl("Nothing else this week or next", size = 15.sp, color = pal.sub) }
                        else -> list.take(room).forEachIndexed { i, e ->
                            Row(row.clickable { openEvent(ctx, e.id) }.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                                val label = when (e.day) {
                                    today -> "Today"
                                    today.plusDays(1) -> "Tmrw"
                                    else -> e.day.format(DateTimeFormatter.ofPattern("EEE d"))
                                }
                                // Said once for a day's events.
                                Lbl(if (i > 0 && list[i - 1].day == e.day) "" else label, Modifier.width(62.dp), size = 14.sp, color = pal.acc, weight = FontWeight.SemiBold)
                                Lbl(e.title, Modifier.weight(1f), size = 15.sp, weight = FontWeight.Medium)
                                Spacer(Modifier.width(8.dp))
                                Lbl(e.time, size = 13.sp, color = pal.sub)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A day's number, today's on a solid disc, with a dot under it when something is on. Tap it for the calendar. */
@Composable
fun BoxScope.Day(date: LocalDate, today: LocalDate, busy: Boolean) {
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

/** The first day of the week [day] is in. */
fun weekOf(day: LocalDate): LocalDate = day.minusDays(((day.dayOfWeek.value - firstDay.value + 7) % 7).toLong())

val firstDay get() = WeekFields.of(Locale.getDefault()).firstDayOfWeek

/** This week in a line, or a whole month with its weeks [row] tall. */
@Composable
fun CalendarPiece(month: Boolean, modifier: Modifier, row: Dp = 38.dp) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val today = rememberNow().toLocalDate()
    val allowed = Glance.has(ctx, Manifest.permission.READ_CALENDAR)
    // Starts over with a new month, since the home screen can stay up for weeks.
    var shown by remember(YearMonth.from(today)) { mutableStateOf(YearMonth.from(today)) }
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
                Lbl(firstDay.plus(i.toLong()).getDisplayName(TextStyle.NARROW, LocalConfiguration.current.locales[0]), Modifier.weight(1f), size = 12.sp, color = pal.sub, weight = FontWeight.SemiBold, align = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        repeat(weeks) { w ->
            Row(Modifier.fillMaxWidth().height(if (month) row else 44.dp)) {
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
fun NextPieces(ui: Ui, half: Boolean, modifier: Modifier) {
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

const val DAYS_AHEAD = 14L

/** What's coming up in the next two weeks, or null while it's being read. */
@Composable
private fun rememberUpcoming(n: Int): List<CalEvent>? {
    val ctx = LocalContext.current
    val now = rememberNow()
    val allowed = Glance.has(ctx, Manifest.permission.READ_CALENDAR)
    val list by produceState<List<CalEvent>?>(null, allowed, Glance.stamp, now.minute) {
        value = if (allowed) withContext(Dispatchers.IO) { CalData.upcoming(ctx, now.toLocalDate().plusDays(DAYS_AHEAD), n) } else emptyList()
    }
    return list
}

/** The next thing in your calendar in two lines, with how long until then: the closed clock drawer's right side. */
@Composable
fun NextLines(ui: Ui, enabled: Boolean) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    val today = now.toLocalDate()
    val allowed = Glance.has(ctx, Manifest.permission.READ_CALENDAR)
    val list = rememberUpcoming(8)
    val next = list?.let { l -> l.firstOrNull { !it.allDay && it.day <= today.plusDays(1) } ?: l.firstOrNull() }
    val day = when (next?.day) { null, today -> ""; today.plusDays(1) -> "Tomorrow"; else -> next.day.format(DateTimeFormatter.ofPattern("EEE d MMM")) }
    val title = when { list == null -> ""; !allowed -> "Show your events"; next == null -> "Nothing coming up"; else -> next.title }
    val sub = when {
        list == null -> ""
        !allowed -> "Tap to allow the calendar"
        next == null -> "In the next two weeks"
        next.allDay -> if (day.isEmpty()) "Today, all day" else "$day, all day"
        else -> if (day.isEmpty()) next.time else "$day, ${next.time}"
    }
    Row(
        Modifier.fillMaxWidth().clickable(null, null, enabled = enabled) {
            if (!allowed) ui.askPermissions(arrayOf(Manifest.permission.READ_CALENDAR)) else if (next != null) openEvent(ctx, next.id) else newEvent(ctx)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Lbl(title, size = 17.sp, weight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Lbl(sub, size = 13.sp, color = pal.sub)
        }
        // Only when it's close: further off, the day says enough and the title needs the room.
        if (next != null && !next.allDay && next.day == today) { Spacer(Modifier.width(10.dp)); UntilChip(until(now, at(next.begin))) }
    }
}

@Composable
fun UntilChip(text: String) {
    Box(Modifier.height(28.dp).flat(CircleShape, Tone.Lit).padding(horizontal = 11.dp), contentAlignment = Alignment.Center) { Lbl(text, size = 12.5.sp, weight = FontWeight.SemiBold) }
}

/** The next days that have something on, one under the other, with the next alarm at the foot. */
@Composable
fun DayList(ui: Ui, modifier: Modifier) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val now = rememberNow()
    val today = now.toLocalDate()
    val allowed = Glance.has(ctx, Manifest.permission.READ_CALENDAR)
    val list = rememberUpcoming(12)
    // As many as fit beside a five-week month.
    var room = 200
    val days = list.orEmpty().groupBy { it.day }.mapNotNull { (d, all) ->
        room -= 32
        val fit = all.takeWhile { room -= 44; room >= 0 }
        if (fit.isEmpty()) null else d to fit
    }
    Column(modifier) {
        when {
            !allowed -> Column(Modifier.clickable(null, null) { ui.askPermissions(arrayOf(Manifest.permission.READ_CALENDAR)) }) {
                Lbl("Show your events", size = 16.sp, weight = FontWeight.SemiBold)
                Lbl("Tap to allow the calendar", size = 13.sp, color = pal.sub)
            }
            list != null && days.isEmpty() -> Lbl("Nothing in the next two weeks", size = 14.sp, color = pal.sub)
            else -> days.forEachIndexed { i, (d, events) ->
                if (i > 0) Spacer(Modifier.height(12.dp))
                val name = when (d) { today -> "Today"; today.plusDays(1) -> "Tomorrow"; else -> d.format(DateTimeFormatter.ofPattern(if (d < today.plusDays(7)) "EEEE" else "EEEE d MMM")) }
                Lbl(name, Modifier.height(20.dp), size = 13.5.sp, color = if (d == today) pal.acc else pal.sub, weight = FontWeight.SemiBold)
                events.forEach { e ->
                    Row(Modifier.fillMaxWidth().height(44.dp).clickable(null, null) { openEvent(ctx, e.id) }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Lbl(e.title, size = 16.sp, weight = FontWeight.SemiBold)
                            Lbl(e.time, size = 13.sp, color = pal.sub)
                        }
                        if (d == today && !e.allDay) { Spacer(Modifier.width(10.dp)); UntilChip(until(now, at(e.begin))) }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        nextAlarm()?.let {
            Box(Modifier.fillMaxWidth().height(1.dp).background(pal.fg.copy(alpha = 0.14f)))
            Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
                Lbl("Alarm", Modifier.weight(1f), size = 14.sp, weight = FontWeight.Medium)
                AlarmLine(it, Modifier)
            }
        }
    }
}
