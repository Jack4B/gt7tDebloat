package io.github.jack4b.lekkos.core.shell

import kotlinx.serialization.Serializable

@Serializable
enum class OutcomeStatus {
    /** Wykonane i potwierdzone ponownym odczytem stanu. */
    SUCCESS,

    /** Stan docelowy był już osiągnięty. */
    ALREADY,

    /** System odmówił tej zmiany albo ją zignorował (np. `new state: default` na ColorOS). */
    BLOCKED_BY_FIRMWARE,

    /** Powłoka nie ma uprawnień — typowo włączone „monitorowanie uprawnień”. */
    PERMISSION_DENIED,
    FAILED,
    SKIPPED_PROTECTED,
    NOT_EXECUTED,
    ;

    val isGood: Boolean get() = this == SUCCESS || this == ALREADY
}

object OutcomeInterpreter {
    private val permissionMarkers = listOf(
        "SecurityException",
        "Permission denied",
        "Permission Denial",
        "does not have permission",
        "requires android.permission",
        "Neither user 2000 nor current process",
    )
    private val firmwareMarkers = listOf(
        "Cannot disable a protected package",
        "Shell cannot change component state",
        "Cannot disable miui",
        // Android 17 i HyperOS 4 odmawiają tego powłoce niezależnie od ustawień programisty.
        "Cannot disable system packages",
        "only root can delete system app",
        "DELETE_FAILED_DEVICE_POLICY_MANAGER",
        "DELETE_FAILED_OWNER_BLOCKED",
        "DELETE_FAILED_INTERNAL_ERROR",
        "is a protected package",
    )

    fun isPermissionProblem(result: ShellResult): Boolean =
        !isFirmwareBlock(result) && permissionMarkers.any { it in result.combined }

    fun isFirmwareBlock(result: ShellResult): Boolean = firmwareMarkers.any { it in result.combined }

    /**
     * O sukcesie decyduje [verified], czyli stan odczytany z telefonu po operacji. Tekst komendy
     * służy tylko do wyjaśnienia porażki.
     */
    fun interpret(results: List<ShellResult>, verified: Boolean): OutcomeStatus = when {
        verified -> OutcomeStatus.SUCCESS
        results.any(::isFirmwareBlock) -> OutcomeStatus.BLOCKED_BY_FIRMWARE
        results.any(::isPermissionProblem) -> OutcomeStatus.PERMISSION_DENIED
        results.isNotEmpty() && results.all { it.ok } -> OutcomeStatus.BLOCKED_BY_FIRMWARE
        else -> OutcomeStatus.FAILED
    }
}
