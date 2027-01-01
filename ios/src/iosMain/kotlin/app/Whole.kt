@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package app.alphareimagined.ui

import androidx.compose.ui.window.DialogProperties

/** Un diálogo que ocupa la pantalla entera, también por debajo de las barras. */
internal val WHOLE = DialogProperties(usePlatformDefaultWidth = false, usePlatformInsets = false)
