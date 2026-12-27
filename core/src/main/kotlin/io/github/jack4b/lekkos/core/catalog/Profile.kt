package io.github.jack4b.lekkos.core.catalog

import io.github.jack4b.lekkos.core.model.Category
import io.github.jack4b.lekkos.core.model.Risk

/**
 * Gotowe zestawy. Przynależność wynika z kategorii i ryzyka, a nie z osobnej kolumny w bazie,
 * więc nowy wpis nie może przypadkiem trafić do zbyt łagodnego profilu.
 * Żaden profil nie zawiera poziomu EXPERT.
 */
enum class Profile(private val rule: (CatalogEntry) -> Boolean) {
    MINIMAL({ it.risk == Risk.SAFE && it.category in setOf(Category.ADS, Category.TELEMETRY, Category.PARTNERS) }),
    RECOMMENDED({ it.risk <= Risk.RECOMMENDED && it.category !in setOf(Category.AI, Category.GOOGLE) }),
    AI({ it.risk <= Risk.ADVANCED && it.category == Category.AI }),
    GOOGLE({ it.risk <= Risk.ADVANCED && it.category == Category.GOOGLE }),
    AGGRESSIVE({ it.risk <= Risk.ADVANCED && it.category != Category.GOOGLE }),
    ;

    fun includes(entry: CatalogEntry): Boolean = rule(entry)
}
