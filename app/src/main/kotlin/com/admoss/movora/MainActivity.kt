package com.admoss.movora

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.admoss.movora.data.ThemeMode
import com.admoss.movora.navigation.MovoraNavHost
import com.admoss.movora.ui.theme.MovoraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as MovoraApp
        setContent {
            val theme by app.settings.theme.collectAsStateWithLifecycle(initialValue = ThemeMode.DARK)
            MovoraTheme(theme) { MovoraNavHost(app) }
        }
    }
}
