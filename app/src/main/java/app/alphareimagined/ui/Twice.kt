package app.alphareimagined.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Bath
import app.alphareimagined.Hub
import app.alphareimagined.Idea
import app.alphareimagined.Ideas
import app.alphareimagined.Sheet as Photo
import app.alphareimagined.Table
import app.alphareimagined.core.Blend
import app.alphareimagined.core.Mix
import app.alphareimagined.core.Negative
import app.alphareimagined.core.Place
import app.alphareimagined.core.Plate
import app.alphareimagined.core.say
import app.alphareimagined.core.usual
import app.alphareimagined.data.Darkroom
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

// Editar: qué se quiere hacer.

/** Las dos cosas que se pueden hacer con lo que ya está en el móvil, cada una haciéndose delante de los ojos. */
@Composable
fun EditScreen(hub: Hub, back: () -> Unit, open: (Screen) -> Unit) = AlphaTheme(true) { EditView(rememberSampler(hub), rememberShow(), back, { open(Screen.Lab) }) { open(Screen.Twice) } }

@Composable
fun EditView(sample: Plate?, show: List<Pair<String, ImageBitmap>>, back: () -> Unit, luts: () -> Unit, twice: () -> Unit) = Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
    TopBar(say.edit, back)
    Column(Modifier.weight(1f).padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
        Door(say.twice, say.twiceShort, Modifier.weight(1f), twice) { Slides(show, Modifier.fillMaxSize()) }
        Door(say.luts, say.editLuts, Modifier.weight(1f), luts) { if (sample != null) Wipe(sample, Modifier.fillMaxSize(), false) }
    }
}

@Composable
private fun Door(title: String, note: String, modifier: Modifier, go: () -> Unit, picture: @Composable () -> Unit) = Box(modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(tones.surface).press(go, depth = .985f)) {
    picture()
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(150.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .78f)))))
    Row(Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T(title, Type.title, Color.White, lines = 1); T(note, Type.body, Color.White.copy(alpha = .8f), Modifier.padding(top = 1.dp), lines = 1) }
        Icon(Icons.Next, null, Modifier.size(24.dp), tint = Color.White)
    }
}

/** Las muestras de la puerta: las mismas dos fotos en cuatro estilos, reveladas por la propia app. */
@Composable
internal fun rememberShow(): List<Pair<String, ImageBitmap>> {
    val assets = LocalContext.current.assets
    val made by produceState(emptyList<Pair<Blend, ImageBitmap>>()) {
        value = withContext(Dispatchers.Default) {
            fun read(n: String) = assets.open("twice/$n.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })!! }
            fun Bitmap.dots() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
            val a = read("a"); val b = read("b"); val m = Bitmap.createScaledBitmap(read("m"), a.width, a.height, true).dots()
            val n = Negative(a.dots(), a.width, a.height, FloatArray(m.size) { (m[it] and 255) / 255f })
            listOf(Mix(Blend.SILHOUETTE, .42f) to n.fill(b.width / b.height.toFloat()), Mix(Blend.INKS) to Place(), Mix(Blend.ECHO, kind = 1) to Place(), Mix(Blend.SHADOWS) to Place()).map { (x, p) -> x.blend to Darkroom.develop(a, b, n, x, p).asImageBitmap() }
        }
    }
    return made.map { say.blend(it.first) to it.second }
}

@Composable
private fun Slides(l: List<Pair<String, ImageBitmap>>, modifier: Modifier, names: Boolean = false) {
    var i by remember { mutableIntStateOf(0) }
    LaunchedEffect(l.size) { while (l.size > 1) { delay(2800); i = (i + 1) % l.size } }
    AnimatedContent(i, modifier.clipToBounds(), transitionSpec = { fadeIn(tween(1000)) togetherWith fadeOut(tween(1000)) }, label = "slides") { n ->
        l.getOrNull(n)?.let { (name, b) -> Box(Modifier.fillMaxSize()) {
            Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (names) T(name, Type.num, Color.White, Modifier.align(Alignment.BottomEnd).padding(14.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = .5f)).padding(horizontal = 9.dp, vertical = 5.dp))
        } }
    }
}

// La doble exposición

