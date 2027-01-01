package org.xml.sax

class InputSource(internal val text: String) { constructor(r: java.io.StringReader) : this(r.s) }
