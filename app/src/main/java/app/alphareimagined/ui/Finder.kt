package app.alphareimagined.ui

import android.graphics.Point
import android.util.Size as Pixels
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.alphareimagined.core.Aim
import app.alphareimagined.core.Trace
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import zxingcpp.BarcodeReader

/** Resolución en la que se busca el código. Más no lee más lejos: para eso está el zoom. */
private val LOOK = Pixels(1600, 1200)

@Composable
internal fun Finder(sight: Sight, frozen: Boolean, onText: (String) -> Boolean) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val stop by rememberUpdatedState(frozen)
    LaunchedEffect(Unit) {
        val provider = ProcessCameraProvider.awaitInstance(context)
        val worker = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val shape = AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(shape).setResolutionStrategy(ResolutionStrategy(LOOK, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()).build()
        val preview = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(shape).build()).build().also { it.surfaceProvider = view.surfaceProvider }
        try {
            val camera = try { provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) } catch (e: Exception) { Trace.add("Scanner: ${e.message}"); awaitCancellation() }
            val light = camera.cameraInfo.exposureState
            val step = light.exposureCompensationStep.toFloat().takeIf { light.isExposureCompensationSupported && it > 0f } ?: 0f
            val aim = Aim(if (step > 0) maxOf(-4f, light.exposureCompensationRange.lower * step) else 0f, if (step > 0) minOf(2f, light.exposureCompensationRange.upper * step) else 0f)
            var index = Int.MIN_VALUE; var zoom = 1f; var metered = 0L
            fun apply() {
                sight.ev = aim.ev; sight.manual = aim.manual; sight.state = aim.state
                if (step > 0) (aim.ev / step).roundToInt().let { if (it != index) { index = it; camera.cameraControl.setExposureCompensationIndex(it) } }
                val z = aim.zoom.coerceAtMost(camera.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f)
                // El zoom entra poco a poco, o el código se sale del cuadro.
                zoom += (z - zoom) * .22f
                camera.cameraControl.setZoomRatio(zoom.coerceAtLeast(1f))
            }
            sight.darkest = if (step > 0) maxOf(-4f, light.exposureCompensationRange.lower * step) else 0f
            sight.brightest = if (step > 0) minOf(2f, light.exposureCompensationRange.upper * step) else 0f
            sight.hold = { aim.hold(it); apply() }
            sight.auto = { aim.auto(System.currentTimeMillis()); apply() }
            sight.ready = step > 0
            apply()
            val reader = BarcodeReader(BarcodeReader.Options(formats = setOf(BarcodeReader.Format.QR_CODE), tryHarder = true, tryRotate = true, tryDownscale = true, maxNumberOfSymbols = 1, returnErrors = true))
            var frame = 0
            analysis.setAnalyzer(worker) { img ->
                val seen = img.use {
                    // Limpiar el ruido ayuda con pantallas; se hace en uno de cada dos para no perder ritmo.
                    reader.options.tryDenoise = frame++ % 2 == 1
                    runCatching { reader.read(it) }.getOrNull()?.firstOrNull()?.let { r -> Seen(it, r) }
                }
                main.execute {
                    if (stop) return@execute
                    val quad = seen?.on(view.width.toFloat(), view.height.toFloat())
                    // Localizarlo no basta para mover el recuadro a cualquier garabato: tiene que parecer un cuadrado.
                    val fine = quad?.takeIf { seen.text != null || square(it) }
                    val good = fine != null && seen?.text != null && onText(seen.text)
                    aim.look(System.currentTimeMillis(), fine?.let { side(it) / view.width.coerceAtLeast(1) }, good)
                    if (fine != null) sight.quad = fine else if (aim.state == Aim.State.SEARCH) sight.quad = null
                    if (fine != null && !good && System.currentTimeMillis() - metered > 1800) {
                        // Enfoca y mide la luz donde está el código, no en el resto de la habitación.
                        metered = System.currentTimeMillis()
                        val c = center(fine)
                        camera.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(view.meteringPointFactory.createPoint(c.x, c.y, .12f)).build())
                    }
                    apply()
                }
            }
            awaitCancellation()
        } finally {
            analysis.clearAnalyzer()
            provider.unbindAll()
            worker.shutdown()
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

/** Un código en un fotograma. Las esquinas vienen ya con la imagen de pie. */
private class Seen(img: ImageProxy, r: BarcodeReader.Result) {
    private val upright = img.imageInfo.rotationDegrees % 180 != 0
    private val w = if (upright) img.cropRect.height() else img.cropRect.width()
    private val h = if (upright) img.cropRect.width() else img.cropRect.height()
    private val corners = r.position.run { listOf(topLeft, topRight, bottomRight, bottomLeft) }.map { Point(it) }
    val text = r.text?.takeIf { r.error == null && it.isNotEmpty() }
    fun on(vw: Float, vh: Float) = corners.map { fill(it.x.toFloat(), it.y.toFloat(), w.toFloat(), h.toFloat(), vw, vh) }
}
