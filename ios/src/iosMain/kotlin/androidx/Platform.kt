package androidx.compose.ui.platform

import androidx.compose.runtime.staticCompositionLocalOf

val LocalContext = staticCompositionLocalOf<android.content.Context> { app.alphareimagined.me }
val LocalView = staticCompositionLocalOf { android.view.View() }
