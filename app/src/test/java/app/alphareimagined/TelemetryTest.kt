package app.alphareimagined

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ONNX Runtime trae un componente que arranca con la app y envía datos de uso a Microsoft. Al subir de versión podría volver. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class TelemetryTest {
    @Test fun `la app no lleva la telemetría de ONNX Runtime`() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        val all = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_PROVIDERS).providers.orEmpty().map { it.name }
        assertTrue("se ve el manifiesto combinado", all.any { "InitializationProvider" in it })
        assertTrue("sobra: $all", all.none { it.startsWith("ai.onnxruntime") })
    }
}
