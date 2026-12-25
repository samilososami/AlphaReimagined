package app.alphareimagined.ui

import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.alphareimagined.BuildConfig
import app.alphareimagined.core.Trace

/** Comparte la conversación con la cámara para poder ver qué ha fallado. No lleva claves ni fotos. */
@Composable
fun rememberReport(): () -> Unit {
    val context = LocalContext.current
    return remember(context) {
        {
            val head = "Alpha Reimagined ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n\n"
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Registro de Alpha Reimagined")
                .putExtra(Intent.EXTRA_TEXT, head + Trace.text().takeLast(90_000).ifEmpty { "Sin conexiones todavía." })
            context.startActivity(Intent.createChooser(i, "Enviar registro"))
        }
    }
}
