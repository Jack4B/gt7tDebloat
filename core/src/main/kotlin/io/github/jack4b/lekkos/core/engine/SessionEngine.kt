package io.github.jack4b.lekkos.core.engine

import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.safety.BootloopGuard
import io.github.jack4b.lekkos.core.safety.GuardDecision
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.CommandLog
import io.github.jack4b.lekkos.core.session.OperationResult
import io.github.jack4b.lekkos.core.session.PlannedOperation
import io.github.jack4b.lekkos.core.session.SessionKind
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.core.shell.OutcomeInterpreter
import io.github.jack4b.lekkos.core.shell.OutcomeStatus
import io.github.jack4b.lekkos.core.shell.ShellResult
import io.github.jack4b.lekkos.core.shell.ShellRunner
import io.github.jack4b.lekkos.core.shell.ShellUnavailableException
import io.github.jack4b.lekkos.core.snapshot.Snapshot
import io.github.jack4b.lekkos.core.snapshot.SnapshotKind
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface SessionProgress {
    data object Baseline : SessionProgress
    data object SessionSnapshot : SessionProgress
    data class Running(val index: Int, val total: Int, val operation: PlannedOperation) : SessionProgress
}

/**
 * Jedyna droga do zmiany czegokolwiek w telefonie. Kolejność jest stała i nie da się jej ominąć:
 * Punkt Zero → snapshot sesji → strażnik → komendy → ponowny odczyt stanu → zapis w historii.
 * Jeśli nie uda się zapisać kopii, nie wykona się żadna komenda.
 */
class SessionEngine(
    private val shell: ShellRunner,
    private val inspector: DeviceInspector,
    private val store: HistoryStore,
    private val catalogs: CatalogSource,
    private val host: HostFacts,
    private val newId: () -> String,
) {
    private val mutex = Mutex()

    suspend fun ensureBaseline(description: String): Snapshot =
        store.baseline() ?: inspector.snapshot(SnapshotKind.BASELINE, description, newId())
            .also { store.saveSnapshot(it) }

    suspend fun execute(
        operations: List<PlannedOperation>,
        kind: SessionKind,
        description: String,
        onProgress: (SessionProgress) -> Unit = {},
    ): SessionRecord = mutex.withLock {
        val startedAt = host.now()

        onProgress(SessionProgress.Baseline)
        ensureBaseline(description)

        onProgress(SessionProgress.SessionSnapshot)
        val snapshot = inspector.snapshot(SnapshotKind.SESSION, description, newId())
        store.saveSnapshot(snapshot)

        val results = ArrayList<OperationResult>(operations.size)
        try {
            runAll(operations, snapshot, results, onProgress)
        } finally {
            // Historia musi powstać także wtedy, gdy ktoś zamknie aplikację w połowie sesji.
            withContext(NonCancellable) {
                operations.drop(results.size).mapTo(results) { it.result(OutcomeStatus.NOT_EXECUTED) }
                store.saveSession(
                    SessionRecord(snapshot.id, startedAt, host.now(), kind, snapshot.id, results.toList()),
                )
            }
        }
        SessionRecord(snapshot.id, startedAt, host.now(), kind, snapshot.id, results)
    }

    private suspend fun runAll(
        operations: List<PlannedOperation>,
        snapshot: Snapshot,
        results: MutableList<OperationResult>,
        onProgress: (SessionProgress) -> Unit,
    ) {
        val catalog = snapshot.device.platformId?.let { catalogs.catalogFor(it) }
        val guard = inspector.guardContext(snapshot.device.platformId)
        // Świeży spis, a nie ten z ekranu: między skanem a kliknięciem stan mógł się zmienić.
        val inventory = inspector.inventory().associateBy { it.name }

        operations.forEachIndexed { index, operation ->
            onProgress(SessionProgress.Running(index, operations.size, operation))
            val decision = BootloopGuard.evaluate(
                operation.action, inventory[operation.pkg], catalog?.get(operation.pkg), guard,
            )
            if (decision is GuardDecision.Denied) {
                results += operation.result(OutcomeStatus.SKIPPED_PROTECTED).copy(protection = decision.reason)
                return@forEachIndexed
            }
            val logs = ArrayList<CommandLog>()
            try {
                results += runOne(operation, logs)
            } catch (e: ShellUnavailableException) {
                // Bez Shizuku nie wiadomo, czy ostatnia komenda zadziałała. Reszty nie próbujemy.
                logs += CommandLog("—", null, e.message.orEmpty())
                results += operation.result(OutcomeStatus.FAILED).copy(commands = logs)
                return
            }
        }
    }

    private suspend fun runOne(operation: PlannedOperation, logs: MutableList<CommandLog>): OperationResult {
        if (operation.action != ActionType.OPTIMIZE_ART && isDone(operation, emptyList())) {
            return operation.result(OutcomeStatus.ALREADY)
        }
        val outputs = operation.commands.map { command ->
            shell.run(command).also {
                logs += CommandLog(command.display, it.exitCode, it.combined.take(MAX_LOG))
            }
        }
        val status = OutcomeInterpreter.interpret(outputs, isDone(operation, outputs))
        return operation.result(status).copy(commands = logs.toList())
    }

    /** Pyta telefon o rzeczywisty stan, zamiast ufać komunikatowi komendy. */
    private suspend fun isDone(operation: PlannedOperation, outputs: List<ShellResult>): Boolean {
        val pkg = operation.pkg
        return when (operation.action) {
            ActionType.FREEZE -> inspector.packageState(pkg) == PackageState.DISABLED
            ActionType.UNFREEZE, ActionType.REINSTALL -> inspector.packageState(pkg) == PackageState.ENABLED
            ActionType.UNINSTALL -> inspector.packageState(pkg) == PackageState.NOT_INSTALLED
            ActionType.RESTRICT_BACKGROUND -> inspector.isBackgroundRestricted(pkg)
            ActionType.ALLOW_BACKGROUND -> !inspector.isBackgroundRestricted(pkg)
            ActionType.DOZE_REMOVE -> inspector.dozeWhitelist().none { it.pkg == pkg }
            ActionType.DOZE_ADD -> inspector.dozeWhitelist().any { it.pkg == pkg }
            ActionType.OPTIMIZE_ART -> outputs.isNotEmpty() && outputs.all { it.ok && "Success" in it.stdout }
        }
    }

    private fun PlannedOperation.result(status: OutcomeStatus) = OperationResult(pkg, label, action, status)

    private companion object {
        const val MAX_LOG = 400
    }
}
