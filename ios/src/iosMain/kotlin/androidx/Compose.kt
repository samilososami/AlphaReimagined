package androidx.compose.ui.graphics

import android.graphics.Bitmap

/** Ya no va a cambiar: así Skia la sube a la gráfica una sola vez. */
fun Bitmap.asImageBitmap(): ImageBitmap { if (!skia.isImmutable) skia.setImmutable(); return skia.asComposeImageBitmap() }
fun ImageBitmap.asAndroidBitmap() = Bitmap(asSkiaBitmap(), false)
fun Path.asAndroidPath() = asSkiaPath()
