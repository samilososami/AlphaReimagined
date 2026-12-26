package app.alphareimagined

import androidx.test.core.app.ApplicationProvider
import app.alphareimagined.core.*
import app.alphareimagined.data.SavedBlue
import app.alphareimagined.link.*
import java.time.Duration
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** Una ZV-E10 por Bluetooth, con sus manías: decide si admite el mando al conectar, y solo se la oye sin nadie conectado. */
private class FakeAlpha : Radio {
    var power = true; var standby = false; var remote = true
    /** Cuántas conexiones más rechazan el mando aunque esté activado. */
    var stubborn = 0
    var echoes = true
    var connections = 0; val written = ArrayList<Pair<Int, String>>(); var line: Line? = null; var rolling = false; var forgotten = false
    override val exists = true; override val on = true
    override fun allowed() = true
    private fun advert() = Advert(false, true, power, standby, remote)
    override fun search() = flowOf(listOf(Nearby(ADDRESS, "ZV-E10", advert(), -50)))
    override fun spot(address: String, haste: Haste): Flow<Advert> = flow { while (true) { if ((power || standby) && line?.alive?.value != true) emit(advert()); delay(200) } }
    override suspend fun connect(address: String): Cord {
        delay(150)
        if (!power && !standby) throw Told("no contesta")
        check(line?.alive?.value != true) { "dos conexiones a la vez" }
        connections++
        return Line(remote && stubborn-- <= 0).also { line = it }
    }
    override suspend fun pair(n: Nearby) = connect(n.address)
    override fun forget(address: String): Boolean { forgotten = true; return true }
    fun off() { power = false; line?.close() }

