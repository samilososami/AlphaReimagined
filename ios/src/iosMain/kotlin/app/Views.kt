package app.alphareimagined.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.viewinterop.UIKitView
import app.alphareimagined.core.Aim
import app.alphareimagined.core.Trace
import app.alphareimagined.film.Screening
import kotlin.concurrent.thread
import kotlinx.cinterop.useContents
import platform.AVFoundation.*
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSNumber
import platform.QuartzCore.CALayer
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.darwin.NSObject
import platform.darwin.dispatch_get_main_queue

/** Una vista de iOS que es solo una capa, siempre a su tamaño. */
private fun layered(l: CALayer): UIView = object : UIView(CGRectMake(.0, .0, .0, .0)) {
    init { backgroundColor = UIColor.blackColor; userInteractionEnabled = false; layer.addSublayer(l) }
    override fun layoutSubviews() { super.layoutSubviews(); CATransaction.begin(); CATransaction.setDisableActions(true); l.frame = bounds; CATransaction.commit() }
}

@Composable
internal fun Projection(view: Screening, modifier: Modifier) = UIKitView({ layered(AVPlayerLayer.playerLayerWithPlayer(view.player).apply { videoGravity = AVLayerVideoGravityResizeAspect }) }, modifier)

/** La cámara del iPhone buscando el código. Los que reconoce iOS ya traen sus cuatro esquinas. */
private class Eyepiece(private val sight: Sight, private val still: () -> Boolean, private val found: (String) -> Boolean) : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
    private val s = AVCaptureSession(); val picture = AVCaptureVideoPreviewLayer(session = s).apply { videoGravity = AVLayerVideoGravityResizeAspectFill }
    private val d = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
    private val aim = Aim(maxOf(-4f, d?.minExposureTargetBias ?: 0f), minOf(2f, d?.maxExposureTargetBias ?: 0f)); private var zoom = 1f; private var beat = true
    fun open() {
        val dev = d ?: run { Trace.add("Scanner: no camera"); return }
        val i = AVCaptureDeviceInput.deviceInputWithDevice(dev, null) ?: return; if (s.canAddInput(i)) s.addInput(i)
        val o = AVCaptureMetadataOutput(); if (s.canAddOutput(o)) s.addOutput(o); o.setMetadataObjectsDelegate(this, dispatch_get_main_queue()); o.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)
        sight.darkest = maxOf(-4f, dev.minExposureTargetBias); sight.brightest = minOf(2f, dev.maxExposureTargetBias); sight.hold = { aim.hold(it); apply() }; sight.auto = { aim.auto(System.currentTimeMillis()); apply() }; sight.ready = true
        thread { s.startRunning(); while (beat) { Thread.sleep(120); app.alphareimagined.onMain { if (beat && System.currentTimeMillis() - last > 200) { aim.look(System.currentTimeMillis(), null, false); if (aim.state == Aim.State.SEARCH) sight.quad = null; apply() } } } }
    }
    private var last = 0L
    private fun apply() {
        val dev = d ?: return; sight.ev = aim.ev; sight.manual = aim.manual; sight.state = aim.state; zoom += (aim.zoom - zoom) * .22f
        if (dev.lockForConfiguration(null)) { dev.setExposureTargetBias(aim.ev.coerceIn(dev.minExposureTargetBias, dev.maxExposureTargetBias), null); dev.videoZoomFactor = zoom.toDouble().coerceIn(1.0, dev.activeFormat.videoMaxZoomFactor); dev.unlockForConfiguration() }
    }
    override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
        if (still()) return
        val q = didOutputMetadataObjects.firstOrNull() as? AVMetadataMachineReadableCodeObject ?: return; val seen = picture.transformedMetadataObjectForMetadataObject(q) as? AVMetadataMachineReadableCodeObject ?: return; last = System.currentTimeMillis()
        val p = seen.corners.map { c -> val m = c as Map<*, *>; Offset((m["X"] as NSNumber).floatValue, (m["Y"] as NSNumber).floatValue) }.takeIf { it.size == 4 }
        val k = platform.UIKit.UIScreen.mainScreen.scale.toFloat(); val fine = p?.map { it * k }; val good = q.stringValue?.let(found) == true
        aim.look(last, fine?.let { side(it) / (picture.bounds.useContents { size.width }.toFloat() * k).coerceAtLeast(1f) }, good); if (fine != null) sight.quad = fine; apply()
    }
    fun close() { beat = false; thread { s.stopRunning() } }
}

@Composable
internal fun Finder(sight: Sight, frozen: Boolean, onText: (String) -> Boolean) {
    val stop by rememberUpdatedState(frozen); val say by rememberUpdatedState(onText)
    val e = remember { Eyepiece(sight, { stop }, { say(it) }) }
    DisposableEffect(e) { e.open(); onDispose { e.close() } }
    UIKitView({ layered(e.picture) }, Modifier.fillMaxSize())
}
