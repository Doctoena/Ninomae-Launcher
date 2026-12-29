package dev.ninomae.home

import androidx.compose.ui.node.invalidateDraw
import androidx.compose.foundation.layout.offset

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* The frosted-glass look shared by the app drawer and settings. */

/** A faint wash of the text colour, for controls sitting on a piece. */
@Composable
fun glass(a: Float): Color = LocalPal.current.fg.copy(alpha = a)

/**
 * The frosted wallpaper filling the screen, then a wash of the theme. [progress] is read only while
 * drawing, so fading it in and out doesn't recompose anything.
 */
@Composable
fun GlassBackdrop(st: HomeState, wash: Float = 0.72f, progress: () -> Float) {
    val pal = LocalPal.current
    val frosted = st.glass
    if (frosted != null) {
        Image(
            frosted, null,
            Modifier.fillMaxSize().graphicsLayer {
                // The glass eases in from a touch closer, like it's settling.
                val e = progress().coerceIn(0f, 1f)
                alpha = e
                val k = 1.05f - 0.05f * e
                scaleX = k; scaleY = k
            },
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
        )
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
            .background(pal.l0.copy(alpha = if (frosted != null) (wash * st.glassTint).coerceIn(0f, 0.95f) else 0.84f)),
    )
}

@Composable
fun GlassButton(glyph: String, size: Dp = 38.dp, onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(
        Modifier.size(size).flat(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Glyph(glyph, size = size * 0.5f, color = if (size > 40.dp) pal.fg else pal.sub) }
}

/** An app's icon on glass: themed (and coloured) icons get a frosted tile (no sheen line: the user didn't like it), others draw as they are. */
@Composable
fun GlassIcon(app: AppEntry, size: Dp) {
    val pal = LocalPal.current
    if (LocalIconStyle.current >= 1 && app.mono != null) {
        val shape = iconShape(size)
        val c = themedColour(app)
        // Coloured icons get a faint wash of their own colour on the glass too.
        val wash = if (c != pal.acc) c.copy(alpha = 0.14f) else Color.Transparent
        Box(
            Modifier.size(size).clip(shape).background(Color.White.copy(alpha = if (pal.dark) 0.12f else 0.48f)).background(wash).border(1.dp, Color.White.copy(alpha = 0.20f), shape),
            contentAlignment = Alignment.Center,
        ) { Image(app.mono, app.label, Modifier.size(size * 0.86f), colorFilter = ColorFilter.tint(c)) }
    } else AppIcon(app, size)
}

/** The dock in miniature: up to [count] pinned apps [cell] wide, a line, then search. */
@Composable
fun MiniDock(st: HomeState, cell: Dp, count: Int, modifier: Modifier) {
    val pal = LocalPal.current
    Row(
        modifier.padding(bottom = cell * 0.24f).frosted(st, CircleShape, wash = 0.78f, edge = 0.09f).padding(horizontal = cell * 0.14f).height(cell * 1.1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        st.pinned.mapNotNull { st.app(it) }.take(count).forEach { app ->
            Box(Modifier.size(cell), contentAlignment = Alignment.Center) { PieceIcon(app, cell * 0.64f) }
        }
        Box(Modifier.size(1.dp, cell * 0.44f).background(pal.fg.copy(alpha = 0.16f)))
        Box(Modifier.size(cell), contentAlignment = Alignment.Center) { AppsSearchIcon(cell * 0.52f, pal.acc) }
    }
}

/** A small dot that says "look here". */
@Composable
fun Dot(modifier: Modifier = Modifier, size: Dp = 9.dp) {
    Box(modifier.size(size).clip(CircleShape).background(LocalPal.current.acc))
}


/**
 * A piece of frosted glass on the home screen: the frosted copy of the wallpaper drawn inside [shape],
 * lined up with where the wallpaper really is behind it, then a wash and a faint edge. Without a
 * frosted copy (wallpaper not picked in Ninomae) it's a plain dark piece.
 */
@Composable
fun Modifier.frosted(st: HomeState, shape: androidx.compose.ui.graphics.Shape, wash: Float = 0.30f, edge: Float = 0.22f): Modifier {
    return this.clip(shape).frost(st, wash).border(1.dp, Color.White.copy(alpha = edge), shape)
}

/** The glass itself, filling whatever it's on: the frosted wallpaper and a wash of the theme. */
@Composable
fun Modifier.frost(st: HomeState, wash: Float): Modifier {
    val pal = LocalPal.current
    val pic = st.glass
    // How dark the glass is can be set in Look (glassTint, 1 = as designed).
    val tint = if (pic != null) pal.l0.copy(alpha = (wash * st.glassTint).coerceIn(0f, 0.95f)) else pal.l1.copy(alpha = maxOf(0.88f, wash))
    return this.then(FrostElement(pic, tint, androidx.compose.ui.platform.LocalView.current))
}

/** Draws the frosted wallpaper copy at the screen position of the piece, then the wash. A node, so it costs no composition. */
private data class FrostElement(val pic: androidx.compose.ui.graphics.ImageBitmap?, val tint: Color, val view: android.view.View) :
    androidx.compose.ui.node.ModifierNodeElement<FrostNode>() {
    override fun create() = FrostNode(pic, tint, view)
    override fun update(node: FrostNode) {
        node.pic = pic; node.tint = tint; node.view = view
        node.invalidateDraw()
    }
}

private class FrostNode(var pic: androidx.compose.ui.graphics.ImageBitmap?, var tint: Color, var view: android.view.View) :
    Modifier.Node(), androidx.compose.ui.node.DrawModifierNode, androidx.compose.ui.node.GlobalPositionAwareModifierNode {
    private var origin = Offset.Zero

    override fun onGloballyPositioned(coordinates: androidx.compose.ui.layout.LayoutCoordinates) {
        val o = coordinates.positionInRoot()
        if (o != origin) { origin = o; if (pic != null) invalidateDraw() }
    }

    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
        pic?.let { p ->
            val sw = view.width.toFloat()
            val sh = view.height.toFloat()
            val k = maxOf(sw / p.width, sh / p.height)
            val dw = p.width * k
            val dh = p.height * k
            drawImage(
                p,
                dstOffset = androidx.compose.ui.unit.IntOffset(((sw - dw) / 2 - origin.x).toInt(), ((sh - dh) / 2 - origin.y).toInt()),
                dstSize = androidx.compose.ui.unit.IntSize(dw.toInt(), dh.toInt()),
                filterQuality = FilterQuality.High,
            )
        }
        drawRect(tint)
        drawContent()
    }
}

/** The head of a full-screen page: an optional way back, its name, and round buttons at the end. */
@Composable
fun PageHead(title: String, back: (() -> Unit)? = null, buttons: @Composable () -> Unit = {}) {
    Row(Modifier.height(48.dp).padding(start = if (back == null) 6.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) { GlassButton("arrow_back", 44.dp, back); Spacer(Modifier.width(13.dp)) }
        Lbl(title, Modifier.weight(1f), size = 21.sp, weight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { buttons() }
    }
}

/** Unread notifications: a small rose bar just under an icon, the same everywhere (dock, home, folders, drawer). */
@Composable
fun androidx.compose.foundation.layout.BoxScope.NoteBar() {
    Box(
        Modifier.align(Alignment.BottomCenter).offset(y = 7.dp).size(16.dp, 4.dp)
            .clip(RoundedCornerShape(2.dp)).background(LocalPal.current.acc),
    )
}
