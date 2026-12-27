package io.github.jack4b.lekkos

import app.cash.turbine.test
import io.github.jack4b.lekkos.core.FakeHost
import io.github.jack4b.lekkos.core.FakePhone
import io.github.jack4b.lekkos.core.analysis.AuditReport
import io.github.jack4b.lekkos.core.engine.DeviceInspector
import io.github.jack4b.lekkos.core.engine.SessionEngine
import io.github.jack4b.lekkos.core.fakeCatalogs
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.pkg
import io.github.jack4b.lekkos.core.safety.ProtectionReason
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.OperationFactory
import io.github.jack4b.lekkos.core.session.SessionKind
import io.github.jack4b.lekkos.core.snapshot.Snapshot
import io.github.jack4b.lekkos.data.HistoryRepository
import io.github.jack4b.lekkos.diagnostics.DiagnosticsLog
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ControllersTest {
    private val phone = FakePhone()
    private val host = FakeHost()
    private val protected = MutableStateFlow(emptySet<PackageName>())
    private val stored = MutableStateFlow<AuditReport?>(null)
    private val saved = LinkedHashMap<String, Snapshot>()
    private val ads = pkg("com.opos.ads")
    private var ids = 0

    private val history = mockk<HistoryRepository>(relaxed = true) {
        every { latestAudit } returns stored
        coEvery { saveAudit(any()) } answers { stored.value = firstArg() }
        coEvery { baseline() } answers { saved.values.firstOrNull() }
        coEvery { saveSnapshot(any()) } answers { firstArg<Snapshot>().let { saved[it.id] = it } }
        coEvery { snapshot(any()) } answers { saved[firstArg()] }
    }

    private class Setup(val audits: AuditController, val sessions: SessionController)

    private fun TestScope.setup(): Setup {
        val inspector = DeviceInspector(phone, host, fakeCatalogs)
        val newId = { "id-${ids++}" }
        val log = DiagnosticsLog()
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler)).backgroundScope
        val audits = AuditController(scope, inspector, history, protected, log, newId)
        val engine = SessionEngine(phone, inspector, history, fakeCatalogs, host, newId)
        return Setup(audits, SessionController(scope, engine, inspector, history, audits, log, newId))
    }

    private val freeze = listOf(OperationFactory.create(ActionType.FREEZE, ads))

    @Test
    fun `skan konczy sie audytem w bazie i stanem bezczynnym`() = runTest {
        val app = setup()
        app.audits.start()
        advanceUntilIdle()
        assertEquals(ScanState.Idle, app.audits.scan.value)
        assertNotNull(app.audits.latest.value)
    }

    @Test
    fun `sesja poprawia widoczny audyt zanim ruszy ponowny skan`() = runTest {
        val app = setup()
        app.audits.start()
        runCurrent()
        app.sessions.finished.test {
            app.sessions.execute(freeze, SessionKind.SINGLE, "test")
            assertEquals(1, awaitItem().succeeded)
        }
        val item = app.audits.latest.value!!.packages.single { it.name == ads }
        assertEquals(PackageState.DISABLED, item.pkg.state)
        assertTrue(app.sessions.state.value is SessionState.Finished)
    }

    @Test
    fun `cofniecie sesji przywraca stan sprzed niej`() = runTest {
        val app = setup()
        app.sessions.finished.test {
            app.sessions.execute(freeze, SessionKind.SINGLE, "test")
            val record = awaitItem()
            assertEquals(PackageState.DISABLED, phone.state("com.opos.ads"))
            app.sessions.undo(record, "cofnij")
            assertEquals(SessionKind.UNDO, awaitItem().kind)
        }
        assertEquals(PackageState.ENABLED, phone.state("com.opos.ads"))
    }

    @Test
    fun `utrata Shizuku daje czytelny blad i nie blokuje kolejnych prob`() = runTest {
        val app = setup()
        phone.dieAfterWrites = 0
        app.sessions.execute(freeze, SessionKind.SINGLE, "test")
        runCurrent()
        assertEquals(SessionState.Failed(Failure.SHIZUKU), app.sessions.state.value)
        app.sessions.acknowledge()
        phone.dieAfterWrites = Int.MAX_VALUE
        app.sessions.execute(freeze, SessionKind.SINGLE, "test")
        runCurrent()
        assertTrue(app.sessions.state.value is SessionState.Finished)
    }

    @Test
    fun `bez zapisanej kopii nie wykona sie zadna komenda`() = runTest {
        coEvery { history.saveSnapshot(any()) } throws IOException("brak miejsca")
        val app = setup()
        app.sessions.execute(freeze, SessionKind.SINGLE, "test")
        runCurrent()
        assertEquals(SessionState.Failed(Failure.STORAGE), app.sessions.state.value)
        assertTrue(phone.writes.isEmpty())
    }

    @Test
    fun `lista chronionych dziala bez ponownego skanu`() = runTest {
        val app = setup()
        app.audits.start()
        runCurrent()
        val before = app.audits.latest.value!!.summary.activeBloat
        protected.value = setOf(ads)
        runCurrent()
        val report = app.audits.latest.value!!
        assertEquals(ProtectionReason.USER_PROTECTED, report.packages.single { it.name == ads }.protection)
        assertEquals(before - 1, report.summary.activeBloat)
    }
}
