package io.github.jack4b.lekkos.core.analysis

import io.github.jack4b.lekkos.core.model.Category
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.safety.ProtectionReason

/** Filtry listy pakietów. Kolejność jest kolejnością chipów na ekranie. */
enum class PackageFilter(private val rule: (PackageAudit) -> Boolean) {
    RECOMMENDED({ it.isActiveBloat && it.risk!! <= Risk.RECOMMENDED }),
    BACKGROUND({ it.pkg.state == PackageState.ENABLED && it.protection == null && it.metrics.hasAnyActivity }),
    ADS({ it.canClean(Category.ADS) }),
    TELEMETRY({ it.canClean(Category.TELEMETRY) }),
    AI({ it.canClean(Category.AI) }),
    INACTIVE({ it.pkg.state != PackageState.ENABLED && !it.pkg.isOverlay }),
    PROTECTED({ it.protection != null && it.protection != ProtectionReason.OVERLAY }),
    ALL({ true }),
    ;

    fun matches(item: PackageAudit): Boolean = rule(item)

    companion object {
        /** Wpisany tekst przeszukuje wszystko: ktoś, kto zna nazwę, nie powinien zgadywać filtra. */
        fun select(packages: List<PackageAudit>, filter: PackageFilter, query: String): List<PackageAudit> {
            val text = query.trim()
            return packages
                .filter { item ->
                    if (text.isEmpty()) {
                        filter.matches(item)
                    } else {
                        item.label.contains(text, ignoreCase = true) || item.name.value.contains(text, ignoreCase = true)
                    }
                }
                .sortedWith(compareByDescending<PackageAudit> { it.impact }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        }

        private fun PackageAudit.canClean(wanted: Category) =
            category == wanted && pkg.state == PackageState.ENABLED && protection == null && known
    }
}
