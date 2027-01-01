package org.w3c.dom

/** Un árbol XML pequeño: es lo que contestan las cámaras antiguas. */
open class Node(val nodeName: String) { val childNodes = NodeList(); internal val text = StringBuilder(); val localName get() = nodeName.substringAfterLast(':')
    val textContent: String get() = buildString { fun go(n: Node) { for (c in n.parts) if (c is String) append(c) else go(c as Node) }; go(this@Node) }
    internal val parts = ArrayList<Any>() }
class NodeList { internal val l = ArrayList<Node>(); val length get() = l.size; fun item(i: Int): Node? = l.getOrNull(i) }
open class Element(n: String, private val a: Map<String, String>) : Node(n) {
    fun getAttribute(k: String) = a[k] ?: ""; fun hasAttribute(k: String) = k in a; val tagName get() = nodeName
    private fun find(ok: (Element) -> Boolean) = NodeList().also { o -> fun go(n: Node) { for (c in n.childNodes.l) { if (c is Element && ok(c)) o.l += c; go(c) } }; go(this) }
    fun getElementsByTagName(n: String) = find { n == "*" || it.nodeName == n }
    fun getElementsByTagNameNS(ns: String?, n: String) = find { n == "*" || it.localName == n }
}
class Document(val documentElement: Element) : Node("#document") { init { childNodes.l += documentElement; parts += documentElement }
    private val top = Element("#top", emptyMap()).also { it.childNodes.l += documentElement }
    fun getElementsByTagName(n: String) = top.getElementsByTagName(n); fun getElementsByTagNameNS(ns: String?, n: String) = top.getElementsByTagNameNS(ns, n) }

internal fun parse(s: String): Document {
    var i = 0; val stack = ArrayList<Element>(); var root: Element? = null
    fun un(t: String) = Regex("&(#x[0-9a-fA-F]+|#\\d+|\\w+);").replace(t) { m -> when (val k = m.groupValues[1]) { "lt" -> "<"; "gt" -> ">"; "amp" -> "&"; "quot" -> "\""; "apos" -> "'"; else -> if (k.startsWith("#x")) k.drop(2).toInt(16).toChar().toString() else if (k.startsWith("#")) k.drop(1).toInt().toChar().toString() else m.value } }
    while (i < s.length) {
        val a = s.indexOf('<', i); val t = s.substring(i, if (a < 0) s.length else a); if (t.isNotEmpty()) stack.lastOrNull()?.parts?.add(un(t)); if (a < 0) break
        if (s.startsWith("<![CDATA[", a)) { val e = s.indexOf("]]>", a); stack.lastOrNull()?.parts?.add(s.substring(a + 9, e)); i = e + 3; continue }
        if (s.startsWith("<!--", a)) { i = s.indexOf("-->", a) + 3; continue }
        val e = s.indexOf('>', a); if (e < 0) throw java.io.IOException("bad xml"); val tag = s.substring(a + 1, e); i = e + 1
        if (tag.startsWith("?") || tag.startsWith("!")) continue
        if (tag.startsWith("/")) { if (stack.isEmpty()) throw java.io.IOException("bad xml"); stack.removeAt(stack.lastIndex); continue }
        val name = tag.trimEnd('/').split(Regex("\\s"), 2)[0]; val at = Regex("([\\w:.-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").findAll(tag.drop(name.length)).associate { it.groupValues[1] to un(it.groupValues[2].ifEmpty { it.groupValues[3] }) }
        val n = Element(name, at); stack.lastOrNull()?.let { it.childNodes.l += n; it.parts += n }; if (root == null) root = n; if (!tag.endsWith("/")) stack += n
    }
    return Document(root ?: throw java.io.IOException("empty xml"))
}
