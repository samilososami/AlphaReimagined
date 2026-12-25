package app.alphareimagined

import app.alphareimagined.core.*
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class WordsTest {
    @After fun ingles() = speak(Tongue.ENGLISH)

    private fun all(w: Words) = Words::class.java.methods.filter { it.parameterCount == 0 && it.name.startsWith("get") && it.name != "getLocale" }
        .associate { it.name to when (val v = it.invoke(w)) { is List<*> -> v.joinToString(" "); else -> v.toString() } }

    @Test fun ingles_por_defecto_y_se_cambia() {
        assertEquals("Try again", say.retry); speak(Tongue.SPANISH); assertEquals("Reintentar", say.retry)
    }

    @Test fun tono() {
        val first = Regex("(?i)\\b(I|I'm|my|me|veo|puedo|podido|encuentro|conecto|leo|estoy|mi)\\b")
        for (w in listOf(English, Spanish)) for ((k, v) in all(w)) {
            assertTrue(k, v.isNotBlank()); assertFalse("$k: $v", first.containsMatchIn(v)); assertFalse("$k: $v", '¿' in v || '¡' in v || '!' in v || '—' in v)
        }
        for ((k, v) in all(English)) assertFalse("$k: $v", Regex("[áéíóúñ]").containsMatchIn(v))
    }

    @Test fun fechasYCifras() {
        val today = LocalDate.of(2026, 12, 25)
        assertEquals("Thursday 24 December".length, dayTitle(LocalDate.of(2026, 12, 17), today).length)
        assertEquals("Yesterday", dayTitle(today.minusDays(1), today)); assertEquals("2,113 files", say.files(2113)); assertEquals("1 file", say.files(1))
        speak(Tongue.SPANISH)
        assertEquals("Jueves 17 de diciembre", dayTitle(LocalDate.of(2026, 12, 17), today)); assertEquals("12.113 archivos", say.files(12113)); assertEquals("1 archivo", say.files(1))
    }
}
