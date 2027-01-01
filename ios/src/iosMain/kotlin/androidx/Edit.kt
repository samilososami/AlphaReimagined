package androidx.core.content

import android.content.Intent
import android.content.SharedPreferences

fun SharedPreferences.edit(f: SharedPreferences.Editor.() -> Unit) { Editor().f() }
/** En iPhone no hay servicios: lo que se está haciendo sigue un rato al salir de la app y luego espera. */
object ContextCompat { fun checkSelfPermission(c: android.content.Context, p: String) = c.checkSelfPermission(p); fun startForegroundService(c: android.content.Context, i: Intent) {} }
