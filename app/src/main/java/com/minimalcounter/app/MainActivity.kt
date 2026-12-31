package com.minimalcounter.app

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.minimalcounter.app.ui.theme.MinimalCounterTheme

class MainActivity : ComponentActivity() {
    private lateinit var countStorage: CountStorage
    private lateinit var feedbackEngine: TactileFeedbackEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                window.isStatusBarContrastEnforced = false
            }
        }

        countStorage = CountStorage(applicationContext)
        val initialCount = countStorage.loadCount()
        feedbackEngine = TactileFeedbackEngine(applicationContext)

        setContent {
            MinimalCounterTheme {
                MinimalCounterScreen(
                    initialCount = initialCount,
                    onPersistCount = countStorage::saveCount,
                    feedbackEngine = feedbackEngine,
                    onNavigateBack = { onBackPressedDispatcher.onBackPressed() },
                )
            }
        }
    }

    override fun onDestroy() {
        feedbackEngine.release()
        super.onDestroy()
    }
}
