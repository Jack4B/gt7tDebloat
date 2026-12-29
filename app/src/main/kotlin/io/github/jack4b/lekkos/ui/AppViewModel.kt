package io.github.jack4b.lekkos.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jack4b.lekkos.AppGraph
import io.github.jack4b.lekkos.Message
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.ScanState
import io.github.jack4b.lekkos.SessionState
import io.github.jack4b.lekkos.core.analysis.AuditReport
import io.github.jack4b.lekkos.core.catalog.Catalog
import io.github.jack4b.lekkos.core.catalog.Profile
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.parse.PackageDetails
import io.github.jack4b.lekkos.core.platform.OemPlatform
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.core.platform.supportLevel
import io.github.jack4b.lekkos.core.shell.ShellUnavailableException
import io.github.jack4b.lekkos.core.snapshot.SnapshotKind
import io.github.jack4b.lekkos.data.Settings
import io.github.jack4b.lekkos.data.SnapshotHeader
import io.github.jack4b.lekkos.shizuku.ShizukuState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Wspólny stan wszystkich zakładek. */
data class AppState(
    val shizuku: ShizukuState = ShizukuState.NotRunning,
    val writeAccess: Boolean? = null,
    val scan: ScanState = ScanState.Idle,
    val session: SessionState = SessionState.Idle,
    val report: AuditReport? = null,
    val catalog: Catalog? = null,
    val snapshots: List<SnapshotHeader> = emptyList(),
    val settings: Settings = Settings(),
    /** `false` tylko do pierwszego odczytu z dysku. */
    val loaded: Boolean = false,
) {
    val ready: Boolean get() = shizuku is ShizukuState.Ready
    val platform: OemPlatform? get() = PlatformRegistry.byId(report?.device?.platformId)
    val canModify: Boolean get() = platform.supportLevel.canModify
    val canUninstall: Boolean get() = platform.supportLevel.canUninstall
    val baseline: SnapshotHeader? get() = snapshots.firstOrNull { it.kind == SnapshotKind.BASELINE.name }

    /** Ile pakietów naprawdę ruszyłby profil: tylko aktywne i niechronione. */
    fun profilePackages(profile: Profile) = report?.packages.orEmpty().filter { item ->
        item.isActiveBloat && catalog?.get(item.name)?.let(profile::includes) == true
    }
}

class AppViewModel(private val graph: AppGraph) : ViewModel() {
    private data class Connection(val shizuku: ShizukuState, val writeAccess: Boolean?, val settings: Settings)
    private data class Audit(val scan: ScanState, val report: AuditReport?, val catalog: Catalog?)

    private val connection = combine(graph.shizuku.state, graph.preflight.writeAccess, graph.settings.settings, ::Connection)
    private val audit = combine(graph.audits.scan, graph.audits.latest, graph.catalogs.changes) { scan, report, _ ->
        Audit(scan, report, report?.device?.platformId?.let { graph.catalogs.catalogFor(it) })
    }

    val state: StateFlow<AppState> =
        combine(connection, audit, graph.history.snapshots, graph.sessions.state) { link, audit, snapshots, session ->
            AppState(link.shizuku, link.writeAccess, audit.scan, session, audit.report, audit.catalog, snapshots, link.settings, loaded = true)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppState())

    init {
        viewModelScope.launch {
            if (graph.diagnostics.hasUnseenCrash()) graph.messages.send(Message.CrashFound)
        }
    }

    /** Powrót z Shizuku lub z Ustawień mógł zmienić i zgodę, i blokadę zapisu. */
    fun onResume() {
        graph.shizuku.refresh()
        if (graph.preflight.writeAccess.value != true) graph.preflight.recheck()
    }

    fun requestPermission() = graph.shizuku.requestPermission()

    fun scan() {
        if (graph.shizuku.state.value is ShizukuState.Ready) graph.audits.start() else graph.messages.send(Message.NeedsShizuku)
    }

    fun setProtected(pkg: PackageName, label: String, value: Boolean) {
        viewModelScope.launch {
            graph.settings.setProtected(pkg, value)
            graph.messages.send(if (value) R.string.snack_protected else R.string.snack_unprotected, label)
        }
    }

    /** Szczegóły są dodatkiem: gdy Shizuku nie działa, karta pokazuje resztę danych. */
    suspend fun details(pkg: PackageName): PackageDetails? = try {
        graph.inspector.details(pkg)
    } catch (_: ShellUnavailableException) {
        null
    }

    fun copy(text: String) {
        graph.exports.copyToClipboard(text, text)
        graph.messages.send(R.string.snack_copied)
    }
}
