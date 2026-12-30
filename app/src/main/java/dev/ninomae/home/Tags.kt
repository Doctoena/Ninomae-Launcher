package dev.ninomae.home

import android.content.SharedPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.draw.clip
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
    var name by remember(ui.openCount) { mutableStateOf(TextFieldValue()) }
    val scroll = rememberScrollState()
    fun add() { st.newTag(name.text.trim(), apps = listOf(app.key)); name = TextFieldValue() }
    Column(modifier.float(st).holdTaps().padding(top = 10.dp, bottom = 12.dp)) {
        PanelTitle("Tags", app) { PanelWord("Done") { ui.back() } }
        // A few show at once, more of them scroll.
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 290.dp).then(if (scroll.maxValue > 0) Modifier.fadeEnds() else Modifier).verticalScroll(scroll).padding(vertical = 4.dp)) {
            if (st.tags.isEmpty()) Lbl("Tags are tabs in the app drawer. Name your first one.", Modifier.padding(horizontal = 26.dp, vertical = 10.dp), size = 14.sp, color = pal.sub, maxLines = 2)
            st.tags.forEach { t ->
                val on = app.key in t.apps
                Row(
                    Modifier.fillMaxWidth().height(46.dp).clickable(interactionSource = null, indication = null) { st.toggleTag(t.id, app.key) }.padding(horizontal = 26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(t.glyph, size = 23.dp, color = pal.acc)
                    Spacer(Modifier.width(19.dp))
                    Lbl(t.name, Modifier.weight(1f), size = 16.sp, weight = FontWeight.Medium)
                    Glyph(if (on) "check_circle" else "radio_button_unchecked", size = 24.dp, color = if (on) pal.acc else pal.fg.copy(alpha = 0.3f))
                }
            }
        }
        NameField(st, name, "New tag", 24, "add", name.text.isNotBlank(), Modifier.padding(top = 6.dp), lead = { Glyph("sell", size = 22.dp, color = pal.acc) }, onDone = { add() }) { name = it }
    }
}

/** Rename a tag, pick its symbol, or delete it. */
@Composable
fun TagEditPanel(st: HomeState, ui: Ui, modifier: Modifier) {
    val pal = LocalPal.current
    val tag = st.tags.firstOrNull { it.id == ui.tagId } ?: return
    // Kept as it was while the panel fades out.
    val fresh = remember(ui.openCount) { ui.tagFresh }
    var name by remember(ui.openCount) { mutableStateOf(TextFieldValue(tag.name, if (fresh) TextRange(0, tag.name.length) else TextRange(tag.name.length))) }
    var glyph by remember(ui.openCount) { mutableStateOf(tag.glyph) }
    Column(modifier.float(st).holdTaps().padding(vertical = 10.dp)) {
        PanelTitle(if (fresh) "New tag" else "Edit tag") {
            if (fresh) PanelWord("Cancel") { ui.back() } else PanelWord("Delete", DangerRed) { ui.change(st, tag.name, "deleted", glyph = tag.glyph) { st.deleteTag(tag.id) }; ui.back() }
        }
        NameField(
            st, name, "Name", 24, "check", name.text.isNotBlank(), Modifier.padding(top = 2.dp, bottom = 12.dp), focus = fresh,
            lead = { Glyph(glyph, size = 23.dp, color = pal.acc) },
            onDone = { ui.tagFresh = false; st.editTag(tag.id, name.text.trim(), glyph); ui.back() },
        ) { name = it }
        // The symbols, eight across.
        TAG_GLYPHS.chunked(8).forEach { row ->
            Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 12.dp)) {
                row.forEach { g ->
                    val on = g == glyph
                    Box(Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = null, indication = null) { glyph = g }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(41.dp).clip(CircleShape).background(if (on) pal.acc else Color.Transparent), contentAlignment = Alignment.Center) {
                            Glyph(g, size = 22.dp, color = if (on) pal.ink else pal.sub)
                        }
                    }
                }
            }
        }
        if (!fresh) {
            Spacer(Modifier.height(10.dp))
            PanelLine()
            Lbl(if (tag.apps.size == 1) "1 app" else "${tag.apps.size} apps", Modifier.padding(start = 26.dp, top = 13.dp, bottom = 6.dp), size = 14.sp, color = pal.sub)
        }
    }
}
