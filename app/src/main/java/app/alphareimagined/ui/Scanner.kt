package app.alphareimagined.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.alphareimagined.link.CamCode
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

@Composable
fun ScanScreen(back: () -> Unit, found: (CamCode) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; asked = true }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    var hit by remember { mutableStateOf<CamCode?>(null) }
    var wrong by remember { mutableStateOf(false) }
    val tick = rememberTick()
    LaunchedEffect(hit) { hit?.let { tick(true); delay(420); found(it) } }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (allowed) Finder { text -> CamCode.fromQr(text)?.let { if (hit == null) hit = it } ?: run { wrong = true } }
            val lock by animateFloatAsState(if (hit != null) 1f else 0f, label = "lock")
            val accent = tones.accent
            Canvas(Modifier.fillMaxSize()) {
                corners(Offset(size.width / 2, size.height * .42f), size.width * (.68f - .1f * lock), 5.dp.toPx(), androidx.compose.ui.graphics.lerp(Color.White, accent, lock))
            }
            TopBar(null, back, Modifier.statusBarsPadding())
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .62f)).navigationBarsPadding().padding(24.dp), Arrangement.spacedBy(8.dp)) {
                T(if (hit != null) hit!!.model ?: hit!!.ssid else "Apunta a la pantalla de la cámara", Type.head)
                T(when {
                    hit != null -> "Entrando en su red"
                    wrong -> "Ese código no es de una cámara Sony."
                    else -> "El código sale al abrir el envío al smartphone."
                }, Type.body, Color.White.copy(alpha = .75f))
                if (!allowed && asked) Primary("Permitir la cámara", { ask.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Finder(onText: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    LaunchedEffect(Unit) {
        val provider = ProcessCameraProvider.awaitInstance(context)
        val worker = Executors.newSingleThreadExecutor()
        val reader = QRCodeReader()
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        val main = ContextCompat.getMainExecutor(context)
        analysis.setAnalyzer(worker) { img -> img.use { read(it, reader)?.let { s -> main.execute { onText(s) } } } }
        try {
            runCatching {
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }, analysis)
            }
            awaitCancellation()
        } finally {
            provider.unbindAll()
            worker.shutdown()
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

private fun read(img: ImageProxy, reader: QRCodeReader): String? {
    val p = img.planes[0]
    val data = ByteArray(p.buffer.remaining()).also { p.buffer.get(it) }
    if (data.size < p.rowStride * (img.height - 1) + img.width) return null
    val rows = data.size / p.rowStride
    val source = PlanarYUVLuminanceSource(data, p.rowStride, rows, 0, 0, img.width, minOf(rows, img.height), false)
    return try {
        reader.decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text
    } catch (_: Exception) {
        null
    } finally {
        reader.reset()
    }
}