    inner class Line(private val obeys: Boolean) : Cord {
        override val alive = MutableStateFlow(true); override val news = MutableSharedFlow<Pair<Int, ByteArray>>(0, 32); override val stale = MutableStateFlow(false)
        override suspend fun settle() { stale.value = false }
        // Con el mando activado, el servicio que enciende el Wi-Fi no está.
        override fun has(c: Int) = c in setOf(Blue.BUTTON, Blue.ECHO, Blue.SETUP) || (!remote && c in setOf(Blue.WIFI, Blue.SSID, Blue.PASSWORD, Blue.STATE))
        override suspend fun bond() {}
        override suspend fun follow(c: Int) = true
        override suspend fun read(c: Int): ByteArray? { delay(20); return when (c) { Blue.SSID -> byteArrayOf(0, 0, 0) + "DIRECT-ab:ZV-E10".toByteArray(); Blue.PASSWORD -> byteArrayOf(0, 0, 0) + "clave123".toByteArray(); Blue.STATE -> byteArrayOf(0, 1, 1, 2); else -> null } }
        override suspend fun write(c: Int, b: ByteArray): Int {
            delay(20); if (!alive.value) return -1
            val hex = b.joinToString("") { "%02x".format(it) }; written += c to hex
            fun tell(kind: Int, on: Boolean) { if (echoes) news.tryEmit(Blue.ECHO to byteArrayOf(2, kind.toByte(), if (on) 0x20 else 0)) }
            return when (c) {
                Blue.BUTTON -> if (!obeys || !power) 144 else { when (hex) { "0107" -> tell(0x3F, true); "0109" -> tell(0xA0, true); "0108" -> tell(0xA0, false); "0106" -> tell(0x3F, false); "010f" -> { rolling = !rolling; tell(0xD5, rolling) } }; 0 }
                // El primer byte cuenta los que siguen: una orden a la que le falta alguno es un error.
                Blue.SETUP -> if (b[0].toInt() != b.size - 1) 133 else { if (hex == "03081300") off(); 0 }
                else -> 0
            }
        }
        override fun close() { alive.value = false }
    }
    companion object { const val ADDRESS = "AA:BB" }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BondTest {
    private val hub = Hub(ApplicationProvider.getApplicationContext()); private val cam = FakeAlpha(); private val bond = Bond(hub, cam)
    private fun pass(ms: Long, until: () -> Boolean = { false }): Boolean { var left = ms; while (left > 0 && !until()) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); left -= 20 }; return until() }
    private val tie get() = bond.tie.value
    private fun paired() { hub.prefs.update { it.copy(blue = SavedBlue(FakeAlpha.ADDRESS, "ZV-E10")) } }
    @After fun fuera() { bond.watch(false); bond.near(false); pass(300) }

    @Test fun mando() {
        paired(); bond.watch(true)
        assertTrue(pass(3000) { tie.commander == Commander.READY }); assertTrue(tie.on); assertEquals(1, cam.connections)
        cam.written.clear()
        bond.shoot { delay(50) }; assertTrue(pass(3000) { tie.taken == 1 }); pass(500)
        assertEquals(listOf("0107", "0109", "0108", "0106"), cam.written.map { it.second })
        bond.roll(); assertTrue(pass(3000) { tie.rolling }); pass(500); bond.roll(); assertTrue(pass(3000) { !tie.rolling }); pass(500)
        cam.written.clear(); bond.zoom(true) { delay(400) }; pass(1500); assertEquals(listOf("024540", "024400"), cam.written.map { it.second })
        assertNull(bond.trouble.value)
    }

    /** Medio disparo: enfoca y se queda así. Al soltar no hay foto; al apretar del todo, sí. */
    @Test fun medioDisparo() {
        paired(); bond.watch(true); assertTrue(pass(3000) { tie.commander == Commander.READY }); cam.written.clear()
        val a = app.alphareimagined.ui.Grip(); bond.shoot(a::full, a::held); assertTrue(pass(1000) { tie.focused }); pass(4000)
        assertEquals(listOf("0107"), cam.written.map { it.second }); a.lift(); pass(500)
        assertEquals(listOf("0107", "0106"), cam.written.map { it.second }); assertEquals(0, tie.taken); assertFalse(tie.focused); cam.written.clear()
        val b = app.alphareimagined.ui.Grip(); bond.shoot(b::full, b::held); pass(2000); b.fire(); assertTrue(pass(1000) { tie.taken == 1 }); pass(1500)
        assertEquals("sigue apretado mientras el dedo siga ahí", listOf("0107", "0109"), cam.written.map { it.second }); b.lift(); pass(500)
        assertEquals(listOf("0107", "0109", "0108", "0106"), cam.written.map { it.second }); assertNull(bond.trouble.value)
    }

    /** Lo que pasaba: el mando se activa en el menú con el móvil ya conectado, y la cámara sigue diciendo que no hasta reconectar. */
    @Test fun activarloDespues() {
        cam.remote = false; paired(); bond.watch(true)
        assertTrue(pass(8000) { tie.commander == Commander.OFF }); assertTrue(tie.on)
        cam.remote = true
        assertTrue(pass(25_000) { tie.commander == Commander.READY }); bond.shoot {}; assertTrue(pass(3000) { tie.taken == 1 })
    }

    @Test fun rechazoPasajero() {
        cam.stubborn = 1; paired(); bond.watch(true)
        var blinked = false; assertTrue(pass(8000) { if (cam.connections > 0 && !tie.on) blinked = pass(200) { tie.on }.not(); tie.commander == Commander.READY })
        assertEquals(2, cam.connections); assertFalse("en pantalla no se nota", blinked); assertNull(bond.trouble.value)
    }

    @Test fun rechazoDeVerdad() {
        cam.stubborn = 99; paired(); bond.watch(true)
        assertTrue(pass(8000) { tie.commander == Commander.REFUSED }); assertEquals(144, tie.code)
        bond.forget(); pass(500); assertTrue(cam.forgotten); assertNull(hub.prefs.now.blue); assertFalse(tie.on)
    }

    /** Deja de admitirlo a mitad: lo dice y averigua por qué. */
    @Test fun desactivarloDespues() {
        paired(); bond.watch(true); assertTrue(pass(3000) { tie.commander == Commander.READY })
        cam.remote = false; cam.line!!.close(); assertTrue(pass(12_000) { tie.commander == Commander.OFF })
    }

    @Test fun apagar() {
        cam.standby = true; paired(); bond.watch(true); assertTrue(pass(3000) { tie.commander == Commander.READY })
        val before = cam.connections
        bond.sleep(); assertTrue(pass(3000) { !cam.power }); pass(40_000)
        assertNull(bond.trouble.value); assertTrue(tie.asleep); assertFalse(tie.on)
        assertEquals("apagada no se la vuelve a despertar", before, cam.connections)
        cam.power = true; assertTrue(pass(8000) { tie.on }); assertFalse(tie.asleep)
    }

    /** Con la app abierta se mantiene el enlace; al salir, o al pasar al Wi-Fi, se suelta. */
    @Test fun enlaceDeFondo() {
        paired(); pass(2000); assertEquals(0, cam.connections)
        bond.near(true); assertTrue(pass(5000) { tie.on && tie.commander == Commander.READY })
        bond.watch(true); pass(1000); assertEquals("la misma conexión", 1, cam.connections); assertTrue(tie.on)
        bond.watch(false); bond.near(false); assertTrue(pass(2000) { !tie.on }); assertFalse(cam.line!!.alive.value)
    }

    @Test fun encenderElWifi() {
        cam.power = false; cam.standby = true; cam.remote = false; paired(); bond.near(true); pass(3000); assertTrue(tie.asleep); assertEquals(0, cam.connections)
        val got = arrayOfNulls<CamCode>(1); hub.scope.async { got[0] = bond.wake() }
        assertTrue(pass(10_000) { got[0] != null }); assertEquals("DIRECT-ab:ZV-E10", got[0]!!.ssid); assertEquals("clave123", got[0]!!.password)
    }

    /** En manual la cámara no dice que ha enfocado, y algunas no dicen nada: se dispara igual. */
    @Test fun sinAvisos() {
        cam.echoes = false; paired(); bond.watch(true); assertTrue(pass(3000) { tie.commander == Commander.READY }); cam.written.clear()
        bond.shoot {}; pass(4000); assertEquals(listOf("0107", "0109", "0108", "0106"), cam.written.map { it.second })
        bond.roll(); assertTrue(pass(4000) { tie.rolling })
    }

    @Test fun anuncio() {
        fun ad(vararg b: Int) = Advert.parse(ByteArray(b.size) { b[it].toByte() })!!
        // Una a6400 con el mando activado y sin activar, y una A7 III con todo.
        assertEquals(true, ad(3, 0, 0x64, 0, 0x45, 0x31, 0x22, 0xEC, 0).remote); assertEquals(false, ad(3, 0, 0x64, 0, 0x45, 0x31, 0x22, 0xE8, 0).remote)
        assertEquals(true, ad(3, 0, 0x64, 0, 0x45, 0x31, 0x22, 0xAF, 0).remote); assertNull(ad(3, 0, 0x64, 0, 0x45, 0x31).remote)
        for (b in listOf(Blue.SLEEP, Blue.STAY, Blue.PAIR)) assertEquals("el primer byte cuenta los demás", b.size - 1, b[0].toInt())
    }
}
