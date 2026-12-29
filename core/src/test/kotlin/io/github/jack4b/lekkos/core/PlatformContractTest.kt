package io.github.jack4b.lekkos.core

import io.github.jack4b.lekkos.core.catalog.CatalogParser
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.model.RomRegion
import io.github.jack4b.lekkos.core.platform.HyperOsPlatform
import io.github.jack4b.lekkos.core.platform.OplusPlatform
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.core.platform.RomInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
            assertEquals(platform, PlatformRegistry.byId(platform.id))
            platform.catalogAsset?.let { file ->
                val catalog = CatalogParser.parse(asset(file), expectedPlatform = platform.id)
                assertTrue(platform.id, catalog.packages.isNotEmpty())
            }
        }
    }

    @Test
    fun `sprzatac wolno dopiero z baza i czerwonymi liniami`() {
        PlatformRegistry.all.filter { it.catalogAsset != null || it.support.canModify }.forEach { platform ->
            assertNotNull("${platform.id}: brak bazy", platform.catalogAsset)
            assertNotNull("${platform.id}: brak instrukcji odblokowania", platform.unlockHint)
            assertTrue("${platform.id}: za krótka lista", platform.criticalRules.exactNames.size >= 10)
            assertTrue("${platform.id}: brak launchera", platform.criticalRules.exactNames.any { "launcher" in it || it.endsWith(".home") })
            assertTrue("${platform.id}: brak pakietów ART", platform.artPackages.isNotEmpty())
        }
    }

    @Test
    fun `baza hyperos wyjasnia kazda czerwona linie`() {
        // Rdzeń „miui” to nazwa zasobów, a nie aplikacja, więc nie ma czego opisywać.
        val described = hyperOsCatalog.packages.filter { it.risk == Risk.PROTECTED }.map { it.id.value }
        assertEquals(emptySet<String>(), HyperOsPlatform.criticalRules.exactNames - described.toSet() - "miui")
    }

    @Test
    fun `czerwone linie hyperos`() {
        listOf(
            "com.miui.securitycenter", "com.miui.home", "com.lbe.security.miui", "com.xiaomi.finddevice", "com.android.updater",
            "com.miui.systemui.carriers.overlay", "com.android.wifi.resources.xiaomi", "com.android.phone.overlay.miui",
            "com.android.server.telecom.overlay.miui", "android.miui.overlay.telephony", "com.miui.core.internal.services",
            "com.android.networkstack.tethering.inprocess",
        ).forEach { assertTrue(it, PlatformRegistry.isCriticalAnywhere(pkg(it))) }
    }

    @Test
    fun `instrukcje przed skanem dobiera producent`() {
        assertEquals(HyperOsPlatform, PlatformRegistry.byManufacturer("Xiaomi"))
        assertEquals(OplusPlatform, PlatformRegistry.byManufacturer("OnePlus"))
        assertNull(PlatformRegistry.byManufacturer("samsung"))
    }

    @Test
    fun `wykrywanie nie myli systemow`() {
        assertNull(PlatformRegistry.detect(emptyMap()))
        assertNull(PlatformRegistry.detect(mapOf("ro.product.brand" to "Xiaomi"))) // np. Android One
        // LineageOS na telefonie Xiaomi: numer i region są, nazwy wersji HyperOS nie ma.
        assertNull(
            PlatformRegistry.detect(
                mapOf(
                    "ro.product.brand" to "Xiaomi", "ro.mi.os.version.code" to "3",
                    "ro.mi.os.version.incremental" to "OS3.0.4.0.WNEMIXM", "ro.miui.build.region" to "global",
                ),
            ),
        )
        assertEquals(HyperOsPlatform, PlatformRegistry.detect(hyperOsProps))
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
    fun `hyperos i miui wersja region i kompilacja`() {
        fun hyper(name: String, build: String, vararg more: Pair<String, String>) =
            HyperOsPlatform.describe(mapOf("ro.mi.os.version.name" to name, "ro.mi.os.version.incremental" to build, *more))

        assertEquals(RomInfo("HyperOS", "2.0.204.0", RomRegion.GLOBAL, "OS2.0.204.0.VGPMIXM"), hyper("OS2.0", "OS2.0.204.0.VGPMIXM"))
        assertEquals(RomInfo("HyperOS", "2.0.203.0", RomRegion.CHINA, "OS2.0.203.0.VMCCNXM"), hyper("OS2.0", "OS2.0.203.0.VMCCNXM"))
        assertEquals(RomRegion.GLOBAL, hyper("OS2.0", "OS2.0.207.0.VMWEUXM").region)
        // Chińska wersja testowa: zamiast numeru data, więc region mówi tylko osobny klucz.
        assertEquals(RomInfo("HyperOS", "1.0", RomRegion.CHINA, "23.9.28"), hyper("OS1.0", "23.9.28", "ro.miui.build.region" to "cn"))
        // HyperOS 1 podaje w starych kluczach numer MIUI „816”.
        assertEquals("1.0.6.0", hyper("OS1.0", "OS1.0.6.0.UNRMIXM", "ro.miui.ui.version.name" to "V816").version)
        assertEquals(RomRegion.UNKNOWN, HyperOsPlatform.describe(mapOf("ro.mi.os.version.name" to "OS3.0")).region)

        fun miui(vararg props: Pair<String, String>) = HyperOsPlatform.describe(mapOf(*props))
        assertEquals(
            RomInfo("MIUI", "14.0.5.0", RomRegion.CHINA, "V14.0.5.0.TMACNXM"),
            miui("ro.miui.ui.version.name" to "V140", "ro.build.version.incremental" to "V14.0.5.0.TMACNXM"),
        )
        assertEquals("12.5", miui("ro.miui.ui.version.name" to "V125").version)
        assertEquals("11", miui("ro.miui.ui.version.name" to "V11").version)
    }

    @Test
    fun `wyjatki od szerokich prefiksow dzialaja`() {
        assertFalse(PlatformRegistry.isCriticalAnywhere(pkg("com.mediatek.omacp")))
        assertTrue(PlatformRegistry.isCriticalAnywhere(pkg("com.mediatek.ims")))
    }
}
