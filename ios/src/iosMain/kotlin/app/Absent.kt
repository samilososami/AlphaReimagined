package app.alphareimagined

import app.alphareimagined.core.Edition
import app.alphareimagined.core.Told
import app.alphareimagined.core.say
import app.alphareimagined.link.CamCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// Lo que en iPhone no existe todavía, con la misma forma que en Android para que el resto del código no lo note.

sealed interface Gathering
class Gatherer(hub: Hub) { val flow: StateFlow<Gathering?> = MutableStateFlow(null) }

sealed interface Tidying { class Working : Tidying }
class Tidier(hub: Hub) { val flow: StateFlow<Tidying?> = MutableStateFlow(null); val working = false; fun close() {} }

sealed interface Updating {
    data object Checking : Updating
    data object Latest : Updating
    data class Fresh(val edition: Edition) : Updating
    data class Loading(val edition: Edition, val done: Long) : Updating { val fraction = 0f }
    data class Ready(val edition: Edition) : Updating
    data class Installing(val edition: Edition) : Updating
    data class Failed(val why: String, val edition: Edition? = null) : Updating
}
class Updater(hub: Hub) { val flow: StateFlow<Updating?> = MutableStateFlow(null); fun near(on: Boolean) {}; fun next() {}; fun stop() {} }

class Feed(val width: Int = 0, val height: Int = 0)
class Webcam(hub: Hub) { val feed: StateFlow<Feed?> = MutableStateFlow(null) }

data class Tie(val on: Boolean = false, val battery: Int? = null)
class Bond(hub: Hub) { val tie: StateFlow<Tie> = MutableStateFlow(Tie()); fun near(on: Boolean) {}; fun serve() {}; suspend fun wake(): CamCode = throw Told(say.noAnswer) }

class TransferService
class LabService
