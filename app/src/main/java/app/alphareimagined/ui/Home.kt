package app.alphareimagined.ui

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import app.alphareimagined.core.say
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Here
import app.alphareimagined.Hub
import app.alphareimagined.Phase
import app.alphareimagined.R
import app.alphareimagined.core.Link
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(hub: Hub, hero: HeroState, open: (Screen) -> Unit, showAlbum: () -> Unit) {
    val phase by hub.phase.collectAsStateWithLifecycle()
    val count by hub.savedCount.collectAsStateWithLifecycle()
    HomeView(phase as? Phase.Online, count, hero, open, showAlbum) { phase.let { (it as? Phase.Online)?.link }?.let(hero::farewell); hub.disconnect() }
}

@Composable
fun HomeView(live: Phase.Online?, count: Int, hero: HeroState, open: (Screen) -> Unit, showAlbum: () -> Unit, disconnect: () -> Unit = {}) {
    val t = tones
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            AlphaMark(Modifier.size(30.dp))
            Spacer(Modifier.width(9.dp))
            T("Alpha Reimagined", Type.head)
            Spacer(Modifier.weight(1f))
            LinkButton(live ?: Phase.Offline)
            IconBtn(Icons.Settings, say.settings, { open(Screen.Settings) })
        }
        Spacer(Modifier.fillMaxWidth().weight(1f).heroHome(hero))
        val here by animateFloatAsState(if (hero.leaving != null) 0f else 1f, tween(if (hero.leaving != null) 160 else 420), label = "foot")
        Box(contentAlignment = Alignment.Center) {
        if (here < 1f) T(say.farewell, Type.title.copy(textAlign = TextAlign.Center), t.soft, Modifier.fillMaxWidth().graphicsLayer { alpha = 1 - here })
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp).graphicsLayer { alpha = here; translationY = (1 - here) * 36.dp.toPx() }) {
            T(if (live != null) say.homeLive(live.model) else say.homeTitle, Type.title, modifier = Modifier.padding(start = 6.dp, bottom = 16.dp))
            if (live != null) {
                Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
                    Quiet(say.disconnect, disconnect, Modifier.weight(1f))
                    if (live.remote) Primary(say.backToShoot, { open(Screen.Shoot) }, Modifier.weight(1f)) else Primary(say.openCard, { open(Screen.Gallery) }, Modifier.weight(1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (Here.CABLE) Tile(say.cable, say.cableNote, R.drawable.tile_usb, Modifier.weight(1f)) { open(if (live?.link == Link.USB && !live.remote) Screen.Gallery else Screen.Usb) }
                Tile("Wi-Fi", say.wifiNote, R.drawable.tile_wifi, Modifier.weight(1f)) { open(if (live?.link == Link.WIFI && !live.remote) Screen.Gallery else Screen.Wifi) }
            }
            Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
                Tool(Icons.Shoot, say.shoot, Modifier.weight(1f)) { open(Screen.Shoot) }
                if (Here.WEBCAM) Tool(Icons.Webcam, say.webcam, Modifier.weight(1f)) { open(Screen.Webcam) }
                if (Here.BLUETOOTH) Tool(Icons.Bluetooth, "Bluetooth", Modifier.weight(1f)) { open(Screen.Blue) }
                Tool(Icons.Edit, say.edit, Modifier.weight(1f)) { open(Screen.Edit) }
            }
            if (count > 0) Row(
                Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.surface).press(showAlbum).height(54.dp).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Lead(Icons.Folder)
                T(say.albums, Type.label, modifier = Modifier.weight(1f))
                T(say.onPhone(say.files(count)), Type.small, t.soft, Modifier.padding(end = 8.dp))
                Icon(Icons.Next, null, Modifier.size(18.dp), tint = t.soft)
            }
        }
        }
    }
}

/** Lo que se hace con la cámara además de copiar fotos. */
@Composable
private fun Tool(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(18.dp)).background(tones.surface).press(onClick).padding(vertical = 13.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
) { Icon(icon, null, Modifier.size(24.dp)); T(name, Type.chip, lines = 1) }

@Composable
private fun Tile(title: String, note: String, image: Int, modifier: Modifier, onClick: () -> Unit) {
    val t = tones
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(t.raised).press(onClick)) {
        Column(Modifier.padding(start = 18.dp, top = 16.dp)) {
            T(title, Type.head)
            T(note, Type.small, t.soft, Modifier.padding(top = 1.dp))
        }
        Image(painterResource(image), null, Modifier.fillMaxWidth().aspectRatio(1.12f), contentScale = ContentScale.Crop)
    }
}
