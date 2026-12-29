package dev.ninomae.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/*
 * The desktop shell's language: dark glass drawers that grow out of the screen's edges, holding flat
 * pieces joined with small gaps. A piece is plain, lit (the one that matters now) or solid (the one that's on).
 */

val GAP = 3.dp
val OUTER = 20.dp
val INNER = 6.dp
/** How round a drawer's free corners are, and the curve where it meets its edge. */
val DRAWER_R = 28.dp
val FLARE = 22.dp

enum class Tone { Plain, Lit, Solid }

/** Corners of a piece in a row: round at the row's ends, small where it meets a neighbour. */
fun rowEnds(first: Boolean, last: Boolean, big: Dp = OUTER): RoundedCornerShape {
    val l = if (first) big else INNER
    val r = if (last) big else INNER
    return corners(l, r, r, l)
}

/** The same for a piece in a stack. */
fun stackEnds(first: Boolean, last: Boolean, big: Dp = OUTER): RoundedCornerShape {
    val t = if (first) big else INNER
    val b = if (last) big else INNER
    return corners(t, t, b, b)
}

/**
 * Corners of piece [i] of [count] in a joined grid, [cols] across: round only at the block's own corners.
 * [filled] when a short last row stretches to the full width.
 */
fun gridEnds(i: Int, count: Int, cols: Int, first: Boolean = true, filled: Boolean = false): RoundedCornerShape {
    val top = first && i < cols
    val foot = if (filled) i / cols == (count - 1) / cols else i + cols >= count
    val left = i % cols == 0
    val right = i % cols == cols - 1 || i == count - 1
    fun c(on: Boolean) = if (on) OUTER else INNER
    return corners(c(top && left), c(top && right), c(foot && right), c(foot && left))
}

/** What takes something away. */
val DangerRed = Color(0xFFE8A39B)

/** A panel floating on the home screen (a menu, a folder, a widget): the drawers' dark glass, round all over. */
@Composable
fun Modifier.panel(st: HomeState, shape: Shape = RoundedCornerShape(DRAWER_R)): Modifier = frosted(st, shape, wash = 0.78f, edge = 0.09f)

/** Keeps taps on a panel's bare parts from reaching the dim behind it, which would close it. */
fun Modifier.holdTaps(): Modifier = pointerInput(Unit) { detectTapGestures { } }

@Composable
fun Modifier.flat(shape: Shape, tone: Tone = Tone.Plain): Modifier {
    val pal = LocalPal.current
    val fill = when (tone) {
        Tone.Plain -> pal.fg.copy(alpha = 0.075f)
        Tone.Lit -> pal.acc.copy(alpha = 0.22f)
        Tone.Solid -> pal.acc
    }
    val rim = when (tone) {
        Tone.Plain -> pal.fg.copy(alpha = 0.07f)
        Tone.Lit -> pal.acc.copy(alpha = 0.32f)
        Tone.Solid -> Color.Transparent
    }
    return clip(shape).background(fill).then(if (tone == Tone.Solid) Modifier else Modifier.border(1.dp, rim, shape))
}

/** A piece holding one icon. */
@Composable
fun IconPiece(glyph: String, shape: Shape, modifier: Modifier, tone: Tone = Tone.Plain, size: Dp = 20.dp, color: Color? = null, fill: Boolean = tone == Tone.Solid, onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(modifier.flat(shape, tone).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Glyph(glyph, size = size, color = color ?: if (tone == Tone.Solid) pal.ink else pal.fg, fill = fill)
    }
}

/** A round icon: solid when what it stands for is on. */
@Composable
fun Disc(glyph: String, on: Boolean, size: Dp = 36.dp) {
    val pal = LocalPal.current
    Box(Modifier.size(size).clip(CircleShape).background(if (on) pal.acc else pal.fg.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
        Glyph(glyph, size = size * 0.54f, color = if (on) pal.ink else pal.fg, fill = true)
    }
}

/** The floating bar at the bottom: the dock, and edit mode's tools in its place. */
@Composable
fun Modifier.dockBar(st: HomeState, wash: Float = 0.78f): Modifier =
    navigationBarsPadding().padding(bottom = 4.dp).frosted(st, CircleShape, wash, edge = 0.09f).padding(horizontal = 9.dp).height(DOCK_H - 4.dp)

/** The fine line before the bar's last button. */
@Composable
fun BarLine(height: Dp = 28.dp) {
    Box(Modifier.padding(horizontal = 4.dp).size(1.dp, height).background(LocalPal.current.fg.copy(alpha = 0.16f)))
}

/** The dock's last button: three apps and a magnifier, solid like the logos beside it. */
@Composable
fun AppsSearchIcon(size: Dp, color: Color) {
    Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        val app = Size(8.4f * u, 8.4f * u)
        for ((x, y) in listOf(2f to 2f, 13.2f to 2f, 2f to 13.2f))
            drawRoundRect(color, Offset(x * u, y * u), app, CornerRadius(2.8f * u))
        drawCircle(color, 3.3f * u, Offset(16.9f * u, 16.9f * u), style = Stroke(2.4f * u))
        drawLine(color, Offset(19.6f * u, 19.6f * u), Offset(21.9f * u, 21.9f * u), 2.7f * u, StrokeCap.Round)
    }
}

/** An app's icon on a piece: themed and coloured icons without a tile of their own, since the piece is one. */
@Composable
fun PieceIcon(app: AppEntry, size: Dp) {
    if (LocalIconStyle.current >= 1 && app.mono != null)
        Image(app.mono, app.label, Modifier.requiredSize(size * 1.16f), colorFilter = ColorFilter.tint(themedColour(app)))
    else AppIcon(app, size)
}

