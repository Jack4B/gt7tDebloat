package io.github.jack4b.lekkos

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import io.github.jack4b.lekkos.core.engine.DeviceInspector
import io.github.jack4b.lekkos.core.engine.HostFacts
import io.github.jack4b.lekkos.core.engine.SampleCollector
import io.github.jack4b.lekkos.core.engine.SessionEngine
import io.github.jack4b.lekkos.data.AndroidHostFacts
import io.github.jack4b.lekkos.data.CatalogRepository
import io.github.jack4b.lekkos.data.HistoryRepository
import io.github.jack4b.lekkos.data.LekkosDatabase
import io.github.jack4b.lekkos.data.SettingsStore
import io.github.jack4b.lekkos.diagnostics.DiagnosticsLog
import io.github.jack4b.lekkos.diagnostics.DiagnosticsReporter
import io.github.jack4b.lekkos.export.ExportManager
import io.github.jack4b.lekkos.shizuku.ShizukuGateway
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.map

/** Ręczne wstrzykiwanie zależności: jeden graf na proces, tworzony w [LekkosApp]. */
class AppGraph(
    context: Context,
    val log: DiagnosticsLog,
    val shizuku: ShizukuGateway = ShizukuGateway(context, log),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsStore(
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") },
    )
    private val database = Room.databaseBuilder<LekkosDatabase>(context, "history.db")
        .setDriver(AndroidSQLiteDriver())
        .build()

    val history = HistoryRepository(database.history())
    val catalogs = CatalogRepository(context.assets, File(context.filesDir, "catalogs"), log)
    val exports = ExportManager(context)

    val host: HostFacts = AndroidHostFacts(context, settings)
    val inspector = DeviceInspector(shizuku, host, catalogs)
    private val engine = SessionEngine(shizuku, inspector, history, catalogs, host, ::newId)

    val audits = AuditController(
        scope, inspector, history, settings.settings.map { it.protectedPackages }, log, ::newId,
    )
    val sessions = SessionController(scope, engine, inspector, history, audits, log, ::newId)
    val preflight = PreflightChecker(scope, shizuku, host, log)
    val messages = MessageBus()
    val samples = SampleCollector(shizuku, inspector)
    val diagnostics = DiagnosticsReporter(crashDirectory(context), log, history, catalogs)

    companion object {
        fun newId(): String = UUID.randomUUID().toString()
        fun crashDirectory(context: Context) = File(context.filesDir, "crash")
    }
}
