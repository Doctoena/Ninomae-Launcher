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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/*
 * The launcher's look: dark glass floating on the wallpaper, with bare logos and plain lines on it and bars shaped
 * like the dock. What's marked on it is plain, lit (the one that matters now) or solid (the one that's on).
 */

val GAP = 3.dp
val OUTER = 20.dp
val INNER = 6.dp
/** How round a drawer's free corners are. */
val DRAWER_R = 28.dp

enum class Tone { Plain, Lit, Solid }

/** Corners of a piece in a stack: round at its ends, small where it meets a neighbour. */
fun stackEnds(first: Boolean, last: Boolean, big: Dp = OUTER): RoundedCornerShape {
    val t = if (first) big else INNER
    val b = if (last) big else INNER
    return corners(t, t, b, b)
}

/** What takes something away. */
val DangerRed = Color(0xFFE8A39B)

/** A panel floating on the home screen (a menu, a folder, a widget): the drawers' dark glass, round all over. */
@Composable
fun Modifier.panel(st: HomeState, shape: Shape = RoundedCornerShape(DRAWER_R)): Modifier = frosted(st, shape, wash = 0.78f, edge = 0.09f)

/** A large panel floating where the app drawer does: a tag, a name, a pair. A shade darker, since there's much to read on it. */
@Composable
fun Modifier.float(st: HomeState): Modifier = frosted(st, RoundedCornerShape(38.dp), wash = 0.86f, edge = 0.09f)

/** Such a panel's first line: an app's logo if it's about one, its title, and what's at the end. */
@Composable
fun PanelTitle(title: String, app: AppEntry? = null, end: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (app != null) { Logo(app, 27.dp); Spacer(Modifier.width(17.dp)) }
        Lbl(title, Modifier.weight(1f), size = 18.sp, weight = FontWeight.SemiBold)
        end()
    }
}

/** A word to tap at the end of a panel's title. */
@Composable
fun PanelWord(text: String, color: Color = LocalPal.current.acc, onClick: () -> Unit) {
    Box(Modifier.height(44.dp).clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Lbl(text, size = 15.sp, color = color, weight = FontWeight.SemiBold)
    }
}

@Composable
fun PanelLine() = Box(Modifier.padding(horizontal = 24.dp).fillMaxWidth().height(1.dp).background(LocalPal.current.fg.copy(alpha = 0.12f)))

/**
 * A name to type, in a bar like the dock, with a solid button at the end that's faint until [ready] (none without a [glyph]). Done on the keyboard presses it.
 * [focus] opens the keyboard on it straight away.
 */
@Composable
fun NameField(
    st: HomeState, value: TextFieldValue, hint: String, max: Int, glyph: String?, ready: Boolean, modifier: Modifier = Modifier, focus: Boolean = false,
    lead: @Composable () -> Unit, onDone: () -> Unit, onChange: (TextFieldValue) -> Unit,
) {
    val pal = LocalPal.current
    val asker = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    if (focus) LaunchedEffect(Unit) { runCatching { asker.requestFocus() }; keyboard?.show() }
    Row(
        modifier.padding(horizontal = 12.dp).fillMaxWidth().height(56.dp).frosted(st, CircleShape, wash = 0.78f, edge = 0.09f).padding(start = 18.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(27.dp), contentAlignment = Alignment.Center) { lead() }
        Spacer(Modifier.width(15.dp))
        BasicTextField(
            value, { onChange(if (it.text.length > max) it.copy(text = it.text.take(max)) else it) },
            Modifier.weight(1f).focusRequester(asker), singleLine = true,
            textStyle = TextStyle(color = pal.fg, fontSize = 16.5.sp, fontFamily = Sans, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(pal.acc),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (ready) onDone() }),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.text.isEmpty()) Lbl(hint, size = 16.sp, color = pal.sub); inner() } },
        )
        Spacer(Modifier.width(8.dp))
        if (glyph != null) Box(Modifier.size(46.dp).pressScale().clip(CircleShape).background(if (ready) pal.acc else pal.fg.copy(alpha = 0.09f)).clickable(enabled = ready, onClick = onDone), contentAlignment = Alignment.Center) {
            Glyph(glyph, size = 23.dp, color = if (ready) pal.ink else pal.sub)
        }
    }
}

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

/** Dark glass hanging from the screen's top edge. [r] is read while drawing, so its lower corners can follow a drawer opening. */
@Composable
fun Modifier.edgeGlass(st: HomeState, wash: Float = 0.80f, rim: Boolean = true, r: () -> Dp = { DRAWER_R }): Modifier {
    val line = LocalPal.current.fg.copy(alpha = 0.09f)
    return this
        .drawWithContent {
            val c = CornerRadius(r().toPx().coerceIn(0f, size.height / 2))
            val path = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), bottomLeft = c, bottomRight = c)) }
            clipPath(path) { this@drawWithContent.drawContent() }
            if (rim) drawPath(path, line, style = Stroke(1.dp.toPx()))
        }
        .frost(st, wash)
}
