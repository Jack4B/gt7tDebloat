package io.github.jack4b.lekkos.core.analysis

import io.github.jack4b.lekkos.core.model.PackageMetrics
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Impact Score 0–100: jak mocno pakiet obciąża telefon.
 *
 * Każdy składnik ma krzywą nasycenia `1 − e^(−2x/k)`: przy wartości `k` daje ok. 86% swojej wagi,
 * więc jeden ekstremalny pomiar nie zagłusza pozostałych.
 */
object ImpactScore {
    private const val WEIGHT_WAKEUPS = 30.0 // k = 20 wybudzeń na godzinę
    private const val WEIGHT_RAM = 25.0 // k = 250 MB
    private const val WEIGHT_POWER = 25.0 // k = 60 mAh od ostatniego ładowania
    private const val WEIGHT_JOBS = 10.0 // k = 10 zadań
    private const val WEIGHT_CPU = 5.0 // k = 5%
    private const val WEIGHT_WAKELOCK = 5.0 // k = 1 aktywna blokada

    fun of(m: PackageMetrics): Int {
        val power = m.backgroundPowerMah ?: m.powerMah ?: 0.0
        val score = WEIGHT_WAKEUPS * saturate(m.wakeupsPerHour ?: 0.0, 20.0) +
            WEIGHT_RAM * saturate((m.ramKb ?: 0L) / 1024.0, 250.0) +
            WEIGHT_POWER * saturate(power, 60.0) +
            WEIGHT_JOBS * saturate((m.jobs ?: 0).toDouble(), 10.0) +
            WEIGHT_CPU * saturate(m.cpuPercent ?: 0.0, 5.0) +
            WEIGHT_WAKELOCK * saturate((m.wakelocks ?: 0).toDouble(), 1.0)
        return score.roundToInt().coerceIn(0, 100)
    }

    private fun saturate(value: Double, k: Double): Double = 1 - exp(-2 * value.coerceAtLeast(0.0) / k)
}

/** Kondycja systemu 0–100. 100 = żaden znany śmieć nie działa. */
object HealthScore {
    private const val SCALE = 60.0

    fun of(packages: List<PackageAudit>): Int {
        val burden = packages.filter { it.isActiveBloat }.sumOf { item ->
            val base = when (item.risk) {
                Risk.SAFE, Risk.RECOMMENDED -> 1.0
                // Zaawansowane bywają potrzebne, więc sama ich obecność prawie nie psuje wyniku.
                else -> 0.2
            }
            base * (1 + 3 * item.impact / 100.0)
        }
        return (100 * exp(-burden / SCALE)).roundToInt().coerceIn(0, 100)
    }
}

object Summarizer {
    fun summarize(
        packages: List<PackageAudit>,
        missing: Set<MetricSource>,
        totalRamKb: Long?,
        freeRamKb: Long?,
        screenOffDischargeMah: Double?,
    ): AuditSummary {
        val bloat = packages.filter { it.isActiveBloat }
        fun <T> unless(source: MetricSource, value: () -> T): T? = if (source in missing) null else value()
        // Zliczamy tylko pakiety z bazy: wyłączone fabrycznie overlaye nie są zasługą sprzątania.
        val known = packages.filter { it.known }
        return AuditSummary(
            activeBloat = bloat.size,
            frozen = known.count { it.pkg.state == PackageState.DISABLED },
            removed = known.count { it.pkg.state == PackageState.NOT_INSTALLED },
            bloatRamKb = unless(MetricSource.MEMORY) { bloat.sumOf { it.metrics.ramKb ?: 0L } },
            bloatWakeups = unless(MetricSource.ALARMS) { bloat.sumOf { it.metrics.wakeups ?: 0 } },
            bloatWakeupsPerHour = unless(MetricSource.ALARMS) { bloat.sumOf { it.metrics.wakeupsPerHour ?: 0.0 } },
            bloatJobs = unless(MetricSource.JOBS) { bloat.sumOf { it.metrics.jobs ?: 0 } },
            bloatPowerMah = unless(MetricSource.BATTERY) { bloat.sumOf { it.metrics.powerMah ?: 0.0 } },
            totalRamKb = totalRamKb,
            freeRamKb = freeRamKb,
            screenOffDischargeMah = screenOffDischargeMah,
            healthScore = if (known.isEmpty()) null else HealthScore.of(packages),
        )
    }
}
