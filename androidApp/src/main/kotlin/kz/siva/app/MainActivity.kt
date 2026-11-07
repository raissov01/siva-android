package kz.siva.app

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kz.siva.app.core.Prefs
import kz.siva.app.ui.AppRoot
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val prefs: Prefs by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyBars(prefs.value.theme)
        lifecycleScope.launch { prefs.state.collect { applyBars(it.theme) } }
        setContent { AppRoot() }
    }

    /** status/navigation bar icons follow the app theme (light icons on the dark theme) */
    private fun applyBars(theme: String) {
        val dark = when (theme) { "dark" -> true; "light" -> false; else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES }
        val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(style, style)
    }
}
