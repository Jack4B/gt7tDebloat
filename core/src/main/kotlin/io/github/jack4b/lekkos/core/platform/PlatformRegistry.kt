package io.github.jack4b.lekkos.core.platform

import io.github.jack4b.lekkos.core.model.PackageName

object PlatformRegistry {
    /** Kolejność = priorytet wykrywania. */
    val all: List<OemPlatform> = listOf(OplusPlatform, HyperOsPlatform)

    fun detect(props: Map<String, String>): OemPlatform? = all.firstOrNull { it.matches(props) }

    fun byId(id: String?): OemPlatform? = all.firstOrNull { it.id == id }

    fun byManufacturer(name: String): OemPlatform? = all.firstOrNull { name.lowercase() in it.manufacturers }

    /**
     * Suma czerwonych linii wszystkich platform. Świadomie nie pyta, na jakim telefonie działamy:
     * błąd w wykrywaniu systemu nie może poluzować ochrony.
     */
    fun isCriticalAnywhere(pkg: PackageName): Boolean {
        if (pkg.value in AndroidCore.criticalExceptions) return false
        return AndroidCore.criticalRules.matches(pkg) || all.any { it.criticalRules.matches(pkg) }
    }
}
