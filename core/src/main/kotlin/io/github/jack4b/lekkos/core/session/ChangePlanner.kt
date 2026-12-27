package io.github.jack4b.lekkos.core.session

import io.github.jack4b.lekkos.core.analysis.PackageAudit
import io.github.jack4b.lekkos.core.catalog.Catalog
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.safety.BootloopGuard
import io.github.jack4b.lekkos.core.safety.GuardContext
import io.github.jack4b.lekkos.core.safety.GuardDecision
import io.github.jack4b.lekkos.core.safety.ProtectionReason

/** [reason] równe `null` oznacza, że pakiet jest już w żądanym stanie. */
data class SkippedPackage(val pkg: PackageName, val label: String, val reason: ProtectionReason?)

data class ChangePlan(val operations: List<PlannedOperation>, val skipped: List<SkippedPackage> = emptyList()) {
    /** Zaawansowane i eksperckie zmiany wymagają osobnego potwierdzenia. */
    val needsAcknowledgement: Boolean
        get() = operations.any { it.action.restrictive && (it.risk == null || it.risk >= Risk.ADVANCED) }

    /** Plan bez pakietów, które użytkownik odznaczył w podglądzie. */
    fun without(excluded: Set<PackageName>): ChangePlan = copy(operations = operations.filterNot { it.pkg in excluded })
}

/** Buduje podgląd. [SessionEngine][io.github.jack4b.lekkos.core.engine.SessionEngine] i tak sprawdzi wszystko ponownie. */
object ChangePlanner {
    fun plan(
        items: List<PackageAudit>,
        action: ActionType,
        catalog: Catalog?,
        guard: GuardContext,
        sdk: Int,
    ): ChangePlan {
        val skipped = ArrayList<SkippedPackage>()
        // Najbardziej ryzykowne na górze, żeby nikt nie zatwierdził ich, nie przewijając listy.
        val operations = items.sortedWith(compareBy({ -(it.risk ?: Risk.PROTECTED).ordinal }, { -it.impact }, { it.label })).mapNotNull { item ->
            val decision = BootloopGuard.evaluate(action, item.pkg, catalog?.get(item.name), guard)
            when {
                decision is GuardDecision.Denied -> null.also { skipped += SkippedPackage(item.name, item.label, decision.reason) }
                action == ActionType.FREEZE && item.freezeBlocked && item.pkg.state == PackageState.ENABLED ->
                    null.also { skipped += SkippedPackage(item.name, item.label, ProtectionReason.FIRMWARE_LOCKED) }
                isDone(item, action) -> null.also { skipped += SkippedPackage(item.name, item.label, null) }
                else -> OperationFactory.create(action, item.name, item.label, item.risk, sdk, item.policy)
            }
        }
        return ChangePlan(operations, skipped)
    }

    /** Odmraża zamrożone i przywraca odinstalowane; aktywne pakiety pomija. */
    fun reactivate(items: List<PackageAudit>): ChangePlan {
        val (inactive, active) = items.partition { it.pkg.state != PackageState.ENABLED }
        return ChangePlan(
            operations = inactive.map {
                val action = if (it.pkg.state == PackageState.DISABLED) ActionType.UNFREEZE else ActionType.REINSTALL
                OperationFactory.create(action, it.name, it.label, it.risk)
            },
            skipped = active.map { SkippedPackage(it.name, it.label, null) },
        )
    }

    private fun isDone(item: PackageAudit, action: ActionType): Boolean = when (action) {
        ActionType.FREEZE -> item.pkg.state != PackageState.ENABLED
        ActionType.UNINSTALL -> item.pkg.state == PackageState.NOT_INSTALLED
        ActionType.UNFREEZE, ActionType.REINSTALL -> item.pkg.state == PackageState.ENABLED
        ActionType.RESTRICT_BACKGROUND -> item.policy.backgroundRestricted || item.pkg.state != PackageState.ENABLED
        ActionType.ALLOW_BACKGROUND -> !item.policy.backgroundRestricted
        ActionType.DOZE_REMOVE -> !item.policy.dozeWhitelisted
        ActionType.DOZE_ADD -> item.policy.dozeWhitelisted
        ActionType.OPTIMIZE_ART -> false
    }
}