@Composable
fun TwiceScreen(hub: Hub, back: () -> Unit, show: (String) -> Unit) {
    val desk = hub.twofold
    val state by desk.state.collectAsStateWithLifecycle()
    val wrong by desk.wrong.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val both = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(2)) { l -> desk.open(l) }
    var first by remember { mutableStateOf(true) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) desk.put(first, u) }
    val photos = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    val choose = { both.launch(photos) }
    val leave = { when (state) { is Bath.Empty -> back(); is Bath.Saving -> {}; is Bath.Saved -> desk.again(); else -> desk.close() } }
    BackHandler { leave() }
    AlphaTheme(true) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            when (val s = state) {
                is Bath.Empty -> TwiceDoor(rememberShow(), back, choose)
                is Bath.Opening -> Box(Modifier.fillMaxSize(), Alignment.Center) { AlphaLoader(Modifier.size(56.dp)) }
                is Bath.Failed -> TwiceWrong(s.why, leave, choose)
                is Bath.Saved -> TwiceDone(s, hub.prefs.now.printsLabel, { show(s.uri.toString()) }, { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, s.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) }, desk::again) { desk.close(); choose() }
                else -> {
                    val table by desk.table.collectAsStateWithLifecycle()
                    val ideas by desk.ideas.collectAsStateWithLifecycle()
                    var moving by remember { mutableIntStateOf(0) }
                    LaunchedEffect(moving) { if (moving > 0) { delay(160); moving = 0 } }
                    val now by rememberUpdatedState(table)
                    // Cada revelado termina antes de empezar el siguiente; los de en medio se saltan.
                    val picture by produceState<ImageBitmap?>(null) { snapshotFlow { now to (moving > 0) }.conflate().collect { (t, rough) -> if (t.a != null) value = desk.preview(t, rough).asImageBitmap() } }
                    TwiceView(table, picture, ideas, (s as? Bath.Saving)?.part, desk::sample, TwiceHands(leave, { f -> first = f; one.launch(photos) }, desk::swap, desk::wear, desk::wear, desk::weight, desk::kind, desk::flip, { x, y, z, r -> moving++; desk.move(x, y, z, r) }, desk::seek, desk::save))
                }
            }
        }
        wrong?.let { Ask(Icons.Image, say.photoNotSaved, it, say.done, desk::wrongSeen) { desk.wrongSeen() } }
    }
}

/** Todo lo que se puede hacer en la mesa. */
class TwiceHands(
    val back: () -> Unit = {}, val pick: (Boolean) -> Unit = {}, val swap: () -> Unit = {}, val wear: (Blend) -> Unit = {}, val take: (Idea) -> Unit = {}, val weight: (Float) -> Unit = {}, val kind: () -> Unit = {}, val flip: () -> Unit = {},
    val move: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> }, val seek: () -> Unit = {}, val save: () -> Unit = {},
)

@Composable
fun TwiceDoor(show: List<Pair<String, ImageBitmap>>, back: () -> Unit, choose: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    TopBar(say.twice, back)
    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Slides(show, Modifier.fillMaxWidth().aspectRatio(1.05f), true) }
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
        T(say.twiceTitle, Type.title, modifier = Modifier.padding(horizontal = 6.dp))
        T(say.twiceNote, Type.body, tones.soft, Modifier.padding(horizontal = 6.dp).padding(top = 8.dp, bottom = 20.dp))
        Primary(say.pickPhotos, choose, Modifier.fillMaxWidth(), Icons.Image)
    }
}

@Composable
private fun TwiceWrong(why: String, back: () -> Unit, choose: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    TopBar(say.twice, back)
    Column(Modifier.weight(1f).padding(horizontal = 22.dp), Arrangement.Center) { Icon(Icons.Image, null, Modifier.size(44.dp), tint = tones.soft); T(why, Type.head, modifier = Modifier.padding(top = 18.dp)) }
    Primary(say.otherPhotos, choose, Modifier.padding(16.dp).fillMaxWidth(), Icons.Image)
}

private enum class Drawer { STYLES, IDEAS, MIX }

