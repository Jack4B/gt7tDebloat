package io.github.jack4b.lekkos.core

import io.github.jack4b.lekkos.core.catalog.CatalogParser
import io.github.jack4b.lekkos.core.model.RomRegion
import io.github.jack4b.lekkos.core.platform.OplusPlatform
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kontrakt każdej obsługiwanej rodziny systemów. Nowa platforma (np. HyperOS) dopisana do
 * [PlatformRegistry] jest tu sprawdzana automatycznie, bez zmiany testu.
 */
class PlatformContractTest {

    @Test
    fun `kazda platforma ma wlasny identyfikator i poprawna baze`() {
        assertEquals(PlatformRegistry.all.size, PlatformRegistry.all.map { it.id }.toSet().size)
        PlatformRegistry.all.forEach { platform ->
            assertTrue(platform.id, platform.id.matches(Regex("[a-z0-9_]+")))
            val catalog = CatalogParser.parse(asset(platform.catalogAsset), expectedPlatform = platform.id)
            assertTrue(platform.id, catalog.packages.isNotEmpty())
            assertEquals(platform, PlatformRegistry.byId(platform.id))
        }
    }

    @Test
    fun `kazda platforma chroni swoj launcher i rdzen`() {
        PlatformRegistry.all.forEach { platform ->
            assertTrue("${platform.id}: za krótka lista", platform.criticalRules.exactNames.size >= 10)
            assertTrue("${platform.id}: brak launchera", platform.criticalRules.exactNames.any { "launcher" in it || it.endsWith(".home") })
            assertTrue("${platform.id}: brak pakietów ART", platform.artPackages.isNotEmpty())
        }
    }

    @Test
    fun `wykrywanie nie myli systemow`() {
        assertNull(PlatformRegistry.detect(emptyMap()))
        assertNull(PlatformRegistry.detect(mapOf("ro.product.brand" to "Xiaomi", "ro.mi.os.version.name" to "OS3.0")))
        assertNull(PlatformRegistry.detect(mapOf("ro.product.brand" to "realme"))) // realme z obcym ROM-em
        assertEquals(OplusPlatform, PlatformRegistry.detect(FakePhone().props))
    }

    @Test
    fun `coloros global i chiny`() {
        val base = FakePhone().props
        val rom = OplusPlatform.describe(base)
        assertEquals("ColorOS", rom.name)
        assertEquals("17.0.0", rom.version)
        assertEquals(RomRegion.GLOBAL, rom.region)
        assertEquals(RomRegion.CHINA, OplusPlatform.describe(base + ("ro.oplus.image.system_ext.area" to "domestic")).region)
        assertEquals(RomRegion.CHINA, OplusPlatform.describe(base + ("ro.build.display.id" to "PYB110_17.0.0.1(CN01)")).region)
        assertEquals("realme UI", OplusPlatform.describe(base + ("ro.build.version.oplusrom" to "V16.0.0")).name)
        assertEquals("OxygenOS", OplusPlatform.describe(base + ("ro.product.brand" to "OnePlus")).name)
    }

    @Test
    fun `wyjatki od szerokich prefiksow dzialaja`() {
        assertFalse(PlatformRegistry.isCriticalAnywhere(pkg("com.mediatek.omacp")))
        assertTrue(PlatformRegistry.isCriticalAnywhere(pkg("com.mediatek.ims")))
    }
}
