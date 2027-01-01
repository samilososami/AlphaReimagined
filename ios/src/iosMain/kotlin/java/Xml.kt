package javax.xml.parsers

import java.io.InputStream

class DocumentBuilder { fun parse(i: InputStream) = org.w3c.dom.parse(i.readBytes().decodeToString()); fun parse(s: org.xml.sax.InputSource) = org.w3c.dom.parse(s.text); fun setEntityResolver(f: Any?) {} }
class DocumentBuilderFactory { var isNamespaceAware = false; var isExpandEntityReferences = false; fun setFeature(n: String, v: Boolean) {}; fun newDocumentBuilder() = DocumentBuilder(); companion object { fun newInstance() = DocumentBuilderFactory() } }
