package dev.ninomae.home

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.composed
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Glyph(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = LocalPal.current.fg,
    fill: Boolean = false,
) {
    val sp = with(LocalDensity.current) { size.toSp() }
    BasicText(
        name,
        modifier,
        style = TextStyle(
            color = color,
            fontSize = sp,
            lineHeight = sp,
            fontFamily = if (fill) SymFill else Sym,
            textAlign = TextAlign.Center,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
        ),
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
fun Lbl(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 14.sp,
    color: Color = LocalPal.current.fg,
    weight: FontWeight = FontWeight.Normal,
    family: FontFamily = Sans,
    maxLines: Int = 1,
    align: TextAlign = TextAlign.Start,
) {
    BasicText(
        text,
        modifier,
        style = TextStyle(color = color, fontSize = size, fontWeight = weight, fontFamily = family, textAlign = align),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.press(onLong: (() -> Unit)? = null, onTap: () -> Unit): Modifier =
    combinedClickable(onClick = onTap, onLongClick = onLong)

/** The icon style, read wherever icons are drawn: 0 the apps' own, 1 themed in the accent, 2 themed in each app's colour. */
val LocalIconStyle = androidx.compose.runtime.staticCompositionLocalOf { 0 }

/**
 * The colour a themed icon is drawn in: the accent, or (coloured style) the app's own colour, a light pastel
 * on a dark theme and a deeper shade on a light one so it still stands out from the glass.
 */
@Composable
fun themedColour(app: AppEntry): Color {
    val pal = LocalPal.current
    if (LocalIconStyle.current != 2) return pal.acc
    val hs = AppHue.of(app) ?: return pal.acc
    return Color.hsl(hs.first, hs.second, if (pal.fg.luminance() < 0.5f) 0.40f else 0.78f)
}

/**
 * Each app's own colour as hue and saturation: the hue of the icon's most vivid pixels (so Firefox reads
 * orange, not the brown its colours average to). Grey and white icons have none.
 */
object AppHue {
    // Per app, with the icon it came from: a reloaded icon (new pack or style) is worked out again, and old ones aren't kept.
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<ImageBitmap, Pair<Float, Float>?>>()

    fun of(app: AppEntry): Pair<Float, Float>? =
        (cache[app.key]?.takeIf { it.first === app.icon } ?: (app.icon to compute(app.icon)).also { cache[app.key] = it }).second

    private fun compute(img: ImageBitmap): Pair<Float, Float>? = runCatching {
        val bmp = android.graphics.Bitmap.createScaledBitmap(img.asAndroidBitmap(), 24, 24, true)
        val hsv = FloatArray(3)
        var x = 0.0; var y = 0.0; var w = 0.0; var sat = 0.0
        for (py in 0 until 24) for (px in 0 until 24) {
            val p = bmp.getPixel(px, py)
            if ((p ushr 24) < 200) continue
            android.graphics.Color.colorToHSV(p, hsv)
            val wt = (hsv[1] * hsv[2]).toDouble().let { it * it }
            if (wt < 0.04) continue
            val a = Math.toRadians(hsv[0].toDouble())
            x += kotlin.math.cos(a) * wt; y += kotlin.math.sin(a) * wt; w += wt; sat += hsv[1] * wt
        }
        if (w < 0.5) return@runCatching null
        val hue = ((Math.toDegrees(kotlin.math.atan2(y, x)) + 360.0) % 360.0).toFloat()
        hue to (0.35f + 0.5f * (sat / w).toFloat()).coerceAtMost(0.85f)
    }.getOrNull()
}

@Composable
fun AppIcon(app: AppEntry?, size: Dp, modifier: Modifier = Modifier) {
    val pal = LocalPal.current
    when {
        app == null -> Box(modifier.size(size).clip(iconShape(size)).background(pal.l5))
        LocalIconStyle.current >= 1 && app.mono != null -> {
            val c = themedColour(app)
            Box(
                modifier.size(size).clip(iconShape(size)).background(mix(pal.l4, c, 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Image(app.mono, app.label, Modifier.size(size * 0.86f), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(c))
            }
        }
        // The squircle leaves apps' own icons as they draw them; other shapes trim them to it.
        LocalIconShape.current == 0 -> Image(app.icon, app.label, modifier.size(size))
        else -> Image(app.icon, app.label, modifier.size(size).clip(iconShape(size)))
    }
}

@Composable
fun PairIcon(a: AppEntry?, b: AppEntry?, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(iconShape(size)).background(LocalPal.current.l5)) {
        AppIcon(a, size * 0.52f, Modifier.offset(size * 0.1f, size * 0.1f))
        AppIcon(b, size * 0.52f, Modifier.offset(size * 0.38f, size * 0.38f))
    }
}

@Composable
fun Cover(art: ImageBitmap?, size: Dp, modifier: Modifier = Modifier) {
    val pal = LocalPal.current
    val shape = RoundedCornerShape(size * 0.22f)
    if (art != null) {
        Image(art, null, modifier.size(size).clip(shape), contentScale = ContentScale.Crop)
    } else {
        Box(modifier.size(size).clip(shape).background(pal.l5), contentAlignment = Alignment.Center) {
            Glyph("music_note", size = size * 0.5f, color = pal.sub)
        }
    }
}

@Composable
fun IconButton(name: String, size: Dp = 32.dp, color: Color = LocalPal.current.sub, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(Rad.segment)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(name, size = size * 0.62f, color = color)
    }
}

/** An on/off switch. */
@Composable
fun Toggle(on: Boolean, onClick: () -> Unit) {
    val pal = LocalPal.current
    val x by androidx.compose.animation.core.animateDpAsState(if (on) 22.dp else 4.dp, label = "switch")
    Box(Modifier.size(46.dp, 28.dp).clip(CircleShape).background(if (on) pal.acc else pal.fg.copy(alpha = 0.13f)).clickable(onClick = onClick)) {
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(x.roundToPx(), 4.dp.roundToPx()) }.size(20.dp).clip(CircleShape).background(if (on) pal.ink else pal.sub))
    }
}

/** A tick: solid when [on], an empty disc when not. */
@Composable
fun Tick(on: Boolean) {
    val pal = LocalPal.current
    Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) pal.acc else pal.fg.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        if (on) Glyph("check", size = 15.dp, color = pal.ink)
    }
}

