package app.alphareimagined.link

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import app.alphareimagined.core.Trace
import kotlinx.coroutines.delay

/** Las unidades que monta Android. Sirve de plan B cuando la cámara no se deja leer directamente. */
class Mounts(context: Context) {
    private val app = context.applicationContext
    private val sm = app.getSystemService(StorageManager::class.java)

    fun now(): List<StorageVolume> = runCatching { sm.storageVolumes }.getOrDefault(emptyList())
        .filter { it.isRemovable && !it.isPrimary && it.uuid != null && it.state in setOf(Environment.MEDIA_MOUNTED, Environment.MEDIA_MOUNTED_READ_ONLY) }

    /** Espera a que aparezca la tarjeta de la cámara. [others] ya estaban: son del propio móvil. */
    suspend fun await(others: Set<String?>, limitMs: Long): List<StorageVolume> {
        val until = System.currentTimeMillis() + limitMs
        while (true) {
            val found = now().filter { it.uuid !in others }
            if (found.isNotEmpty()) {
                // La cámara puede enseñar dos unidades, y no aparecen a la vez.
                delay(1200)
                // La memoria interna de Sony se llama PMHOME y no tiene fotos.
                return now().filter { it.uuid !in others }.sortedBy { it.getDescription(app).contains("PMHOME", true) }
                    .also { l -> Trace.add("Android mounted: " + l.joinToString { "${it.getDescription(app)} (${it.uuid})" }) }
            }
            if (System.currentTimeMillis() > until) {
                Trace.add("Android did not mount the card. Volumes: " + runCatching { sm.storageVolumes }.getOrDefault(emptyList()).joinToString { "${it.getDescription(app)} ${it.state}" })
                return emptyList()
            }
            delay(400)
        }
    }

    /** La carpeta de [v] que el usuario ya autorizó otra vez. */
    fun granted(v: StorageVolume): Uri? = app.contentResolver.persistedUriPermissions.map { it.uri }
        .firstOrNull { u -> runCatching { DocumentsContract.getTreeDocumentId(u) }.getOrNull()?.startsWith("${v.uuid}:") == true }
}
