package app.alphareimagined.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Here
import app.alphareimagined.Hub
import app.alphareimagined.core.Album
import app.alphareimagined.core.Shelves
import app.alphareimagined.core.say
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Copias de un álbum que ya están en el móvil. [album] es null en la carpeta principal. */
data class Stack(val album: Album?, val uris: List<String>)

@Composable
fun AlbumsScreen(hub: Hub, back: () -> Unit, open: (Screen) -> Unit, show: (String?) -> Unit) {
    val aside by hub.attic.items.collectAsStateWithLifecycle()
    val shelves by hub.shelves.collectAsStateWithLifecycle()
    val count by hub.savedCount.collectAsStateWithLifecycle()
    val saved by hub.saved.collectAsStateWithLifecycle()
    val stacks by produceState<List<Stack>?>(null, shelves, count, saved) { value = hub.stacks() }
    var edit by remember { mutableStateOf<Album?>(null) }
    BackHandler { back() }
    AlbumsView(stacks, shelves, back, { edit = it }, show, { if (Here.TIDY) TidyStrip(aside.size, remember(aside) { hub.attic.length }, { open(Screen.Tidy) }) { open(Screen.Aside) } }) { uris -> uris.take(3).forEachIndexed { i, u -> Copy(u, i) } }
    edit?.let { a -> EditAlbumSheet(a, shelves, { edit = null }, { hub.renameAlbum(a, it) }) { hub.dropAlbum(a) } }
}

@Composable
fun AlbumsView(stacks: List<Stack>?, shelves: Shelves, back: () -> Unit, edit: (Album) -> Unit, show: (String?) -> Unit, head: @Composable () -> Unit = {}, pile: @Composable androidx.compose.foundation.layout.BoxScope.(List<String>) -> Unit) {
    val t = tones
    Column(Modifier.fillMaxSize().background(t.bg).statusBarsPadding()) {
        TopBar(say.albums, back)
        if (stacks != null) LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (stacks.any { it.uris.isNotEmpty() }) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { head() }
            items(stacks, { it.album?.id ?: 0L }) { s ->
                Column(Modifier.animateItem()) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1.08f).press({ show(s.uris.firstOrNull()) }), Alignment.Center) {
                        if (s.uris.isEmpty()) Box(Modifier.fillMaxSize(.84f).clip(RoundedCornerShape(12.dp)).background(t.surface), Alignment.Center) { Icon(Icons.Folder, null, tint = t.soft) }
                        else pile(s.uris)
                    }
                    Row(Modifier.padding(start = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            T(s.album?.name ?: say.mainFolder, Type.label, lines = 2)
                            val days = s.album?.let { shelves.daysOf(it.id).size } ?: 0
                            T(if (days > 0) say.albumWithDays(say.files(s.uris.size), days) else say.files(s.uris.size), Type.small, t.soft)
                        }
                        s.album?.let { a -> IconBtn(Icons.Pencil, say.renameAlbum + ", " + a.name, { edit(a) }, tint = t.soft) }
                    }
                }
            }
            if (shelves.albums.isEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { T(say.albumsEmpty, Type.small, t.soft, Modifier.padding(horizontal = 6.dp)) }
        }
    }
}

