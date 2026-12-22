package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.AppPreferencesRepository
import com.example.ui.CleFortApp
import com.example.ui.theme.CleFortTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val preferencesRepository = AppPreferencesRepository(applicationContext)

        setContent {
            val prefs by remember { preferencesRepository.preferences }
                .collectAsStateWithLifecycle(initialValue = AppPreferences())

            LaunchedEffect(prefs.screenshotProtection) {
                if (prefs.screenshotProtection) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            CleFortTheme(darkTheme = prefs.darkTheme) {
                CleFortApp(
                    preferences = prefs,
                    preferencesRepository = preferencesRepository,
                )
            }
        }
    }
}
