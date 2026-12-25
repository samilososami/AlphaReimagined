package app.alphareimagined

import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.data.Ledger
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun at(d: LocalDate, name: String, size: Long = 1000, hour: Int = 12) =
    Shot(0, name, size, 0, 0, d.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), kindOf(0, name))

class TallyTest {
    private val d = LocalDate.of(2026, 12, 24)

    @Test fun estados() {
        val a = at(d, "A.JPG"); val b = at(d, "B.JPG", 500); val c = at(d.plusDays(1), "C.JPG"); val e = at(d.plusDays(3), "E.JPG")
        val t = tally(listOf(a, b, c, e), setOf(a.key, c.key))
        assertEquals(Tally.State.SOME, t.getValue(d).state); assertEquals(500, t.getValue(d).missingBytes)
        assertEquals(Tally.State.ALL, t.getValue(d.plusDays(1)).state); assertEquals(Tally.State.NONE, t.getValue(d.plusDays(3)).state)
        val all = t.values.sum(); assertEquals(4, all.total); assertEquals(2, all.missing); assertEquals(1500, all.missingBytes)
    }

    @Test fun rachas() {
        assertEquals(0, streakDays(emptyList()).size); assertEquals(1, streakDays(listOf(d)).size)
        assertEquals(3, streakDays(listOf(d.plusDays(9), d, d.plusDays(2), d.plusDays(1), d.plusDays(10))).size)
        assertEquals("a igual largo, la reciente", listOf(d.plusDays(5), d.plusDays(6)), streakDays(listOf(d, d.plusDays(1), d.plusDays(5), d.plusDays(6))))
        // Fin de año incluido.
        assertEquals(9, streakDays((0L..8L).map(d::plusDays)).size)
    }

    @Test fun niveles() {
        assertEquals(0, level(0, 100)); assertEquals(1, level(1, 100)); assertEquals(5, level(100, 100)); assertEquals(1, level(1, 0).coerceAtLeast(1))
        assertTrue((1..100).map { level(it, 100) }.zipWithNext().all { (a, b) -> a <= b })
    }

    @Test fun diasElegidos() {
        speak(Tongue.ENGLISH)
        assertEquals("24 Dec 2026", daysText(setOf(d))); assertEquals("24 to 26 Dec 2026", daysText((0L..2L).map(d::plusDays).toSet()))
        assertEquals("2 days", daysText(setOf(d, d.plusDays(5)))); assertEquals("30 Dec to 2 Jan 2027".length, daysText((6L..9L).map(d::plusDays).toSet()).length - " 2026".length)
    }

    @Test fun nombresDeCarpeta() {
        assertEquals("Lisboa 2026", Shelves.clean("  Lisboa   2026 ")); assertEquals("a b c", Shelves.clean("a/b:c")); assertEquals("oculta", Shelves.clean("..oculta.."))
        assertNull(Shelves.clean(" /// ")); assertNull(Shelves.clean("...")); assertEquals(60, Shelves.clean("x".repeat(200))!!.length)
    }

    /** La clave guarda lo justo para volver a saber de qué día es y qué era. */
    @Test fun deLaClaveALaFoto() {
        val a = at(d, "DSC00012.ARW", 24_000_000)
        val b = shotOf(a.key)!!
        assertEquals(a.key, b.key); assertEquals(d, b.day); assertEquals(Kind.RAW, b.kind); assertNull(shotOf("rara"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LedgerAlbumsTest {
    private val d = LocalDate.of(2026, 12, 24)
    private val ledger = Ledger(ApplicationProvider.getApplicationContext())

    @Test fun loQueSeDiceDeUnaFotoMandaSobreSuDia() {
        val trip = ledger.newAlbum("Lisboa"); val street = ledger.newAlbum("Street")
        val a = at(d, "A.JPG"); val b = at(d, "B.JPG"); val c = at(d.plusDays(1), "C.JPG")
        ledger.shelve(trip, emptyList(), listOf(d))
        ledger.shelve(street, listOf(b.key, c.key), emptyList())
        var s = ledger.shelves()
        assertEquals("Lisboa", s.of(a)!!.name); assertEquals("Street", s.of(b)!!.name); assertEquals("Street", s.of(c)!!.name)
        assertEquals("la que se haga después ese día también entra", "Lisboa", s.of(at(d, "Z.JPG", hour = 23))!!.name)
        assertEquals("la misma foto por Wi-Fi, unos segundos antes", "Street", s.of(c.copy(takenAt = c.takenAt - 4000))!!.name)
        // Fuera de cualquier álbum aunque su día tenga uno.
        ledger.shelve(Shelves.NONE, listOf(a.key), emptyList()); assertNull(ledger.shelves().of(a))
        // El día entero a otro álbum: vale para todas, también las que se habían dicho aparte.
        ledger.shelve(street, emptyList(), listOf(d), listOf(a.key, b.key)); s = ledger.shelves()
        assertEquals("Street", s.of(a)!!.name); assertEquals("Street", s.of(b)!!.name); assertEquals(listOf(d), s.daysOf(street)); assertTrue(s.daysOf(trip).isEmpty())
        ledger.renameAlbum(street, "Calle"); assertEquals("Calle", ledger.shelves().of(b)!!.name)
        ledger.dropAlbum(street); s = ledger.shelves(); assertNull(s.of(b)); assertNull(s.of(d)); assertEquals(listOf("Lisboa"), s.albums.map { it.name })
    }

    /** Quien venga de la versión anterior conserva su historial. */
    @Test fun seActualizaSinPerderNada() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        app.openOrCreateDatabase("ledger.db", 0, null).use { db ->
            db.execSQL("DROP TABLE IF EXISTS album"); db.execSQL("DROP TABLE IF EXISTS album_shot"); db.execSQL("DROP TABLE IF EXISTS album_day")
            db.execSQL("CREATE TABLE IF NOT EXISTS saved(key TEXT PRIMARY KEY, loose TEXT, uri TEXT, at INTEGER)")
            db.execSQL("CREATE TABLE IF NOT EXISTS meta(key TEXT PRIMARY KEY, lens TEXT, iso INTEGER, f REAL, exp REAL, focal REAL, lat REAL, lon REAL, orient INTEGER, place TEXT)")
            db.execSQL("INSERT INTO saved VALUES('a.jpg|1|2','a.jpg|2','content://x/1',0)"); db.version = 1
        }
        val l = Ledger(app)
        assertEquals("content://x/1", l.saved().single().uri); assertTrue(l.shelves().albums.isEmpty()); l.newAlbum("Nuevo")
        assertEquals(1, l.shelves().albums.size); l.moved("a.jpg|1|2", "content://x/2"); assertEquals("content://x/2", l.saved().single().uri)
    }
}
