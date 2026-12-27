package io.github.jack4b.lekkos.core.parse

import io.github.jack4b.lekkos.core.model.InstalledPackage
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState

data class PackageDetails(
    val versionName: String?,
    val firstInstall: String?,
    val lastUpdate: String?,
    val installer: String?,
    val startsOnBoot: Boolean,
)

object PmParser {
    private const val PREFIX = "package:"
    private val propLine = Regex("""^\[([^\]]+)]: \[(.*)]$""")

    /** `package:com.foo` → zbiór nazw. Wiersze ostrzeżeń i śmieci są pomijane. */
    fun parseNames(output: String): Set<PackageName> = output.lineSequence()
        .map(String::trim)
        .filter { it.startsWith(PREFIX) }
        .mapNotNull { PackageName.parse(it.removePrefix(PREFIX).substringBefore(' ')) }
        .toSet()

    /**
     * Łączy cztery listy `pm` w jeden spis.
     * @param all wynik `pm list packages -u -f -U`: `package:/ścieżka/base.apk=com.foo uid:10123`.
     * Katalogi w `/data/app` zawierają `==`, dlatego nazwę odcinamy od ostatniego `=`.
     */
    fun parseInventory(all: String, installed: String, disabled: String, system: String): List<InstalledPackage> {
        val installedNames = parseNames(installed)
        val disabledNames = parseNames(disabled)
        val systemNames = parseNames(system)
        return all.lineSequence()
            .map(String::trim)
            .filter { it.startsWith(PREFIX) }
            .mapNotNull { line ->
                val body = line.removePrefix(PREFIX)
                val head = body.substringBefore(" uid:")
                val name = PackageName.parse(head.substringAfterLast('=')) ?: return@mapNotNull null
                InstalledPackage(
                    name = name,
                    state = when (name) {
                        !in installedNames -> PackageState.NOT_INSTALLED
                        in disabledNames -> PackageState.DISABLED
                        else -> PackageState.ENABLED
                    },
                    system = name in systemNames,
                    uid = body.substringAfter(" uid:", "").substringBefore(',').trim().toIntOrNull() ?: -1,
                    path = if ('=' in head) head.substringBeforeLast('=') else "",
                )
            }
            .distinctBy { it.name }
            .sortedBy { it.name }
            .toList()
    }

    fun parseProps(output: String): Map<String, String> = output.lineSequence()
        .mapNotNull { propLine.matchEntire(it.trim()) }
        .associate { it.groupValues[1] to it.groupValues[2] }

    fun parseDetails(output: String): PackageDetails {
        fun field(name: String) = Regex("""(?m)^\s*$name=(.+)$""").find(output)?.groupValues?.get(1)
            ?.trim()?.takeUnless { it.isEmpty() || it == "null" }
        return PackageDetails(
            versionName = field("versionName"),
            firstInstall = field("firstInstallTime"),
            lastUpdate = field("lastUpdateTime"),
            installer = field("installerPackageName"),
            startsOnBoot = Regex("""android\.permission\.RECEIVE_BOOT_COMPLETED: granted=true""").containsMatchIn(output),
        )
    }
}
