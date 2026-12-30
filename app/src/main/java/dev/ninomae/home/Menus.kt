package dev.ninomae.home

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val MENU_W = 276.dp
private val MENU_R = RoundedCornerShape(30.dp)

/** A menu's glass. Opened from the drawer or a folder it's a shade lighter with a brighter edge and a shadow, as it lies on the same glass. */
@Composable
private fun Modifier.menuPanel(st: HomeState, ui: Ui): Modifier =
    if (ui.menuParent == Layer.None) width(MENU_W).frosted(st, MENU_R, wash = 0.82f, edge = 0.10f).holdTaps()
    else width(MENU_W).shadow(28.dp, MENU_R, ambientColor = Color.Black, spotColor = Color.Black)
        .frosted(st, MENU_R, wash = 0.76f, edge = 0.20f).background(LocalPal.current.fg.copy(alpha = 0.07f)).holdTaps()

/**
 * Held app: its name and App info, its own shortcuts a line each, then the three things done most and More, which
 * swaps the panel to the rest.
 */
@Composable
fun AppMenu(st: HomeState, ui: Ui) {
    val app = ui.menuApp ?: return
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val pinned = st.isPinned(app.key)
    val shortcuts = remember(app.key) { Shortcuts.forApp(ctx, app) }
    val onHome = st.home.any { it.screen == ui.screen && it.type == "app" && it.app == app.key }
    var more by remember(app.key) { mutableStateOf(false) }

    val pin = MenuAction(if (pinned) "keep_off" else "keep", if (pinned) "Unpin" else "Pin", if (pinned) "Unpin from dock" else "Pin to dock") {
        if (!pinned && st.dockFull(ui.screen)) ui.note(DOCK_FULL) else if (pinned) ui.change(st, app.label, "unpinned", app) { st.togglePin(app.key) } else st.togglePin(app.key)
        ui.back()
    }
    // Where it was held, if it can be taken off there.
    val off: MenuAction? = when {
        ui.menuFolderId != null -> MenuAction("remove_circle", "Take out") {
            val folder = ui.menuFolderId!!
            ui.close()
            ui.change(st, app.label, "taken out", app) { st.removeFromFolder(folder, app.key); st.addAppToHome(app.key, ui.screen, maxOf(ui.page, 0)) }
        }
        ui.menuHomeId != null -> MenuAction("hide_source", "Remove") { ui.change(st, app.label, "removed", app) { st.removeItem(ui.menuHomeId!!) }; ui.back() }
        else -> null
    }
    val quick = listOf(
        MenuAction("splitscreen_left", "Split") { ui.splitWith(app) },
        MenuAction("pip", "Pop-up") { ui.close(); Actions.window(ctx, st, app) },
        off ?: pin,
        MenuAction("more_horiz", "More") { more = true },
    )
    val onEdge = st.isOnEdge(app.key)
    val rest = listOfNotNull(
        MenuAction("join", "Make a pair") { ui.newPair(app.key) },
        if (off != null) pin else null,
        if (st.edgeOn) MenuAction(if (onEdge) "playlist_remove" else "playlist_add", if (onEdge) "Take off the edge" else "Add to edge") {
            if (onEdge) ui.change(st, app.label, "taken off the edge", app) { st.toggleEdge(app.key) } else st.toggleEdge(app.key)
            ui.back()
        } else null,
        if (off == null && !onHome) MenuAction("add_to_home_screen", "Add to home") { ui.adding(st, app.label, app) { st.addAppToHome(app.key, ui.screen, maxOf(ui.page, 0)) }; ui.back() } else null,
        MenuAction("sell", "Tags") { ui.pickTags(app.key) },
        MenuAction("edit", "Name and icon") { ui.rename(app.key) },
        MenuAction("visibility_off", "Hide") { ui.change(st, app.label, "hidden", app) { st.setHidden(app.key, true) }; ui.back() },
        MenuAction("delete", "Uninstall", danger = true) { Actions.uninstall(ctx, app); ui.close() },
    )

    // Each half fades in while the panel grows or shrinks to it from its foot.
    val shown = remember(more) { Animatable(if (more) 0f else 1f) }
    LaunchedEffect(more) { shown.animateTo(1f, tween(220)) }
    Box(Modifier.menuPanel(st, ui)) {
        Column(Modifier.fillMaxWidth().animateContentSize(spring(0.9f, 480f), Alignment.BottomStart).graphicsLayer { alpha = shown.value }.padding(vertical = 8.dp)) {
            if (more) {
                Row(
                    Modifier.fillMaxWidth().height(46.dp).clickable(interactionSource = null, indication = null) { more = false }.padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph("arrow_back", size = 21.dp, color = pal.acc)
                    Spacer(Modifier.width(18.dp))
                    Lbl(app.label, size = 16.5.sp, weight = FontWeight.SemiBold)
                }
                rest.forEach { MenuLine(it) }
            } else {
                Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 20.dp, end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Logo(app, 27.dp)
                    Spacer(Modifier.width(15.dp))
                    Lbl(app.label, Modifier.weight(1f), size = 16.5.sp, weight = FontWeight.SemiBold)
                    Box(Modifier.size(42.dp).clip(CircleShape).clickable { Actions.info(ctx, app); ui.close() }, contentAlignment = Alignment.Center) { Glyph("info", size = 21.dp, color = pal.sub) }
                }
                shortcuts.forEach { s ->
                    val name = (s.shortLabel ?: s.longLabel ?: "").toString()
                    MenuRow(name, { ui.close(); Shortcuts.start(ctx, s) }) {
                        val mark = remember(s.id) { Shortcuts.mark(ctx, s) }
                        val icon = if (mark == null) remember(s.id) { Shortcuts.icon(ctx, s) } else null
                        if (mark != null) Mark(mark, "${s.`package`}/${s.id}", 21.dp, pal.acc)
                        else if (icon != null) Image(icon, null, Modifier.size(22.dp).clip(CircleShape))
                        else Glyph("arrow_outward", size = 20.dp, color = pal.acc)
                    }
                }
                Box(Modifier.padding(horizontal = 20.dp, vertical = 7.dp).fillMaxWidth().height(1.dp).background(pal.fg.copy(alpha = 0.12f)))
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    quick.forEach { a ->
                        Column(
                            Modifier.weight(1f).height(58.dp).pressScale().clip(RoundedCornerShape(OUTER)).clickable(onClick = a.go),
                            Arrangement.Center, Alignment.CenterHorizontally,
                        ) {
                            Glyph(a.glyph, size = 23.dp, color = pal.acc)
                            Spacer(Modifier.height(6.dp))
                            Lbl(a.text, size = 12.sp, color = pal.sub, weight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

/** [text] is the short name under a symbol, [line] what a whole line says. */
private class MenuAction(val glyph: String, val text: String, val line: String = text, val danger: Boolean = false, val go: () -> Unit)

@Composable
private fun MenuLine(a: MenuAction) {
    val pal = LocalPal.current
    MenuRow(a.line, a.go, if (a.danger) DangerRed else pal.fg) { Glyph(a.glyph, size = 21.dp, color = if (a.danger) DangerRed else pal.acc) }
}

@Composable
private fun MenuRow(text: String, onClick: () -> Unit, color: Color = LocalPal.current.fg, icon: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().height(42.dp).clickable(onClick = onClick).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(27.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(15.dp))
        Lbl(text, size = 15.sp, color = color, weight = FontWeight.Medium)
    }
}

/** Held pair: the same panel. Open, Edit, Delete. */
@Composable
fun PairMenu(st: HomeState, ui: Ui) {
    val p = ui.pair ?: return
    val ctx = LocalContext.current
    Column(Modifier.menuPanel(st, ui).padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(p.left, p.right).forEach { k -> st.app(k)?.let { Logo(it, 24.dp); Spacer(Modifier.width(9.dp)) } }
            Spacer(Modifier.width(6.dp))
            Lbl(p.name, Modifier.weight(1f), size = 16.5.sp, weight = FontWeight.SemiBold)
        }
        MenuLine(MenuAction("splitscreen_left", "Open") { ui.close(); Actions.openPair(ctx, st, p) })
        MenuLine(MenuAction("edit", "Edit") { ui.editPair(p) })
        MenuLine(MenuAction("delete", "Delete", danger = true) { ui.change(st, p.name, "deleted", glyph = "join") { st.deletePair(p.id) }; ui.close() })
    }
}

/** Held folder on the home screen: Open, Rename, Remove. */
@Composable
fun FolderMenu(st: HomeState, ui: Ui) {
    val folder = st.home.firstOrNull { it.id == ui.folderId } ?: return
    val name = folder.name.ifBlank { "Folder" }
    Column(Modifier.menuPanel(st, ui).padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Lbl(name, Modifier.weight(1f), size = 16.5.sp, weight = FontWeight.SemiBold)
            Spacer(Modifier.width(12.dp))
            Lbl(if (folder.apps.size == 1) "1 app" else "${folder.apps.size} apps", size = 14.sp, color = LocalPal.current.sub)
        }
        MenuLine(MenuAction("open_in_full", "Open") { ui.openFolder(folder.id, ui.folderIcon) })
        MenuLine(MenuAction("edit", "Rename") { ui.nameFolder() })
        MenuLine(MenuAction("hide_source", "Remove") { ui.change(st, name, "removed", glyph = "folder") { st.removeItem(folder.id) }; ui.close() })
    }
}
