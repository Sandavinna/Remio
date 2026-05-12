package com.remio.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.remio.app.ui.theme.RemioTheme
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // System splash (Android 12+); must run before super.onCreate().
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        /*
         * Room opens SQLite on the first access to RemioApplication.database.
         * If that happens during Compose’s first frame, it runs on the main thread and can
         * block long enough to cause an ANR — the emulator may then show “Pixel Launcher
         * isn’t responding” even though the real issue was the app stalling the UI thread.
         *
         * We open the database on a background thread first, then show Compose.
         */
        val dbReady = AtomicBoolean(false)
        splashScreen.setKeepOnScreenCondition { !dbReady.get() }

        lifecycleScope.launch(Dispatchers.IO) {
            (application as RemioApplication).database
            withContext(Dispatchers.Main) {
                dbReady.set(true)
                enableEdgeToEdge()
                setContent {
                    RemioTheme {
                        RemioApp()
                    }
                }
            }
        }
    }
}