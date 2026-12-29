package dev.ninomae.home

import android.content.SharedPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

/** A tag you made for the drawer: its name, its rail symbol and the apps in it (by app key). */
data class DrawerTag(val id: String, val name: String, val glyph: String, val apps: List<String>)

/** Symbols to pick from for a tag. */
val TAG_GLYPHS = listOf(
    "sell", "favorite", "star", "account_balance", "shopping_bag", "work", "school", "fitness_center",
    "restaurant", "flight", "sports_esports", "music_note", "photo_camera", "chat", "home", "build",
)

fun loadTags(prefs: SharedPreferences): List<DrawerTag> = runCatching {
    val a = JSONArray(prefs.getString("drawerTags", "[]")!!)
    (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val apps = o.optJSONArray("apps") ?: JSONArray()
        DrawerTag(o.getString("id"), o.getString("name"), o.optString("glyph", "sell"), (0 until apps.length()).map { apps.getString(it) })
    }
}.getOrDefault(emptyList())

fun tagsToJson(list: List<DrawerTag>): String = JSONArray().apply {
    list.forEach { t -> put(JSONObject().put("id", t.id).put("name", t.name).put("glyph", t.glyph).put("apps", JSONArray(t.apps))) }
}.toString()

/** A new, empty tag; returns its id. */
fun HomeState.newTag(name: String = "New tag", glyph: String = "sell", apps: List<String> = emptyList()): String {
    val id = "t" + System.currentTimeMillis().toString(36)
    saveTags(tags + DrawerTag(id, name, glyph, apps))
    return id
}

fun HomeState.editTag(id: String, name: String, glyph: String) =
    saveTags(tags.map { if (it.id == id) it.copy(name = name.ifBlank { it.name }, glyph = glyph) else it })

fun HomeState.deleteTag(id: String) = saveTags(tags.filter { it.id != id })

/** Put [app] in the tag or take it out. */
fun HomeState.toggleTag(id: String, app: String) = saveTags(
    tags.map { t -> if (t.id != id) t else t.copy(apps = if (app in t.apps) t.apps - app else t.apps + app) },
)

// ---------------------------------------------------------------- panels

/** Hold an app → Tags: its tags to tick, and a field to make a new one with it in. */
@Composable
fun TagsPanel(st: HomeState, ui: Ui, modifier: Modifier) {
    val pal = LocalPal.current
    val app = st.app(ui.tagApp) ?: return
    var name by remember(ui.openCount) { mutableStateOf("") }
    fun add() { if (name.isNotBlank()) { st.newTag(name.trim(), apps = listOf(app.key)); name = "" } }
    Column(modifier.panel(st).holdTaps().padding(8.dp), verticalArrangement = Arrangement.spacedBy(GAP)) {
        PanelHead("Tags", "${app.label} shows under each one in the drawer") { PieceIcon(app, 34.dp) }
        // Two across, the last one on its own if there's one left over.
        st.tags.chunked(2).forEach { line ->
            Row(Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                line.forEach { t ->
                    val on = app.key in t.apps
                    Row(
                        Modifier.weight(1f).fillMaxHeight().flat(RoundedCornerShape(INNER), if (on) Tone.Lit else Tone.Plain).clickable { st.toggleTag(t.id, app.key) }.padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Glyph(t.glyph, size = 19.dp, color = pal.acc, fill = on)
                        Spacer(Modifier.width(11.dp))
                        Lbl(t.name, Modifier.weight(1f), weight = FontWeight.Medium)
                        Tick(on)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(54.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            NamePiece(name, if (st.tags.isEmpty()) "Name your first tag" else "New tag", corners(INNER, INNER, INNER, OUTER), Modifier.weight(1f).fillMaxHeight()) { name = it }
            IconPiece(if (name.isNotBlank()) "add" else "check", corners(INNER, INNER, OUTER, INNER), Modifier.width(62.dp).fillMaxHeight(), Tone.Solid, 24.dp) {
                if (name.isNotBlank()) add() else ui.back()
            }
        }
    }
}

/** Rename a tag, pick its symbol, or delete it. */
@Composable
fun TagEditPanel(st: HomeState, ui: Ui, modifier: Modifier) {
    val tag = st.tags.firstOrNull { it.id == ui.tagId } ?: return
    var name by remember(ui.openCount) { mutableStateOf(tag.name) }
    var glyph by remember(ui.openCount) { mutableStateOf(tag.glyph) }
    Column(modifier.panel(st).holdTaps().padding(8.dp), verticalArrangement = Arrangement.spacedBy(GAP)) {
        val apps = if (tag.apps.size == 1) "1 app" else "${tag.apps.size} apps"
        PanelHead(if (ui.tagFresh) "New tag" else "Edit tag", apps) { Disc(glyph, true, 38.dp) }
        NamePiece(name, "Name", RoundedCornerShape(INNER), Modifier.fillMaxWidth().height(50.dp)) { name = it }
        // The symbols, eight across.
        TAG_GLYPHS.chunked(8).forEach { row ->
            Row(Modifier.fillMaxWidth().height(42.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                row.forEach { g -> IconPiece(g, RoundedCornerShape(INNER), Modifier.weight(1f).fillMaxHeight(), if (g == glyph) Tone.Solid else Tone.Plain) { glyph = g } }
            }
        }
        Row(Modifier.fillMaxWidth().height(50.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            if (!ui.tagFresh) WordEnd("Delete", corners(INNER, INNER, INNER, OUTER), color = DangerRed) { st.deleteTag(tag.id); ui.back() }
            WordEnd("Cancel", corners(INNER, INNER, INNER, if (ui.tagFresh) OUTER else INNER)) { if (ui.tagFresh) st.deleteTag(tag.id); ui.back() }
            WordEnd("Save", corners(INNER, INNER, OUTER, INNER), Tone.Solid) { st.editTag(tag.id, name.trim(), glyph); ui.back() }
        }
    }
}

@Composable
private fun PanelHead(title: String, sub: String, icon: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).flat(stackEnds(true, false)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        icon()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Lbl(title, size = 15.sp, weight = FontWeight.SemiBold)
            Lbl(sub, size = 12.sp, color = LocalPal.current.sub, maxLines = 2)
        }
    }
}

/** A word on a piece, sharing its row evenly with the others. */
@Composable
private fun RowScope.WordEnd(word: String, shape: Shape, tone: Tone = Tone.Plain, color: Color? = null, onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(Modifier.weight(1f).fillMaxHeight().flat(shape, tone).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Lbl(word, color = color ?: if (tone == Tone.Solid) pal.ink else pal.fg, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun NamePiece(text: String, hint: String, shape: Shape, modifier: Modifier, onChange: (String) -> Unit) {
    Box(modifier.flat(shape, Tone.Lit).padding(horizontal = 15.dp), contentAlignment = Alignment.CenterStart) {
        TextLine(text, hint, Modifier.fillMaxWidth()) { onChange(it.take(24)) }
    }
}
