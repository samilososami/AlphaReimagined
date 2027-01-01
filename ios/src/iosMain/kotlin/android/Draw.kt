package kotlin

import org.jetbrains.skia.Canvas

// En el código compartido, el lienzo de debajo es el de Android. Aquí es el de Skia, con los mismos nombres.
fun Canvas.concat(m: android.graphics.Matrix) { concat(m.to33()) }
fun Canvas.saveLayerAlpha(l: Float, t: Float, r: Float, b: Float, a: Int) { saveLayer(l, t, r, b, org.jetbrains.skia.Paint().apply { alpha = a }) }
fun Canvas.drawPath(p: org.jetbrains.skia.Path, k: android.graphics.Paint) { drawPath(p, k.skia) }

val <T : Any> kotlin.reflect.KClass<T>.java: kotlin.reflect.KClass<T> get() = this
