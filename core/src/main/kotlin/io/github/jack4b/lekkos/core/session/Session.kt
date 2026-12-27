package io.github.jack4b.lekkos.core.session

import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.safety.ProtectionReason
import io.github.jack4b.lekkos.core.shell.OutcomeStatus
import kotlinx.serialization.Serializable

@Serializable
enum class SessionKind { SINGLE, BATCH, RESTORE, UNDO, ART }

@Serializable
data class CommandLog(val command: String, val exitCode: Int?, val output: String)

@Serializable
data class OperationResult(
    val pkg: PackageName,
    val label: String,
    val action: ActionType,
    val status: OutcomeStatus,
    val protection: ProtectionReason? = null,
    val commands: List<CommandLog> = emptyList(),
)

@Serializable
data class SessionRecord(
    val id: String,
    val startedAt: Long,
    val finishedAt: Long,
    val kind: SessionKind,
    /** Stan sprzed sesji; `null` tylko wtedy, gdy nic nie zostało wykonane. */
    val snapshotId: String?,
    val results: List<OperationResult>,
) {
    val succeeded: Int get() = results.count { it.status.isGood }
    val failed: Int get() = results.size - succeeded
}
