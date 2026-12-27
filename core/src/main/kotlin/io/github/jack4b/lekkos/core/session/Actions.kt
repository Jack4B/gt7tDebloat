package io.github.jack4b.lekkos.core.session

import io.github.jack4b.lekkos.core.model.BackgroundPolicy
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.model.StandbyBucket
import io.github.jack4b.lekkos.core.shell.ShellCommand
import kotlinx.serialization.Serializable

/** [restrictive] = akcja coś zabiera; tylko takie przechodzą przez [io.github.jack4b.lekkos.core.safety.BootloopGuard]. */
@Serializable
enum class ActionType(val restrictive: Boolean) {
    FREEZE(true),
    UNFREEZE(false),
    UNINSTALL(true),
    REINSTALL(false),
    RESTRICT_BACKGROUND(true),
    ALLOW_BACKGROUND(false),
    DOZE_REMOVE(true),
    DOZE_ADD(false),
    OPTIMIZE_ART(false),
}

/** Jedna pozycja planu: dokładnie te komendy zobaczy użytkownik w podglądzie i dokładnie te się wykonają. */
data class PlannedOperation(
    val pkg: PackageName,
    val label: String,
    val action: ActionType,
    val risk: Risk?,
    val commands: List<ShellCommand>,
)

object OperationFactory {
    private const val SDK_WITH_RESTRICTED_BUCKET = 30

    /**
     * @param previous stan tła, do którego ma wrócić [ActionType.ALLOW_BACKGROUND]. Bez niego
     * aplikacja dostaje kubełek „aktywna”, a system sam ją później przeklasyfikuje.
     */
    fun create(
        action: ActionType,
        pkg: PackageName,
        label: String = pkg.value,
        risk: Risk? = null,
        sdk: Int = SDK_WITH_RESTRICTED_BUCKET,
        previous: BackgroundPolicy? = null,
        dozeSystemEntry: Boolean = false,
    ): PlannedOperation {
        val commands = when (action) {
            ActionType.FREEZE -> listOf(ShellCommand.freeze(pkg))
            ActionType.UNFREEZE -> listOf(ShellCommand.enable(pkg))
            ActionType.UNINSTALL -> listOf(ShellCommand.uninstallKeepingData(pkg))
            ActionType.REINSTALL -> listOf(ShellCommand.installExisting(pkg), ShellCommand.enable(pkg))
            ActionType.RESTRICT_BACKGROUND -> listOf(
                ShellCommand.setBackgroundAllowed(pkg, false),
                ShellCommand.setStandbyBucket(
                    pkg,
                    if (sdk >= SDK_WITH_RESTRICTED_BUCKET) StandbyBucket.RESTRICTED else StandbyBucket.RARE,
                ),
            )
            ActionType.ALLOW_BACKGROUND -> listOf(
                ShellCommand.setBackgroundAllowed(pkg, true),
                ShellCommand.setStandbyBucket(
                    pkg,
                    previous?.bucket?.takeIf { it.shellName != null && it != StandbyBucket.RESTRICTED }
                        ?: StandbyBucket.ACTIVE,
                ),
            )
            ActionType.DOZE_REMOVE -> listOf(
                if (dozeSystemEntry) ShellCommand.dozeSystemWhitelistRemove(pkg) else ShellCommand.dozeWhitelistRemove(pkg),
            )
            ActionType.DOZE_ADD -> listOf(
                if (dozeSystemEntry) ShellCommand.dozeSystemWhitelistAdd(pkg) else ShellCommand.dozeWhitelistAdd(pkg),
            )
            ActionType.OPTIMIZE_ART -> listOf(ShellCommand.compileProfile(pkg))
        }
        return PlannedOperation(pkg, label, action, risk, commands)
    }
}
