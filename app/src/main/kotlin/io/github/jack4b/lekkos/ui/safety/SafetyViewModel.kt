package io.github.jack4b.lekkos.ui.safety

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jack4b.lekkos.AppGraph
import io.github.jack4b.lekkos.Message
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.catalog.CatalogException
import io.github.jack4b.lekkos.core.catalog.CatalogProblem
import io.github.jack4b.lekkos.core.engine.ScanException
import io.github.jack4b.lekkos.core.shell.ShellUnavailableException
import io.github.jack4b.lekkos.core.snapshot.SnapshotCodec
import io.github.jack4b.lekkos.core.snapshot.SnapshotKind
import io.github.jack4b.lekkos.data.ThemeMode
import io.github.jack4b.lekkos.shizuku.ShizukuState
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SafetyViewModel(private val graph: AppGraph) : ViewModel() {
    private val mutableBusy = MutableStateFlow(false)

    /** Trwa tworzenie kopii; przyciski czekają, żeby nie powstały dwie naraz. */
    val busy: StateFlow<Boolean> = mutableBusy.asStateFlow()

    fun createBaseline() = createSnapshot { graph.sessions.createBaseline("") }

    fun createManual() = createSnapshot { graph.sessions.createManual("") }

    private fun createSnapshot(block: suspend () -> Unit) {
        if (graph.shizuku.state.value !is ShizukuState.Ready) {
            graph.messages.send(Message.NeedsShizuku)
            return
        }
        if (!mutableBusy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                block()
                graph.messages.send(R.string.snack_snapshot)
            } catch (_: ShellUnavailableException) {
                graph.messages.send(R.string.fail_shizuku)
            } catch (_: ScanException) {
                graph.messages.send(R.string.fail_scan)
            } finally {
                mutableBusy.value = false
            }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            graph.history.deleteSnapshot(id)
            graph.messages.send(R.string.snack_deleted)
        }
    }

    fun importSnapshot(uri: Uri) {
        viewModelScope.launch {
            val message = try {
                val snapshot = SnapshotCodec.decode(graph.exports.read(uri))
                // Nowy identyfikator: import nigdy nie nadpisze istniejącej kopii ani Punktu Zero.
                graph.history.saveSnapshot(snapshot.copy(id = AppGraph.newId(), kind = SnapshotKind.IMPORTED))
                R.string.snack_imported
            } catch (_: IllegalArgumentException) {
                R.string.snack_import_failed
            } catch (_: IOException) {
                R.string.snack_import_failed
            }
            graph.messages.send(message)
        }
    }

    fun importCatalog(uri: Uri) {
        val platformId = graph.audits.latest.value?.device?.platformId ?: return
        viewModelScope.launch {
            try {
                val catalog = graph.catalogs.import(platformId, graph.exports.read(uri))
                graph.messages.send(R.string.snack_catalog, catalog.version)
                if (graph.shizuku.state.value is ShizukuState.Ready) graph.audits.start()
            } catch (e: CatalogException) {
                graph.messages.send(e.problem.message)
            } catch (_: IOException) {
                graph.messages.send(R.string.catalog_problem_invalid)
            }
        }
    }

    @get:StringRes
    private val CatalogProblem.message: Int
        get() = when (this) {
            CatalogProblem.NOT_NEWER -> R.string.catalog_problem_not_newer
            CatalogProblem.UNKNOWN_PLATFORM, CatalogProblem.WRONG_PLATFORM -> R.string.catalog_problem_platform
            CatalogProblem.RISK_CONFLICT -> R.string.catalog_problem_conflict
            CatalogProblem.MALFORMED, CatalogProblem.WRONG_SCHEMA, CatalogProblem.EMPTY,
            CatalogProblem.DUPLICATES, CatalogProblem.MISSING_DESCRIPTION,
            -> R.string.catalog_problem_invalid
        }

    fun setTheme(value: ThemeMode) {
        viewModelScope.launch { graph.settings.setTheme(value) }
    }

    fun setDynamicColor(value: Boolean) {
        viewModelScope.launch { graph.settings.setDynamicColor(value) }
    }
}
