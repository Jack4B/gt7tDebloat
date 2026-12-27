package io.github.jack4b.lekkos.core.analysis

import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.safety.ProtectionReason
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.SessionRecord

/** Nanosi potwierdzone wyniki sesji na ostatni audyt, żeby ekran nie czekał na pełny skan. */
object AuditUpdater {
    fun apply(report: AuditReport, session: SessionRecord): AuditReport {
        val changes = session.results.groupBy { it.pkg }
        val packages = report.packages.map { item ->
            changes[item.name].orEmpty().fold(item) { current, result ->
                when {
                    result.status.isGood -> apply(current, result.action)
                    result.isFreezeBlocked -> current.copy(freezeBlocked = true)
                    else -> current
                }
            }
        }
        return if (packages == report.packages) report else report.with(packages)
    }

    /** Skan nie widzi blokad producenta, więc nowy audyt przejmuje je z poprzedniego, dopóki system jest ten sam. */
    fun carryOver(report: AuditReport, previous: AuditReport?): AuditReport {
        if (previous?.device?.buildId != report.device.buildId) return report
        val blocked = previous.packages.filter { it.freezeBlocked }.mapTo(HashSet()) { it.name }
        return report.copy(
            packages = report.packages.map {
                if (it.name in blocked && it.pkg.state == PackageState.ENABLED) it.copy(freezeBlocked = true) else it
            },
        )
    }

    /** Lista „Chronione przeze mnie” działa od razu, bez ponownego skanu. */
    fun withUserProtected(report: AuditReport, protected: Set<PackageName>): AuditReport {
        val packages = report.packages.map { item ->
            when {
                item.protection == null && item.name in protected -> item.copy(protection = ProtectionReason.USER_PROTECTED)
                item.protection == ProtectionReason.USER_PROTECTED && item.name !in protected -> item.copy(protection = null)
                else -> item
            }
        }
        return if (packages == report.packages) report else report.with(packages)
    }

    private fun AuditReport.with(packages: List<PackageAudit>) = copy(
        packages = packages,
        summary = Summarizer.summarize(
            packages, missingSources, summary.totalRamKb, summary.freeRamKb, summary.screenOffDischargeMah,
        ),
    )

    private fun apply(item: PackageAudit, action: ActionType): PackageAudit = when (action) {
        ActionType.FREEZE -> item.copy(pkg = item.pkg.copy(state = PackageState.DISABLED))
        ActionType.UNINSTALL -> item.copy(pkg = item.pkg.copy(state = PackageState.NOT_INSTALLED))
        ActionType.UNFREEZE, ActionType.REINSTALL -> item.copy(pkg = item.pkg.copy(state = PackageState.ENABLED))
        ActionType.RESTRICT_BACKGROUND -> item.copy(policy = item.policy.copy(backgroundRestricted = true))
        ActionType.ALLOW_BACKGROUND -> item.copy(policy = item.policy.copy(backgroundRestricted = false))
        ActionType.DOZE_REMOVE -> item.copy(policy = item.policy.copy(dozeWhitelisted = false))
        ActionType.DOZE_ADD -> item.copy(policy = item.policy.copy(dozeWhitelisted = true))
        ActionType.OPTIMIZE_ART -> item
    }
}
