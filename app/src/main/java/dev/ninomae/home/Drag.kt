package dev.ninomae.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.roundToInt

/** What's being held: an app (from the drawer, dock or a folder) or something on the home screen. */
data class DragSrc(
    val appKey: String? = null,
    val item: HomeItem? = null,
    val fromDock: Boolean = false,
    val folderId: String? = null,
    /** Not on the home screen yet: dragged up from the things to add. */
    val fresh: Boolean = false,
)

/** It can be taken off where it's from, by letting go above the grid. */
val DragSrc.removable: Boolean get() = item != null || folderId != null || fromDock

/** How much of the clock drawer's content shows (0..1): it steps aside while the target to take something off is over it. */
@Composable
fun clockShown(ui: Ui): State<Float> = animateFloatAsState(if (!ui.editing && ui.drag?.src?.removable == true) 0f else 1f, tween(180), label = "clock")

data class Hold(val src: DragSrc, val start: Offset)

/** Tap, or hold (with a buzz) reporting where in root coordinates the finger is. */
fun Modifier.holdable(onTap: () -> Unit, onHold: (Offset) -> Unit): Modifier = composed {
    val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val haptic = LocalHapticFeedback.current
    this
        .onGloballyPositioned { spot[0] = it }
        .pointerInput(Unit) {
            detectTapGestures(
                onTap = { tap() },
                onLongPress = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    // Through its coordinates, since the page may be drawn smaller.
                    spot[0]?.takeIf { c -> c.isAttached }?.let { c -> hold(c.localToRoot(it)) }
                },
            )
        }
}

/**
 * Watches every touch from the root. Once something is held, moving the finger turns the hold
 * into a drag (closing any menu), and lifting it drops wherever it is.
 */
fun Modifier.dragTracker(st: HomeState, ui: Ui): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val h = ui.hold ?: continue
            val c = ev.changes.firstOrNull() ?: continue
            if (c.pressed) {
                if (ui.drag == null && !st.locked && (c.position - h.start).getDistance() > viewConfiguration.touchSlop * 0.5f) {
                    ui.beginDrag(c.position)
                }
                if (ui.drag != null) {
                    ui.dragPos = c.position
                    ev.changes.forEach { it.consume() }
                }
            } else {
                if (ui.drag != null) {
                    ev.changes.forEach { it.consume() }
                    performDrop(st, ui)
                }
                ui.hold = null
                ui.drag = null
                ui.sides = false
            }
        }
    }
}

/** Where the dragged thing would land on the grid: (x, y) of its top-left cell, or null if off the grid. */
fun dropCell(ui: Ui, w: Int, h: Int): Pair<Int, Int>? {
    val p = ui.dragPos
    val r = ui.gridRect
    if (!r.contains(p) || ui.cellW <= 0f) return null
    val col = ((p.x - r.left) / ui.cellW).toInt()
    val row = ((p.y - r.top) / ui.cellH).toInt()
    val x = (col - (w - 1) / 2).coerceIn(0, (gridCols(ui.screen) - w).coerceAtLeast(0))
    val y = (row - (h - 1) / 2).coerceIn(0, (gridRows(ui.screen) - h).coerceAtLeast(0))
    return x to y
}

fun cellUnderFinger(ui: Ui): Pair<Int, Int>? {
    val p = ui.dragPos
    val r = ui.gridRect
    if (!r.contains(p) || ui.cellW <= 0f) return null
    return ((p.x - r.left) / ui.cellW).toInt() to ((p.y - r.top) / ui.cellH).toInt()
}

/** Letting go here takes it off: above the grid, or in edit mode anywhere under the page. */
fun overRemoveZone(ui: Ui): Boolean = if (ui.editing) ui.dragPos.y > ui.cardBottom else ui.dragPos.y < ui.gridRect.top + ui.heldPx && ui.gridRect != androidx.compose.ui.geometry.Rect.Zero

private fun performDrop(st: HomeState, ui: Ui) {
    val src = ui.drag?.src ?: return
    val p = ui.dragPos
    val screen = ui.screen
    val page = ui.page
    // Dropped while the widgets page is showing: nothing to drop onto there.
    if (page < 0 && !ui.overSide && !overRemoveZone(ui) && !ui.dockRect.contains(ui.dragPos)) return
    val key = src.app
    val app = st.app(key)
    val name = src.item?.let { st.nameOf(it) } ?: app?.label ?: "App"

    // Take it off the home screen, or out of its folder.
    if (overRemoveZone(ui)) {
        when {
            src.item != null -> ui.change(st, name, "removed", app, itemGlyph(src.item)) { st.removeItem(src.item.id) }
            src.folderId != null && key != null -> ui.change(st, name, "taken out", app) { st.removeFromFolder(src.folderId, key) }
            src.fromDock && key != null -> ui.change(st, name, "unpinned", app) { st.togglePin(key) }
        }
        return
    }

    // On a side of the unfolded screen: now one to go beside it.
    if (ui.overSide && key != null) {
        ui.beside = Beside(key, ui.overRight)
        ui.layer = Layer.Beside
        return
    }

    // On the dock: pin it where it was dropped.
    if (ui.dockRect.contains(p) && key != null) {
        // A new pin on a full dock: say so, and leave the app where it was.
        if (key !in st.pinned && st.dockFull(screen)) { ui.note(DOCK_FULL); return }
        val slot = ((p.x - ui.pinRect.left - ui.dockPadPx) / (ui.dockSlotPx * ui.pageK)).roundToInt()
        st.pinAt(key, slot)
        src.item?.let { st.removeItem(it.id) }
        src.folderId?.let { st.removeFromFolder(it, key) }
        return
    }

    val w = src.item?.w ?: 1
    val h = src.item?.h ?: 1
    val under = cellUnderFinger(ui) ?: return
    val (x, y) = dropCell(ui, w, h) ?: return

    val target = st.itemAt(screen, page, under.first, under.second, ignore = src.item?.id)

    // A widget onto a widget: stack them.
    if (src.item != null && src.item.isWidget && target != null && target.isWidget) {
        st.stackInto(target, src.item)
        return
    }

    // Onto an app or folder: make or grow a folder.
    if (target != null && key != null && (src.item == null || src.item.type == "app") &&
        (target.type == "folder" || (target.type == "app" && target.app != key))
    ) {
        if (src.folderId == target.id) return
        st.mergeInto(target, key, removeId = src.item?.id)
        if (src.fromDock) st.togglePin(key)
        src.folderId?.let { st.removeFromFolder(it, key) }
        return
    }

    if (st.fits(screen, page, x, y, w, h, ignore = src.item?.id)) {
        val item = src.item ?: HomeItem(st.newId(), screen, page, x, y, type = "app", app = key ?: return)
        ui.adding(st, name, app, itemGlyph(item)) {
            st.placeAt(screen, page, x, y, item)
            if (src.fromDock && key != null) st.togglePin(key)
            src.folderId?.let { if (key != null) st.removeFromFolder(it, key) }
        }
    }
}
