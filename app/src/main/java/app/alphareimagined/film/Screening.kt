package app.alphareimagined.film

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import app.alphareimagined.core.Trace
import java.io.Closeable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * El vídeo en marcha, con cada fotograma pasado por la ampliadora. Cambiar el LUT o la luz repinta el que hay delante, también en
 * pausa: no hay que volver a leer nada.
 */
@OptIn(UnstableApi::class)
class Screening(context: Context, private val clip: Clip) : Closeable {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("film-view").apply { start() }
    private val hand = Handler(thread.looper)
    private var stage: Enlarger? = null
    private var lit = false
    private var over = false
    private var size = 0 to 0
    @Volatile private var recipe = Recipe(null)
    @Volatile private var edge = 0f
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing
    private val _shown = MutableStateFlow(false)
    /** Si ya hay imagen. */
    val shown: StateFlow<Boolean> = _shown
    private val player = ExoPlayer.Builder(context).setSeekParameters(SeekParameters.EXACT).build().apply {
        setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        setHandleAudioBecomingNoisy(true)
        repeatMode = Player.REPEAT_MODE_ONE
        addListener(object : Player.Listener {
            override fun onIsPlayingChanged(on: Boolean) { _playing.value = on }
            override fun onPlayerError(e: PlaybackException) { Trace.add("Playback stopped: ${e.errorCodeName} ${e.cause?.message}") }
        })
        setMediaItem(MediaItem.fromUri(clip.uri)); prepare()
    }

    init {
        hand.post {
            try {
                val e = Enlarger(grain = false).also { stage = it }
                e.onFrame { hand.post { if (!over) { e.take(); lit = true; paint() } } }
                main.post { if (!over) player.setVideoSurface(e.input) }
            } catch (x: Exception) { Trace.add("No live view: ${x.message}") }
        }
    }

    /** Dónde se ve. null al quitarlo de la pantalla. */
    fun screen(t: SurfaceTexture?, w: Int, h: Int) {
        val s = t?.let(::Surface)
        hand.post { size = w to h; runCatching { stage?.aim(s) }.onFailure { Trace.add("Live view: ${it.message}") }; s?.release(); paint() }
    }

    fun resize(w: Int, h: Int) = hand.post { size = w to h; paint() }

    fun develop(r: Recipe) { recipe = r; again() }
    /** De 0 a [x] se enseña la imagen tal como se grabó. */
    fun split(x: Float) { edge = x; again() }
    private val redraw = Runnable { paint() }
    private fun again() { hand.removeCallbacks(redraw); hand.post(redraw) }

    private fun paint() {
        val e = stage ?: return
        if (over || !lit || !e.aimed || size.first <= 0) return
        try { e.draw(recipe, clip.signal, 0, 0, size.first, size.second, edge); e.show(); if (!_shown.value) _shown.value = true } catch (x: Exception) { Trace.add("Live view: ${x.message}") }
    }

    val at: Long get() = player.currentPosition * 1000
    fun toggle() { if (player.isPlaying) player.pause() else player.play() }
    fun pause() = player.pause()

    /** Arrastrando por la tira. Al soltar, el fotograma exacto. */
    fun scrub(on: Boolean) { if (on) player.pause(); player.isScrubbingModeEnabled = on }
    fun seek(us: Long) = player.seekTo(us / 1000)

    /** La pantalla se va. Se suelta cuando ya nadie está pintando en ella. */
    fun leave(t: SurfaceTexture) { if (!hand.post { runCatching { stage?.aim(null) }; t.release() }) t.release() }

    override fun close() {
        // Primero el reproductor: mientras cierra, aún hay que ir recogiéndole los fotogramas o se queda esperando.
        player.release()
        over = true
        hand.post { stage?.close(); stage = null; thread.quitSafely() }
    }
}
