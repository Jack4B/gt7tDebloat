package io.github.jack4b.lekkos.data

import android.content.res.AssetManager
import io.github.jack4b.lekkos.core.catalog.Catalog
import io.github.jack4b.lekkos.core.catalog.CatalogException
import io.github.jack4b.lekkos.core.catalog.CatalogParser
import io.github.jack4b.lekkos.core.engine.CatalogSource
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.diagnostics.DiagnosticsLog
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Baza wbudowana albo nowsza, zaimportowana z pliku. Aktualizacja aplikacji może wyprzedzić import. */
class CatalogRepository(
    private val assets: AssetManager,
    private val directory: File,
    private val log: DiagnosticsLog,
) : CatalogSource {
    private val cache = ConcurrentHashMap<String, Catalog>()
    private val mutableChanges = MutableStateFlow(0)

    /** Rośnie po każdym imporcie, żeby ekrany pobrały bazę ponownie. */
    val changes: StateFlow<Int> = mutableChanges.asStateFlow()

    override suspend fun catalogFor(platformId: String): Catalog? {
        cache[platformId]?.let { return it }
        val platform = PlatformRegistry.byId(platformId) ?: return null
        return withContext(Dispatchers.IO) {
            val builtIn = CatalogParser.parse(
                assets.open(platform.catalogAsset).bufferedReader().use { it.readText() },
                expectedPlatform = platformId,
            )
            val best = imported(platformId)?.takeIf { it.version > builtIn.version } ?: builtIn
            best.also { cache[platformId] = it }
        }
    }

    private fun imported(platformId: String): Catalog? {
        val file = File(directory, "$platformId.json").takeIf { it.isFile } ?: return null
        return try {
            CatalogParser.parse(file.readText(), platformId)
        } catch (e: CatalogException) {
            // Zaostrzone reguły nowej wersji mogą odrzucić stary import; wtedy działa baza wbudowana.
            log.add("catalog", "Odrzucono zapisany import: ${e.message}")
            null
        }
    }

    /** @throws CatalogException z powodem odrzucenia. */
    suspend fun import(platformId: String, text: String): Catalog = withContext(Dispatchers.IO) {
        val catalog = CatalogParser.parse(text, platformId, newerThan = catalogFor(platformId)?.version)
        directory.mkdirs()
        File(directory, "$platformId.json").writeText(text)
        cache[platformId] = catalog
        mutableChanges.update { it + 1 }
        catalog
    }
}
