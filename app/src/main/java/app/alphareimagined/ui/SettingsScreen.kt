package app.alphareimagined.ui

import androidx.compose.runtime.produceState
import app.alphareimagined.data.SavedCamera
import app.alphareimagined.data.Squeeze
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.graphics.vector.ImageVector
import app.alphareimagined.data.UsbAccess
import app.alphareimagined.core.Tongue
import app.alphareimagined.core.say
import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Here
import app.alphareimagined.Hub
import app.alphareimagined.Tidying
import app.alphareimagined.Updating
import app.alphareimagined.data.PairMode
import app.alphareimagined.data.Settings
import app.alphareimagined.data.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(top = 26.dp)) {
    T(title, Type.head, modifier = Modifier.padding(start = 8.dp, bottom = 10.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tones.surface).padding(vertical = 4.dp), content = content)
}

/** Ajuste con dos o tres opciones a la vista. */
@Composable
private fun Choice(icon: ImageVector, title: String, note: String?, options: @Composable () -> Unit) = Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Lead(icon)
        Column { T(title, Type.label); if (note != null) T(note, Type.small, tones.soft, Modifier.padding(top = 2.dp)) }
    }
    Box(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(18.dp)).background(tones.bg)) { options() }
}

@Composable
fun SettingsScreen(hub: Hub, back: () -> Unit, tidy: () -> Unit, open: (Screen) -> Unit, albums: () -> Unit) {
    var gathering by remember { mutableStateOf(false) }
    if (gathering) GatherSheet(hub, { gathering = false }, albums)
    val s by hub.prefs.flow.collectAsStateWithLifecycle()
    val count by hub.savedCount.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val sample by produceState<Squeeze.Sample?>(null) { value = hub.sample() }
    BackHandler { back() }
    val media = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) { hub.prefs.update { it.copy(matchGallery = true) }; hub.rescan() }
    }
    val lessons by hub.curator.lessons.collectAsStateWithLifecycle()
    val glances by hub.curator.glances.collectAsStateWithLifecycle()
    val here by hub.looks.here.collectAsStateWithLifecycle()
    val mine by hub.looks.mine.collectAsStateWithLifecycle()
    SettingsView(s, count, back, { f -> hub.prefs.update(f) }, { on ->
        if (!on) hub.prefs.update { it.copy(matchGallery = false) }
        else media.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
    }, hub::forgetSaved, sample, Recognition(hub.curator.able, glances.size, hub::recognize, hub.curator::forget, lessons.size, hub.curator::forgetLessons), tidy, { Updates(hub) }, hub.looks.packs.filter { it.id in here }.sumOf { it.looks.size } + mine.size to hub.looks.packs.sumOf { it.looks.size } + mine.size, open) { gathering = true }
}

