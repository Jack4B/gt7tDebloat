package io.github.jack4b.lekkos.core.analysis

import io.github.jack4b.lekkos.core.model.BackgroundPolicy
import io.github.jack4b.lekkos.core.model.Category
import io.github.jack4b.lekkos.core.model.DeviceInfo
import io.github.jack4b.lekkos.core.model.InstalledPackage
import io.github.jack4b.lekkos.core.model.PackageMetrics
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.safety.ProtectionReason
import kotlinx.serialization.Serializable

@Serializable
enum class MetricSource { BATTERY, WAKELOCKS, DOZE, ALARMS, JOBS, MEMORY, CPU, STANDBY, APPOPS, USAGE }

@Serializable
data class PackageAudit(
    val pkg: InstalledPackage,
    val label: String,
    val category: Category,
    val risk: Risk?,
    val metrics: PackageMetrics,
    val policy: BackgroundPolicy,
    val impact: Int,
    val protection: ProtectionReason?,
    /** Właściciel naprawdę otwiera tę aplikację. Profile jej nie zaznaczają, choćby była na liście zbędnych. */
    val inUse: Boolean = false,
    /** Producent odrzucił zamrożenie w tej kompilacji systemu, więc nie ma sensu próbować ponownie. */
    val freezeBlocked: Boolean = false,
) {
    val name: PackageName get() = pkg.name
    val known: Boolean get() = risk != null

    /** Śmieć, który wciąż działa: jest w bazie, nie jest krytyczny ani chroniony i nadal włączony. */
    val isActiveBloat: Boolean
        get() = pkg.state == PackageState.ENABLED && risk != null && risk <= Risk.ADVANCED && protection == null
}

@Serializable
data class AuditSummary(
    val activeBloat: Int,
    val frozen: Int,
    val removed: Int,
    val bloatRamKb: Long?,
    val bloatWakeups: Int?,
    val bloatWakeupsPerHour: Double?,
    val bloatJobs: Int?,
    val bloatPowerMah: Double?,
    val totalRamKb: Long?,
    val freeRamKb: Long?,
    val screenOffDischargeMah: Double?,
    /** `null`, gdy system nie ma bazy pakietów: „100/100” znaczyłoby wtedy tylko, że nic nie wiemy. */
    val healthScore: Int?,
)

@Serializable
data class AuditReport(
    val id: String,
    val createdAt: Long,
    val uptimeMs: Long,
    val bootCount: Int,
    val device: DeviceInfo,
    /** Źródła, których telefon nie udostępnił. Raport wymienia je z nazwy zamiast pokazywać zera. */
    val missingSources: Set<MetricSource>,
    val dozeState: String?,
    val summary: AuditSummary,
    val packages: List<PackageAudit>,
) {
    /** Czy pakiety zostały ocenione, czyli czy ten system ma bazę. */
    val rated: Boolean get() = summary.healthScore != null
}
