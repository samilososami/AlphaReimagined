package app.alphareimagined.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say

/** Comparte la conversación con la cámara para poder ver qué ha fallado. No lleva claves ni fotos. */
@Composable
fun rememberReport(): () -> Unit {
    val context = LocalContext.current
    return remember(context) {
        {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, say.logSubject)
                .putExtra(Intent.EXTRA_TEXT, Trace.text().takeLast(90_000).ifEmpty { say.logEmpty })
            context.startActivity(Intent.createChooser(i, say.shareLog))
        }
    }
}
