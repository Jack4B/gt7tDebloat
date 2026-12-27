package io.github.jack4b.lekkos.core.model

import kotlinx.serialization.Serializable

/** Stan pakietu widziany przez użytkownika 0. */
@Serializable
enum class PackageState { ENABLED, DISABLED, NOT_INSTALLED }

/** Kolejność ma znaczenie: od najbezpieczniejszego do nietykalnego. */
@Serializable
enum class Risk { SAFE, RECOMMENDED, ADVANCED, EXPERT, PROTECTED }

@Serializable
enum class Category { ADS, TELEMETRY, OEM_BLOAT, AI, GOOGLE, PARTNERS, SYSTEM, UNKNOWN }

@Serializable
enum class RomRegion { GLOBAL, CHINA, UNKNOWN }

/** Kubełki App Standby z `UsageStatsManager`; `level` to wartość zwracana przez `am`. */
@Serializable
enum class StandbyBucket(val level: Int, val shellName: String?) {
    EXEMPTED(5, null),
    ACTIVE(10, "active"),
    WORKING_SET(20, "working_set"),
    FREQUENT(30, "frequent"),
    RARE(40, "rare"),
    RESTRICTED(45, "restricted"),
    NEVER(50, null),
    ;

    companion object {
        fun fromLevel(level: Int): StandbyBucket? = entries.firstOrNull { it.level == level }
    }
}

@Serializable
data class InstalledPackage(
    val name: PackageName,
    val state: PackageState,
    val system: Boolean,
    val uid: Int,
    val path: String = "",
) {
    /** UID współdzielony z rdzeniem Androida (system, radio, bluetooth…). */
    val sharesCoreUid: Boolean get() = uid in 0 until FIRST_APPLICATION_UID

    val isOverlay: Boolean get() = "/overlay/" in path

    companion object {
        const val FIRST_APPLICATION_UID = 10_000
    }
}

@Serializable
data class DeviceInfo(
    val brand: String,
    val model: String,
    val marketName: String,
    val androidRelease: String,
    val sdk: Int,
    val buildId: String,
    val platformId: String?,
    val romName: String,
    val romVersion: String,
    val region: RomRegion,
) {
    val displayName: String get() = marketName.ifBlank { "$brand $model".trim() }
}

/** Zmierzone działanie pakietu. `null` = źródło danych było niedostępne, a nie zero. */
@Serializable
data class PackageMetrics(
    val ramKb: Long? = null,
    val cpuPercent: Double? = null,
    val wakeups: Int? = null,
    val wakeupsPerHour: Double? = null,
    val jobs: Int? = null,
    val shortestJobPeriodMs: Long? = null,
    val powerMah: Double? = null,
    val backgroundPowerMah: Double? = null,
    val wakelocks: Int? = null,
) {
    val hasAnyActivity: Boolean
        get() = (ramKb ?: 0) > 0 || (wakeups ?: 0) > 0 || (jobs ?: 0) > 0 ||
            (cpuPercent ?: 0.0) > 0 || (wakelocks ?: 0) > 0
}

@Serializable
data class BackgroundPolicy(
    val bucket: StandbyBucket? = null,
    val backgroundRestricted: Boolean = false,
    val dozeWhitelisted: Boolean = false,
)
