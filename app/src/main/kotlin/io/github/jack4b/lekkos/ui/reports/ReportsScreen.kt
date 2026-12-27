package io.github.jack4b.lekkos.ui.reports

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.analysis.AuditComparison
import io.github.jack4b.lekkos.core.analysis.ComparedMetric
import io.github.jack4b.lekkos.core.analysis.ComparisonRow
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.ui.components.AppSymbol
import io.github.jack4b.lekkos.ui.components.DetailScreen
import io.github.jack4b.lekkos.ui.components.EmptyState
import io.github.jack4b.lekkos.ui.components.IconTextButton
import io.github.jack4b.lekkos.ui.components.MeterBar
import io.github.jack4b.lekkos.ui.components.PrimaryButton
import io.github.jack4b.lekkos.ui.components.ScreenList
import io.github.jack4b.lekkos.ui.components.ScreenTitle
import io.github.jack4b.lekkos.ui.components.SectionTitle
import io.github.jack4b.lekkos.ui.components.SoftCard
import io.github.jack4b.lekkos.ui.components.formatTime
import io.github.jack4b.lekkos.ui.plan.ResultRow
import io.github.jack4b.lekkos.ui.theme.LekkosTheme

@Composable
fun ReportsScreen(state: ReportsState, padding: PaddingValues, onExport: () -> Unit, onSession: (SessionRecord) -> Unit) {
    ScreenList(
        padding = padding,
        bottomAction = if (state.hasReport) {
            {
                PrimaryButton(
                    stringResource(R.string.reports_export), R.drawable.ic_share, onExport, Modifier.fillMaxWidth(),
                )
            }
        } else {
            null
        },
    ) {
        item { ScreenTitle(stringResource(R.string.reports_title)) }
        item { SectionTitle(stringResource(R.string.reports_before_after)) }
        val comparison = state.comparison
        if (comparison == null) {
            item {
                EmptyState(
                    R.drawable.ic_bar_chart,
                    stringResource(R.string.reports_empty_title),
                    stringResource(R.string.reports_empty_body),
                )
            }
        } else {
            item { ComparisonCard(comparison) }
        }

        item { SectionTitle(stringResource(R.string.reports_history)) }
        if (state.sessions.isEmpty()) {
            item { Text(stringResource(R.string.reports_history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(state.sessions, key = { it.id }) { SessionRow(it, onClick = { onSession(it) }) }
    }
}

@Composable
private fun ComparisonCard(comparison: AuditComparison) {
    val beforeColor = MaterialTheme.colorScheme.outline
    val afterColor = MaterialTheme.colorScheme.primary
    SoftCard {
        Legend(stringResource(R.string.reports_before), formatTime(comparison.beforeAt), beforeColor)
        Legend(stringResource(R.string.reports_after), formatTime(comparison.afterAt), afterColor)
        comparison.rows.forEach { MetricRow(it, beforeColor, afterColor) }
        if (!comparison.wakeupsReliable) {
            Text(
                stringResource(R.string.reports_preliminary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Legend(name: String, time: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MeterBar(1f, color, Modifier.widthIn(max = 24.dp), height = 8.dp)
        Text(name, style = MaterialTheme.typography.titleSmall)
        Text(time, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MetricRow(row: ComparisonRow, beforeColor: Color, afterColor: Color) {
    val texts = LekkosTheme.texts
    val before = texts.metricValue(row.metric, row.before)
    val after = texts.metricValue(row.metric, row.after)
    val verdict = stringResource(
        when {
            row.delta == 0.0 -> R.string.reports_same
            row.improved -> R.string.reports_better
            else -> R.string.reports_worse
        },
    )
    val name = texts.metric(row.metric)
    // Wynik ma stałą skalę 0–100; reszta porównuje się z większą z dwóch wartości.
    val top = if (row.metric == ComparedMetric.HEALTH) 100.0 else maxOf(row.before, row.after).coerceAtLeast(1.0)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(top = 12.dp).clearAndSetSemantics { contentDescription = "$name: $before → $after, $verdict" },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            val tone = LekkosTheme.tone(if (row.improved) Risk.SAFE else if (row.delta == 0.0) null else Risk.EXPERT)
            Surface(color = tone.container, contentColor = tone.content, shape = MaterialTheme.shapes.small) {
                Text(verdict, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
        ValueBar(before, (row.before / top).toFloat(), beforeColor)
        ValueBar(after, (row.after / top).toFloat(), afterColor)
    }
}

@Composable
private fun ValueBar(value: String, fraction: Float, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MeterBar(fraction, color, Modifier.weight(1f), height = 10.dp)
        Text(value, style = MaterialTheme.typography.labelLarge, modifier = Modifier.widthIn(min = 72.dp))
    }
}

@Composable
private fun SessionRow(session: SessionRecord, onClick: () -> Unit) {
    val single = session.results.singleOrNull()
    val texts = LekkosTheme.texts
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            AppSymbol(
                if (session.failed == 0) R.drawable.ic_check_circle else R.drawable.ic_warning,
                tint = if (session.failed == 0) MaterialTheme.colorScheme.primary else LekkosTheme.tone(Risk.ADVANCED).content,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    if (single != null) "${texts.action(single.action)}: ${single.label}" else texts.session(session.kind),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    formatTime(session.startedAt) + " · " + stringResource(R.string.reports_result, session.succeeded, session.failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AppSymbol(R.drawable.ic_arrow_forward, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SessionScreen(session: SessionRecord?, onBack: () -> Unit, onUndo: (SessionRecord) -> Unit, onExport: (SessionRecord) -> Unit) {
    DetailScreen(
        title = session?.let { LekkosTheme.texts.session(it.kind) } ?: stringResource(R.string.reports_history),
        onBack = onBack,
    ) { padding ->
        ScreenList(padding) {
            if (session == null) {
                item { Text(stringResource(R.string.session_missing)) }
                return@ScreenList
            }
            item {
                Text(
                    formatTime(session.startedAt) + " · " + stringResource(R.string.reports_result, session.succeeded, session.failed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (session.succeeded > 0 && session.snapshotId != null) {
                        IconTextButton(stringResource(R.string.reports_undo_session), R.drawable.ic_undo, { onUndo(session) })
                    }
                    IconTextButton(stringResource(R.string.reports_export), R.drawable.ic_share, { onExport(session) })
                }
            }
            items(session.results, key = { "${it.pkg}/${it.action}" }) { ResultRow(it, showCommands = true) }
        }
    }
}
