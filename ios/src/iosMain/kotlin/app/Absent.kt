package app.alphareimagined

import app.alphareimagined.core.Edition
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


class TransferService
class BondService
class LabService