/** Una copia en papel de las apiladas, la primera arriba del todo. */
@Composable
private fun Copy(uri: String, i: Int) {
    val t = tones
    val cr = LocalContext.current.contentResolver
    val bmp by produceState<Bitmap?>(null, uri) { value = withContext(Dispatchers.IO) { runCatching { cr.loadThumbnail(Uri.parse(uri), Size(420, 420), null) }.getOrNull() } }
    Box(Modifier.zIndex(-i.toFloat()).fillMaxSize(.84f).fan(i).background(t.raised).padding(5.dp).clip(RoundedCornerShape(8.dp)).background(t.surface)) {
        bmp?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** Abanico de la pila: cada copia, un poco girada. */
internal fun Modifier.fan(i: Int) = graphicsLayer {
    rotationZ = i * (if (i % 2 == 0) -4f else 5f); translationX = i * 5.dp.toPx() * (if (i % 2 == 0) -1 else 1)
    shadowElevation = 3.dp.toPx(); shape = RoundedCornerShape(12.dp); clip = true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Sheet(close: () -> Unit, content: @Composable () -> Unit) = ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = tones.surface, contentColor = tones.ink, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
    Column(Modifier.navigationBarsPadding().imePadding().padding(bottom = 14.dp)) { content() }
}

/** Elegir álbum para lo seleccionado, o crear uno. [now] son los álbumes en los que ya está. */
@Composable
fun AlbumSheet(shelves: Shelves, now: Set<Album>, days: Boolean, close: () -> Unit, pick: (Long?, String?) -> Unit) = Sheet(close) { AlbumChoice(shelves, now, days) { id, name -> pick(id, name); close() } }

@Composable
fun AlbumChoice(shelves: Shelves, now: Set<Album>, days: Boolean, pick: (Long?, String?) -> Unit) {
    val t = tones
    var name by remember { mutableStateOf("") }
    val ready = Shelves.clean(name) != null
    T(say.addToAlbum, Type.title, modifier = Modifier.padding(horizontal = 22.dp))
    T(if (days) say.albumDaysNote else say.albumShotsNote, Type.small, t.soft, Modifier.padding(horizontal = 22.dp).padding(top = 6.dp, bottom = 14.dp))
    Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        NameField(name, say.newAlbum, Modifier.weight(1f), { if (ready) pick(null, name) }) { name = it }
        Primary(say.create, { pick(null, name) }, enabled = ready)
    }
    LazyColumn(Modifier.padding(top = 8.dp).heightIn(max = 340.dp)) {
        items(shelves.albums, { it.id }) { a ->
            Row2(a.name, null, { pick(a.id, null) }, Icons.Folder) { Icon(if (a in now) Icons.Check else Icons.Next, null, tint = if (a in now) t.accentInk else t.soft) }
        }
        if (now.isNotEmpty()) item { Row2(say.removeFromAlbum, null, { pick(null, null) }, Icons.Close, {}) }
    }
}

@Composable
fun EditAlbumSheet(a: Album, shelves: Shelves, close: () -> Unit, rename: (String) -> Unit, drop: () -> Unit) = Sheet(close) { AlbumEditor(a, shelves, { rename(it); close() }) { drop(); close() } }

@Composable
fun AlbumEditor(a: Album, shelves: Shelves, rename: (String) -> Unit, drop: () -> Unit) {
    val t = tones
    var name by remember { mutableStateOf(a.name) }
    var asking by remember { mutableStateOf(false) }
    val clean = Shelves.clean(name)
    val taken = shelves.albums.any { it.id != a.id && it.name.equals(clean, true) }
    val ready = clean != null && !taken && clean != a.name
    T(say.renameAlbum, Type.title, modifier = Modifier.padding(horizontal = 22.dp).padding(bottom = 14.dp))
    Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        NameField(name, say.albumName, Modifier.weight(1f), { if (ready) rename(name) }) { name = it }
        Primary(say.save, { rename(name) }, enabled = ready)
    }
    if (taken) T(say.albumTaken, Type.small, t.accentInk, Modifier.padding(horizontal = 22.dp).padding(top = 8.dp))
    if (asking) Ask(Icons.Trash, say.deleteAlbumSure(a.name), say.deleteAlbumNote, say.delete, { asking = false }, drop)
    Box(Modifier.padding(top = 8.dp)) { Row2(say.deleteAlbum, say.deleteAlbumNote, { asking = true }, Icons.Trash, {}) }
}

@Composable
private fun NameField(value: String, hint: String, modifier: Modifier, done: () -> Unit, onChange: (String) -> Unit) {
    val t = tones
    BasicTextField(value, { onChange(it.take(60)) }, modifier.semantics { contentDescription = hint }, singleLine = true, textStyle = Type.label.copy(color = t.ink), cursorBrush = SolidColor(t.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { done() })) { inner ->
        Box(Modifier.clip(RoundedCornerShape(18.dp)).background(t.raised).heightIn(min = 56.dp).padding(horizontal = 18.dp), Alignment.CenterStart) {
            if (value.isEmpty()) T(hint, Type.label, t.soft)
            inner()
        }
    }
}
