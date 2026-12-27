package io.github.jack4b.lekkos.core

import io.github.jack4b.lekkos.core.analysis.AuditReport
import io.github.jack4b.lekkos.core.analysis.AuditUpdater
import io.github.jack4b.lekkos.core.analysis.PackageFilter
import io.github.jack4b.lekkos.core.engine.DeviceInspector
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.parse.UsageParser
import io.github.jack4b.lekkos.core.safety.GuardContext
import io.github.jack4b.lekkos.core.safety.ProtectionReason
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.ChangePlanner
import io.github.jack4b.lekkos.core.session.OperationResult
import io.github.jack4b.lekkos.core.session.SessionKind
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.core.shell.OutcomeStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanningTest {
    private val phone = FakePhone().apply { app("com.heytap.mcs", uid = 10_110) }
    private val host = FakeHost()
    private val inspector = DeviceInspector(phone, host, fakeCatalogs)

    private fun audit(): AuditReport = runBlocking { inspector.audit("a") }
    private fun guard(): GuardContext = runBlocking { inspector.guardContext("oplus") }

    private fun plan(action: ActionType, vararg names: String) = ChangePlanner.plan(
        audit().packages.filter { it.name.value in names }, action, oplusCatalog, guard(), sdk = 37,
    )

    @Test
    fun `podglad pomija chronione i podaje powod`() {
        val plan = plan(ActionType.FREEZE, "com.opos.ads", "com.oplus.appplatform")
        assertEquals(listOf("com.opos.ads"), plan.operations.map { it.pkg.value })
        assertEquals(ProtectionReason.CRITICAL, plan.skipped.single().reason)
    }

    @Test
    fun `ryzykowne pakiety sa pierwsze i wymagaja potwierdzenia`() {
        val plan = plan(ActionType.FREEZE, "com.opos.ads", "com.heytap.mcs")
        assertEquals(Risk.ADVANCED, plan.operations.first().risk)
        assertTrue(plan.needsAcknowledgement)
        assertFalse(plan(ActionType.FREEZE, "com.opos.ads").needsAcknowledgement)
    }

    @Test
    fun `nieznany pakiet systemowy wymaga potwierdzenia i nie da sie go odinstalowac`() {
        assertTrue(plan(ActionType.FREEZE, "com.oplus.mystery").needsAcknowledgement)
        assertEquals(ProtectionReason.UNKNOWN_FREEZE_ONLY, plan(ActionType.UNINSTALL, "com.oplus.mystery").skipped.single().reason)
    }

    @Test
    fun `pakiet w docelowym stanie jest pomijany bez powodu ochrony`() {
        phone.apps.getValue("com.opos.ads").state = PackageState.DISABLED
        val plan = plan(ActionType.FREEZE, "com.opos.ads")
        assertTrue(plan.operations.isEmpty())
        assertEquals(null, plan.skipped.single().reason)
    }

    @Test
    fun `przywracanie dobiera akcje do stanu`() {
        phone.apps.getValue("com.opos.ads").state = PackageState.DISABLED
        phone.apps.getValue("com.heytap.market").state = PackageState.NOT_INSTALLED
        val plan = ChangePlanner.reactivate(audit().packages.filter { it.name.value in setOf("com.opos.ads", "com.heytap.market") })
        assertEquals(
            mapOf("com.opos.ads" to ActionType.UNFREEZE, "com.heytap.market" to ActionType.REINSTALL),
            plan.operations.associate { it.pkg.value to it.action },
        )
    }

    @Test
    fun `szukanie obejmuje wszystko, a filtr zalecane tylko bezpieczne smieci`() {
        val packages = audit().packages
        assertTrue(PackageFilter.select(packages, PackageFilter.RECOMMENDED, "").all { it.risk!! <= Risk.RECOMMENDED })
        assertEquals("com.oplus.appplatform", PackageFilter.select(packages, PackageFilter.RECOMMENDED, "appplatform").single().name.value)
        assertTrue(PackageFilter.select(packages, PackageFilter.PROTECTED, "").any { it.name.value == "com.oplus.appplatform" })
    }

    @Test
    fun `aplikacja otwierana przez wlasciciela jest oznaczona jako uzywana`() {
        phone.usage["com.opos.ads"] = "00:12"
        phone.usage["com.heytap.market"] = "1:02:03"
        val byName = audit().packages.associateBy { it.name.value }
        assertFalse("Krótkie otwarcie to nie używanie", byName.getValue("com.opos.ads").inUse)
        assertTrue(byName.getValue("com.heytap.market").inUse)
        assertFalse(byName.getValue("com.heytap.mcs").inUse)
    }

    @Test
    fun `czas uzywania to najdluzszy okres, nie suma`() {
        val dump = """
            In-memory daily stats
              packages
                package=com.spotify.music totalTimeUsed="05:10" lastTimeUsed="2026-12-27 10:00:00" appLaunchCount=2
            In-memory yearly stats
                package=com.spotify.music totalTimeUsed="12:00:01" lastTimeUsed="2026-12-27 10:00:00" appLaunchCount=90
        """.trimIndent()
        assertEquals(mapOf(pkg("com.spotify.music") to 43_201L), UsageParser.parseForegroundSeconds(dump))
    }

    @Test
    fun `odznaczone pakiety nie trafiaja do wykonania ani do potwierdzenia ryzyka`() {
        val plan = plan(ActionType.FREEZE, "com.opos.ads", "com.heytap.mcs").without(setOf(pkg("com.heytap.mcs")))
        assertEquals(listOf("com.opos.ads"), plan.operations.map { it.pkg.value })
        assertFalse(plan.needsAcknowledgement)
    }

    @Test
    fun `blokada producenta jest pamietana do zmiany kompilacji systemu`() {
        val ads = pkg("com.opos.ads")
        val session = SessionRecord(
            "s", 1, 2, SessionKind.BATCH, "snap",
            listOf(OperationResult(ads, "OPPO Ads", ActionType.FREEZE, OutcomeStatus.BLOCKED_BY_FIRMWARE)),
        )
        val rescan = AuditUpdater.carryOver(audit(), AuditUpdater.apply(audit(), session))
        val item = rescan.packages.single { it.name == ads }
        assertTrue(item.freezeBlocked)

        fun planned(action: ActionType) = ChangePlanner.plan(listOf(item), action, oplusCatalog, guard(), sdk = 37)
        assertEquals(ProtectionReason.FIRMWARE_LOCKED, planned(ActionType.FREEZE).skipped.single().reason)
        assertEquals(1, planned(ActionType.RESTRICT_BACKGROUND).operations.size)

        phone.props += "ro.build.display.id" to "RMX0000_17.0.0.120(EX01)"
        assertTrue(AuditUpdater.carryOver(audit(), rescan).packages.none { it.freezeBlocked })
    }

    @Test
    fun `podsumowanie liczy tez zamrozone aplikacje spoza partycji systemowej`() {
        phone.app("com.spotify.music", system = false, uid = 10_450, path = "/data/app/x/base.apk")
        phone.apps.getValue("com.spotify.music").state = PackageState.DISABLED
        assertEquals(1, audit().summary.frozen)
    }
}
