package io.github.jack4b.lekkos.core

import io.github.jack4b.lekkos.core.analysis.AuditComparator
import io.github.jack4b.lekkos.core.analysis.PackageFilter
import io.github.jack4b.lekkos.core.engine.DeviceInspector
import io.github.jack4b.lekkos.core.engine.SampleCollector
import io.github.jack4b.lekkos.core.engine.SessionEngine
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.model.RomRegion
import io.github.jack4b.lekkos.core.report.Lang
import io.github.jack4b.lekkos.core.report.ReportBundle
import io.github.jack4b.lekkos.core.report.ReportFormat
import io.github.jack4b.lekkos.core.report.ReportRenderer
import io.github.jack4b.lekkos.core.safety.ProtectionReason
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.OperationFactory
import io.github.jack4b.lekkos.core.session.SessionKind
import io.github.jack4b.lekkos.core.shell.OutcomeStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** System rozpoznany i opisany, ale niesprawdzony na telefonie: wolno czytać i cofać, nie wolno wyłączać. */
class ReadOnlyPlatformTest {
    private val phone = hyperOsPhone()
    private val host = FakeHost()
    private val store = FakeStore()
    private val inspector = DeviceInspector(phone, host, fakeCatalogs)
    private var ids = 0
    private val engine = SessionEngine(phone, inspector, store, fakeCatalogs, host) { "id-${ids++}" }

    @Test
    fun `skan rozpoznaje system i ocenia go wedlug wlasnej bazy`() = runTest {
        val report = inspector.audit("a")
        assertEquals("hyperos", report.device.platformId)
        assertEquals("HyperOS", report.device.romName)
        assertEquals("Redmi Test", report.device.displayName)
        assertEquals(RomRegion.GLOBAL, report.device.region)
        assertEquals("OS2.0.204.0.VGPMIXM", report.device.buildId)

        assertTrue(report.rated)
        assertEquals("Analytics i MSA", 2, report.summary.activeBloat)
        assertEquals(ProtectionReason.CRITICAL, report.packages.single { it.name == pkg("com.miui.home") }.protection)
        val analytics = report.packages.single { it.name == pkg("com.miui.analytics") }
        assertEquals(140, analytics.metrics.wakeups)
        assertEquals(1, analytics.metrics.jobs)
        assertEquals(Risk.SAFE, analytics.risk)
    }

    @Test
    fun `nierozpoznany system nie dostaje oceny`() = runTest {
        phone.props = hyperOsProps.filterKeys { "mi.os" !in it && "miui" !in it }
        val report = inspector.audit("a")
        assertNull(report.device.platformId)
        assertFalse(report.rated)
        assertNull("100/100 byłoby kłamstwem", report.summary.healthScore)
        assertNull(AuditComparator.compare(report, report.copy(id = "b")))
        assertTrue(PackageFilter.BACKGROUND.matches(report.packages.single { it.name == pkg("com.miui.analytics") }))
        assertFalse(PackageFilter.RECOMMENDED in PackageFilter.available(rated = false))
        val text = ReportRenderer(Lang.PL).render(ReportBundle(generatedAt = 0, audit = report), ReportFormat.MARKDOWN)
        assertTrue("Najbardziej aktywne w tle" in text)
        assertFalse("Kondycja" in text)
        assertFalse("null" in text)
    }

    @Test
    fun `silnik odmawia wylaczania, a odmrazanie dziala`() = runTest {
        phone.apps.getValue("com.miui.msa.global").state = PackageState.DISABLED
        val operations = listOf(
            OperationFactory.create(ActionType.FREEZE, pkg("com.miui.analytics"), "Analytics"),
            OperationFactory.create(ActionType.UNINSTALL, pkg("com.miui.home"), "Launcher"),
            OperationFactory.create(ActionType.RESTRICT_BACKGROUND, pkg("com.miui.analytics"), "Analytics"),
            OperationFactory.create(ActionType.UNFREEZE, pkg("com.miui.msa.global"), "MSA"),
        )
        val results = engine.execute(operations, SessionKind.BATCH, "test").results
        results.take(3).forEach {
            assertEquals(OutcomeStatus.SKIPPED_PROTECTED, it.status)
            assertEquals(ProtectionReason.UNSUPPORTED_PLATFORM, it.protection)
        }
        assertEquals(OutcomeStatus.SUCCESS, results.last().status)
        assertEquals(PackageState.ENABLED, phone.state("com.miui.analytics"))
        assertEquals(PackageState.ENABLED, phone.state("com.miui.msa.global"))
        assertEquals("tylko odmrożenie", listOf("pm enable --user 0 com.miui.msa.global"), phone.writes)
    }

    @Test
    fun `raport zna wersje i opisy hyperos`() = runTest {
        val text = ReportRenderer(Lang.PL).render(ReportBundle(generatedAt = 0, audit = inspector.audit("a")), ReportFormat.MARKDOWN)
        assertTrue(text, "HyperOS 2.0.204.0" in text)
        assertTrue("com.miui.analytics" in text)
        assertTrue("Kondycja" in text)
        assertFalse("bez rady, której aplikacja nie wykona", "zamrozić" in text)
        assertFalse("null" in text)
    }

    @Test
    fun `probka ma dane dla parserow i nie zdradza wlasciciela`() = runTest {
        val sample = SampleCollector(phone, inspector).collect()
        assertTrue("[ro.mi.os.version.incremental]: [OS2.0.204.0.VGPMIXM]" in sample)
        assertTrue("com.miui.home ENABLED uid=10110 /product/priv-app" in sample)
        assertTrue("61,440K: com.miui.analytics (pid 3111)" in sample)
        assertTrue("u0a111:com.miui.analytics +12s345ms running, 140 wakeups:" in sample)
        assertTrue("własnych aplikacji: 3" in sample)
        listOf("a1b2c3d4", "ro.serialno", "com.example", "com.shortname", "org.hidden", "<aplikacja").forEach {
            assertFalse("Wyciekło: $it\n$sample", it in sample)
        }
        assertTrue("Próbka tylko czyta: ${phone.writes}", phone.writes.isEmpty())
    }
}
