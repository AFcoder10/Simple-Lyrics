package com.simplelyrics.simple_lyrics

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.simplelyrics.simple_lyrics.core.MediaNotificationListener
import com.simplelyrics.simple_lyrics.data.SettingsStore
import com.simplelyrics.simple_lyrics.ui.AnimatedArtworkPreloader
import com.simplelyrics.simple_lyrics.ui.HomeScreen
import com.simplelyrics.simple_lyrics.ui.PermissionScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsStore.init(this)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Prefer the highest display refresh rate available.
        display?.supportedModes?.maxByOrNull { it.refreshRate }?.let { mode ->
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = mode.modeId
            }
        }

        setContent {
            SimpleLyricsRoot()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        AnimatedArtworkPreloader.release()
    }
}

@Composable
private fun SimpleLyricsRoot() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(MediaNotificationListener.isPermissionGranted(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = MediaNotificationListener.isPermissionGranted(context)
                if (hasPermission) MediaNotificationListener.refreshState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!hasPermission) {
        PermissionScreen(
            onGrantClick = { MediaNotificationListener.requestPermission(context) },
        )
    } else {
        HomeScreen()
    }
}
