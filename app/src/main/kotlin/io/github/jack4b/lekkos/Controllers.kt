package io.github.jack4b.lekkos

import io.github.jack4b.lekkos.core.analysis.AuditReport
import io.github.jack4b.lekkos.core.analysis.AuditUpdater
import io.github.jack4b.lekkos.core.engine.DeviceInspector
import io.github.jack4b.lekkos.core.engine.HostFacts
import io.github.jack4b.lekkos.core.engine.ScanException
import io.github.jack4b.lekkos.core.engine.ScanStep
import io.github.jack4b.lekkos.core.engine.SessionEngine
import io.github.jack4b.lekkos.core.engine.SessionProgress
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.session.PlannedOperation
import io.github.jack4b.lekkos.core.session.SessionKind
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.core.shell.OutcomeInterpreter
import io.github.jack4b.lekkos.core.shell.ShellCommand
import io.github.jack4b.lekkos.core.shell.ShellUnavailableException
import io.github.jack4b.lekkos.core.snapshot.RestorePlanner
import io.github.jack4b.lekkos.core.snapshot.Snapshot
import io.github.jack4b.lekkos.core.snapshot.SnapshotKind
import io.github.jack4b.lekkos.data.HistoryRepository
import io.github.jack4b.lekkos.diagnostics.DiagnosticsLog
import io.github.jack4b.lekkos.shizuku.ShizukuGateway
import io.github.jack4b.lekkos.shizuku.ShizukuState
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Co poszło nie tak, w postaci, którą ekran umie przetłumaczyć. */
enum class Failure { SHIZUKU, SCAN, STORAGE }

private fun Exception.toFailure(): Failure = when (this) {
    is ShellUnavailableException -> Failure.SHIZUKU
    is ScanException -> Failure.SCAN
    else -> Failure.STORAGE
}

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val step: ScanStep) : ScanState
    data class Failed(val reason: Failure) : ScanState
}

/** Trzyma ostatni audyt i pilnuje, żeby naraz działał najwyżej jeden skan. */
class AuditController(
    private val scope: CoroutineScope,
    private val inspector: DeviceInspector,
    private val history: HistoryRepository,
    userProtected: Flow<Set<PackageName>>,
    private val log: DiagnosticsLog,
    private val newId: () -> String,
) {
    private val mutableLatest = MutableStateFlow<AuditReport?>(null)
    val latest: StateFlow<AuditReport?> = combine(mutableLatest, userProtected) { report, protected ->
        report?.let { AuditUpdater.withUserProtected(it, protected) }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private val mutableScan = MutableStateFlow<ScanState>(ScanState.Idle)
    val scan: StateFlow<ScanState> = mutableScan.asStateFlow()

    private var job: Job? = null

    init {
        scope.launch { history.latestAudit.collect { mutableLatest.value = it } }
    }

    @Synchronized
    fun start(afterSeconds: Int = 0) {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                delay(afterSeconds.seconds)
                mutableScan.value = ScanState.Running(ScanStep.DEVICE)
                val report = inspector.audit(newId()) { mutableScan.value = ScanState.Running(it) }
                history.saveAudit(AuditUpdater.carryOver(report, mutableLatest.value))
                mutableScan.value = ScanState.Idle
            } catch (e: CancellationException) {
                mutableScan.value = ScanState.Idle
                throw e
            } catch (e: Exception) {
                log.add("audit", e.stackTraceToString().take(2_000))
                mutableScan.value = ScanState.Failed(e.toFailure())
            }
        }
    }

    /** Skan w trakcie zmian mieszałby stan sprzed i po, więc sesja zawsze go przerywa. */
    @Synchronized
    fun cancel() {
        job?.cancel()
        job = null
    }

    fun applySession(session: SessionRecord) {
        mutableLatest.value = mutableLatest.value?.let { AuditUpdater.apply(it, session) }
    }
}

sealed interface SessionState {
    data object Idle : SessionState
    data class Running(val progress: SessionProgress) : SessionState
    data class Finished(val record: SessionRecord) : SessionState
    data class Failed(val reason: Failure) : SessionState
}

