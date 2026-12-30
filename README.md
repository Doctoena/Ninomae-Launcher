<div align="center">

<p><img src="docs/readme/banner.webp" alt="Ninomae Launcher: a frosted-glass home screen for any phone, foldables included" width="100%"></p>

An Android launcher in the look of the [Ninomae shell](https://github.com/Doctoena/Ninomae-Shell):<br>
dark glass, bare icons, and colours taken from your wallpaper.

**[Tour](#tour)** · **[Install](#install)** · **[Getting around](#getting-around)** · **[Foldables](#foldables)** · **[Access](#access-it-asks-for)** · **[Build](#build-it-yourself)**

<sub>Android 12+ · Kotlin + Jetpack Compose · GPL&#8209;3.0</sub>

</div>

## Tour

<img align="left" width="54%" src="docs/readme/home.webp" alt="The home screen with the clock drawer at the top, and a folder open beside it">

<br><br><br><br>

### Your day at the top, the rest is wallpaper

The time, the next hours of weather and what's next hang from the top of the first page. Folders open as a small panel right where they are.

<sub>Pull the clock down for your week, and further for the month</sub>

<br clear="both">
<br>

<img align="right" width="54%" src="docs/readme/drawer.webp" alt="The app drawer as a floating panel, and a search in it">

<br><br><br><br>

### A drawer by your thumb

It floats over your home screen with the search at the bottom, ready to type. It finds apps, people, events, files and settings, and works out sums and conversions. The tabs are tags you make yourself.

<sub>Swipe up anywhere, or tap the end of the dock</sub>

<br clear="both">
<br>

<img align="left" width="54%" src="docs/readme/widgets.webp" alt="The widgets page, and the same page while it's being edited">

<br><br><br><br>

### A widgets page you arrange

The date, weather, what's next, a calendar, the player, your apps and photos, each a floating piece. Put them in your own order, two side by side if you like. Nothing moves by itself.

<sub>Left of the first page. Hold anywhere on it to edit</sub>

<br clear="both">
<br>

<img align="right" width="54%" src="docs/readme/reach.webp" alt="The edge sidebar with an app under the finger, and the menu of a held app">

<br><br><br><br>

### Apps without looking for them

Slide up along the edge, glide to an app and lift to open it. Hold any icon for its shortcuts, split screen, a pop-up window and more.

<sub>The side and its apps are in Settings → Edge sidebar</sub>

<br clear="both">
<br>

<img align="left" width="54%" src="docs/readme/look.webp" alt="Settings, and its Look page with a preview of the home screen">

<br><br><br><br>

### It takes after your wallpaper

Colours come from the picture you pick, and every app gets a matching icon, even the ones that don't ship one. Icon packs work too. A preview shows each change as you make it.

<sub>Settings → Look</sub>

<br clear="both">
<br>

<img align="right" width="54%" src="docs/readme/add.webp" alt="The list of pieces to add, and another app's widgets as cards">

<br><br><br><br>

### Any app's widgets

Search them by name, swipe through them as cards and pick a size. On the home screen, drop one on another to stack them.

<sub>Hold an empty spot, then Add</sub>

<br clear="both">

<br>

## Install

**1.** Download the APK from the [latest release](https://github.com/Doctoena/Ninomae-Launcher/releases/latest) and open it on your phone. Android asks you to allow installs from wherever you opened it.

**2.** Press Home and choose Ninomae Launcher, or use **Settings → Access → Home app** in the launcher.

**3.** Pick your wallpaper in **Settings → Look → Wallpaper**. Android doesn't let apps read the wallpaper, so the glass can only be frosted from one you set here. If you change it somewhere else, a note above the dock reminds you.

## Getting around

| Do this | To get |
|---|---|
| Swipe up | The app drawer, with the keyboard ready |
| Swipe down | Android's notification panel, or nothing, chosen per screen |
| Pull the clock down | Your week, then the whole month |
| Swipe right from the first page | The widgets page |
| Slide up along the edge | The edge sidebar |
| Hold an app | Its shortcuts and actions |
| Hold an empty spot | Editing: move, resize, add apps, widgets and folders |
| Drop an app on another | A folder |
| Double-tap an empty spot | Lock the screen, if you turn it on |

<details>
<summary><b>More it can do</b></summary>

<br>

- **App pairs**: two apps side by side in split screen with one tap. Hold an app → More → Make a pair. Unfolded, you can also drag an app to the left or right edge and pick one to go beside it.
- **Your own names and icons**: hold an app → More → Name and icon. Pick a symbol, a letter, a picture, or an icon from a pack.
- **Undo**: whatever you take off, hide or unpin can be put back for a few seconds.
- **Same apps on both screens** (off by default): add or remove an app on one screen and the other follows, each with its own layout. Settings → Home screen.
- **Tags**: the drawer's own tabs. **＋** makes one, and **Edit** inside it changes its apps, name and symbol.
- **Search answers**: `12*7`, `15% of 80`, `5 km to mi`, or a contact's name to call or text them.
- **Big folders**: resize a folder on the home screen and open its apps without opening it.
- **Photos**: a widget with memories, favourites or random pictures from your own [Immich](https://immich.app) server.
- **Hidden apps**, and a locked layout.
- **Backup**: your whole home screen in one file. Your Immich key is never in it.
- **Uninstalling** an app takes it off everywhere, along with its widgets.

</details>

## Foldables

A foldable's cover screen gets the phone layout, and the big inner screen a desktop one. Each keeps its own grid, pages and settings, and opening or closing the phone puts you back on the page you were on. Made on a Galaxy Z Fold 7.

- **A clock drawer** across the top with the time, the weather and what's next. Pull it down for the month and your days.
- **A wider dock**, with your recent apps after the pinned ones.

## Access it asks for

| Access | What it's for |
|---|---|
| Home app | Being your home screen, and showing apps' own shortcuts |
| Notifications | The player and the marks on icons |
| Accessibility | Split screen and pairs, locking, opening the notification panel |

Contacts, calendar, files and location are only asked for when you turn on something that uses them. Weather comes from [Open-Meteo](https://open-meteo.com) with your rough location, and is off until you switch it on.

## Build it yourself

You need JDK 17 or newer and the Android SDK. Use the release build, which is much faster than a debug one.

```sh
git clone https://github.com/Doctoena/Ninomae-Launcher.git
cd Ninomae-Launcher
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

> [!IMPORTANT]
> Your own build is signed differently from the releases, so one can't update the other. Save a backup in **Settings → Backup** and uninstall first.

<details>
<summary><b>Signing and icons</b></summary>

<br>

**Signing.** The release build uses your own key if `~/.gradle/gradle.properties` has `NINOMAE_STORE_FILE`, `NINOMAE_STORE_PASSWORD`, `NINOMAE_KEY_ALIAS` and `NINOMAE_KEY_PASSWORD`, and the debug key otherwise.

**Icons.** The app only carries the Material Symbols it uses. After adding a `Glyph("some_icon")`, run `python3 tools/subset_symbols.py` (needs `pip install fonttools`), or it shows up as plain letters.

</details>

## Licence

GPL-3.0, like the [Ninomae shell](https://github.com/Doctoena/Ninomae-Shell). The bundled fonts have their own licences, listed in [NOTICE.md](NOTICE.md).
