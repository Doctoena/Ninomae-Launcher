package dev.ninomae.home

/*
 * The same things on both screens. When something is put on one screen or taken off it, the other follows: a new thing
 * goes in its first free spot, and moving things about stays on the screen you do it on. Folders and widgets know their
 * counterpart by a shared link, apps by being the same app.
 */

private val HomeItem.isLoose get() = type == "app" || type == "shortcut"
private val HomeItem.looseKey get() = if (type == "shortcut") "$pkg/$shortcutId/$userSerial" else app.orEmpty()

private fun loose(items: List<HomeItem>) = items.filter { it.isLoose }.mapTo(LinkedHashSet()) { it.looseKey }
private fun present(items: List<HomeItem>) = loose(items) + items.filter { it.type == "folder" }.flatMap { it.apps }

private fun HomeState.on(screen: Int) = home.filter { it.screen == screen }
private fun HomeState.swap(item: HomeItem) { home = home.map { if (it.id == item.id) item else it } }

/** A copy of [item] in the other screen's first free spot. */
private fun HomeState.copyTo(screen: Int, item: HomeItem) {
    val (w, h) = when {
        item.type == "nwidget" -> ninomaeSize(item.kind, screen)
        item.isWidget -> item.w.coerceAtMost(gridCols(screen)) to item.h.coerceAtMost(gridRows(screen) - 1)
        else -> 1 to 1
    }
    val (p, x, y) = firstFree(screen, w, h)
    home = home + item.copy(id = newId(), screen = screen, page = p, x = x, y = y, w = w, h = h)
}

/** [item] with a link to share with its counterpart. */
private fun HomeState.linked(item: HomeItem): HomeItem =
    if (item.link.isNotEmpty()) item else item.copy(link = newId()).also { swap(it) }

/** [home] was [before]: bring the other screen in line with whatever changed on this one. */
internal fun HomeState.follow(before: List<HomeItem>) {
    val changed = (0..1).filter { placed(before, it) != placed(home, it) }
    // Both at once is something that already took care of both (an uninstalled app, say).
    val here = changed.singleOrNull() ?: return
    val there = 1 - here
    val was = before.filter { it.screen == here }
    val now = on(here)

    if (sameFolders) {
        now.filter { it.type == "folder" }.forEach { f ->
            val old = was.firstOrNull { it.id == f.id }
            if (old != null && old.type == "folder" && old.apps == f.apps && old.name == f.name) return@forEach
            val twin = on(there).firstOrNull { it.type == "folder" && f.link.isNotEmpty() && it.link == f.link }
            val mine = linked(f)
            // A new folder takes the place of the app it was made on.
            val spot = on(there).firstOrNull { it.type == "app" && it.app == old?.app } ?: on(there).firstOrNull { it.type == "app" && it.app in f.apps }
            when {
                twin != null -> swap(twin.copy(apps = f.apps, name = f.name))
                spot != null -> swap(spot.copy(type = "folder", app = null, apps = f.apps, name = f.name, link = mine.link))
                else -> copyTo(there, mine)
            }
        }
        was.filter { it.type == "folder" && it.link.isNotEmpty() }.forEach { g ->
            val left = now.firstOrNull { it.id == g.id }
            if (left?.type == "folder") return@forEach
            val twin = on(there).firstOrNull { it.type == "folder" && it.link == g.link } ?: return@forEach
            // Down to one app, a folder turns back into that app.
            if (left?.type == "app" && left.app !in loose(on(there))) swap(twin.copy(type = "app", app = left.app, apps = emptyList(), name = "", link = ""))
            else home = home - twin
        }
    }

    // With folders left out of it, what goes into or out of one is that screen's own business.
    val gone = loose(was) - (if (sameFolders) loose(now) else present(now))
    home = home.filterNot { it.screen == there && it.isLoose && it.looseKey in gone }
    now.filter { it.isLoose && it.looseKey !in loose(was) }.forEach { a ->
        val has = if (sameFolders) loose(on(there)) else present(on(there))
        if (a.looseKey !in has) copyTo(there, a)
    }

    if (sameWidgets) {
        now.filter { it.isWidget }.forEach { w ->
            val old = was.firstOrNull { it.id == w.id }
            if (old != null && old.stackParts == w.stackParts) return@forEach
            val twin = on(there).firstOrNull { it.isWidget && w.link.isNotEmpty() && it.link == w.link }
            val mine = linked(w)
            if (twin != null) swap(twin.copy(type = w.type, apps = w.apps, kind = w.kind, widgetId = w.widgetId)) else copyTo(there, mine)
        }
        val ids = now.mapTo(HashSet()) { it.id }
        val links = was.filter { it.isWidget && it.id !in ids && it.link.isNotEmpty() }.mapTo(HashSet()) { it.link }
        home = home.filterNot { it.screen == there && it.isWidget && it.link in links }
    }
}

/** Turned on: each screen gets what only the other has. Nothing is taken off or moved. */
internal fun HomeState.matchScreens() {
    if (sameFolders) {
        // Folders that are the same one already: the same apps, or the same name with an app in common.
        on(0).filter { it.type == "folder" }.forEach { a ->
            if (a.link.isNotEmpty() && on(1).any { it.type == "folder" && it.link == a.link }) return@forEach
            val b = on(1).filter { it.type == "folder" && on(0).none { o -> o.link.isNotEmpty() && o.link == it.link } }.let { free ->
                free.firstOrNull { it.apps.toSet() == a.apps.toSet() } ?: free.firstOrNull { it.name == a.name && it.name != "Folder" && it.apps.any(a.apps::contains) }
            } ?: return@forEach
            val all = (a.apps + b.apps).distinct()
            val link = newId()
            swap(a.copy(apps = all, link = link))
            swap(b.copy(apps = (b.apps + a.apps).distinct(), link = link))
        }
    }
    if (sameWidgets) {
        fun same(a: HomeItem, b: HomeItem) = a.type == b.type && when (a.type) {
            "nwidget" -> a.kind == b.kind
            "widget" -> a.widgetId == b.widgetId || AppWidgets.info(a.widgetId)?.provider.let { it != null && it == AppWidgets.info(b.widgetId)?.provider }
            else -> a.apps == b.apps
        }
        on(0).filter { it.isWidget }.forEach { a ->
            if (a.link.isNotEmpty() && on(1).any { it.isWidget && it.link == a.link }) return@forEach
            val b = on(1).firstOrNull { it.isWidget && same(a, it) && on(0).none { o -> o.link.isNotEmpty() && o.link == it.link } } ?: return@forEach
            val link = newId()
            swap(a.copy(link = link))
            swap(b.copy(link = link))
        }
    }
    val start = home
    for (here in 0..1) {
        val there = 1 - here
        start.filter { it.screen == here }.forEach { i ->
            val twin = i.link.isNotEmpty() && on(there).any { it.link == i.link && it.type == i.type }
            when {
                i.isLoose -> if (i.looseKey !in present(on(there))) copyTo(there, i)
                i.type == "folder" -> if (sameFolders && !twin) copyTo(there, linked(i))
                i.isWidget -> if (sameWidgets && !twin) copyTo(there, linked(i))
            }
        }
    }
}
