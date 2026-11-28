package com.wifilogger.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.wifilogger.app.ui.navigation.AppRoot
import com.wifilogger.app.ui.theme.WifiLoggerTheme

/**
 * Unica Activity dell'app. Finché è visibile, lo scanner lavora in modalità
 * "primo piano" (intervallo breve scelto nelle impostazioni).
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WifiLoggerTheme {
                AppRoot()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appContainer.wifiScanner.acquireForeground()
    }

    override fun onStop() {
        appContainer.wifiScanner.releaseForeground()
        super.onStop()
    }
}
