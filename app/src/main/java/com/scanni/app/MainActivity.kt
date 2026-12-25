package com.scanni.app

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanni.app.di.AppGraph
import com.scanni.app.domain.model.AppSettings
import com.scanni.app.navigation.ScanniNavHost
import com.scanni.app.ui.theme.ScanniTheme

class MainActivity : ComponentActivity() {

    private val graph: AppGraph get() = (application as ScanniApplication).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        // Held until the settings are read, so a dark theme never flashes light.
        var ready = false
        installSplashScreen().setKeepOnScreenCondition { !ready }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val loaded: AppSettings? by graph.settingsRepository.settings.collectAsStateWithLifecycle(null)
            val settings = loaded ?: return@setContent
            ready = true
            ScanniTheme(settings.themeMode, settings.dynamicColor) {
                ScanniNavHost(graph, settings.startWithCamera)
            }
        }
    }

    /** Volume keys take the photo while the scanner is listening. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val volume = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP
        if (volume && graph.shutterKey.subscriptionCount.value > 0) {
            if (event.repeatCount == 0) graph.shutterKey.tryEmit(Unit)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