/** Wykonuje sesje w zakresie procesu, więc obrót ekranu ani wyjście z widoku ich nie przerwą. */
class SessionController(
    private val scope: CoroutineScope,
    private val engine: SessionEngine,
    private val inspector: DeviceInspector,
    private val history: HistoryRepository,
    private val audits: AuditController,
    private val log: DiagnosticsLog,
    private val newId: () -> String,
) {
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Idle)
    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    private val mutableFinished = MutableSharedFlow<SessionRecord>(extraBufferCapacity = 8)

    /** Każda zakończona sesja; stąd bierze się Snackbar z przyciskiem „Cofnij”. */
    val finished: SharedFlow<SessionRecord> = mutableFinished.asSharedFlow()

    fun execute(operations: List<PlannedOperation>, kind: SessionKind, description: String) = launchSession {
        engine.execute(operations, kind, description) { mutableState.value = SessionState.Running(it) }
    }

    /** Cofa tylko pakiety z danej sesji, według zrobionego tuż przed nią snapshotu. */
    fun undo(record: SessionRecord, description: String) = launchSession {
        val before = checkNotNull(record.snapshotId?.let { history.snapshot(it) }) { "Brak snapshotu sesji" }
        val operations = RestorePlanner.plan(before, current(), only = record.results.mapTo(HashSet()) { it.pkg })
        engine.execute(operations, SessionKind.UNDO, description) { mutableState.value = SessionState.Running(it) }
    }

    private fun launchSession(block: suspend () -> SessionRecord) {
        if (!mutableState.compareAndSetRunning()) return
        audits.cancel()
        scope.launch {
            try {
                val record = block()
                audits.applySession(record)
                mutableState.value = SessionState.Finished(record)
                mutableFinished.emit(record)
                audits.start(afterSeconds = RESCAN_DELAY)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.add("session", e.stackTraceToString().take(2_000))
                mutableState.value = SessionState.Failed(e.toFailure())
            }
        }
    }

    private fun MutableStateFlow<SessionState>.compareAndSetRunning(): Boolean {
        val now = value
        return now !is SessionState.Running && compareAndSet(now, SessionState.Running(SessionProgress.Baseline))
    }

    fun acknowledge() {
        if (mutableState.value !is SessionState.Running) mutableState.value = SessionState.Idle
    }

    suspend fun current(): Snapshot = inspector.snapshot(SnapshotKind.MANUAL, "", newId())

    suspend fun createBaseline(description: String): Snapshot = engine.ensureBaseline(description)

    suspend fun createManual(description: String): Snapshot =
        inspector.snapshot(SnapshotKind.MANUAL, description, newId()).also { history.saveSnapshot(it) }

    private companion object {
        const val RESCAN_DELAY = 2
    }
}

/**
 * Sprawdza, czy powłoka może zapisywać. ColorOS z włączonym monitorowaniem uprawnień pozwala czytać
 * wszystko, a odrzuca zmiany, więc bez tej próby błąd wyszedłby dopiero w środku sprzątania.
 */
class PreflightChecker(
    private val scope: CoroutineScope,
    private val shizuku: ShizukuGateway,
    private val host: HostFacts,
    private val log: DiagnosticsLog,
) {
    private val mutableWriteAccess = MutableStateFlow<Boolean?>(null)

    /** `null` = jeszcze nie wiadomo. */
    val writeAccess: StateFlow<Boolean?> = mutableWriteAccess.asStateFlow()

    fun start() {
        scope.launch {
            shizuku.state.collect { state ->
                if (state is ShizukuState.Ready) check() else mutableWriteAccess.value = null
            }
        }
    }

    fun recheck() {
        if (shizuku.state.value is ShizukuState.Ready) scope.launch { check() }
    }

    /** Próba dotyczy wyłącznie LekkOS i ustawia wartość, która i tak obowiązuje. */
    private suspend fun check() {
        val self: PackageName = host.selfPackages.first()
        mutableWriteAccess.value = try {
            val result = shizuku.run(ShellCommand.setBackgroundAllowed(self, true))
            when {
                OutcomeInterpreter.isPermissionProblem(result) -> false
                result.ok -> true
                // Inny błąd niczego nie dowodzi, więc nie straszymy blokadą, której może nie być.
                else -> null
            }
        } catch (e: ShellUnavailableException) {
            log.add("preflight", e.message.orEmpty())
            null
        }
    }
}
