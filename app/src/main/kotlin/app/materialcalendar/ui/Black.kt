package app.materialcalendar.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext

private fun WallpaperColors?.black() = this != null && primaryColor.toArgb() and 0xFFFFFF == 0

/** Whether the phone itself is pure black: its wallpaper, or the dark colours that it gives to apps. */
fun wantsBlack(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 31 && dynamicDarkColorScheme(context).surface == Color.Black) return true
    return try {
        WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM).black()
    } catch (e: RuntimeException) {
        Log.w("Black", "The wallpaper colours could not be read", e)
        false
    }
}

/** [wantsBlack], also when the wallpaper changes later. */
@Composable
fun rememberWantsBlack(): Boolean {
    val context = LocalContext.current
    var black by remember(context) { mutableStateOf(wantsBlack(context)) }
    DisposableEffect(context) {
        val manager = WallpaperManager.getInstance(context)
        val listener = WallpaperManager.OnColorsChangedListener { _, which -> if (which and WallpaperManager.FLAG_SYSTEM != 0) black = wantsBlack(context) }
        manager.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
        onDispose { manager.removeOnColorsChangedListener(listener) }
    }
    return black
}

/** The same dark colours on pure black, for OLED screens: what lies on the page is only just lighter than it. */
fun ColorScheme.onBlack(): ColorScheme {
    fun Color.dim(keep: Float) = lerp(Color.Black, this, keep)
    return copy(
        surface = Color.Black, background = Color.Black, surfaceDim = Color.Black, surfaceContainerLowest = Color.Black,
        surfaceContainerLow = surfaceContainerLow.dim(0.45f), surfaceContainer = surfaceContainer.dim(0.5f),
        surfaceContainerHigh = surfaceContainerHigh.dim(0.55f), surfaceContainerHighest = surfaceContainerHighest.dim(0.6f),
        surfaceBright = surfaceBright.dim(0.6f), surfaceVariant = surfaceVariant.dim(0.5f), outlineVariant = outlineVariant.dim(0.6f),
        primaryContainer = primaryContainer.dim(0.65f), secondaryContainer = secondaryContainer.dim(0.65f), tertiaryContainer = tertiaryContainer.dim(0.65f),
        // The line with Undo would otherwise be the one bright thing on the screen.
        inverseSurface = surfaceContainerHighest.dim(0.75f), inverseOnSurface = onSurface, inversePrimary = primary,
    )
}
