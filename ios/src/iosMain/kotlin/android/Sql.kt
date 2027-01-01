package android.database

/** Las filas ya leídas: aquí las consultas son pequeñas. */
class Cursor(private val rows: List<Array<Any?>>) : java.io.Closeable {
    private var i = -1
    val count get() = rows.size
    fun moveToNext(): Boolean { i++; return i < rows.size }
    fun moveToFirst(): Boolean { i = 0; return rows.isNotEmpty() }
    fun isNull(c: Int) = rows[i][c] == null
    fun getString(c: Int): String? = rows[i][c]?.toString()
    fun getLong(c: Int) = (rows[i][c] as? Number)?.toLong() ?: rows[i][c]?.toString()?.toLongOrNull() ?: 0L
    fun getInt(c: Int) = getLong(c).toInt()
    fun getDouble(c: Int) = (rows[i][c] as? Number)?.toDouble() ?: 0.0
    fun getFloat(c: Int) = getDouble(c).toFloat()
    fun getBlob(c: Int): ByteArray = rows[i][c] as? ByteArray ?: ByteArray(0)
    override fun close() {}
}
