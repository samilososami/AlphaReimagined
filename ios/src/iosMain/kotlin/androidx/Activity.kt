package androidx.activity.compose

import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi

class ManagedActivityResultLauncher<I, O>(private val c: ActivityResultContract<I, O>, private val done: (O) -> Unit) { fun launch(i: I) = c.go(i, done) }
@Composable
fun <I, O> rememberLauncherForActivityResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ManagedActivityResultLauncher<I, O> { val f by rememberUpdatedState(onResult); return remember { ManagedActivityResultLauncher(contract) { f(it) } } }

/** Volver, deslizando desde el borde. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) = androidx.compose.ui.backhandler.BackHandler(enabled, onBack)