/** El reconocimiento de fotos: si este móvil puede, cuántas lleva, y cómo encenderlo o borrarlo. */
class Recognition(val able: Boolean = true, val count: Int = 0, val turn: (Boolean) -> Unit = {}, val forget: () -> Unit = {}, val lessons: Int = 0, val unlearn: () -> Unit = {})

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsView(s: Settings, count: Int, back: () -> Unit, set: ((Settings) -> Settings) -> Unit, match: (Boolean) -> Unit, forget: () -> Unit, sample: Squeeze.Sample? = null, eyes: Recognition = Recognition(), tidy: () -> Unit = {}, update: @Composable () -> Unit = { UpdateRow(null, false, {}, {}) }, luts: Pair<Int, Int> = 0 to 100, open: (Screen) -> Unit = {}, gather: () -> Unit = {}) {
    val t = tones
    val context = LocalContext.current
    var folders by remember { mutableStateOf(false) }
    var films by remember { mutableStateOf(false) }
    var prints by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    var blinding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<SavedCamera?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            set { it.copy(folder = uri.toString()) }
        }
    }
    Column(Modifier.fillMaxSize().background(t.bg).statusBarsPadding()) {
        TopBar(say.settings, back)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 30.dp)) {
            Section(say.saving) {
                Row2(say.folder, s.folderLabel, { folders = true }, Icons.Folder)
                Row2(say.filmsFolder, s.filmsLabel, { films = true }, Icons.Film)
                Row2(say.printsFolder, s.printsLabel, { prints = true }, Icons.Blend)
                SwitchRow(say.dayFolders, say.dayFoldersNote, s.dayFolders, Icons.Calendar) { v -> set { it.copy(dayFolders = v) } }
                Choice(Icons.Pair, say.pairs, null) { Segments(listOf(Triple(PairMode.BOTH, say.pairBoth, null), Triple(PairMode.JPEG, say.pairJpg, null), Triple(PairMode.RAW, say.pairRaw, null)), s.pair, { v -> set { it.copy(pair = v) } }) }
                Compression(s.quality, sample) { v -> set { it.copy(quality = v) } }
            }
            Section(say.sync) {
                SwitchRow(say.skipCopies, say.skipCopiesNote, s.skipDuplicates, Icons.Sync) { v -> set { it.copy(skipDuplicates = v) } }
                SwitchRow(say.matchGallery, say.matchGalleryNote, s.matchGallery, Icons.Search, match)
                if (Here.GATHER) Row2(say.gather, say.gatherNote, gather, Icons.Gather)
                Row2(say.forget, say.forgetNote(say.files(count)), { forgetting = true }, Icons.Clock, {})
            }
            Section(say.recognition) {
                if (eyes.able) SwitchRow(say.recognize, say.recognizeNote, s.recognize, Icons.Subjects, eyes.turn) else Row2(say.recognize, say.recognizeUnable, null, Icons.Subjects) {}
                if (Here.TIDY) Row2(say.tidy, say.tidyNote, tidy, Icons.Alike)
                if (eyes.lessons > 0) Row2(say.forgetTaught, say.taught(eyes.lessons), eyes.unlearn, Icons.Pencil, {})
                if (eyes.count > 0) Row2(say.recognized, say.photos(eyes.count), { blinding = true }, Icons.Trash, {})
            }
            Section(say.connection) {
                SwitchRow(say.autoConnect, say.autoConnectNote, s.autoConnect, Icons.Camera) { v -> set { it.copy(autoConnect = v) } }
                SwitchRow(say.releaseWifi, say.releaseWifiNote, s.releaseWifi, Icons.Wifi) { v -> set { it.copy(releaseWifi = v) } }
                if (Here.DISK) Choice(Icons.Cable, say.usbAccess, say.usbAccessNote) {
                    Segments(listOf(Triple(UsbAccess.AUTO, say.usbAuto, null), Triple(UsbAccess.DIRECT, say.usbDirect, null), Triple(UsbAccess.SYSTEM, say.usbSystem, null)), s.usb, { v -> set { it.copy(usb = v) } })
                }
                for (c in s.cameras) Row2(c.model, c.ssid, null, Icons.Camera) {
                    IconBtn(Icons.Close, say.forgetCamera(c.model), { removing = c }, tint = t.soft)
                }
            }
            Section(say.storage) {
                Row2(say.luts, say.lutsHave(luts.first, luts.second), { open(Screen.Looks) }, Icons.Lut)
                Row2(say.storage, say.storageRow, { open(Screen.Storage) }, Icons.Card)
            }
            Section(say.application) {
                Choice(Icons.Globe, say.language, null) { Segments(Tongue.entries.map { Triple(it, it.title, null) }, s.language, { v -> set { it.copy(language = v) } }) }
                Choice(Icons.Theme, say.theme, null) { Segments(listOf(Triple(ThemeMode.SYSTEM, say.themeSystem, null), Triple(ThemeMode.LIGHT, say.themeLight, null), Triple(ThemeMode.DARK, say.themeDark, null)), s.theme, { v -> set { it.copy(theme = v) } }) }
                SwitchRow(say.keepScreen, null, s.keepScreen, Icons.Phone) { v -> set { it.copy(keepScreen = v) } }
                SwitchRow(say.haptics, null, s.haptics, Icons.Vibrate) { v -> set { it.copy(haptics = v) } }
                SwitchRow(say.sounds, say.soundsNote, s.sounds, Icons.Sound) { v -> set { it.copy(sounds = v) } }
                Row2(say.shareLog, say.shareLogNote, rememberReport(), Icons.Log)
                if (Here.UPDATES) update()
            }
            T(say.about, Type.small, t.soft, Modifier.padding(start = 8.dp, top = 26.dp))
            Credits()
        }
    }
    removing?.let { c -> Ask(Icons.Camera, say.removeCamera(c.model), say.removeCameraNote, say.remove, { removing = null }) { set { it.copy(cameras = it.cameras - c) } } }
    if (blinding) Ask(Icons.Subjects, say.forgetRecognized, say.forgetRecognizedNote, say.forgetYes, { blinding = false }, eyes.forget)
    if (forgetting) Ask(Icons.Clock, say.forgetSure, say.forgetSureNote, say.forgetYes, { forgetting = false }, forget)
    if (films) Whither(say.filmsFolder, s.films, s.filmsLabel, Settings.FILMS_FOLDER to say.filmsDefault, { films = false }) { f -> set { it.copy(films = f) } }
    if (prints) Whither(say.printsFolder, s.prints, s.printsLabel, Settings.PRINTS_FOLDER to say.printsDefault, { prints = false }) { f -> set { it.copy(prints = f) } }
    if (folders) ModalBottomSheet({ folders = false }, containerColor = t.surface, contentColor = t.ink, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            T(say.whereToSave, Type.title, modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 8.dp))
            for ((path, note) in listOfNotNull(Settings.DEFAULT_FOLDER to say.folderDefault, if (Here.FOLDERS) Settings.PICTURES_FOLDER to say.folderPictures else null))
                Row2(Settings.plain(path), note, { set { it.copy(folder = path) }; folders = false }) { if (s.folder == path) Icon(Icons.Check, null, Modifier.size(22.dp), tint = t.accentInk) }
            if (Here.FOLDERS) Row2(say.folderOther, if (s.isTree) s.folderLabel else say.folderOtherNote, { folders = false; pick.launch(null) }) {
                Icon(if (s.isTree) Icons.Check else Icons.Next, null, Modifier.size(22.dp), tint = if (s.isTree) t.accentInk else t.soft)
            }
        }
    }
}