/**
 * An app's logo in a list, with nothing behind it. Logos fill their icons by very different amounts, so each is
 * drawn from its own outline to cover about the same area as the others.
 */
@Composable
fun Logo(app: AppEntry, size: Dp) {
    val mono = app.mono
    val ink = if (LocalIconStyle.current >= 1 && mono != null) remember(mono) { LogoInk.of(app.key, mono) } else null
    if (mono == null || ink == null) return PieceIcon(app, size)
    Mark(mono, app.key, size, themedColour(app))
}

/** A one-colour picture drawn from its own outline, so its size doesn't depend on the empty room round it. [key] names it in the cache. */
@Composable
fun Mark(mono: ImageBitmap, key: String, size: Dp, color: Color) {
    val ink = remember(mono) { LogoInk.of(key, mono) } ?: return
    val tint = ColorFilter.tint(color)
    Canvas(Modifier.size(size)) {
        val side = this.size.width
        val w = ink.width.toFloat()
        val h = ink.height.toFloat()
        val k = minOf(side / maxOf(w, h), kotlin.math.sqrt(0.78f * side * side / (w * h)))
        val to = IntSize((w * k).roundToInt(), (h * k).roundToInt())
        drawImage(
            mono, ink.topLeft, ink.size, IntOffset(((side - to.width) / 2).roundToInt(), ((side - to.height) / 2).roundToInt()), to,
            colorFilter = tint, filterQuality = FilterQuality.Medium,
        )
    }
}

/** Where the drawn part of each logo sits in its picture. */
private object LogoInk {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<ImageBitmap, IntRect?>>()

    fun of(key: String, img: ImageBitmap): IntRect? =
        (cache[key]?.takeIf { it.first === img } ?: (img to measure(img)).also { cache[key] = it }).second

    private fun measure(img: ImageBitmap): IntRect? = runCatching {
        val n = 64
        val px = IntArray(n * n)
        android.graphics.Bitmap.createScaledBitmap(img.asAndroidBitmap(), n, n, true).getPixels(px, 0, n, 0, 0, n, n)
        var l = n; var t = n; var r = -1; var b = -1
        for (i in px.indices) if ((px[i] ushr 24) > 40) {
            val x = i % n; val y = i / n
            if (x < l) l = x
            if (x > r) r = x
            if (y < t) t = y
            if (y > b) b = y
        }
        if (r < 0) return@runCatching null
        IntRect(l * img.width / n, t * img.height / n, (r + 1) * img.width / n, (b + 1) * img.height / n)
    }.getOrNull()
}

/**
 * The outline of a drawer hanging from the top edge: square where it meets the edge, curving out into it
 * by [fs] on the left and [fe] on the right, round by [r] at its free corners.
 */
private fun drawerPath(w: Float, h: Float, r0: Float, fs: Float, fe: Float): Path = Path().apply {
    val r = r0.coerceIn(0f, h / 2)
    val left = fs
    val right = w - fe
    moveTo(w, 0f)
    if (fe > 0f) arcTo(Rect(right, 0f, right + 2 * fe, 2 * fe), 270f, -90f, false)
    lineTo(right, h - r)
    if (r > 0f) arcTo(Rect(right - 2 * r, h - 2 * r, right, h), 0f, 90f, false)
    lineTo(left + r, h)
    if (r > 0f) arcTo(Rect(left, h - 2 * r, left + 2 * r, h), 90f, 90f, false)
    lineTo(left, fs)
    if (fs > 0f) arcTo(Rect(left - 2 * fs, 0f, left, 2 * fs), 0f, -90f, false)
}

/** A drawer from the bottom is the same outline, upside down. */
private fun edgePath(size: Size, fromTop: Boolean, r: Float, fs: Float, fe: Float): Path = drawerPath(size.width, size.height, r, fs, fe).apply {
    if (!fromTop) transform(Matrix().apply { translate(0f, size.height); scale(1f, -1f) })
}

/** Dark glass growing out of the screen's left or right edge. The curves into the edge ([FLARE]) are part of the height. */
@Composable
fun Modifier.sideGlass(st: HomeState, right: Boolean, wash: Float = 0.80f): Modifier {
    val line = LocalPal.current.fg.copy(alpha = 0.09f)
    return this
        .drawWithContent {
            // The top drawer's outline, turned on its side.
            val path = drawerPath(size.height, size.width, DRAWER_R.toPx(), FLARE.toPx(), FLARE.toPx())
            path.asAndroidPath().transform(android.graphics.Matrix().apply {
                setValues(if (right) floatArrayOf(0f, -1f, size.width, 1f, 0f, 0f, 0f, 0f, 1f) else floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
            })
            clipPath(path) { this@drawWithContent.drawContent() }
            drawPath(path, line, style = Stroke(1.dp.toPx()))
        }
        .frost(st, wash)
}

/**
 * Dark glass growing out of the screen's top edge (or its bottom one). [r] is read while drawing, so the
 * corners can follow a drawer opening. The curves into the edge ([flareStart], [flareEnd]) are part of the width.
 */
@Composable
fun Modifier.edgeGlass(
    st: HomeState, fromTop: Boolean, flareStart: Dp = 0.dp, flareEnd: Dp = 0.dp, wash: Float = 0.80f, rim: Boolean = true,
    r: () -> Dp = { DRAWER_R },
): Modifier {
    val line = LocalPal.current.fg.copy(alpha = 0.09f)
    return this
        .drawWithContent {
            val path = edgePath(size, fromTop, r().toPx(), flareStart.toPx(), flareEnd.toPx())
            clipPath(path) { this@drawWithContent.drawContent() }
            if (rim) drawPath(path, line, style = Stroke(1.dp.toPx()))
        }
        .frost(st, wash)
}
