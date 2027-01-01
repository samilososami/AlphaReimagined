package org.json

// JSON, lo justo para leer los planos de las animaciones.
private class Reader(private val s: String) {
    private var i = 0
    private fun gap() { while (i < s.length && s[i] <= ' ') i++ }
    fun value(): Any? { gap(); return when (s[i]) {
        '{' -> { i++; val m = LinkedHashMap<String, Any?>(); gap(); while (s[i] != '}') { gap(); val k = text(); gap(); i++; m[k] = value(); gap(); if (s[i] == ',') i++; gap() }; i++; JSONObject(m) }
        '[' -> { i++; val l = ArrayList<Any?>(); gap(); while (s[i] != ']') { l += value(); gap(); if (s[i] == ',') i++; gap() }; i++; JSONArray(l) }
        '"' -> text()
        't' -> { i += 4; true }
        'f' -> { i += 5; false }
        'n' -> { i += 4; null }
        else -> { val a = i; while (i < s.length && s[i] in "+-.eE0123456789") i++; s.substring(a, i).toDouble() } } }
    private fun text(): String { i++; val o = StringBuilder(); while (s[i] != '"') { if (s[i] == '\\') { i++; when (s[i]) { 'n' -> o.append('\n'); 't' -> o.append('\t'); 'u' -> { o.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }; else -> o.append(s[i]) } } else o.append(s[i]); i++ }; i++; return o.toString() }
}
class JSONObject internal constructor(private val m: Map<String, Any?>) {
    operator fun get(k: String): Any = m.getValue(k)!!
    constructor(s: String) : this((Reader(s).value() as JSONObject).m)
    fun length() = m.size; fun getJSONObject(k: String) = m[k] as JSONObject; fun getJSONArray(k: String) = m[k] as JSONArray; fun optJSONArray(k: String) = m[k] as? JSONArray; fun getDouble(k: String) = (m[k] as Number).toDouble(); fun getInt(k: String) = getDouble(k).toInt(); fun getString(k: String) = m[k] as String; fun has(k: String) = k in m; fun isNull(k: String) = m[k] == null; fun keys() = m.keys.iterator()
}
class JSONArray internal constructor(private val l: List<Any?>) {
    operator fun get(i: Int): Any = l[i]!!
    constructor(s: String) : this((Reader(s).value() as JSONArray).l)
    fun length() = l.size; fun getJSONObject(i: Int) = l[i] as JSONObject; fun getJSONArray(i: Int) = l[i] as JSONArray; fun optJSONArray(i: Int) = l[i] as? JSONArray; fun getDouble(i: Int) = (l[i] as Number).toDouble(); fun getInt(i: Int) = getDouble(i).toInt(); fun getString(i: Int) = l[i] as String
}