/** Dónde va lo que se exporta: su álbum, junto a las fotos de la cámara o cualquier otra carpeta. */
@Composable
private fun Whither(title: String, now: String, label: String, own: Pair<String, String>, close: () -> Unit, set: (String) -> Unit) {
    val t = tones; val context = LocalContext.current; val tree = now.startsWith("content://")
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION); set(uri.toString()) }
        close()
    }
    Sheet(close) {
        T(title, Type.title, modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 8.dp))
        for ((path, note) in listOf(own, Settings.DEFAULT_FOLDER to say.filmsBeside)) Row2(Settings.plain(path), note, { set(path); close() }) { if (now == path) Icon(Icons.Check, null, Modifier.size(22.dp), tint = t.accentInk) }
        if (Here.FOLDERS) Row2(say.folderOther, if (tree) label else say.folderOtherNote, { pick.launch(null) }) { Icon(if (tree) Icons.Check else Icons.Next, null, Modifier.size(22.dp), tint = if (tree) t.accentInk else t.soft) }
    }
}

@Composable
private fun Updates(hub: Hub) {
    val s by hub.updater.flow.collectAsStateWithLifecycle()
    val copying by hub.transfers.active.collectAsStateWithLifecycle()
    val tidying by hub.tidier.flow.collectAsStateWithLifecycle()
    val lab by hub.lab.state.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { hub.updater.near(true); onDispose { hub.updater.near(false) } }
    UpdateRow(s, copying || tidying is Tidying.Working || lab.let { hub.lab.busy } || hub.twofold.busy, hub.updater::next, hub.updater::stop)
}

