package app.alphareimagined.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.alphareimagined.core.Glance
import app.alphareimagined.core.Lexicon
import app.alphareimagined.core.Subject
import app.alphareimagined.core.say
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Buscar fotos escribiendo lo que sale en ellas. */
@Composable
fun SearchSheet(lexicon: Lexicon, glances: Map<String, Glance>, busy: Boolean, close: () -> Unit, find: (String) -> Unit) = Sheet(close) {
    val common by produceState(emptyList<Pair<Lexicon.Word, Int>>(), glances) { value = withContext(Dispatchers.Default) { lexicon.common(glances) } }
    SearchCard(lexicon, glances, common, busy = busy) { find(it); close() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchCard(lexicon: Lexicon, glances: Map<String, Glance>, common: List<Pair<Lexicon.Word, Int>>, start: String = "", focus: Boolean = true, busy: Boolean = false, find: (String) -> Unit) = Column(Modifier.heightIn(min = 340.dp).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
    val t = tones
    var text by remember { mutableStateOf(start) }
    val here = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) { runCatching { here.requestFocus() } }
    // Se busca mientras se escribe: al darle a buscar ya se sabe si hay algo.
    val hits by produceState<Int?>(null, text, glances) { value = null; if (lexicon.read(text).isNotEmpty()) value = withContext(Dispatchers.Default) { lexicon.search(text, glances).size } }
    val go = { if ((hits ?: 0) > 0) find(text.trim()) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.raised).padding(horizontal = 16.dp).heightIn(min = 58.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(Icons.Search, null, Modifier.size(22.dp), tint = t.soft)
        BasicTextField(text, { text = it.take(60) }, Modifier.weight(1f).focusRequester(here).semantics { contentDescription = say.searchPhotos }, textStyle = Type.body.copy(color = t.ink), singleLine = true, cursorBrush = SolidColor(t.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go() }),
            decorationBox = { field -> Box { if (text.isEmpty()) T(say.searchHint, Type.body, t.soft, lines = 1); field() } })
        if (text.isNotEmpty()) IconBtn(Icons.Close, say.clearSearch, { text = "" }, tint = t.soft)
    }
    val words = lexicon.suggest(text.substringAfterLast(' '))
    val known = lexicon.read(text).isNotEmpty()
    if (words.isNotEmpty() && !known) FlowRow(Modifier.padding(top = 14.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for (w in words) Chip(w.title, false, { text = (text.substringBeforeLast(' ', "") + " " + w.title).trim() }) }
    val n = hits
    if (n != null && n > 0) Primary(say.photos(n), go, Modifier.fillMaxWidth().padding(top = 16.dp), Icons.Search)
    else if (n == 0 || (text.trim().length > 2 && words.isEmpty() && !known)) T(say.searchNone(text.trim()), Type.body, t.soft, Modifier.padding(horizontal = 6.dp).padding(top = 18.dp))
    // A medio mirar la tarjeta, que no salga nada no significa que no lo haya.
    if (busy) T(say.stillLooking, Type.small, t.soft, Modifier.padding(horizontal = 6.dp).padding(top = 10.dp))
    if (common.isNotEmpty()) {
        T(say.searchFound, Type.label, modifier = Modifier.padding(start = 6.dp, top = 24.dp, bottom = 12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for ((w, _) in common) Chip(w.title, false, { find(w.title) }) }
    }
}

/** De qué va en realidad una foto mal clasificada. */
@Composable
fun SubjectChoice(now: Subject?, pick: (Subject) -> Unit) = Column(Modifier.verticalScroll(rememberScrollState())) {
    val t = tones
    T(say.wrongSubject, Type.title, modifier = Modifier.padding(horizontal = 24.dp))
    T(say.wrongSubjectNote, Type.body, t.soft, Modifier.padding(horizontal = 24.dp).padding(top = 6.dp, bottom = 10.dp))
    for (s in Subject.entries) Row(Modifier.fillMaxWidth().clickable { pick(s) }.heightIn(min = 52.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(iconOf(s), null, Modifier.padding(end = 16.dp).size(24.dp), tint = if (s == now) t.accentInk else t.soft)
        T(say.title(s), Type.label, if (s == now) t.accentInk else t.ink, Modifier.weight(1f)); if (s == now) Icon(Icons.Check, null, tint = t.accentInk)
    }
}
