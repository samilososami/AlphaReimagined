package app.alphareimagined.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Hub
import app.alphareimagined.data.PairMode
import app.alphareimagined.data.Settings
import app.alphareimagined.data.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(top = 26.dp)) {
    T(title, Type.head, modifier = Modifier.padding(start = 8.dp, bottom = 10.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(tones.surface).padding(vertical = 4.dp), content = content)
}

@Composable
fun SettingsScreen(hub: Hub, back: () -> Unit) {
    val s by hub.prefs.flow.collectAsStateWithLifecycle()
    val count by hub.savedCount.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var cache by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { cache = withContext(Dispatchers.IO) { hub.images.diskSize() } }
    BackHandler { back() }
    val media = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) { hub.prefs.update { it.copy(matchGallery = true) }; hub.rescan() }
    }
    SettingsView(s, count, cache, back, { f -> hub.prefs.update(f) }, { on ->
        if (!on) hub.prefs.update { it.copy(matchGallery = false) }
        else media.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
    }, hub::forgetSaved) { scope.launch { withContext(Dispatchers.IO) { hub.images.clear() }; cache = 0 } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsView(s: Settings, count: Int, cache: Long, back: () -> Unit, set: ((Settings) -> Settings) -> Unit, match: (Boolean) -> Unit, forget: () -> Unit, clearCache: () -> Unit) {
    val t = tones
    val context = LocalContext.current
    var folders by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            set { it.copy(folder = uri.toString()) }
        }
    }
    Column(Modifier.fillMaxSize().background(t.bg).statusBarsPadding()) {
        TopBar("Ajustes", back)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 30.dp)) {
            Section("Guardado") {
                Row2("Carpeta", s.folderLabel, { folders = true })
                SwitchRow("Una subcarpeta por día", "Cada día sale como un álbum aparte", s.dayFolders) { v -> set { it.copy(dayFolders = v) } }
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    T("Si hay RAW y JPG de la misma foto", Type.label, modifier = Modifier.padding(bottom = 10.dp))
                    Box(Modifier.clip(RoundedCornerShape(18.dp)).background(t.bg)) {
                        Segments(listOf(Triple(PairMode.BOTH, "Los dos", null), Triple(PairMode.JPEG, "Solo JPG", null), Triple(PairMode.RAW, "Solo RAW", null)), s.pair, { v -> set { it.copy(pair = v) } })
                    }
                }
            }
            Section("Sincronización") {
                SwitchRow("No repetir archivos", "Recuerda cada foto que guardas, venga por cable o por Wi-Fi. Si la borras de la galería, vuelve a contar como nueva.", s.skipDuplicates) { v -> set { it.copy(skipDuplicates = v) } }
                SwitchRow("Reconocer las que ya tenía", "Compara con toda tu galería por nombre y tamaño. Pide permiso para leer tus fotos.", s.matchGallery, match)
                Row2(if (sure) "Toca otra vez para confirmar" else "Olvidar lo descargado", if (sure) "Las fotos no se borran, solo el registro" else "${files(count)} en el registro", { if (sure) { forget(); sure = false } else sure = true }, {})
            }
            Section("Conexión") {
                SwitchRow("Entrar sola en la última cámara", "Al elegir Wi-Fi, intenta conectar con la que usaste la última vez", s.autoConnect) { v -> set { it.copy(autoConnect = v) } }
                SwitchRow("Soltar el Wi-Fi al acabar", "Cierra la conexión cuando termina la descarga y ahorra batería a la cámara", s.releaseWifi) { v -> set { it.copy(releaseWifi = v) } }
                for (c in s.cameras) Row2(c.model, c.ssid, null) {
                    IconBtn(Icons.Close, "Olvidar ${c.model}", { set { it.copy(cameras = it.cameras - c) } }, tint = t.soft)
                }
            }
            Section("Aplicación") {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    T("Tema", Type.label, modifier = Modifier.padding(bottom = 10.dp))
                    Box(Modifier.clip(RoundedCornerShape(18.dp)).background(t.bg)) {
                        Segments(listOf(Triple(ThemeMode.SYSTEM, "Sistema", null), Triple(ThemeMode.LIGHT, "Claro", null), Triple(ThemeMode.DARK, "Oscuro", null)), s.theme, { v -> set { it.copy(theme = v) } })
                    }
                }
                SwitchRow("Pantalla encendida al descargar", null, s.keepScreen) { v -> set { it.copy(keepScreen = v) } }
                SwitchRow("Vibración", null, s.haptics) { v -> set { it.copy(haptics = v) } }
                Row2("Enviar registro de conexión", "Si la cámara no conecta o no salen fotos, dice exactamente qué ha pasado", rememberReport())
                Row2("Vaciar vistas previas", if (cache == 0L) "No ocupan nada" else "Ocupan ${sizeText(cache)}", clearCache, {})
            }
            T("Alpha Reimagined ${app.alphareimagined.BuildConfig.VERSION_NAME}. Proyecto independiente, sin relación con Sony.", Type.small, t.soft, Modifier.padding(start = 8.dp, top = 26.dp))
        }
    }
    if (folders) ModalBottomSheet({ folders = false }, containerColor = t.surface, contentColor = t.ink, shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            T("Dónde guardarlas", Type.title, modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 8.dp))
            for ((path, note) in listOf(Settings.DEFAULT_FOLDER to "Recomendada. Sale como álbum propio junto a tus fotos", Settings.PICTURES_FOLDER to "Igual, pero en la carpeta de imágenes"))
                Row2(path, note, { set { it.copy(folder = path) }; folders = false }) { if (s.folder == path) Icon(Icons.Check, null, Modifier.size(22.dp), tint = t.accentInk) }
            Row2("Otra carpeta", if (s.isTree) s.folderLabel else "Elige cualquiera del móvil o de la tarjeta SD", { folders = false; pick.launch(null) }) {
                Icon(if (s.isTree) Icons.Check else Icons.Next, null, Modifier.size(22.dp), tint = if (s.isTree) t.accentInk else t.soft)
            }
        }
    }
}
