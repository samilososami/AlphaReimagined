package app.alphareimagined.ui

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
import app.alphareimagined.Hub
import app.alphareimagined.Phase
import app.alphareimagined.R
import app.alphareimagined.core.Link
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(hub: Hub, open: (Screen) -> Unit, showAlbum: () -> Unit) {
    val t = tones
    val phase by hub.phase.collectAsStateWithLifecycle()
    val count by hub.savedCount.collectAsStateWithLifecycle()
    val live = phase as? Phase.Online

    Column(Modifier.fillMaxSize().backdrop(.3f).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            AlphaMark(Modifier.size(30.dp))
            Spacer(Modifier.width(9.dp))
            T("Alpha Reimagined", Type.head)
            Spacer(Modifier.weight(1f))
            IconBtn(Icons.Settings, "Ajustes", { open(Screen.Settings) })
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), Alignment.Center) {
            Turntable(Modifier.requiredWidth(maxWidth * 1.16f).offset(y = 6.dp))
        }
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
            T(if (live != null) "${live.model} está conectada" else "Conecta tu alpha", Type.title, modifier = Modifier.padding(start = 6.dp, bottom = 16.dp))
            if (live != null) {
                Primary("Seguir con la tarjeta", { open(Screen.Gallery) }, Modifier.fillMaxWidth().padding(bottom = 10.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("Cable", "Lo más rápido", R.drawable.tile_usb, Modifier.weight(1f)) { open(if (live?.link == Link.USB) Screen.Gallery else Screen.Usb) }
                Tile("Wi-Fi", "QR, NFC o ajustes", R.drawable.tile_wifi, Modifier.weight(1f)) { open(if (live?.link == Link.WIFI) Screen.Gallery else Screen.Wifi) }
            }
            if (count > 0) Row(
                Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.surface).press(showAlbum).height(54.dp).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T("${files(count)} en tu galería", Type.chip, modifier = Modifier.weight(1f))
                Icon(Icons.Next, null, Modifier.size(18.dp), tint = t.soft)
            }
        }
    }
}

@Composable
private fun Tile(title: String, note: String, image: Int, modifier: Modifier, onClick: () -> Unit) {
    val t = tones
    Column(modifier.clip(RoundedCornerShape(26.dp)).background(t.raised).press(onClick)) {
        Column(Modifier.padding(start = 18.dp, top = 16.dp)) {
            T(title, Type.head)
            T(note, Type.small, t.soft, Modifier.padding(top = 1.dp))
        }
        Image(painterResource(image), null, Modifier.fillMaxWidth().aspectRatio(1.12f), contentScale = ContentScale.Crop)
    }
}

private const val FRAMES = 48

/** La cámara en 3D: 48 vistas renderizadas que se recorren con el dedo, con inercia. */
@Composable
fun Turntable(modifier: Modifier = Modifier) {
    val assets = LocalContext.current.assets
    val scope = rememberCoroutineScope()
    val tick = rememberTick()
    val angle = remember { Animatable(26f) }
    val cache = remember { LruCache<Int, ImageBitmap>(14) }
    var shown by remember { mutableStateOf<ImageBitmap?>(null) }

    suspend fun frame(i: Int): ImageBitmap = cache[i] ?: withContext(Dispatchers.IO) {
        assets.open("turn/t%02d.webp".format(i)).use { BitmapFactory.decodeStream(it) }.asImageBitmap()
    }.also { cache.put(i, it) }

    LaunchedEffect(Unit) {
        snapshotFlow { Math.floorMod(Math.round(angle.value), FRAMES) }.collectLatest { i ->
            shown = frame(i)
            for (d in intArrayOf(1, -1, 2, -2)) frame(Math.floorMod(i + d, FRAMES))
        }
    }
    // Entra girando desde atrás hasta quedarse en tres cuartos.
    LaunchedEffect(Unit) { angle.animateTo(FRAMES + 5f, tween(1700, easing = CubicBezierEasing(.16f, .8f, .2f, 1f))) }

    Box(modifier.aspectRatio(1080f / 760f)
        .semantics { contentDescription = "Cámara en 3D. Arrástrala para girarla." }
        .draggable(
            rememberDraggableState { dx -> scope.launch { angle.snapTo(angle.value + dx / 24f) } }, Orientation.Horizontal,
            onDragStarted = { tick(false) },
            onDragStopped = { v -> angle.animateDecay(v / 24f, exponentialDecay(1.1f)) },
        )) {
        Canvas(Modifier.fillMaxSize()) {
            shown?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.High) }
        }
    }
}