/** A line to type in, with [hint] while it's empty. */
@Composable
fun TextLine(text: String, hint: String, modifier: Modifier, size: TextUnit = 15.sp, onChange: (String) -> Unit) {
    val pal = LocalPal.current
    androidx.compose.foundation.text.BasicTextField(
        text, onChange, modifier, singleLine = true,
        textStyle = TextStyle(color = pal.fg, fontSize = size, fontFamily = Sans),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(pal.acc),
        decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (text.isEmpty()) Lbl(hint, size = size, color = pal.sub); inner() } },
    )
}

/** A piece with a symbol and a word side by side, filling the width it's given. */
@Composable
fun ActPiece(glyph: String, word: String, shape: Shape, modifier: Modifier, tone: Tone = Tone.Plain, danger: Boolean = false, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(modifier.flat(shape, tone).clickable(onClick = onClick).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(glyph, size = 19.dp, color = if (danger) DangerRed else if (tone == Tone.Solid) pal.ink else pal.acc)
        Spacer(Modifier.width(11.dp))
        Lbl(word, size = 13.5.sp, color = if (danger) DangerRed else if (tone == Tone.Solid) pal.ink else pal.fg, weight = FontWeight.Medium)
    }
}

/** Where [m] is in its song, updated once a second while it plays. */
@Composable
fun rememberPosition(m: MediaNow): androidx.compose.runtime.State<Long> =
    androidx.compose.runtime.produceState(m.positionNow(), m) {
        while (true) {
            value = m.positionNow()
            if (!m.playing) break
            kotlinx.coroutines.delay(1000)
        }
    }

/** Press or drag across it to set a value from 0 (left) to 1 (right). */
fun Modifier.slideToSet(onChange: (Float) -> Unit): Modifier = composed {
    val change by rememberUpdatedState(onChange)
    slideToSetRaw { change(it) }
}

private fun Modifier.slideToSetRaw(onChange: (Float) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent()
            val c = e.changes.firstOrNull() ?: continue
            if (c.pressed) {
                onChange((c.position.x / size.width).coerceIn(0f, 1f))
                c.consume()
            }
        }
    }
}