/** La versión y, en la misma fila, todo lo que pasa al actualizarla. */
@Composable
fun UpdateRow(s: Updating?, busy: Boolean, next: () -> Unit, stop: () -> Unit) {
    val t = tones
    val e = when (s) { is Updating.Fresh -> s.edition; is Updating.Loading -> s.edition; is Updating.Ready -> s.edition; is Updating.Installing -> s.edition; is Updating.Failed -> s.edition; else -> null }
    val note = when (s) {
        null -> say.updateCheck
        Updating.Checking -> say.updateChecking
        Updating.Latest -> say.updateLatest
        is Updating.Fresh -> say.updateGet(sizeText(s.edition.size))
        is Updating.Loading -> say.updateLoading("${s.done / 1_000_000}", sizeText(s.edition.size))
        is Updating.Ready -> if (busy) say.updateBusy else say.updateReady
        is Updating.Installing -> say.updateInstalling
        is Updating.Failed -> s.why
    }
    val still = s == Updating.Checking || s is Updating.Loading
    Row(Modifier.fillMaxWidth().clickable(enabled = !still, onClick = next).animateContentSize().semantics { liveRegion = LiveRegionMode.Polite }.heightIn(min = 68.dp).padding(start = 18.dp, end = if (s is Updating.Loading) 8.dp else 18.dp), verticalAlignment = Alignment.CenterVertically) {
        // La propia α, que se pone en marcha mientras hay algo que esperar.
        Box(Modifier.padding(end = 16.dp).size(24.dp)) { if (still || s is Updating.Installing) AlphaLoader(Modifier.fillMaxSize(), 1.05f) else AlphaMark(Modifier.fillMaxSize(), t.soft) }
        Column(Modifier.weight(1f).padding(vertical = 14.dp)) {
            T(if (s is Updating.Fresh) say.versionOut(s.edition.name) else say.version(e?.name ?: app.alphareimagined.BuildConfig.VERSION_NAME), Type.label)
            T(note, Type.small, if (s is Updating.Failed) t.accentInk else t.soft, Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(14.dp))
        // Todo cabe en el mismo hueco, para que la fila no se mueva al cambiar.
        Box(Modifier.heightIn(min = 24.dp).widthIn(min = 24.dp), Alignment.CenterEnd) {
            when (s) {
                null -> Icon(Icons.Next, null, Modifier.size(20.dp), tint = t.soft)
                Updating.Checking, is Updating.Installing -> {}
                Updating.Latest -> Icon(Icons.Check, null, Modifier.size(22.dp), tint = t.accentInk)
                is Updating.Fresh -> Icon(Icons.Download, null, Modifier.size(24.dp), tint = t.accent)
                is Updating.Loading -> T("${(s.fraction * 100).toInt()} %", Type.num, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = say.updateStop, role = Role.Button, onClick = stop).padding(horizontal = 10.dp, vertical = 13.dp))
                is Updating.Ready -> if (!busy) Icon(Icons.Check, null, Modifier.size(22.dp), tint = t.accent)
                is Updating.Failed -> Icon(Icons.Sync, null, Modifier.size(22.dp), tint = t.soft)
            }
        }
    }
}

@Composable
fun Credits() = Column(Modifier.fillMaxWidth().padding(top = 34.dp, bottom = 6.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
    val t = tones
    AlphaMark(Modifier.padding(bottom = 10.dp).size(38.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        T(say.madeWith, Type.small, t.soft); Icon(Icons.Heart, say.love, Modifier.size(15.dp), tint = t.accent); T(say.madeBy, Type.small, t.soft)
    }
    T("Sami González Kamel", Type.label)
    val links = LocalUriHandler.current
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = say.openSite("Sami"), role = Role.Button) { runCatching { links.openUri("https://samilososami.com") } }.heightIn(min = 40.dp).padding(horizontal = 14.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) { T("@samilososami", Type.chip, t.accentInk); Icon(Icons.Out, null, Modifier.size(16.dp), tint = t.accentInk) }
    T(say.madeAnd("Claude (Opus 5.6)"), Type.small, t.soft)
}