@Composable
fun TwiceView(table: Table, picture: ImageBitmap?, ideas: Ideas?, saving: Float?, sample: suspend (Table) -> Bitmap, hands: TwiceHands) {
    val t = tones
    val a = table.a ?: return
    var drawer by rememberSaveable { mutableStateOf(if (ideas != null) Drawer.IDEAS else Drawer.STYLES) }
    var last by rememberSaveable { mutableStateOf(drawer) }
    LaunchedEffect(ideas == null) { drawer = if (ideas != null) Drawer.IDEAS else Drawer.STYLES; last = drawer }
    val blend = table.mix.blend; val mobile = !blend.solo && table.b != null
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.Back, say.back, hands.back)
            Row(Modifier.weight(1f).padding(start = 2.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                Thumb(a, say.pickPhoto(1)) { hands.pick(true) }
                if (table.b != null) IconBtn(Icons.Swap, say.swap, hands.swap, Modifier.size(40.dp), t.soft) else Spacer(Modifier.width(8.dp))
                Thumb(table.b, if (table.b == null) say.pickSecond else say.pickPhoto(2)) { hands.pick(false) }
            }
            Row(Modifier.clip(RoundedCornerShape(15.dp)).background(if (saving == null) t.accent else t.raised).press(hands.save, saving == null).heightIn(min = 44.dp).padding(horizontal = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                T(if (saving == null) say.save else "${(saving * 100).roundToInt()} %", Type.label, if (saving == null) t.onAccent else t.ink)
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            val w = minOf(maxWidth, maxHeight * a.ratio)
            Board(Modifier.size(w, w / a.ratio), picture, mobile && saving == null, hands.move)
        }
        Box(Modifier.fillMaxWidth().height(TRAY)) {
            AnimatedContent(drawer, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "drawer") { d ->
                if (d == Drawer.MIX) Turn(say.mixture, (0..10).map { "${it * 10}" }, (table.mix.weight * 10).roundToInt(), { hands.weight(it / 10f) }) { drawer = last }
                else Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(top = 12.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        val on = d == Drawer.IDEAS
                        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) t.ink else t.accent).press({ if (ideas == null) hands.seek() else { drawer = Drawer.IDEAS; last = drawer } }, role = Role.Tab).height(38.dp).padding(horizontal = 13.dp).semantics { selected = on }, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                            Icon(Icons.Aperture, null, Modifier.size(18.dp), tint = if (on) t.bg else t.onAccent); T(if (ideas == null) say.mating else say.matings, Type.chip, if (on) t.bg else t.onAccent, lines = 1)
                        }
                        Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) Color.Transparent else t.ink).press({ drawer = Drawer.STYLES; last = drawer }, role = Role.Tab).height(38.dp).padding(horizontal = 12.dp).semantics { selected = !on }, Alignment.Center) { T(say.styles, Type.chip, if (on) t.soft else t.bg, lines = 1) }
                    }
                    if (d == Drawer.IDEAS && ideas != null) { if (ideas.list.isEmpty()) Hunting(ideas) else Proofs(ideas.list, { say.blend(it.table.mix.blend) }, { it.image }, { same(it.table, table) }, blend) { hands.take(it) } }
                    // Lo que necesita dos fotos no se enseña hasta que las hay.
                    else Proofs(Blend.entries.filter { it.solo || table.b != null }, say::blend, { b -> produceState<Bitmap?>(null, b, table.a, table.b) { value = sample(look(table, b)) }.value }, { it == blend }, blend) { hands.wear(it) }
                }
            }
        }
        Row(Modifier.padding(horizontal = 12.dp).padding(top = 2.dp, bottom = 10.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Knob(Icons.Blend, say.mixture, "${(table.mix.weight * 100).roundToInt()} %", drawer == Drawer.MIX, true, Modifier.weight(1f)) { drawer = if (drawer == Drawer.MIX) last else Drawer.MIX }
            Key(Icons.Alike, say.variant, "${table.mix.kind + 1}/${blend.kinds}".takeIf { blend.kinds > 1 }, blend.kinds > 1, hands.kind)
            Key(Icons.Flip, say.flip, null, mobile, hands.flip)
        }
    }
}

/** Un botón sin nombre a la vista: lo que hace se ve en la foto en cuanto se toca. */
@Composable
private fun Key(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, value: String?, able: Boolean, tap: () -> Unit) {
    val t = tones; val c = if (able) t.ink else t.soft.copy(alpha = .5f)
    Row(Modifier.clip(RoundedCornerShape(16.dp)).background(t.surface).press(tap, able).height(50.dp).padding(horizontal = 17.dp).semantics { contentDescription = name }, Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Icon(icon, null, Modifier.size(20.dp), tint = c); if (value != null) T(value, Type.num, t.soft, lines = 1) }
}

/** La mesa con ese estilo, como quedaría al tocarlo. */
private fun look(t: Table, b: Blend) = t.copy(mix = Mix(b, b.usual), place = if (b == Blend.SILHOUETTE && t.b != null) t.a!!.negative.fill(t.b.ratio) else Place())
private fun same(a: Table, b: Table) = a.a === b.a && a.b === b.b && a.mix.blend == b.mix.blend

