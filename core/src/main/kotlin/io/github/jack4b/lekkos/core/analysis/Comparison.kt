package io.github.jack4b.lekkos.core.analysis

import kotlinx.serialization.Serializable

@Serializable
enum class ComparedMetric(val lowerIsBetter: Boolean) {
    HEALTH(false),
    ACTIVE_BLOAT(true),
    BLOAT_RAM_KB(true),
    WAKEUPS_PER_HOUR(true),
    BLOAT_JOBS(true),
}

@Serializable
data class ComparisonRow(val metric: ComparedMetric, val before: Double, val after: Double) {
    val delta: Double get() = after - before
    val improved: Boolean get() = if (metric.lowerIsBetter) after < before else after > before
}

@Serializable
data class AuditComparison(
    val beforeAt: Long,
    val afterAt: Long,
    val rows: List<ComparisonRow>,
    /** `false`, gdy od startu systemu minęło za mało czasu, by tempo wybudzeń było miarodajne. */
    val wakeupsReliable: Boolean,
)

object AuditComparator {
    private const val MIN_WINDOW_MS = 30 * 60_000L

    /**
     * Android liczy wybudzenia narastająco od startu telefonu. Po zamrożeniu licznik nie maleje, więc
     * zwykłe odjęcie dwóch skanów nic by nie pokazało. Porównujemy tempo: w obrębie jednego startu
     * liczymy tylko wybudzenia, które przybyły między skanami, a po restarcie średnią od startu.
     */
    fun compare(before: AuditReport, after: AuditReport): AuditComparison? {
        // Wszystkie miary dotyczą zbędnych pakietów, a bez bazy nie wiadomo, które to są.
        if (!before.rated || !after.rated) return null
        val sameBoot = before.bootCount == after.bootCount && after.uptimeMs > before.uptimeMs
        val windowMs = if (sameBoot) after.uptimeMs - before.uptimeMs else after.uptimeMs
        val reliable = windowMs >= MIN_WINDOW_MS

        val rateAfter = if (sameBoot && reliable) {
            wakeupsGained(before, after) * 3_600_000.0 / windowMs
        } else {
            after.summary.bloatWakeupsPerHour
        }
        val rows = listOfNotNull(
            row(ComparedMetric.HEALTH, before.summary.healthScore, after.summary.healthScore),
            row(ComparedMetric.ACTIVE_BLOAT, before.summary.activeBloat, after.summary.activeBloat),
            row(ComparedMetric.BLOAT_RAM_KB, before.summary.bloatRamKb, after.summary.bloatRamKb),
            row(ComparedMetric.WAKEUPS_PER_HOUR, before.summary.bloatWakeupsPerHour, rateAfter),
            row(ComparedMetric.BLOAT_JOBS, before.summary.bloatJobs, after.summary.bloatJobs),
        )
        return AuditComparison(before.createdAt, after.createdAt, rows, reliable)
    }

    /** Przyrost dla pakietów, które były śmieciem w pierwszym skanie — także tych już zamrożonych. */
    private fun wakeupsGained(before: AuditReport, after: AuditReport): Int {
        val later = after.packages.associateBy { it.name }
        return before.packages.filter { it.isActiveBloat }.sumOf { item ->
            val now = later[item.name]?.metrics?.wakeups ?: 0
            (now - (item.metrics.wakeups ?: 0)).coerceAtLeast(0)
        }
    }

    private fun row(metric: ComparedMetric, before: Number?, after: Number?): ComparisonRow? =
        if (before == null || after == null) null else ComparisonRow(metric, before.toDouble(), after.toDouble())
}
