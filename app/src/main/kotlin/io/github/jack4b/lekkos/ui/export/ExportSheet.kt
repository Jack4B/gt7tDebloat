package io.github.jack4b.lekkos.ui.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.report.ReportFormat
import io.github.jack4b.lekkos.ui.components.AppSheet
import io.github.jack4b.lekkos.ui.components.AppSymbol
import io.github.jack4b.lekkos.ui.components.IconTextButton

@Composable
fun ExportSheet(
    request: ExportRequest?,
    onShare: (ReportFormat) -> Unit,
    onSave: (ReportFormat) -> Unit,
    onCopy: (ReportFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    if (request == null) return
    AppSheet(onDismiss) {
        ExportContent(request, onShare, onSave, onCopy)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportContent(
    request: ExportRequest,
    onShare: (ReportFormat) -> Unit,
    onSave: (ReportFormat) -> Unit,
    onCopy: (ReportFormat) -> Unit,
) {
    var format by rememberSaveable { mutableStateOf(ReportFormat.HTML) }
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp),
    ) {
        Text(
            stringResource(
                when (request) {
                    is ExportRequest.Report -> R.string.export_report
                    is ExportRequest.SnapshotFile -> R.string.export_snapshot
                    is ExportRequest.Rescue -> R.string.export_rescue
                    is ExportRequest.Bug -> R.string.export_bug
                    is ExportRequest.Sample -> R.string.sample_title
                },
            ),
            style = MaterialTheme.typography.headlineSmall,
        )
        if (request is ExportRequest.Rescue) {
            Text(stringResource(R.string.export_rescue_body), style = MaterialTheme.typography.bodyMedium)
        }
        if (request is ExportRequest.Report) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ReportFormat.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = option == format,
                        onClick = { format = option },
                        shape = SegmentedButtonDefaults.itemShape(index, ReportFormat.entries.size),
                        icon = {},
                    ) {
                        Text(
                            stringResource(
                                when (option) {
                                    ReportFormat.MARKDOWN -> R.string.export_markdown
                                    ReportFormat.HTML -> R.string.export_html
                                    ReportFormat.JSON -> R.string.export_json
                                },
                            ),
                        )
                    }
                }
            }
        }
        Button(onClick = { onShare(format) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            AppSymbol(R.drawable.ic_share, Modifier.padding(end = 8.dp), size = 20.dp)
            Text(stringResource(R.string.export_share))
        }
        FilledTonalButton(onClick = { onSave(format) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            AppSymbol(R.drawable.ic_download, Modifier.padding(end = 8.dp), size = 20.dp)
            Text(stringResource(R.string.export_save))
        }
        // Skrypt to dwa pliki, a schowek mieści jeden.
        if (request !is ExportRequest.Rescue) {
            IconTextButton(stringResource(R.string.export_copy), R.drawable.ic_content_copy, { onCopy(format) })
        }
    }
}
