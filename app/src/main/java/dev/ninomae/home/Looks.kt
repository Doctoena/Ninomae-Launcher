package dev.ninomae.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream

/**
 * An icon you chose for an app, saved as a line of text: "colour" (its own, never themed), "letter",
 * "symbol:<name>", "pack:<package>/<drawable>" or "picture:<the picture itself>", so backups carry them all.
 */
object Looks {
    const val COLOUR = "colour"
    const val LETTER = "letter"
    fun symbol(name: String) = "symbol:$name"
    fun pack(i: PackIcon) = "pack:${i.pkg}/${i.name}"
    fun isPicture(look: String?) = look?.startsWith("picture:") == true

    /** [app], as it comes, with [look] on. One that can't be drawn (its icon pack is gone, say) leaves it as it is. */
    fun wear(ctx: Context, app: AppEntry, look: String?): AppEntry {
        if (look == null) return app
        val px = app.icon.width
        return runCatching {
            when {
                look == COLOUR -> app.copy(mono = null)
                look == LETTER -> {
                    val letter = app.label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: return app
                    marked(app, text(letter, Typeface.create(Typeface.DEFAULT, 700, false), px, 0.50f))
                }
                look.startsWith("symbol:") -> marked(app, text(look.substringAfter(':'), ctx.resources.getFont(R.font.material_symbols_rounded), px, 0.56f, "'FILL' 0, 'wght' 500"))
                look.startsWith("pack:") -> {
                    val (pkg, name) = look.substringAfter(':').split('/', limit = 2)
                    val d = Icons.packDrawable(ctx, PackIcon(pkg, name)) ?: return app
                    val icon = createBitmap(px, px)
                    d.setBounds(0, 0, px, px); d.draw(Canvas(icon))
                    app.copy(icon = icon.asImageBitmap(), tint = averageColour(icon), mono = (Icons.monochrome(d, px) ?: Icons.autoMonochrome(d, px))?.asImageBitmap())
                }
                isPicture(look) -> {
                    val b = Base64.decode(look.substringAfter(':'), Base64.NO_WRAP).let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: return app
                    val icon = rounded(px) { shader = BitmapShader(b.scale(px, px), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
                    app.copy(icon = icon.asImageBitmap(), tint = averageColour(icon), mono = null)
                }
                else -> app
            }
        }.getOrDefault(app)
    }

    /** The picture at [uri], cut to a square from its middle, as text to save. */
    fun picture(ctx: Context, uri: Uri): String? = runCatching {
        val src = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val small = minOf(info.size.width, info.size.height)
            if (small > PICTURE_PX) d.setTargetSize((info.size.width.toLong() * PICTURE_PX / small).toInt().coerceAtLeast(1), (info.size.height.toLong() * PICTURE_PX / small).toInt().coerceAtLeast(1))
        }
        val side = minOf(src.width, src.height)
        val cut = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = ByteArrayOutputStream()
        cut.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, out)
        "picture:" + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    private const val PICTURE_PX = 224

    /** [mark] as the app's logo: tinted when icons are themed, and white on a tile in the app's own colour when they aren't. */
    private fun marked(app: AppEntry, mark: Bitmap): AppEntry {
        val px = mark.width
        val own = app.tint.toArgb()
        val hsl = FloatArray(3).also { ColorUtils.colorToHSL(own, it) }
        hsl[2] = hsl[2].coerceIn(0.26f, 0.42f)
        val tile = rounded(px) { color = ColorUtils.HSLToColor(hsl) }
        Canvas(tile).drawBitmap(mark, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
        return app.copy(icon = tile.asImageBitmap(), mono = mark.asImageBitmap())
    }

    private fun rounded(px: Int, fill: Paint.() -> Unit): Bitmap = createBitmap(px, px).also {
        Canvas(it).drawRoundRect(0f, 0f, px.toFloat(), px.toFloat(), px * 0.27f, px * 0.27f, Paint(Paint.ANTI_ALIAS_FLAG).apply(fill))
    }

    private fun text(s: String, face: Typeface, px: Int, size: Float, axes: String? = null): Bitmap {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px * size; if (axes != null) fontVariationSettings = axes }
        val r = Rect().also { p.getTextBounds(s, 0, s.length, it) }
        val out = createBitmap(px, px, Bitmap.Config.ALPHA_8)
        Canvas(out).drawText(s, px / 2f - r.exactCenterX(), px / 2f - r.exactCenterY(), p)
        return out
    }
}

/** One icon in an icon pack. */
data class PackIcon(val pkg: String, val name: String)

/** The symbols an app can have instead of its icon, and what else you might call each. */
object Symbols {
    private val all = listOf(
        "star" to "favourite rating best", "favorite" to "heart love like health", "bolt" to "lightning power fast energy", "home" to "house smart",
        "pets" to "paw dog cat animal", "palette" to "art paint colour design draw", "rocket_launch" to "space launch start", "diamond" to "gem jewel premium",
        "menu_book" to "book read library novel", "auto_stories" to "book read story novel library", "local_library" to "book read library study", "bookmark" to "book save read",
        "library_books" to "book read collection", "book" to "read diary journal", "import_contacts" to "book read open", "newspaper" to "news read paper article",
        "headphones" to "music listen audio audiobook", "music_note" to "song audio listen player", "library_music" to "songs album audio", "podcasts" to "podcast audio listen",
        "graphic_eq" to "sound music audio voice wave", "mic" to "voice record microphone", "radio" to "music fm listen", "album" to "music record vinyl",
        "school" to "learn study class education", "translate" to "language learn words", "science" to "lab test chemistry", "psychology" to "mind brain think ai",
        "history_edu" to "write study essay", "calculate" to "maths calculator sums numbers", "movie" to "film cinema video watch", "live_tv" to "television watch stream video",
        "play_circle" to "video player watch media", "videocam" to "video camera record film", "photo_camera" to "camera picture photo", "image" to "photo picture gallery",
        "photo_library" to "gallery pictures album", "brush" to "paint draw art", "sports_esports" to "game controller play gaming", "casino" to "dice game board luck",
        "extension" to "puzzle game piece addon", "trophy" to "win award game sport", "sports_soccer" to "football ball sport", "sports_basketball" to "ball sport",
        "directions_run" to "run sport fitness exercise", "directions_bike" to "bike cycle ride", "fitness_center" to "gym workout weights exercise", "self_improvement" to "yoga meditate calm mind",
        "hiking" to "walk outdoors trail", "monitor_heart" to "health pulse heart", "medication" to "pill medicine health", "bedtime" to "sleep night moon",
        "chat" to "message talk text", "chat_bubble" to "message talk text", "forum" to "messages talk chat community", "mail" to "email letter message inbox",
        "send" to "message share paper plane", "call" to "phone talk dial", "group" to "people friends contacts", "person" to "contact profile user", "alternate_email" to "email at social",
        "tag" to "hashtag channel social", "public" to "world globe web internet browser", "language" to "globe web internet browser", "travel_explore" to "search globe web browser",
        "search" to "find look", "explore" to "compass browser navigate", "map" to "navigate directions", "location_on" to "place pin map",
        "directions_car" to "car drive vehicle", "local_taxi" to "taxi cab ride car", "directions_bus" to "bus transit transport", "train" to "rail transit transport metro",
        "flight" to "plane travel airport fly", "directions_boat" to "ship ferry sea", "luggage" to "travel bag trip", "hotel" to "bed travel sleep stay",
        "beach_access" to "umbrella holiday travel", "restaurant" to "food eat dinner fork", "lunch_dining" to "burger food eat", "local_pizza" to "food eat", "coffee" to "cafe drink cup",
        "local_bar" to "drink cocktail", "cake" to "birthday food sweet", "shopping_cart" to "shop buy store", "shopping_bag" to "shop buy store", "storefront" to "shop store market",
        "sell" to "price label tag", "redeem" to "gift present card", "local_shipping" to "delivery truck parcel", "package_2" to "parcel box delivery",
        "payments" to "money cash pay", "credit_card" to "bank pay money", "account_balance" to "bank money finance", "savings" to "piggy bank money", "wallet" to "money pay card",
        "trending_up" to "stocks invest graph finance", "bar_chart" to "graph statistics data", "receipt_long" to "bill invoice tax", "currency_bitcoin" to "crypto money coin",
        "work" to "briefcase job business office", "event" to "calendar date day", "calendar_month" to "calendar date day", "schedule" to "clock time", "alarm" to "clock wake time",
        "timer" to "clock stopwatch time", "task_alt" to "done to do check", "checklist" to "to do list tasks", "edit_note" to "write notes list", "sticky_note_2" to "note memo write",
        "description" to "document file page", "folder" to "files storage", "cloud" to "storage backup online weather", "download" to "save get", "print" to "printer paper",
        "partly_cloudy_day" to "weather sun forecast", "sunny" to "sun weather day light", "dark_mode" to "moon night", "water_drop" to "rain water drink", "umbrella" to "rain weather",
        "forest" to "trees nature wood", "local_florist" to "flower plant garden", "eco" to "leaf plant nature green", "local_fire_department" to "fire flame hot streak",
        "key" to "password unlock security", "lock" to "security private password", "shield" to "security protect vpn", "fingerprint" to "security identity", "vpn_lock" to "vpn security private",
        "wifi" to "internet network wireless", "bluetooth" to "wireless device", "router" to "network internet server", "dns" to "server network homelab", "terminal" to "code shell command linux",
        "code" to "program developer", "bug_report" to "bug insect developer", "database" to "data storage server", "memory" to "chip processor hardware", "computer" to "pc laptop desktop",
        "tv" to "television screen remote", "watch" to "wearable time wrist", "lightbulb" to "light idea lamp smart", "thermostat" to "temperature heating smart", "vacuum" to "clean robot home",
        "battery_charging_full" to "power charge", "ev_station" to "charge electric car", "settings" to "gear options", "build" to "tool wrench fix", "tune" to "adjust sliders options",
        "qr_code_scanner" to "scan barcode", "contactless" to "tap pay nfc", "record_voice_over" to "speak voice talk", "child_care" to "baby kids family",
        "family_restroom" to "family kids parents", "celebration" to "party birthday", "church" to "faith pray", "volunteer_activism" to "charity give help", "gavel" to "law legal court",
        "construction" to "tools work", "apartment" to "building office rent", "real_estate_agent" to "house rent buy", "badge" to "id card work", "smart_toy" to "robot ai bot", "auto_awesome" to "sparkles ai magic",
    )

