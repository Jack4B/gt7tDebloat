package io.github.jack4b.lekkos.core

import io.github.jack4b.lekkos.core.analysis.AuditComparator
import io.github.jack4b.lekkos.core.analysis.AuditReport
import io.github.jack4b.lekkos.core.analysis.ComparedMetric
import io.github.jack4b.lekkos.core.analysis.Explainer
import io.github.jack4b.lekkos.core.analysis.ImpactScore
import io.github.jack4b.lekkos.core.analysis.MetricSource
import io.github.jack4b.lekkos.core.engine.DeviceInspector
import io.github.jack4b.lekkos.core.model.PackageMetrics
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.report.Lang
import io.github.jack4b.lekkos.core.report.ReportBundle
import io.github.jack4b.lekkos.core.report.ReportFormat
import io.github.jack4b.lekkos.core.report.ReportRenderer
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisAndReportTest {
    private val phone = FakePhone()
    private val host = FakeHost()
    private val inspector = DeviceInspector(phone, host, fakeCatalogs)

    private fun alarms(ads: Int) { phone.alarmDump = "  u0a101:com.opos.ads +1s running, $ads wakeups:" }

    private suspend fun audit(): AuditReport = inspector.audit("a")

    @Test
    fun `wynik wplywu rosnie z obciazeniem i nie wychodzi poza skale`() {
        assertEquals(0, ImpactScore.of(PackageMetrics()))
        val light = ImpactScore.of(PackageMetrics(ramKb = 20_000, wakeupsPerHour = 1.0))
        val heavy = ImpactScore.of(PackageMetrics(ramKb = 300_000, wakeupsPerHour = 30.0, jobs = 12, powerMah = 80.0))
        val absurd = ImpactScore.of(PackageMetrics(Long.MAX_VALUE / 2, 900.0, 9999, 9999.0, 9999, 1, 9999.0, 9999.0, 99))
        assertTrue(light in 1 until heavy)
        assertTrue(heavy in 70..100)
        assertEquals(100, absurd)
    }

    @Test
    fun `brakujace zrodla sa wymienione a nie udawane zerem`() = runTest {
        alarms(40)
        val report = audit()
        assertTrue(MetricSource.MEMORY in report.missingSources)
        assertTrue(MetricSource.BATTERY in report.missingSources)
        assertFalse(MetricSource.ALARMS in report.missingSources)
        assertEquals(null, report.summary.bloatRamKb)
        assertEquals(40, report.summary.bloatWakeups)
        assertEquals(20.0, report.summary.bloatWakeupsPerHour!!, 0.001)
        assertEquals(3, report.summary.activeBloat) // ads, market, logkit
    }

    @Test
    fun `po zamrozeniu tempo wybudzen spada mimo ze licznik androida nie maleje`() = runTest {
        alarms(40)
        val before = audit()
        phone.apps.getValue("com.opos.ads").state = PackageState.DISABLED
        host.uptime += 3_600_000
        alarms(41)
        val comparison = AuditComparator.compare(before, audit())!!
        val wakeups = comparison.rows.single { it.metric == ComparedMetric.WAKEUPS_PER_HOUR }
        assertTrue(comparison.wakeupsReliable)
        assertEquals(20.0, wakeups.before, 0.001)
        assertEquals(1.0, wakeups.after, 0.001)
        assertTrue(comparison.rows.single { it.metric == ComparedMetric.HEALTH }.improved)
    }

    @Test
    fun `porownanie po chwili jest oznaczone jako wstepne`() = runTest {
        alarms(40)
        val before = audit()
        host.uptime += 60_000
        assertFalse(AuditComparator.compare(before, audit())!!.wakeupsReliable)
    }

    @Test
    fun `wyjasnienia odmieniaja sie po polsku`() = runTest {
        suspend fun text(count: Int, lang: Lang = Lang.PL): String {
            alarms(count)
            return Explainer(lang).explain(audit().packages.single { it.name == pkg("com.opos.ads") })
        }
        assertEquals("1 wybudzenie; można bezpiecznie zamrozić.", text(1))
        assertEquals("42 wybudzenia; można bezpiecznie zamrozić.", text(42))
        assertEquals("112 wybudzeń; można bezpiecznie zamrozić.", text(112))
        assertEquals("42 wakeups; safe to freeze.", text(42, Lang.EN))
    }

    @Test
    fun `raporty zawieraja te same dane i nie przepuszczaja znacznikow`() = runTest {
        alarms(40)
        val before = audit()
        val evil = before.copy(
            packages = before.packages.map {
                if (it.name == pkg("com.opos.ads")) it.copy(label = "<img src=x onerror=1>|x") else it
            },
        )
        val bundle = ReportBundle(generatedAt = 0, audit = evil, comparison = AuditComparator.compare(before, evil))
        val renderer = ReportRenderer(Lang.PL, ZoneOffset.UTC)
        val html = renderer.render(bundle, ReportFormat.HTML)
        val markdown = renderer.render(bundle, ReportFormat.MARKDOWN)
        val json = renderer.render(bundle, ReportFormat.JSON)

        assertFalse("<img" in html)
        assertFalse("http" in html.replace("http-equiv", ""))
        assertFalse("<img" in markdown)
        assertTrue("\\|x" in markdown)
        listOf(html, markdown).forEach {
            assertTrue("realme GT 7T" in it)
            assertTrue("com.opos.ads" in it)
            assertTrue("Kondycja systemu" in it)
        }
        assertEquals(bundle, Json.decodeFromString<ReportBundle>(json))
        assertTrue("System health" in ReportRenderer(Lang.EN, ZoneOffset.UTC).render(bundle, ReportFormat.MARKDOWN))
    }
}