@Composable
private fun Thumb(s: Photo?, name: String, tap: () -> Unit) {
    val t = tones
    Box(Modifier.size(width = 52.dp, height = 40.dp).clip(RoundedCornerShape(10.dp)).then(if (s == null) Modifier.border(1.6.dp, t.soft.copy(alpha = .6f), RoundedCornerShape(10.dp)) else Modifier.background(t.surface)).press(tap).semantics { contentDescription = name }, Alignment.Center) {
        if (s != null) Image(remember(s) { s.tiny.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Icons.Plus, null, Modifier.size(20.dp))
    }
}

/** La foto. Con uno o dos dedos se coloca la segunda encima. */
@Composable
private fun Board(modifier: Modifier, picture: ImageBitmap?, mobile: Boolean, move: (Float, Float, Float, Float) -> Unit) {
    var size by remember { mutableStateOf(IntSize(1, 1)) }
    var told by rememberSaveable { mutableStateOf(false) }
    val now by rememberUpdatedState(move)
    LaunchedEffect(mobile) { if (mobile && !told) { delay(4200); told = true } }
    Box(modifier.background(Color(0xFF0C0C0D)).onSizeChanged { size = it }.pointerInput(mobile) { if (mobile) detectTransformGestures { _, pan, zoom, spin -> told = true; now(pan.x / size.width.coerceAtLeast(1), pan.y / size.height.coerceAtLeast(1), zoom, spin) } }) {
        picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        AnimatedVisibility(mobile && !told, Modifier.align(Alignment.BottomCenter).padding(12.dp), enter = fadeIn(), exit = fadeOut(tween(400))) {
            T(say.moveHint, Type.small, Color.White, Modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = .55f)).padding(horizontal = 11.dp, vertical = 6.dp))
        }
    }
}

/** Mientras la ia busca pareja, y si no la encuentra. */
@Composable
private fun Hunting(i: Ideas) = Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 22.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    if (!i.done) AlphaLoader(Modifier.size(46.dp)) else Icon(Icons.Aperture, null, Modifier.size(30.dp), tint = tones.soft)
    Column { T(if (i.done) say.noMatings else say.matingNote, if (i.done) Type.body else Type.label); i.step?.takeIf { !i.done }?.let { (n, all) -> T(say.matingStep(n, all), Type.small, tones.soft, Modifier.padding(top = 3.dp), lines = 1) } }
}

/** Las pruebas en una tira de película, cada una con su estilo impreso en el borde. Debajo, en qué consiste el elegido. */
@Composable
private fun <X : Any> Proofs(l: List<X>, name: (X) -> String, image: @Composable (X) -> Bitmap?, on: (X) -> Boolean, blend: Blend, pick: (X) -> Unit) {
    val t = tones; val tick = rememberTick(); val state = rememberLazyListState()
    Column {
        LazyRow(Modifier.fillMaxWidth().background(Base), state) {
            itemsIndexed(l) { _, x ->
                val picked = on(x)
                Column(Modifier.width(128.dp).focused(picked, 20.dp, 11.dp, 3.dp).drawBehind { holes(size.height - 8.dp.toPx(), 9) }.clickable(role = Role.RadioButton) { tick(true); pick(x) }.semantics(mergeDescendants = true) { selected = picked; contentDescription = name(x) }) {
                    T(name(x), Type.num.copy(fontSize = 11.sp, lineHeight = 14.sp), Color(0xFFFF8A55), Modifier.padding(horizontal = 8.dp).padding(top = 3.dp).height(17.dp), lines = 1)
                    Box(Modifier.padding(horizontal = 3.dp).fillMaxWidth().aspectRatio(1.55f).clip(RoundedCornerShape(3.dp)).background(Color.Black)) { image(x)?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                    Spacer(Modifier.height(11.dp))
                }
            }
        }
        T(say.blendNote(blend), Type.small, t.soft, Modifier.padding(horizontal = 18.dp).padding(top = 5.dp), lines = 1)
    }
}

@Composable
fun TwiceDone(s: Bath.Saved, folder: String, open: () -> Unit, share: () -> Unit, back: () -> Unit, other: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    TopBar(null, back)
    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Image(remember(s) { s.image.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 14.dp)) {
        T(say.photoSaved, Type.title, modifier = Modifier.padding(horizontal = 6.dp))
        T(s.name, Type.label, modifier = Modifier.padding(horizontal = 6.dp).padding(top = 10.dp), lines = 2)
        T(say.videoSavedIn(folder) + ", " + sizeText(s.size), Type.body, tones.soft, Modifier.padding(horizontal = 6.dp).padding(top = 2.dp, bottom = 22.dp))
        Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) { Quiet(say.sharePhoto, share, Modifier.weight(1f)); Primary(say.openPhoto, open, Modifier.weight(1f)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Quiet(say.keepEditing, back, Modifier.weight(1f)); Quiet(say.otherPhotos, other, Modifier.weight(1f)) }
    }
}
