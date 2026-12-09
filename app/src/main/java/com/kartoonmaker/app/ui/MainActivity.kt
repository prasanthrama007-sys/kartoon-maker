package com.kartoonmaker.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

val Accent = Color(0xFFFF7A45)
val Panel = Color(0xFF241D3A)
val PanelHi = Color(0xFF332A52)
val Bg = Color(0xFF1B1530)
val TextDim = Color(0xFFB9B2D3)

@Composable
fun KartoonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent, onPrimary = Color.White, secondary = Color(0xFF45C8FF),
            background = Bg, surface = Panel, surfaceVariant = PanelHi, onSurface = Color.White,
            onSurfaceVariant = TextDim,
        ),
        content = content,
    )
}

class MainActivity : ComponentActivity() {
    private val vm: EditorVM by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            KartoonTheme {
                if (vm.project == null) {
                    ProjectListScreen(vm)
                } else {
                    BackHandler { vm.close() }
                    EditorScreen(vm)
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (vm.project != null) vm.stop()
    }
}
