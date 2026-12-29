package dev.ninomae.home

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** How many pinned apps the dock shows on each screen (the cover is a phone, the inner screen a desktop). */
fun dockRoom(screen: Int) = if (screen == 1) 4 else 9

/** The dock on [screen] has no room for another pin. */
fun HomeState.dockFull(screen: Int) = pinned.count { app(it) != null } >= dockRoom(screen)

const val DOCK_FULL = "The dock is full. Unpin an app to make room"

/**
 * The dock: a floating bar with the icons straight on it. Pinned apps, then (inner screen) recent apps, then
 * search, each set apart by a fine line. Holding an app opens its menu; it also takes drops.
 */
@Composable
fun Dock(st: HomeState, ui: Ui, compact: Boolean, modifier: Modifier) {
    val pal = LocalPal.current
    val density = LocalDensity.current
    val notes by NotifService.notes.collectAsState()
    val badged = remember(notes) { notes.map { it.pkg }.toSet() }
    val pinned = st.pinned.mapNotNull { st.app(it) }.take(dockRoom(if (compact) 1 else 0))
    val recents = if (st.dockRecentsOn) st.dockRecents(if (compact) 0 else 3) else emptyList()
    val dropping = ui.drag != null && ui.dockRect.contains(ui.dragPos)
    val cell = if (compact) 63.dp else 58.dp
    SideEffect {
        ui.dockSlotPx = with(density) { cell.toPx() }
        ui.dockPadPx = 0f
    }
    Row(
        modifier.dockBar(st, wash = if (dropping) 0.6f else 0.78f)
            .onGloballyPositioned { ui.dockRect = it.boundsInRoot(); ui.pinRect = it.boundsInRoot() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pinned.isEmpty()) Lbl("Drag apps here to pin them", Modifier.padding(horizontal = 14.dp), size = 13.sp, color = pal.sub)
        pinned.forEach { app -> DockApp(st, ui, app, cell, fromDock = true, badge = st.dots && app.pkg in badged) }
        if (recents.isNotEmpty()) {
            BarLine()
            recents.forEach { app -> DockApp(st, ui, app, cell, fromDock = false, badge = st.dots && app.pkg in badged) }
        }
        BarLine()
        Box(
            Modifier.width(cell).fillMaxHeight().pressScale().semantics { contentDescription = "All apps and search" }
                .clickable(interactionSource = null, indication = null) { ui.toggle(Layer.Apps) },
            contentAlignment = Alignment.Center,
        ) { AppsSearchIcon(33.dp, pal.acc) }
    }
}

@Composable
private fun DockApp(st: HomeState, ui: Ui, app: AppEntry, width: Dp, fromDock: Boolean, badge: Boolean) {
    val ctx = LocalContext.current
    val dragged = ui.drag?.src?.let { it.fromDock && it.appKey == app.key } == true
    val held = ui.layer == Layer.Menu && ui.menuFromDock && ui.menuApp?.key == app.key
    Box(
        Modifier.width(width).fillMaxHeight().pressScale().then(if (held) Modifier.padding(vertical = 5.dp).flat(CircleShape, Tone.Lit) else Modifier).alpha(if (dragged) 0.25f else 1f)
            .holdable(
                onTap = { Actions.open(ctx, st, app) },
                onHold = { pos ->
                    ui.hold = Hold(DragSrc(appKey = app.key, fromDock = fromDock), pos)
                    ui.showMenu(app, ui.pinRect, above = true, fromDock = true)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        PieceIcon(app, 40.dp)
        if (badge) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = if (held) 2.dp else 7.dp).size(14.dp, 3.dp).clip(CircleShape).background(LocalPal.current.acc))
    }
}
