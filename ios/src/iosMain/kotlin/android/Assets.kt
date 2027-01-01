package android.content.res

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import platform.Foundation.NSBundle

/** Lo que va dentro de la app, en la carpeta «assets». */
class AssetManager {
    private fun at(n: String) = File(NSBundle.mainBundle.resourcePath + "/assets/" + n)
    fun open(n: String): InputStream = FileInputStream(at(n))
    fun openFd(n: String) = at(n).let { if (!it.exists()) throw java.io.FileNotFoundException(n); android.content.AssetFileDescriptor(it.length(), it.path) }
    fun list(d: String): Array<String>? = at(d).list()
}
