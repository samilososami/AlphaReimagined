package app.alphareimagined.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Gatherer
import app.alphareimagined.Gathering
import app.alphareimagined.Hub
import app.alphareimagined.core.say
import kotlinx.coroutines.launch

@Composable
fun GatherSheet(hub: Hub, close: () -> Unit, show: () -> Unit) {
    val state by hub.gatherer.flow.collectAsStateWithLifecycle()
    var asked by remember { mutableIntStateOf(0) }
    val shut = { hub.gatherer.close(); close() }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.any { it }) hub.gatherer.look() else shut() }
    val launcher = remember { arrayOfNulls<(Int) -> Unit>(1) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) { asked += Gatherer.BATCH; launcher[0]?.invoke(asked) }
    }
    // Más de dos mil van en varias preguntas; al aceptar la última, se mueven.
    launcher[0] = { from -> hub.gatherer.permission(from)?.let { consent.launch(IntentSenderRequest.Builder(it).build()) } ?: hub.gatherer.move() }
    LaunchedEffect(Unit) {
        allow.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
    }
    Sheet(shut) { GatherCard(state, hub.prefs.now.folderLabel, { asked = 0; launcher[0]?.invoke(0) }, shut) { shut(); show() } }
}

@Composable
fun GatherCard(s: Gathering?, folder: String, move: () -> Unit, close: () -> Unit, show: () -> Unit) = Column(Modifier.padding(horizontal = 16.dp)) {
    val t = tones
    @Composable fun words(title: String, note: String?) { T(title, Type.title, modifier = Modifier.padding(horizontal = 8.dp)); if (note != null) T(note, Type.body, t.soft, Modifier.padding(horizontal = 8.dp).padding(top = 8.dp)) }
    when (s) {
        null, is Gathering.Looking -> { words(say.gatherLooking, say.gatherLookingNote); Spacer(Modifier.height(20.dp)); ReadingBar((s as? Gathering.Looking)?.let { app.alphareimagined.Count(it.done, it.total) }, Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) }
        is Gathering.Found -> {
            val h = s.haul
            // Las editadas, aparte y con el nombre de quien las editó: no son copias de las otras.
            @Composable fun edits(m: Modifier) { if (h.edited.isNotEmpty()) Column(m.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.raised).padding(vertical = 8.dp)) {
                for ((who, n) in h.edited.take(4)) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Pencil, null, Modifier.padding(end = 12.dp).size(20.dp), tint = t.soft); T(say.gatherEdited(who), Type.chip, modifier = Modifier.weight(1f), lines = 1); T(say.number(n), Type.num, t.soft) }
                T(say.gatherEditedNote, Type.small, t.soft, Modifier.padding(horizontal = 16.dp).padding(top = 2.dp, bottom = 8.dp))
            } }
            if (h.strays.isEmpty()) { words(say.gatherNone, if (h.twins > 0) say.gatherTwins(h.twins) else say.gatherNoneNote(folder)); edits(Modifier.padding(top = 16.dp)); Primary(say.done, close, Modifier.fillMaxWidth().padding(top = 20.dp)); return@Column }
            words(say.gatherFound(h.strays.size), say.gatherFoundNote(folder))
            Column(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.raised).padding(vertical = 8.dp)) {
                for ((path, n) in h.folders.take(5)) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Folder, null, Modifier.padding(end = 12.dp).size(20.dp), tint = t.soft); T(path.ifEmpty { "/" }, Type.chip, modifier = Modifier.weight(1f), lines = 1); T(say.number(n), Type.num, t.soft) }
                if (h.folders.size > 5) T(say.gatherMore(h.folders.size - 5), Type.small, t.soft, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
            edits(Modifier.padding(top = 8.dp))
            if (h.twins > 0) T(say.gatherTwins(h.twins), Type.small, t.soft, Modifier.padding(horizontal = 8.dp).padding(top = 12.dp))
            Row(Modifier.padding(top = 20.dp), Arrangement.spacedBy(8.dp)) { Quiet(say.cancel, close, Modifier.weight(1f)); Primary(say.gatherMove, move, Modifier.weight(1f)) }
        }
        is Gathering.Moving -> { words(say.gatherMoving, say.of(s.done, s.total)); Spacer(Modifier.height(20.dp)); ReadingBar(app.alphareimagined.Count(s.done, s.total), Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) }
        is Gathering.Done -> {
            words(if (s.moved > 0) say.gatherDone(s.moved) else say.gatherFailed, if (s.failed > 0) say.gatherSomeFailed(s.failed) else say.gatherDoneNote)
            Row(Modifier.padding(top = 20.dp), Arrangement.spacedBy(8.dp)) { Quiet(say.albums, show, Modifier.weight(1f)); Primary(say.done, close, Modifier.weight(1f)) }
        }
        is Gathering.Failed -> { words(say.gatherFailed, s.why); Primary(say.done, close, Modifier.fillMaxWidth().padding(top = 20.dp)) }
    }
}
