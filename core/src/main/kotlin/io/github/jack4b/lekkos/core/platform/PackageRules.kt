package io.github.jack4b.lekkos.core.platform

import io.github.jack4b.lekkos.core.model.PackageName

/** Zestaw reguł nazw: dokładne, po prefiksie i po fragmencie. */
class PackageRules(
    private val exact: Set<String> = emptySet(),
    private val prefixes: Set<String> = emptySet(),
    private val fragments: Set<String> = emptySet(),
) {
    fun matches(pkg: PackageName): Boolean {
        val name = pkg.value
        return name in exact || prefixes.any(name::startsWith) || fragments.any { it in name }
    }

    val exactNames: Set<String> get() = exact
}
