package com.lyrq.app

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lyrq.app.core.AudioOutputTracker
import com.lyrq.app.core.MediaNotificationListener
import com.lyrq.app.data.SettingsStore
import com.lyrq.app.ui.AnimatedArtworkPreloader
import com.lyrq.app.ui.HomeScreen
import com.lyrq.app.ui.PermissionScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsStore.init(this)
        AudioOutputTracker.start(this) { profile ->
            SettingsStore.setActiveAudioOutput(profile.key, profile.label)
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        // Allow ambient background to span seamlessly behind display cutouts in landscape fullscreen.
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        // Prefer the highest display refresh rate available.
        display?.supportedModes?.maxByOrNull { it.refreshRate }?.let { mode ->
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = mode.modeId
            }
        }

        setContent {
            LyrqRoot()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        AudioOutputTracker.stop()
        AnimatedArtworkPreloader.release()
    }
}

@Composable
private fun LyrqRoot() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val keepScreenOn by SettingsStore.keepScreenOnEnabled.collectAsStateWithLifecycle()
    var hasPermission by remember {
        mutableStateOf(MediaNotificationListener.isPermissionGranted(context))
    }

    // Apply keep-screen-on across the entire Lyrq app (portrait, landscape, paused, settings)
    LaunchedEffect(keepScreenOn) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        if (keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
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
