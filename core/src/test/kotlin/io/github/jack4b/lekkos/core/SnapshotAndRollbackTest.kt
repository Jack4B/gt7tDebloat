package io.github.jack4b.lekkos.core

import app.cash.turbine.test
import io.github.jack4b.lekkos.core.engine.DeviceInspector
import io.github.jack4b.lekkos.core.engine.ScanException
import io.github.jack4b.lekkos.core.engine.SessionEngine
import io.github.jack4b.lekkos.core.engine.SessionProgress
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.safety.ProtectionReason
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.OperationFactory
import io.github.jack4b.lekkos.core.session.SessionKind
import io.github.jack4b.lekkos.core.shell.OutcomeStatus
import io.github.jack4b.lekkos.core.snapshot.RescueScript
import io.github.jack4b.lekkos.core.snapshot.RestorePlanner
import io.github.jack4b.lekkos.core.snapshot.SnapshotCodec
import io.github.jack4b.lekkos.core.snapshot.SnapshotDiff
import io.github.jack4b.lekkos.core.snapshot.SnapshotKind
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SnapshotAndRollbackTest {
    private val phone = FakePhone()
    private val store = FakeStore()
    private val host = FakeHost()
    private val inspector = DeviceInspector(phone, host, fakeCatalogs)
    private var ids = 0
    private val engine = SessionEngine(phone, inspector, store, fakeCatalogs, host) { "id${ids++}" }

    private fun op(action: ActionType, name: String) = OperationFactory.create(action, pkg(name))
    private suspend fun run(vararg ops: Pair<ActionType, String>) =
        engine.execute(ops.map { op(it.first, it.second) }, SessionKind.BATCH, "test")

    @Test
    fun `punkt zero powstaje przed pierwsza zmiana i tylko raz`() = runTest {
        channelFlow {
            engine.execute(listOf(op(ActionType.FREEZE, "com.opos.ads")), SessionKind.SINGLE, "t") { trySend(it) }
        }.test {
            assertEquals(SessionProgress.Baseline, awaitItem())
            assertEquals(SessionProgress.SessionSnapshot, awaitItem())
            assertTrue(awaitItem() is SessionProgress.Running)
            awaitComplete()
        }
        run(ActionType.FREEZE to "com.heytap.market")
        assertEquals(1, store.snapshots.values.count { it.kind == SnapshotKind.BASELINE })
        assertEquals(2, store.snapshots.values.count { it.kind == SnapshotKind.SESSION })
        val baseline = store.baseline()!!
        assertEquals(PackageState.ENABLED, baseline.packages.single { it.name == pkg("com.opos.ads") }.state)
        assertEquals("realme GT 7T", baseline.device.displayName)
    }

    @Test
    fun `bez zapisanej kopii nie wykonuje sie zadna komenda`() = runTest {
        store.failOnSave = true
        try {
            run(ActionType.FREEZE to "com.opos.ads")
            fail("Sesja powinna się przerwać")
        } catch (_: IllegalStateException) {
        }
        assertEquals(emptyList<String>(), phone.writes)
        assertEquals(PackageState.ENABLED, phone.state("com.opos.ads"))
    }

    @Test
    fun `pusty spis pakietow nie zostanie zapisany jako kopia`() = runTest {
        phone.apps.clear()
        try {
            run(ActionType.FREEZE to "com.opos.ads")
            fail("Powinien polecieć ScanException")
        } catch (_: ScanException) {
        }
        assertTrue(store.snapshots.isEmpty())
    }

    @Test
    fun `straznik zatrzymuje krytyczny pakiet takze wewnatrz sesji`() = runTest {
        val session = run(
            ActionType.FREEZE to "com.android.systemui",
            ActionType.UNINSTALL to "com.example.bank",
            ActionType.FREEZE to "com.opos.ads",
        )
        assertEquals(
            listOf(OutcomeStatus.SKIPPED_PROTECTED, OutcomeStatus.SKIPPED_PROTECTED, OutcomeStatus.SUCCESS),
            session.results.map { it.status },
        )
        assertEquals(ProtectionReason.IRREVERSIBLE, session.results[1].protection)
        assertEquals(listOf("pm disable-user --user 0 com.opos.ads"), phone.writes)
    }

    @Test
    fun `cicha odmowa ColorOS nie jest zglaszana jako sukces`() = runTest {
        phone.firmwareLocked += "com.heytap.market"
        assertEquals(OutcomeStatus.BLOCKED_BY_FIRMWARE, run(ActionType.FREEZE to "com.heytap.market").results.single().status)
        phone.permissionMonitoring = true
        assertEquals(OutcomeStatus.PERMISSION_DENIED, run(ActionType.FREEZE to "com.opos.ads").results.single().status)
    }

    @Test
    fun `utrata shizuku w polowie konczy sesje i zapisuje historie`() = runTest {
        phone.dieAfterWrites = 1
        val session = run(
            ActionType.FREEZE to "com.opos.ads",
            ActionType.FREEZE to "com.heytap.market",
            ActionType.FREEZE to "com.oplus.logkit",
        )
        assertEquals(
            listOf(OutcomeStatus.FAILED, OutcomeStatus.NOT_EXECUTED, OutcomeStatus.NOT_EXECUTED),
            session.results.map { it.status },
        )
        assertEquals(session, store.sessions.single().copy(finishedAt = session.finishedAt))
    }

    @Test
    fun `przywrocenie punktu zero odtwarza stan w stu procentach`() = runTest {
        phone.doze += "com.heytap.market"
        run(
            ActionType.FREEZE to "com.opos.ads",
            ActionType.UNINSTALL to "com.heytap.market",
            ActionType.RESTRICT_BACKGROUND to "com.oplus.mystery",
            ActionType.DOZE_REMOVE to "com.heytap.market",
        )
        assertEquals(PackageState.NOT_INSTALLED, phone.state("com.heytap.market"))
        assertTrue("com.oplus.mystery" in phone.restricted)

        val baseline = store.baseline()!!
        val changed = inspector.snapshot(SnapshotKind.MANUAL, "", "now")
        assertEquals(3, SnapshotDiff.between(baseline, changed).size)

        engine.execute(RestorePlanner.plan(baseline, changed), SessionKind.RESTORE, "restore")
        val restored = inspector.snapshot(SnapshotKind.MANUAL, "", "after")
        assertEquals(emptyList<Any>(), SnapshotDiff.between(baseline, restored))
        assertEquals("active", phone.buckets["com.oplus.mystery"])
    }

    @Test
    fun `przywracanie niczego nie zabiera`() = runTest {
        phone.apps.getValue("com.opos.ads").state = PackageState.DISABLED
        phone.apps.getValue("com.heytap.market").state = PackageState.NOT_INSTALLED
        val old = inspector.snapshot(SnapshotKind.MANUAL, "", "old")
        phone.apps.getValue("com.opos.ads").state = PackageState.ENABLED
        phone.apps.getValue("com.heytap.market").state = PackageState.ENABLED
        val now = inspector.snapshot(SnapshotKind.MANUAL, "", "now")
        assertEquals(2, SnapshotDiff.between(old, now).size)
        assertTrue(RestorePlanner.plan(old, now).isEmpty())
    }

    @Test
    fun `kopia przezywa eksport i import a spreparowany plik nie`() = runTest {
        val snapshot = inspector.snapshot(SnapshotKind.BASELINE, "Punkt Zero", "x")
        val text = SnapshotCodec.encode(snapshot)
        assertEquals(snapshot, SnapshotCodec.decode(text))
        listOf(
            text.replace("com.opos.ads", "com.opos.ads; reboot"),
            text.replace("\"schema\": 1", "\"schema\": 9"),
            "{}", "not json",
        ).forEach { assertThrows(IllegalArgumentException::class.java) { SnapshotCodec.decode(it) } }
    }

    @Test
    fun `skrypt ratunkowy naprawde przywraca pakiety`() = runTest {
        val snapshot = inspector.snapshot(SnapshotKind.BASELINE, "Punkt Zero", "x")
        val script = RescueScript.shell(snapshot, setOf(pkg("com.opos.ads"), pkg("com.heytap.market")))
        // Pakiety priorytetowe idą pierwsze.
        assertTrue(script.indexOf("com.heytap.market") < script.indexOf("com.android.filler0"))
        assertFalse("Skrypt nie może nic zabierać", Regex("disable-user|uninstall|ignore'").containsMatchIn(script))

        // Uruchamiamy prawdziwy skrypt w sh z atrapami adb, pm i cmd.
        val dir = createTempDir()
        fun tool(name: String, body: String) = File(dir, name).apply { writeText("#!/bin/sh\n$body\n"); setExecutable(true) }
        tool("adb", "[ \"\$1\" = shell ] && { shift; sh -c \"\$*\"; }; exit 0")
        tool("pm", "[ \"\$1\" = list ] && { [ \"\$6\" = com.opos.ads ] || echo \"package:\$6\"; exit 0; }; echo \"pm \$*\" >> '$dir/log'")
        tool("cmd", "[ \"\$2\" = query-op ] && { echo com.heytap.market; exit 0; }; echo \"cmd \$*\" >> '$dir/log'")
        val file = File(dir, "restore.sh").apply { writeText(script) }
        val process = ProcessBuilder("sh", file.path).redirectErrorStream(true)
            .apply { environment()["PATH"] = "${dir.path}:${System.getenv("PATH")}" }.start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(30, TimeUnit.SECONDS))
        assertEquals(output, 0, process.exitValue())
        assertEquals(
            listOf(
                "cmd package install-existing --user 0 com.opos.ads",
                "pm enable --user 0 com.opos.ads",
                "cmd appops set --user 0 com.heytap.market RUN_ANY_IN_BACKGROUND allow",
            ),
            File(dir, "log").readLines(),
        )
        dir.deleteRecursively()
    }

    @Test
    fun `wersja dla windows ma te same polecenia i konce linii CRLF`() = runTest {
        val snapshot = inspector.snapshot(SnapshotKind.BASELINE, "Punkt Zero", "x")
        val priority = setOf(pkg("com.opos.ads"))
        fun commands(text: String) = text.lines().map { it.trim().removeSuffix(" </dev/null") }.filter { it.startsWith("adb shell") }
        val bat = RescueScript.batch(snapshot, priority)
        assertEquals(commands(RescueScript.shell(snapshot, priority)), commands(bat))
        assertEquals(bat.count { it == '\n' }, Regex("\r\n").findAll(bat).count())
        assertFalse("% w .bat jest zmienną", '%' in bat)
    }

    @Test
    fun `nazwa telefonu nie wstrzyknie polecenia do skryptu`() = runTest {
        phone.props = phone.props + ("ro.vendor.oplus.market.name" to "GT & del C: \$(id)`x`")
        val snapshot = inspector.snapshot(SnapshotKind.BASELINE, "x", "x")
        val header = RescueScript.batch(snapshot, emptySet()).lineSequence().take(8).joinToString("\n")
        assertFalse(Regex("""rem.*[&$`]""").containsMatchIn(header))
    }

    private fun createTempDir(): File = kotlin.io.path.createTempDirectory("lekkos").toFile()
}
