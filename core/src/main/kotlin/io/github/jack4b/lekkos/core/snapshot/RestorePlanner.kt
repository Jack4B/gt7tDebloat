package io.github.jack4b.lekkos.core.snapshot

import io.github.jack4b.lekkos.core.model.BackgroundPolicy
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.OperationFactory
import io.github.jack4b.lekkos.core.session.PlannedOperation

/**
 * Zamienia różnicę między snapshotem a stanem obecnym na listę operacji.
 *
 * Zasada: przywracanie wyłącznie oddaje. Jeśli od czasu snapshotu coś przybyło (np. po OTA),
 * plan tego nie usuwa, więc „Przywróć” nigdy nie pogorszy stanu telefonu.
 */
object RestorePlanner {
    fun plan(
        target: Snapshot,
        current: Snapshot,
        labels: (PackageName) -> String = PackageName::value,
        only: Set<PackageName>? = null,
    ): List<PlannedOperation> = SnapshotDiff.between(target, current)
        .filter { only == null || it.name in only }
        .flatMap { change -> operations(change, labels(change.name)) }

    private fun operations(change: SnapshotChange, label: String): List<PlannedOperation> = buildList {
        val before = change.before
        val now = change.after?.state ?: PackageState.NOT_INSTALLED
        when {
            before.state == PackageState.NOT_INSTALLED -> Unit
            now == PackageState.NOT_INSTALLED -> add(OperationFactory.create(ActionType.REINSTALL, change.name, label))
            before.state == PackageState.ENABLED && now == PackageState.DISABLED ->
                add(OperationFactory.create(ActionType.UNFREEZE, change.name, label))
        }
        if (change.backgroundChanged && !before.backgroundRestricted) {
            add(
                OperationFactory.create(
                    ActionType.ALLOW_BACKGROUND, change.name, label,
                    previous = BackgroundPolicy(bucket = before.bucket),
                ),
            )
        }
        if (change.dozeChanged && before.dozeWhitelisted) {
            add(
                OperationFactory.create(
                    ActionType.DOZE_ADD, change.name, label,
                    dozeSystemEntry = before.dozeSystem,
                ),
            )
        }
    }
}
