package io.github.jack4b.lekkos.ui.export

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jack4b.lekkos.AppGraph
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.analysis.AuditComparator
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.report.Lang
import io.github.jack4b.lekkos.core.report.ReportBundle
import io.github.jack4b.lekkos.core.report.ReportFormat
import io.github.jack4b.lekkos.core.report.ReportRenderer
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.core.snapshot.RescueScript
import io.github.jack4b.lekkos.core.snapshot.Snapshot
import io.github.jack4b.lekkos.core.snapshot.SnapshotCodec
import io.github.jack4b.lekkos.export.ExportFile
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ExportRequest {
    /** Raport z audytu; z [session] dochodzi lista wykonanych komend. */
    data class Report(val session: SessionRecord? = null) : ExportRequest
    data class SnapshotFile(val id: String) : ExportRequest
    data class Rescue(val snapshotId: String) : ExportRequest
    data class Bug(val text: String) : ExportRequest
    data class Sample(val text: String) : ExportRequest
}

class ExportViewModel(private val graph: AppGraph) : ViewModel() {
    private val mutableRequest = MutableStateFlow<ExportRequest?>(null)
    val request: StateFlow<ExportRequest?> = mutableRequest.asStateFlow()

    fun open(request: ExportRequest) {
        mutableRequest.value = request
    }

    fun close() {
        mutableRequest.value = null
    }

    fun save(format: ReportFormat, lang: Lang) = withFiles(format, lang) { files ->
        graph.exports.saveToDownloads(files)
        graph.messages.send(R.string.snack_saved)
    }

    fun copy(format: ReportFormat, lang: Lang) = withFiles(format, lang) { files ->
        graph.exports.copyToClipboard(files.first().name, files.first().content)
        graph.messages.send(R.string.snack_copied)
    }

    fun share(format: ReportFormat, lang: Lang, launch: (Intent) -> Unit) = withFiles(format, lang) { files ->
        launch(graph.exports.shareIntent(files))
    }

    private fun withFiles(format: ReportFormat, lang: Lang, block: suspend (List<ExportFile>) -> Unit) {
        val request = mutableRequest.value ?: return
        viewModelScope.launch {
            try {
                files(request, format, lang).takeIf { it.isNotEmpty() }?.let { block(it) }
            } catch (_: IOException) {
                graph.messages.send(R.string.snack_export_failed)
            } finally {
                close()
            }
        }
    }

    private suspend fun files(request: ExportRequest, format: ReportFormat, lang: Lang): List<ExportFile> = when (request) {
        is ExportRequest.Report -> listOfNotNull(report(request.session, format, lang))
        is ExportRequest.SnapshotFile -> listOfNotNull(
            graph.history.snapshot(request.id)?.let {
                ExportFile("lekkos-kopia-${stamp()}.json", ReportFormat.JSON.mime, SnapshotCodec.encode(it))
            },
        )
        is ExportRequest.Rescue -> graph.history.snapshot(request.snapshotId)?.let { rescue(it) }.orEmpty()
        is ExportRequest.Bug -> listOf(ExportFile("lekkos-blad-${stamp()}.txt", "text/plain", request.text))
        is ExportRequest.Sample -> listOf(ExportFile("lekkos-probka-${stamp()}.txt", "text/plain", request.text))
    }

    private suspend fun report(session: SessionRecord?, format: ReportFormat, lang: Lang): ExportFile? {
        val audit = graph.audits.latest.value ?: return null
        val first = graph.history.firstAudit()
        val bundle = ReportBundle(
            generatedAt = graph.host.now(),
            // Prywatne aplikacje użytkownika nie są częścią raportu o systemie.
            audit = audit.copy(packages = audit.packages.filter { it.pkg.system || it.known }),
            comparison = first?.takeIf { it.id != audit.id }?.let { AuditComparator.compare(it, audit) },
            session = session,
        )
        return ExportFile("lekkos-raport-${stamp()}.${format.extension}", format.mime, ReportRenderer(lang).render(bundle, format))
    }

    private suspend fun rescue(snapshot: Snapshot): List<ExportFile> {
        val known: Set<PackageName> = snapshot.device.platformId
            ?.let { graph.catalogs.catalogFor(it) }?.packages.orEmpty().mapTo(HashSet()) { it.id }
        val rom = snapshot.device.romName.lowercase().filter { it in 'a'..'z' }.ifEmpty { "android" }
        val name = "restore_${rom}_${LocalDate.now()}"
        return listOf(
            ExportFile("$name.sh", ExportFile.MIME_SCRIPT, RescueScript.shell(snapshot, known)),
            ExportFile("$name.bat", ExportFile.MIME_SCRIPT, RescueScript.batch(snapshot, known)),
        )
    }

    private fun stamp(): String = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"))
}
