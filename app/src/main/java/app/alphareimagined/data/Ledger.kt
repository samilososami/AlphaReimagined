package app.alphareimagined.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.database.Cursor
import app.alphareimagined.core.Album
import app.alphareimagined.core.Gamma
import app.alphareimagined.core.Glance
import app.alphareimagined.core.Meta
import app.alphareimagined.core.Shelves
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Subject
import java.time.LocalDate

/** Memoria de la app: qué se ha guardado ya y qué metadatos conocemos de cada toma. */
class Ledger(context: Context) : SQLiteOpenHelper(context, "ledger.db", null, 7) {
    data class Saved(val key: String, val loose: String, val uri: String)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE saved(key TEXT PRIMARY KEY, loose TEXT, uri TEXT, at INTEGER)")
        db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY, lens TEXT, iso INTEGER, f REAL, exp REAL, focal REAL, lat REAL, lon REAL, orient INTEGER, place TEXT, gamma TEXT)")
        albums(db)
        audits(db)
        looks(db)
        lessons(db)
        phone(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) { if (from < 2) albums(db); if (from < 3) audits(db); if (from < 4) looks(db); if (from < 5) lessons(db); if (from < 6) phone(db); if (from < 7) db.execSQL("ALTER TABLE meta ADD COLUMN gamma TEXT") }

    /** Lo que ya se sabe de un archivo del móvil, mientras no cambie. */
    class Memo(val size: Long, val stamp: Long, val taken: Long, val camera: Boolean, val edited: Boolean, val print: Glance? = null, val crisp: Float? = null) {
        fun with(print: Glance? = this.print, crisp: Float? = this.crisp) = Memo(size, stamp, taken, camera, edited, print, crisp)
    }

    private fun phone(db: SQLiteDatabase) { db.execSQL("CREATE TABLE phone(uri TEXT PRIMARY KEY, size INTEGER, stamp INTEGER, taken INTEGER, camera INTEGER, edited INTEGER, eye INTEGER, print BLOB, crisp REAL)") }

    fun memos(eye: Int): HashMap<String, Memo> = readableDatabase.rawQuery("SELECT uri, size, stamp, taken, camera, edited, eye, print, crisp FROM phone", null).use { c ->
        val out = HashMap<String, Memo>()
        while (c.moveToNext()) out[c.getString(0)] = Memo(c.getLong(1), c.getLong(2), c.getLong(3), c.getInt(4) == 1, c.getInt(5) == 1,
            if (c.isNull(7) || c.getInt(6) != eye) null else Glance(Glance.of(c.getBlob(7))), if (c.isNull(8)) null else c.getFloat(8))
        out
    }
    fun putMemos(items: Map<String, Memo>, eye: Int) = writableDatabase.run {
        beginTransaction()
        try {
            for ((u, m) in items) insertWithOnConflict("phone", null, ContentValues().apply {
                put("uri", u); put("size", m.size); put("stamp", m.stamp); put("taken", m.taken); put("camera", if (m.camera) 1 else 0); put("edited", if (m.edited) 1 else 0); put("eye", eye); put("print", m.print?.bytes()); put("crisp", m.crisp)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            setTransactionSuccessful()
        } finally {
            endTransaction()
        }
    }
    fun dropMemos(uris: Collection<String>) = writableDatabase.run {
        beginTransaction()
        try { for (u in uris) delete("phone", "uri=?", arrayOf(u)); setTransactionSuccessful() } finally { endTransaction() }
    }

    /** Lo que se ha corregido a mano: esta foto es de este tema. */
    private fun lessons(db: SQLiteDatabase) { db.execSQL("CREATE TABLE lesson(key TEXT PRIMARY KEY, eye INTEGER, subject TEXT, print BLOB)") }

    fun lessons(eye: Int): Map<String, Glance> = readableDatabase.rawQuery("SELECT key, subject, print FROM lesson WHERE eye=?", arrayOf("$eye")).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), Glance(Glance.of(c.getBlob(2)), Subject.entries.firstOrNull { it.name == c.getString(1) })) }
    }
    fun teach(key: String, g: Glance, eye: Int) {
        writableDatabase.insertWithOnConflict("lesson", null, ContentValues().apply { put("key", key); put("eye", eye); put("subject", g.subject?.name); put("print", g.bytes()) }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun forgetLessons() { writableDatabase.delete("lesson", null, null) }

    /** Copias ya revisadas de principio a fin. Las incompletas esperan aquí a que se vuelvan a descargar. */
    private fun audits(db: SQLiteDatabase) { db.execSQL("CREATE TABLE audit(uri TEXT PRIMARY KEY, key TEXT, sound INTEGER)") }

    fun audited(): Set<String> = readableDatabase.rawQuery("SELECT uri FROM audit WHERE sound=1", null).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
    /** Clave de la toma -> copia incompleta que sigue en el móvil. */
    fun broken(): Map<String, String> = readableDatabase.rawQuery("SELECT key, uri FROM audit WHERE sound=0", null).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) } }
    fun audit(key: String, uri: String, sound: Boolean) {
        writableDatabase.insertWithOnConflict("audit", null, ContentValues().apply { put("uri", uri); put("key", key); put("sound", if (sound) 1 else 0) }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun mended(key: String) { writableDatabase.delete("audit", "key=? AND sound=0", arrayOf(key)) }

    /** Lo que se ha visto en cada foto, y con qué versión del modelo. */
    private fun looks(db: SQLiteDatabase) { db.execSQL("CREATE TABLE glance(key TEXT PRIMARY KEY, eye INTEGER, print BLOB, crisp REAL)") }

    fun glances(eye: Int): Map<String, Glance> = readableDatabase.rawQuery("SELECT key, print, crisp FROM glance WHERE eye=?", arrayOf("$eye")).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), Glance(Glance.of(c.getBlob(1)), null, if (c.isNull(2)) null else c.getFloat(2))) }
    }
    fun putGlances(items: Map<String, Glance>, eye: Int) = writableDatabase.run {
        beginTransaction()
        try {
            for ((k, g) in items) insertWithOnConflict("glance", null, ContentValues().apply { put("key", k); put("eye", eye); put("print", g.bytes()); put("crisp", g.crisp) }, SQLiteDatabase.CONFLICT_REPLACE)
            setTransactionSuccessful()
        } finally {
            endTransaction()
        }
    }
    fun forgetGlances() { writableDatabase.delete("glance", null, null); writableDatabase.delete("phone", null, null) }

    private fun albums(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE album(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT)")
        db.execSQL("CREATE TABLE album_shot(key TEXT PRIMARY KEY, album INTEGER)")
        db.execSQL("CREATE TABLE album_day(day TEXT PRIMARY KEY, album INTEGER)")
    }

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

    /** Una copia ha cambiado de sitio y con ello de dirección. */
    fun moved(key: String, uri: String) { writableDatabase.update("saved", ContentValues().apply { put("uri", uri) }, "key=?", arrayOf(key)) }

    fun shelves(): Shelves = readableDatabase.run {
        fun <T> rows(sql: String, f: (Cursor) -> T) = rawQuery(sql, null).use { c -> buildList { while (c.moveToNext()) add(f(c)) } }
        Shelves(
            rows("SELECT id, name FROM album ORDER BY name COLLATE NOCASE") { Album(it.getLong(0), it.getString(1)) },
            rows("SELECT key, album FROM album_shot") { it.getString(0) to it.getLong(1) }.toMap(),
            rows("SELECT day, album FROM album_day") { LocalDate.parse(it.getString(0)) to it.getLong(1) }.toMap(),
        )
    }

    fun newAlbum(name: String): Long = writableDatabase.insert("album", null, ContentValues().apply { put("name", name) })
    fun renameAlbum(id: Long, name: String) { writableDatabase.update("album", ContentValues().apply { put("name", name) }, "id=?", arrayOf("$id")) }
    fun dropAlbum(id: Long) = writableDatabase.run {
        delete("album", "id=?", arrayOf("$id")); delete("album_shot", "album=?", arrayOf("$id")); delete("album_day", "album=?", arrayOf("$id")); Unit
    }

    /** Días y fotos sueltas a un álbum. Lo que se dijo antes de fotos de esos días deja de valer. */
    fun shelve(album: Long, keys: Collection<String>, days: Collection<LocalDate>, inDays: Collection<String> = emptyList()) = writableDatabase.run {
        beginTransaction()
        try {
            for (k in inDays) delete("album_shot", "key=?", arrayOf(k))
            for (k in keys) insertWithOnConflict("album_shot", null, ContentValues().apply { put("key", k); put("album", album) }, SQLiteDatabase.CONFLICT_REPLACE)
            for (d in days) if (album == Shelves.NONE) delete("album_day", "day=?", arrayOf("$d"))
            else insertWithOnConflict("album_day", null, ContentValues().apply { put("day", "$d"); put("album", album) }, SQLiteDatabase.CONFLICT_REPLACE)
            setTransactionSuccessful()
        } finally {
            endTransaction()
        }
    }

    fun metas(): Map<String, Meta> = readableDatabase.rawQuery("SELECT * FROM meta", null).use { c ->
        fun d(i: Int) = if (c.isNull(i)) null else c.getDouble(i)
        buildMap {
            while (c.moveToNext()) put(c.getString(0), Meta(
                c.getString(1), if (c.isNull(2)) null else c.getInt(2), d(3), d(4), d(5), d(6), d(7), c.getInt(8), c.getString(9), c.getString(10)?.let { g -> Gamma.entries.firstOrNull { it.name == g } }))
        }
    }

    fun putMeta(items: Map<String, Meta>) = writableDatabase.run {
        beginTransaction()
        try {
            for ((k, m) in items) insertWithOnConflict("meta", null, ContentValues().apply {
                put("key", k); put("lens", m.lens); put("iso", m.iso); put("f", m.aperture); put("exp", m.exposure)
                put("focal", m.focal); put("lat", m.lat); put("lon", m.lon); put("orient", m.orientation); put("place", m.place); put("gamma", m.gamma?.name)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            setTransactionSuccessful()
        } finally {
            endTransaction()
        }
    }
}
