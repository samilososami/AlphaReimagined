package app.alphareimagined.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.alphareimagined.core.Meta
import app.alphareimagined.core.Shot

/** Memoria de la app: qué se ha guardado ya y qué metadatos conocemos de cada toma. */
class Ledger(context: Context) : SQLiteOpenHelper(context, "ledger.db", null, 1) {
    data class Saved(val key: String, val loose: String, val uri: String)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE saved(key TEXT PRIMARY KEY, loose TEXT, uri TEXT, at INTEGER)")
        db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY, lens TEXT, iso INTEGER, f REAL, exp REAL, focal REAL, lat REAL, lon REAL, orient INTEGER, place TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {}

    fun saved(): List<Saved> = readableDatabase.rawQuery("SELECT key, loose, uri FROM saved", null).use { c ->
        buildList { while (c.moveToNext()) add(Saved(c.getString(0), c.getString(1), c.getString(2))) }
    }

    fun remember(shot: Shot, uri: String) {
        writableDatabase.insertWithOnConflict("saved", null, ContentValues().apply {
            put("key", shot.key); put("loose", shot.loose); put("uri", uri); put("at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun forget(keys: Collection<String>) = writableDatabase.run {
        beginTransaction()
        try {
            keys.forEach { delete("saved", "key=?", arrayOf(it)) }
            setTransactionSuccessful()
        } finally {
            endTransaction()
        }
    }

    fun forgetAll() { writableDatabase.delete("saved", null, null) }

    fun metas(): Map<String, Meta> = readableDatabase.rawQuery("SELECT * FROM meta", null).use { c ->
        fun d(i: Int) = if (c.isNull(i)) null else c.getDouble(i)
        buildMap {
            while (c.moveToNext()) put(c.getString(0), Meta(
                c.getString(1), if (c.isNull(2)) null else c.getInt(2), d(3), d(4), d(5), d(6), d(7), c.getInt(8), c.getString(9)))
        }
    }

    fun putMeta(items: Map<String, Meta>) = writableDatabase.run {
        beginTransaction()
        try {
            for ((k, m) in items) insertWithOnConflict("meta", null, ContentValues().apply {
                put("key", k); put("lens", m.lens); put("iso", m.iso); put("f", m.aperture); put("exp", m.exposure)
                put("focal", m.focal); put("lat", m.lat); put("lon", m.lon); put("orient", m.orientation); put("place", m.place)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            setTransactionSuccessful()
        } finally {
            endTransaction()
        }
    }
}
