package app.alphareimagined.ui

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import app.alphareimagined.film.Screening

/** Donde se ve el vídeo que se está revelando. */
@Composable
internal fun Projection(view: Screening, modifier: Modifier) = AndroidView({ c ->
    TextureView(c).apply {
        isOpaque = true
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) = view.screen(s, w, h)
            override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) { view.resize(w, h) }
            override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean { view.leave(s); return false }
            override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
        }
    }
}, modifier)
