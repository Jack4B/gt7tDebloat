package io.github.jack4b.lekkos.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.analysis.PackageAudit
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.ui.theme.LekkosTheme

/** [selected] równe `null` = lista bez zaznaczania. */
@Composable
fun PackageCard(
    item: PackageAudit,
    canChange: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    onToggle: () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    val selectable = selected != null && item.protection == null
    val container by animateColorAsState(
        if (selected == true) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        label = "card",
    )
    val risk = if (item.protection != null) Risk.PROTECTED else item.risk
    Surface(
        color = container,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).combinedClickable(
            onClick = onClick,
            onLongClick = if (selectable) {
                {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggle()
                }
            } else {
                null
            },
        ),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = if (selectable) 4.dp else 16.dp),
        ) {
            AppIcon(item.name, active = item.pkg.state == PackageState.ENABLED)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    LekkosTheme.explainer.explain(item, canChange),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    RiskPill(risk)
                    if (item.pkg.state == PackageState.ENABLED) ImpactMeter(item.impact, Modifier.weight(1f))
                }
            }
            if (selectable) {
                val label = stringResource(R.string.debloat_select, item.label)
                Checkbox(
                    checked = selected == true,
                    onCheckedChange = {
                        haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                        onToggle()
                    },
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
        }
    }
}

@Composable
fun ImpactMeter(impact: Int, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.impact, impact)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        MeterBar(impact / 100f, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
        Text("$impact", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