    private fun score(name: String, words: String, t: String) = when {
        name.startsWith(t) -> 3
        words.split(' ').any { it.startsWith(t) } -> 2
        name.contains(t) -> 1
        else -> 0
    }

    fun find(q: String): List<String> {
        val t = q.trim().lowercase()
        return all.map { (n, w) -> n to t.split(' ').filter { it.isNotEmpty() }.map { score(n.replace('_', ' '), w, it) }.let { s -> if (s.any { it == 0 }) 0 else s.sum() } }
            .filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    }

    /** All of them, the ones that go with the app's name first. */
    fun forApp(app: AppEntry): List<String> {
        val said = (app.original + " " + app.label + " " + app.pkg.substringAfter('.')).lowercase().split(Regex("[^a-z]+")).filter { it.length > 2 && it != "app" && it != "android" }.toSet()
        fun fits(name: String, words: String) = (name.split('_') + words.split(' ')).count { w -> said.any { it == w || (w.length > 3 && it.contains(w)) } }
        return all.sortedByDescending { (n, w) -> fits(n, w) }.map { it.first }
    }
}

/** Small copies of a pack's icons, for the grid you pick from. */
object PackArt {
    private val cache = android.util.LruCache<PackIcon, ImageBitmap>(160)
    fun of(ctx: Context, i: PackIcon, px: Int): ImageBitmap? = cache.get(i) ?: runCatching {
        val b = createBitmap(px, px)
        Icons.packDrawable(ctx, i)!!.apply { setBounds(0, 0, px, px) }.draw(Canvas(b))
        b.asImageBitmap().also { cache.put(i, it) }
    }.getOrNull()
}
