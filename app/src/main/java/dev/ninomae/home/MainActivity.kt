package dev.ninomae.home

import kotlinx.coroutines.delay
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val ui = Ui()
    private lateinit var st: HomeState

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        ui.permissionTick++
        Glance.refresh(this, st)
    }

    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@registerForActivityResult
        val ok = runCatching { contentResolver.openOutputStream(uri)?.use { it.write(st.exportJson().toByteArray()) } }.isSuccess
        Toast.makeText(this, if (ok) "Home saved" else "Couldn't save it", Toast.LENGTH_SHORT).show()
    }

    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        val text = runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
        if (text != null && st.importJson(text)) {
            Toast.makeText(this, "Home restored", Toast.LENGTH_SHORT).show()
            recreate()
        } else {
            Toast.makeText(this, "That isn't a Ninomae Launcher backup", Toast.LENGTH_SHORT).show()
        }
    }

    private val pickWallpaper = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@registerForActivityResult
        Toast.makeText(this, "Setting your wallpaper…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val set = Glass.setWallpaper(this@MainActivity, uri, st.glassFrost)
            if (set != null) st.setWallpaper(set)
            Toast.makeText(this@MainActivity, if (set != null) "Wallpaper set" else "Couldn't set that picture", Toast.LENGTH_SHORT).show()
        }
    }

    private val pickPicture = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@registerForActivityResult
        lifecycleScope.launch {
            ui.picked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Looks.picture(this@MainActivity, uri) }
            if (ui.picked == null) Toast.makeText(this@MainActivity, "Couldn't open that picture", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        st = HomeState.get(this)
        st.load()
        AppWidgets.init(this)
        ui.askPermissions = { permissions.launch(it) }
        ui.backup = { saveBackup.launch("ninomae-launcher-${java.time.LocalDate.now()}.json") }
        ui.pickWallpaper = { pickWallpaper.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        ui.pickPicture = { pickPicture.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        ui.restore = { openBackup.launch(arrayOf("application/json", "text/plain", "*/*")) }
        // What's next and the weather, again every ten minutes while home is showing (coming back does it too).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(10 * 60_000L)
                    Glance.refresh(this@MainActivity, st)
                }
            }
        }
        setContent {
            NinomaeTheme(st.colourSource, st.swatch, st.wallSeed) {
              androidx.compose.runtime.CompositionLocalProvider(LocalIconStyle provides st.iconStyle, LocalIconShape provides st.iconShape) {
                // Home never closes on back; back only closes what's open.
                BackHandler { if (ui.layer != Layer.None) ui.back() else ui.editBack() }
                Home(st, ui)
              }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home pressed while already home: close whatever is open, then go to the first page.
        if (ui.layer == Layer.None && !ui.editing) ui.jumpToPage = 0
        ui.close()
        ui.editing = false
        ui.feedDone()
    }

    override fun onStart() {
        super.onStart()
        AppWidgets.start()
    }

    override fun onResume() {
        super.onResume()
        st.refreshAccess()
        st.checkWallpaper()
        Glance.refresh(this, st)
        ui.askToKeep(st)
        Clock.start()
        Clock.tick()
    }

    override fun onStop() {
        Clock.stop()
        AppWidgets.stop()
        super.onStop()
    }

    @Deprecated("Widget binding and setup screens still report here")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!AppWidgets.onResult(requestCode, resultCode)) {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
        }
    }
}
