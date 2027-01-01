package android.database.sqlite

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File
import platform.Foundation.NSRecursiveLock

class SQLiteDatabase internal constructor(private val c: SQLiteConnection) {
    private val l = NSRecursiveLock(); private var good = false
    private inline fun <T> on(f: () -> T): T { l.lock(); try { return f() } finally { l.unlock() } }
    private fun SQLiteStatement.fill(a: List<Any?>) = a.forEachIndexed { i, v -> when (v) { null -> bindNull(i + 1); is ByteArray -> bindBlob(i + 1, v); is Double -> bindDouble(i + 1, v); is Float -> bindDouble(i + 1, v.toDouble()); is Long -> bindLong(i + 1, v); is Int -> bindLong(i + 1, v.toLong()); else -> bindText(i + 1, v.toString()) } }
    fun execSQL(q: String, a: Array<out Any?> = emptyArray()) = on { val s = c.prepare(q); try { s.fill(a.toList()); while (s.step()) Unit } finally { s.close() } }
    fun rawQuery(q: String, a: Array<String>?): Cursor = on {
        val s = c.prepare(q)
        try {
            s.fill(a.orEmpty().toList()); val rows = ArrayList<Array<Any?>>()
            while (s.step()) rows += Array(s.getColumnCount()) { i -> when (s.getColumnType(i)) { 1 -> s.getLong(i); 2 -> s.getDouble(i); 3 -> s.getText(i); 4 -> s.getBlob(i); else -> null } }
            Cursor(rows)
        } finally { s.close() }
    }
    private fun put(how: String, t: String, v: ContentValues): Long { execSQL("INSERT $how INTO $t(${v.m.keys.joinToString(",")}) VALUES(${v.m.keys.joinToString(",") { "?" }})", v.m.values.toTypedArray()); return 1 }
    fun insert(t: String, n: String?, v: ContentValues) = put("", t, v)
    fun insertWithOnConflict(t: String, n: String?, v: ContentValues, how: Int) = put(if (how == CONFLICT_IGNORE) "OR IGNORE" else "OR REPLACE", t, v)
    private fun changes() = rawQuery("SELECT changes()", null).let { it.moveToFirst(); it.getInt(0) }
    fun delete(t: String, w: String?, a: Array<String>?): Int = on { execSQL("DELETE FROM $t" + if (w == null) "" else " WHERE $w", a.orEmpty()); changes() }
    fun update(t: String, v: ContentValues, w: String?, a: Array<String>?): Int = on { execSQL("UPDATE $t SET ${v.m.keys.joinToString(",") { "$it=?" }}" + if (w == null) "" else " WHERE $w", (v.m.values + a.orEmpty()).toTypedArray()); changes() }
    fun beginTransaction() { l.lock(); good = false; execSQL("BEGIN") }
    fun setTransactionSuccessful() { good = true }
    fun endTransaction() { try { execSQL(if (good) "COMMIT" else "ROLLBACK") } finally { l.unlock() } }
    var version: Int get() = rawQuery("PRAGMA user_version", null).let { it.moveToFirst(); it.getInt(0) }; set(v) { execSQL("PRAGMA user_version=$v") }
    companion object { const val CONFLICT_IGNORE = 4; const val CONFLICT_REPLACE = 5 }
}

abstract class SQLiteOpenHelper(context: Context, name: String, factory: Any?, version: Int) {
    abstract fun onCreate(db: SQLiteDatabase)
    abstract fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int)
    private val db by lazy {
        SQLiteDatabase(BundledSQLiteDriver().open(File(context.filesDir, name).path)).also { d ->
            d.execSQL("PRAGMA journal_mode=WAL"); val was = d.version
            if (was != version) { d.beginTransaction(); try { if (was == 0) onCreate(d) else onUpgrade(d, was, version); d.version = version; d.setTransactionSuccessful() } finally { d.endTransaction() } }
        }
    }
    val readableDatabase: SQLiteDatabase get() = db
    val writableDatabase: SQLiteDatabase get() = db
}
open class SQLiteException(m: String? = null) : RuntimeException(m)
class SQLiteConstraintException(m: String? = null) : SQLiteException(m)
