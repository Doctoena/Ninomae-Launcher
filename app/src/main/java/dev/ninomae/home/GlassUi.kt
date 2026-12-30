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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
    return this.then(FrostElement(pic, tint, androidx.compose.ui.platform.LocalView.current, LocalWallRect.current))
}

/** Draws the frosted wallpaper copy at the screen position of the piece, then the wash. A node, so it costs no composition. */
private data class FrostElement(val pic: androidx.compose.ui.graphics.ImageBitmap?, val tint: Color, val view: android.view.View, val wall: () -> Rect?) :
    androidx.compose.ui.node.ModifierNodeElement<FrostNode>() {
    override fun create() = FrostNode(pic, tint, view, wall)
    override fun update(node: FrostNode) {
        node.pic = pic; node.tint = tint; node.view = view; node.wall = wall
        node.invalidateDraw()
    }
}

private class FrostNode(var pic: androidx.compose.ui.graphics.ImageBitmap?, var tint: Color, var view: android.view.View, var wall: () -> Rect?) :
    Modifier.Node(), androidx.compose.ui.node.DrawModifierNode, androidx.compose.ui.node.GlobalPositionAwareModifierNode {
    private var origin = Offset.Zero
    /** How big it's drawn on screen: less than 1 on a page that's stepped back. */
    private var scale = 1f

    override fun onGloballyPositioned(coordinates: androidx.compose.ui.layout.LayoutCoordinates) {
        val o = coordinates.positionInRoot()
        val w = coordinates.size.width.toFloat()
        val s = if (w > 0f) ((coordinates.localToRoot(Offset(w, 0f)).x - o.x) / w).takeIf { it > 0.05f } ?: 1f else 1f
        if (o != origin || s != scale) { origin = o; scale = s; if (pic != null) invalidateDraw() }
    }

    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
        pic?.let { p ->
            // Where the wallpaper is on screen, seen from here.
            val on = wall() ?: Rect(0f, 0f, view.width.toFloat(), view.height.toFloat())
            val k = maxOf(on.width / p.width, on.height / p.height)
            val dw = p.width * k
            val dh = p.height * k
            drawImage(
                p,
                dstOffset = androidx.compose.ui.unit.IntOffset(((on.center.x - dw / 2 - origin.x) / scale).toInt(), ((on.center.y - dh / 2 - origin.y) / scale).toInt()),
                dstSize = androidx.compose.ui.unit.IntSize((dw / scale).toInt(), (dh / scale).toInt()),
                filterQuality = FilterQuality.High,
            )
        }
        drawRect(tint)
        drawContent()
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
