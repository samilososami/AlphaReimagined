package app.alphareimagined.data

import android.content.Context
import java.io.File
import platform.Foundation.NSBundle

/** Lo que ocupan la app y sus datos. */
fun occupied(app: Context): Pair<Long, Long> = of(File(NSBundle.mainBundle.bundlePath)) to of(app.filesDir) + of(app.cacheDir)
private fun of(f: File) = f.walk().filter { it.isFile }.sumOf { it.length() }
