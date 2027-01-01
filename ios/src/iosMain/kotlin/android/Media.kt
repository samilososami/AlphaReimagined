package android.media

import android.content.Context
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryAmbient
import platform.Foundation.NSBundle
import platform.Foundation.NSURL

class AudioAttributes { class Builder { fun setUsage(n: Int) = this; fun setContentType(n: Int) = this; fun build() = AudioAttributes() }; companion object { const val USAGE_MEDIA = 1; const val CONTENT_TYPE_SONIFICATION = 4 } }
/** Sonidos cortos, con varias copias listas de cada uno: una ráfaga de clics no se corta a sí misma. */
class SoundPool {
    private val all = ArrayList<List<AVAudioPlayer>>(); private var turn = 0
    init { AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryAmbient, null) }
    class Builder { fun setMaxStreams(n: Int) = this; fun setAudioAttributes(a: AudioAttributes) = this; fun build() = SoundPool() }
    fun setOnLoadCompleteListener(f: (SoundPool, Int, Int) -> Unit) {}
    fun load(c: Context, id: Int, n: Int): Int { val u = NSURL.fileURLWithPath(NSBundle.mainBundle.resourcePath + "/res/" + app.alphareimagined.R.path(id)); all += List(5) { AVAudioPlayer(u, null).apply { enableRate = true; prepareToPlay() } }; return all.size }
    fun play(id: Int, l: Float, r: Float, p: Int, loop: Int, rate: Float): Int { val a = all.getOrNull(id - 1) ?: return 0; val x = a[turn++ % a.size]; x.volume = l; x.rate = rate; x.currentTime = .0; x.play(); return 1 }
    fun release() { all.clear() }
}
