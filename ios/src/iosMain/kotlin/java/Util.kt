package java.util

import platform.Foundation.NSUUID
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

/** Un idioma. [comma], si escribe los decimales con coma. */
class Locale(val language: String, val country: String = "") {
    val comma get() = language in setOf("es", "ca", "fr", "de", "it", "pt")
    val tag get() = if (country.isEmpty()) language else "${language}_$country"
    fun toLanguageTag() = tag.replace('_', '-')
    override fun toString() = tag
    override fun equals(other: Any?) = other is Locale && other.tag == tag
    override fun hashCode() = tag.hashCode()
    companion object { val ENGLISH = Locale("en"); val US = Locale("en", "US"); val UK = Locale("en", "GB"); val ROOT = Locale("en", "US"); fun getDefault() = US; fun forLanguageTag(t: String) = Locale(t.substringBefore('-'), t.substringAfter('-', "")) }
}
class UUID(val text: String) {
    override fun toString() = text.lowercase()
    val mostSignificantBits: Long get() = text.replace("-", "").take(16).toULong(16).toLong()
    override fun equals(other: Any?) = other is UUID && other.toString() == toString()
    override fun hashCode() = toString().hashCode()
    companion object { fun randomUUID() = UUID(NSUUID().UUIDString); fun fromString(s: String) = UUID(s) }
}
class Date(val time: Long = (NSDate().timeIntervalSince1970 * 1000).toLong())
class Random(seed: Long = 0) { private val r = kotlin.random.Random(seed); fun nextInt() = r.nextInt(); fun nextInt(n: Int) = r.nextInt(n); fun nextFloat() = r.nextFloat(); fun nextBytes(b: ByteArray) { r.nextBytes(b) } }

/** Un mapa en orden. Se usa poco y con pocas entradas: ordenar al recorrer sobra. */
class TreeMap<K : Comparable<K>, V> private constructor(private val m: HashMap<K, V>) : AbstractMutableMap<K, V>() {
    constructor() : this(HashMap())
    constructor(o: Map<K, V>) : this(HashMap(o))
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = m.entries.sortedBy { it.key }.toMutableSet()
    override fun put(key: K, value: V): V? = m.put(key, value)
    override fun get(key: K): V? = m[key]
    override fun remove(key: K): V? = m.remove(key)
    override fun clear() = m.clear()
    override val size get() = m.size
    fun firstKey() = m.keys.min(); fun lastKey() = m.keys.max()
    private fun at(k: K?) = k?.let { x -> m.entries.first { it.key == x } }
    fun floorEntry(k: K) = at(m.keys.filter { it <= k }.maxOrNull()); fun ceilingEntry(k: K) = at(m.keys.filter { it >= k }.minOrNull())
    fun lowerEntry(k: K) = at(m.keys.filter { it < k }.maxOrNull()); fun higherEntry(k: K) = at(m.keys.filter { it > k }.minOrNull())
    fun firstEntry() = at(m.keys.minOrNull()); fun lastEntry() = at(m.keys.maxOrNull())
}
class TreeSet<T : Comparable<T>> : AbstractMutableSet<T>() { private val s = HashSet<T>(); override fun add(element: T) = s.add(element); override val size get() = s.size; override fun iterator(): MutableIterator<T> = s.sorted().toMutableList().iterator(); override fun contains(element: T) = element in s }
object Collections {
    fun <T> synchronizedList(l: MutableList<T>): MutableList<T> = l
    fun <K, V> synchronizedMap(m: MutableMap<K, V>): MutableMap<K, V> = m
}
