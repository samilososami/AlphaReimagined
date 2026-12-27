package app.alphareimagined.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Hub
import app.alphareimagined.core.Gamma
import app.alphareimagined.core.Plate
import app.alphareimagined.core.say
import app.alphareimagined.data.Fetching
import app.alphareimagined.data.Look
import app.alphareimagined.data.Pack
import kotlinx.coroutines.launch

/** La estantería: cada paquete, en una tira con todos sus LUTs puestos sobre una foto de uno. */
@Composable
fun LooksScreen(hub: Hub, back: () -> Unit) {
    val here by hub.looks.here.collectAsStateWithLifecycle()
    val coming by hub.looks.coming.collectAsStateWithLifecycle()
    val mine by hub.looks.mine.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var told by remember { mutableStateOf<String?>(null) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> if (l.isNotEmpty()) scope.launch { told = say.imported(hub.looks.add(l)) } }
    BackHandler { back() }
    LooksView(hub.looks.packs, here, coming, mine, rememberSampler(hub), remember(here, mine) { hub.looks.size }, told, back, hub.looks::get, hub.looks::stop, { hub.looks.drop(it) }, { import.launch(arrayOf("*/*")) }, hub.looks::feed, hub.looks::remove)
}

@Composable
fun LooksView(
    packs: List<Pack>, here: Set<String>, coming: Map<String, Fetching>, mine: List<Look>, plate: Plate?, size: Long, told: String?, back: () -> Unit,
    get: (List<Pack>) -> Unit, stop: (String) -> Unit, drop: (List<String>) -> Unit, import: () -> Unit, feed: (Look, Gamma) -> Unit, remove: (Look) -> Unit,
) {
    val t = tones
    var dropping by remember { mutableStateOf<List<String>?>(null) }
    var editing by remember { mutableStateOf<Look?>(null) }
    val left = packs.filter { it.id !in here && coming[it.id].let { c -> c == null || c.why != null } }
    val have = packs.filter { it.id in here }.sumOf { it.looks.size } + mine.size
    Column(Modifier.fillMaxSize().background(t.bg).statusBarsPadding()) {
        TopBar(say.luts, back)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                Column(Modifier.padding(horizontal = 14.dp).padding(top = 6.dp, bottom = 8.dp)) {
                    T(say.lutsHave(have, packs.sumOf { it.looks.size } + mine.size), Type.title, modifier = Modifier.padding(horizontal = 8.dp))
                    if (size > 0) T(sizeText(size), Type.body, t.soft, Modifier.padding(horizontal = 8.dp).padding(top = 3.dp))
                    Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
                        Quiet(say.importLut, import, Modifier.weight(1f))
                        if (left.isNotEmpty()) Primary(say.getAll, { get(left) }, Modifier.weight(1f))
                        else if (here.isNotEmpty() && coming.isEmpty()) Quiet(say.deleteAll, { dropping = packs.map { it.id } }, Modifier.weight(1f))
                    }
                    T(told ?: (say.importLutNote + if (left.isNotEmpty()) ". " + say.getAll + ": " + sizeText(left.sumOf { it.size }) else ""), Type.small, if (told != null) t.accentInk else t.soft, Modifier.padding(horizontal = 8.dp).padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
            if (mine.isNotEmpty()) item("mine") { Rack(say.myLuts, say.lutsIn(mine.size), mine, plate, true, { editing = it }) {} }
            items(packs, { it.id }) { p ->
                val c = coming[p.id]; val on = p.id in here
                Rack(say.packName(p.id), c?.why ?: (say.lutsIn(p.looks.size) + ", " + sizeText(p.size)), p.looks, plate, on, null) {
                    when {
                        on -> IconBtn(Icons.Trash, say.deletePack + ", " + say.packName(p.id), { dropping = listOf(p.id) }, tint = t.soft)
                        c != null && c.why == null -> T("${(c.done * 100 / p.size).toInt()} %", Type.num, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = say.updateStop, role = Role.Button) { stop(p.id) }.heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 15.dp))
                        else -> IconBtn(Icons.Download, say.getPack + ", " + say.packName(p.id), { get(listOf(p)) }, tint = t.accent)
                    }
                }
            }
            item { Sources(packs) }
        }
    }
    dropping?.let { l -> val one = l.singleOrNull(); Ask(Icons.Trash, if (one != null) say.deletePackSure(say.packName(one)) else say.deleteAllSure(say.luts), say.deletePackNote, say.delete, { dropping = null }) { drop(l) } }
    editing?.let { k ->
        Sheet({ editing = null }) {
            T(k.name, Type.title, modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 4.dp))
            T(say.madeFor, Type.small, t.soft, Modifier.padding(horizontal = 18.dp).padding(top = 6.dp))
            for (g in Gamma.entries.sortedBy { it == Gamma.PLAIN }) Row2(if (g.log) g.title else "Rec.709", if (g.log) g.gamut else null, { feed(k, g); editing = null }, Icons.Curve) { if (g == k.mini.takes) Icon(Icons.Check, null, Modifier.size(22.dp), tint = t.accentInk) }
            Row2(say.deleteLut, null, { remove(k); editing = null }, Icons.Trash, {})
        }
    }
}

/** Un paquete en su tira. Los que no están se ven igual, algo más apagados. */
@Composable
private fun Rack(name: String, note: String, looks: List<Look>, plate: Plate?, on: Boolean, tap: ((Look) -> Unit)?, end: @Composable () -> Unit) {
    val lit by animateFloatAsState(if (on) 1f else .62f, label = "lit")
    Column(Modifier.padding(top = 16.dp)) {
        Row(Modifier.padding(start = 22.dp, end = 10.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T(name, Type.head, lines = 1); T(note, Type.small, tones.soft) }
            end()
        }
        LazyRow(Modifier.padding(top = 6.dp).fillMaxWidth().background(Base)) {
            itemsIndexed(looks, { _, k -> k.id }) { i, k -> Box(Modifier.then(if (tap != null) Modifier.clickable(role = Role.Button) { tap(k) } else Modifier)) { Contact(k, i, plate, Modifier.padding(0.dp), 118.dp); if (lit < 1f) Box(Modifier.matchParentSize().background(Base.copy(alpha = 1 - lit))) } }
        }
    }
}

/** De quién es cada LUT. Es lo que piden sus licencias, y es de justicia. */
@Composable
private fun Sources(packs: List<Pack>) {
    val t = tones
    val links = LocalUriHandler.current
    val makers = remember(packs) { packs.flatMap { it.looks }.mapNotNull { it.maker }.distinct() }
    Column(Modifier.padding(horizontal = 22.dp).padding(top = 34.dp)) {
        T(say.byLicence, Type.small, t.soft, Modifier.padding(bottom = 8.dp))
        for (m in makers) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = say.openSite(m.name), role = Role.Button) { runCatching { links.openUri(m.page) } }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 5.dp)) { T(m.name, Type.chip); T(m.licence, Type.small, t.soft) }
            Icon(Icons.Out, null, Modifier.size(16.dp), tint = t.soft)
        }
    }
}
