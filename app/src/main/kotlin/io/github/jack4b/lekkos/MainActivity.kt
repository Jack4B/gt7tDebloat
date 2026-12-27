package io.github.jack4b.lekkos

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.lekkos.data.ThemeMode
import io.github.jack4b.lekkos.ui.AppViewModel
import io.github.jack4b.lekkos.ui.LekkosUi
import io.github.jack4b.lekkos.ui.theme.LekkosTheme
import io.github.jack4b.lekkos.ui.theme.isDark

class MainActivity : ComponentActivity() {
    private val graph by lazy { (application as LekkosApp).graph }
    private val model: AppViewModel by viewModels { viewModelFactory { initializer { AppViewModel(graph) } } }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Motyw i ostatni audyt wczytują się z dysku; bez czekania pierwsza klatka mignęłaby innym motywem.
        splash.setKeepOnScreenCondition { !model.state.value.loaded }
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val dark = state.settings.theme.isDark()
            LaunchedEffect(dark, state.settings.theme) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                if (state.settings.theme != ThemeMode.SYSTEM) enableEdgeToEdge(style, style) else enableEdgeToEdge()
            }
            LekkosTheme(state.settings) { LekkosUi(graph, model, state) }
        }
    }

    override fun onResume() {
        super.onResume()
        model.onResume()
    }
}
