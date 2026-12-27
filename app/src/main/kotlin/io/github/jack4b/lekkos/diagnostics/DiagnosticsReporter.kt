package io.github.jack4b.lekkos.diagnostics

import android.os.Build
import io.github.jack4b.lekkos.BuildConfig
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.core.report.Redactor
import io.github.jack4b.lekkos.data.CatalogRepository
import io.github.jack4b.lekkos.data.HistoryRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Składa raport błędu i anonimizuje go w całości, zanim trafi do podglądu lub udostępnienia. */
class DiagnosticsReporter(
    private val crashDirectory: File,
    private val log: DiagnosticsLog,
    private val history: HistoryRepository,
    private val catalogs: CatalogRepository,
) {
    suspend fun hasUnseenCrash(): Boolean = withContext(Dispatchers.IO) { CrashHandler.hasUnseenCrash(crashDirectory) }

    suspend fun markCrashSeen() = withContext(Dispatchers.IO) { CrashHandler.markSeen(crashDirectory) }

    suspend fun build(): String = withContext(Dispatchers.IO) {
        val audit = history.latestAudit.first()
        val packages = audit?.packages.orEmpty()
        val public = HashSet<PackageName>()
        PlatformRegistry.all.forEach { platform ->
            catalogs.catalogFor(platform.id)?.packages?.mapTo(public) { it.id }
        }
        packages.filter { it.pkg.system }.mapTo(public) { it.name }

        val raw = buildString {
            appendLine("LekkOS ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})")
            appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            audit?.device?.let { appendLine("${it.romName} ${it.romVersion}, ${it.region}, ${it.buildId}") }
            audit?.missingSources?.takeIf { it.isNotEmpty() }?.let { appendLine("Brak danych: ${it.joinToString()}") }
            appendLine("\n--- Awaria ---")
            appendLine(CrashHandler.lastCrash(crashDirectory) ?: "brak")
            appendLine("\n--- Dziennik ---")
            appendLine(log.dump().ifEmpty { "pusty" })
        }
        Redactor(public).redact(raw, packages.mapTo(HashSet()) { it.name })
    }
}
