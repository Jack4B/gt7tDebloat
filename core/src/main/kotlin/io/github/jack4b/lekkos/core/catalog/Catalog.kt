package io.github.jack4b.lekkos.core.catalog

import io.github.jack4b.lekkos.core.model.Category
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class CatalogEntry(
    val id: PackageName,
    val name: String,
    val category: Category,
    val risk: Risk,
    @SerialName("pl") val descriptionPl: String,
    @SerialName("en") val descriptionEn: String,
    /** Spotykane tylko w ROM-ach chińskich. */
    val chinaOnly: Boolean = false,
)

@Serializable
data class Catalog(
    val schema: Int,
    val platform: String,
    /** Data w postaci RRRRMMDD; import przyjmuje tylko nowsze wydania. */
    val version: Int,
    val packages: List<CatalogEntry>,
) {
    private val index: Map<PackageName, CatalogEntry> by lazy { packages.associateBy { it.id } }

    operator fun get(pkg: PackageName): CatalogEntry? = index[pkg]

    companion object {
        const val SCHEMA = 1
    }
}

enum class CatalogProblem { MALFORMED, WRONG_SCHEMA, UNKNOWN_PLATFORM, WRONG_PLATFORM, EMPTY, DUPLICATES, MISSING_DESCRIPTION, RISK_CONFLICT, NOT_NEWER }

class CatalogException(val problem: CatalogProblem, detail: String = "") :
    Exception("$problem $detail".trim())

object CatalogParser {
    private const val MAX_BYTES = 4 * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true }

    /** Ta sama walidacja dla bazy wbudowanej i dla pliku wskazanego przez użytkownika. */
    fun parse(text: String, expectedPlatform: String? = null, newerThan: Int? = null): Catalog {
        if (text.length > MAX_BYTES) throw CatalogException(CatalogProblem.MALFORMED, "plik zbyt duży")
        val catalog = try {
            json.decodeFromString<Catalog>(text)
        } catch (e: IllegalArgumentException) { // SerializationException też po nim dziedziczy
            throw CatalogException(CatalogProblem.MALFORMED, e.message.orEmpty().lineSequence().first().take(160))
        }
        validate(catalog)
        if (expectedPlatform != null && catalog.platform != expectedPlatform) {
            throw CatalogException(CatalogProblem.WRONG_PLATFORM, catalog.platform)
        }
        if (newerThan != null && catalog.version <= newerThan) {
            throw CatalogException(CatalogProblem.NOT_NEWER, "${catalog.version} <= $newerThan")
        }
        return catalog
    }

    private fun validate(catalog: Catalog) {
        if (catalog.schema != Catalog.SCHEMA) throw CatalogException(CatalogProblem.WRONG_SCHEMA, "${catalog.schema}")
        if (PlatformRegistry.byId(catalog.platform) == null) {
            throw CatalogException(CatalogProblem.UNKNOWN_PLATFORM, catalog.platform)
        }
        if (catalog.packages.isEmpty()) throw CatalogException(CatalogProblem.EMPTY)

        catalog.packages.groupBy { it.id }.entries.firstOrNull { it.value.size > 1 }?.let {
            throw CatalogException(CatalogProblem.DUPLICATES, it.key.value)
        }
        catalog.packages.firstOrNull {
            it.name.isBlank() || it.descriptionPl.isBlank() || it.descriptionEn.isBlank()
        }?.let { throw CatalogException(CatalogProblem.MISSING_DESCRIPTION, it.id.value) }

        // Baza nie może osłabić ochrony: pakiet z twardej listy musi być w niej oznaczony jako chroniony.
        catalog.packages.firstOrNull {
            it.risk != Risk.PROTECTED && PlatformRegistry.isCriticalAnywhere(it.id)
        }?.let { throw CatalogException(CatalogProblem.RISK_CONFLICT, it.id.value) }
    }
}
