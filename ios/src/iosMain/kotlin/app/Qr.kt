package com.google.zxing.qrcode

import android.graphics.BitmapFactory
import java.net.data
import platform.CoreGraphics.CGImageRelease
import platform.CoreImage.*
import platform.Foundation.setValue

class BitMatrix(val width: Int, val height: Int, private val b: BooleanArray) { fun get(x: Int, y: Int) = b[y * width + x] }
/** El código lo dibuja iOS, un punto por cuadro y con un borde de uno. */
class QRCodeWriter { fun encode(s: String, f: com.google.zxing.BarcodeFormat, w: Int, h: Int): BitMatrix {
    val k = CIFilter.filterWithName("CIQRCodeGenerator")!!; k.setValue(s.encodeToByteArray().data(), forKey = "inputMessage"); k.setValue("L", forKey = "inputCorrectionLevel"); val o = k.outputImage!!
    val im = CIContext.contextWithOptions(null).createCGImage(o, o.extent)!!; val b = BitmapFactory.paint(im); CGImageRelease(im); val n = b.width - 2
    return BitMatrix(n, n, BooleanArray(n * n) { b.getPixel(it % n + 1, it / n + 1) and 255 < 128 })
} }
