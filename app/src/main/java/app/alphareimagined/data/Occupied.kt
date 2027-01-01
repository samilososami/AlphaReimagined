package app.alphareimagined.data

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Process
import android.os.storage.StorageManager

/** Lo que ocupan la app y sus datos. */
fun occupied(app: Context): Pair<Long, Long> {
    // Lo que cuenta el propio Android; si no contesta, lo que se vea desde dentro.
    val s = runCatching { app.getSystemService(StorageStatsManager::class.java).queryStatsForPackage(StorageManager.UUID_DEFAULT, app.packageName, Process.myUserHandle()) }.getOrNull()
    val body = s?.appBytes ?: java.io.File(app.applicationInfo.sourceDir).length()
    return body to (s?.dataBytes ?: app.dataDir.walk().filter { it.isFile }.sumOf { it.length() })
}
