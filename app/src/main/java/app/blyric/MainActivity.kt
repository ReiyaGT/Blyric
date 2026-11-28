package app.blyric

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.blyric.ui.BlyricTheme
import app.blyric.ui.LocalPalette
import app.blyric.ui.LyricsScreen
import app.blyric.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        // Bar status & navigasi (tombol back/home/recent di Samsung dsb.) transparan tanpa scrim, sehingga
        // warnanya mengikuti gradasi halaman di belakangnya. SystemBarStyle.dark = ikon terang, tanpa
        // "contrast enforcement" yang biasanya menambah lapisan abu-abu di navigasi 3 tombol.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent { BlyricTheme { BlyricApp() } }
    }
}

@Composable
private fun BlyricApp(vm: LyricsViewModel = viewModel()) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val palette by vm.palette.collectAsStateWithLifecycle()
    BackHandler(enabled = showSettings) { showSettings = false }
    CompositionLocalProvider(LocalPalette provides palette) {
        if (showSettings) {
            SettingsScreen(onBack = { showSettings = false })
        } else {
            LyricsScreen(vm = vm, onOpenSettings = { showSettings = true })
        }
    }
}
