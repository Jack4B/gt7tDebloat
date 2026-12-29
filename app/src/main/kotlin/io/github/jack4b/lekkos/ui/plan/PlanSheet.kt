package io.github.jack4b.lekkos.ui.plan

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.engine.SessionProgress
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.OperationResult
import io.github.jack4b.lekkos.core.session.PlannedOperation
import io.github.jack4b.lekkos.core.session.SessionKind
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.core.session.SkippedPackage
import io.github.jack4b.lekkos.core.shell.OutcomeStatus
import io.github.jack4b.lekkos.ui.audit.failureText
import io.github.jack4b.lekkos.ui.components.AppIcon
import io.github.jack4b.lekkos.ui.components.AppSheet
import io.github.jack4b.lekkos.ui.components.AppSymbol
import io.github.jack4b.lekkos.ui.components.EmptyState
import io.github.jack4b.lekkos.ui.components.PrimaryButton
import io.github.jack4b.lekkos.ui.components.RiskPill
import io.github.jack4b.lekkos.ui.components.ShimmerList
import io.github.jack4b.lekkos.ui.setup.UnlockTexts
import io.github.jack4b.lekkos.ui.theme.LekkosTheme

@Composable
fun PlanSheet(
    state: PlanState,
    unlock: UnlockTexts,
    canUninstall: Boolean,
    describe: (PackageName) -> String?,
    onSwitch: (ActionType) -> Unit,
    onToggle: (PackageName) -> Unit,
    onConfirm: () -> Unit,
    onUndo: (SessionRecord) -> Unit,
    onRestrictBlocked: (SessionRecord) -> Unit,
    onSetup: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (state == PlanState.Hidden) return
    AppSheet(onDismiss) {
        PlanContent(state, unlock, canUninstall, describe, onSwitch, onToggle, onConfirm, onUndo, onRestrictBlocked, onSetup, onDismiss)
    }
}

@Composable
fun PlanContent(
    state: PlanState,
    unlock: UnlockTexts,
    canUninstall: Boolean,
    describe: (PackageName) -> String?,
    onSwitch: (ActionType) -> Unit,
    onToggle: (PackageName) -> Unit,
    onConfirm: () -> Unit,
    onUndo: (SessionRecord) -> Unit,
    onRestrictBlocked: (SessionRecord) -> Unit,
    onSetup: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnimatedContent(state, contentKey = { it::class }, label = "plan") { shown ->
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (shown) {
                PlanState.Hidden -> Unit
                PlanState.Building -> {
                    Title(stringResource(R.string.plan_title))
                    Text(stringResource(R.string.plan_building), style = MaterialTheme.typography.bodyMedium)
                    ShimmerList(rows = 3)
                }
                is PlanState.Preview -> Preview(shown, canUninstall, describe, onSwitch, onToggle, onConfirm)
                is PlanState.Running -> Running(shown.progress)
                is PlanState.Result -> Result(shown.record, unlock, onUndo, onRestrictBlocked, onSetup, onDismiss)
                is PlanState.Failed -> {
                    Title(stringResource(R.string.plan_result_failed))
                    Text(stringResource(failureText(shown.reason)), style = MaterialTheme.typography.bodyLarge)
                    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.close)) }
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
}

@Composable
private fun ColumnScope.Preview(
    state: PlanState.Preview,
    canUninstall: Boolean,
    describe: (PackageName) -> String?,
    onSwitch: (ActionType) -> Unit,
    onToggle: (PackageName) -> Unit,
    onConfirm: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val plan = state.plan
    val selected = state.selected
    val (used, others) = plan.operations.partition { it.pkg in state.used }
    var acknowledged by rememberSaveable(state.action) { mutableStateOf(false) }

    Title(
        stringResource(
            when (state.kind) {
                SessionKind.RESTORE, SessionKind.UNDO -> R.string.plan_title_restore
                SessionKind.ART -> R.string.plan_title_art
                SessionKind.SINGLE, SessionKind.BATCH -> R.string.plan_title
            },
        ),
    )
    if (plan.operations.isEmpty() && plan.skipped.isEmpty()) {
        EmptyState(R.drawable.ic_check_circle, stringResource(R.string.plan_empty), stringResource(R.string.plan_empty_body))
        return
    }
    Text(
        stringResource(if (state.kind == SessionKind.ART) R.string.plan_body_art else R.string.plan_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val choices = if (canUninstall) allChoices else allChoices - ActionType.UNINSTALL
    state.action?.takeIf { it in choices }?.let { ActionChoice(choices, it, onSwitch) }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.weight(1f, fill = false),
    ) {
        items(others, key = { "${it.pkg}/${it.action}" }) {
            OperationRow(it, it.pkg !in state.excluded, showAction = state.action == null, describe) { onToggle(it.pkg) }
        }
        if (used.isNotEmpty()) {
            item {
                HorizontalDivider()
                Text(
                    stringResource(R.string.plan_used),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    stringResource(R.string.plan_used_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(used, key = { "${it.pkg}/${it.action}" }) {
                OperationRow(it, it.pkg !in state.excluded, showAction = state.action == null, describe) { onToggle(it.pkg) }
            }
        }
        if (plan.skipped.isNotEmpty()) {
            item {
                HorizontalDivider()
                Text(
                    stringResource(R.string.plan_skipped),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            items(plan.skipped, key = { "skip/${it.pkg}" }) { SkippedRow(it) }
        }
    }

    if (selected.needsAcknowledgement) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(acknowledged, role = Role.Checkbox) { acknowledged = it },
        ) {
            Checkbox(checked = acknowledged, onCheckedChange = null)
            Text(stringResource(R.string.plan_acknowledge), style = MaterialTheme.typography.bodyMedium)
        }
    }
    PrimaryButton(
        text = pluralStringResource(runLabel(state), selected.operations.size, selected.operations.size),
        icon = R.drawable.ic_check,
        enabled = selected.operations.isNotEmpty() && (acknowledged || !selected.needsAcknowledgement),
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            onConfirm()
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

private val allChoices = listOf(ActionType.FREEZE, ActionType.RESTRICT_BACKGROUND, ActionType.UNINSTALL)

@PluralsRes
private fun runLabel(state: PlanState.Preview): Int = when {
    state.kind == SessionKind.ART -> R.plurals.plan_run_art
    state.action == ActionType.FREEZE -> R.plurals.plan_run_freeze
    state.action == ActionType.UNINSTALL -> R.plurals.plan_run_uninstall
    state.action == ActionType.RESTRICT_BACKGROUND -> R.plurals.plan_run_restrict
    else -> R.plurals.plan_run_restore
}

@StringRes
private fun choiceLabel(action: ActionType): Int = when (action) {
    ActionType.UNINSTALL -> R.string.plan_uninstall
    ActionType.RESTRICT_BACKGROUND -> R.string.plan_restrict
    else -> R.string.plan_freeze
}

@StringRes
private fun choiceHint(action: ActionType): Int = when (action) {
    ActionType.UNINSTALL -> R.string.plan_uninstall_hint
    ActionType.RESTRICT_BACKGROUND -> R.string.plan_restrict_hint
    else -> R.string.plan_freeze_hint
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionChoice(choices: List<ActionType>, selected: ActionType, onSwitch: (ActionType) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            choices.forEachIndexed { index, action ->
                SegmentedButton(
                    selected = action == selected,
                    onClick = { onSwitch(action) },
                    shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                    icon = {},
                ) { Text(stringResource(choiceLabel(action)), maxLines = 1) }
            }
        }
        Text(stringResource(choiceHint(selected)), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun OperationRow(
    operation: PlannedOperation,
    checked: Boolean,
    showAction: Boolean,
    describe: (PackageName) -> String?,
    onToggle: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { onToggle() },
    ) {
        AppIcon(operation.pkg, active = checked, size = 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (showAction) "${LekkosTheme.texts.action(operation.action)}: ${operation.label}" else operation.label,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                if (operation.action.restrictive) RiskPill(operation.risk)
            }
            if (operation.action.restrictive && (operation.risk ?: Risk.PROTECTED) >= Risk.ADVANCED) {
                Text(
                    describe(operation.pkg) ?: stringResource(R.string.details_unknown),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                operation.commands.joinToString("\n") { it.display },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.align(Alignment.CenterVertically))
    }
}

@Composable
private fun SkippedRow(item: SkippedPackage) {
    Column {
        Text(item.label, style = MaterialTheme.typography.titleSmall)
        Text(
            item.reason?.let { LekkosTheme.texts.protection(it) } ?: stringResource(R.string.plan_already),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Running(progress: SessionProgress) {
    val title = when (progress) {
        SessionProgress.Baseline -> stringResource(R.string.plan_baseline)
        SessionProgress.SessionSnapshot -> stringResource(R.string.plan_snapshot)
        is SessionProgress.Running -> "${LekkosTheme.texts.running(progress.operation.action)} ${progress.operation.label}"
    }
    Text(
        title,
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (progress is SessionProgress.Running) {
        LinearWavyProgressIndicator(progress = { progress.index.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.plan_progress, progress.index + 1, progress.total), style = MaterialTheme.typography.labelLarge)
    } else {
        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
    }
    Text(
        stringResource(R.string.plan_keep_open),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 16.dp),
    )
}

@Composable
private fun ColumnScope.Result(
    record: SessionRecord,
    unlock: UnlockTexts,
    onUndo: (SessionRecord) -> Unit,
    onRestrictBlocked: (SessionRecord) -> Unit,
    onSetup: () -> Unit,
    onDismiss: () -> Unit,
) {
    val statuses = record.results.mapTo(HashSet()) { it.status }
    Title(
        stringResource(
            when {
                record.failed == 0 -> R.string.plan_result_ok
                record.succeeded == 0 -> R.string.plan_result_failed
                else -> R.string.plan_result_partial
            },
        ),
    )
    Text(stringResource(R.string.reports_result, record.succeeded, record.failed), style = MaterialTheme.typography.bodyLarge)
    when {
        OutcomeStatus.PERMISSION_DENIED in statuses -> {
            Text(stringResource(unlock.blocked), style = MaterialTheme.typography.bodyMedium)
            FilledTonalButton(onClick = onSetup) { Text(stringResource(R.string.setup_card_action)) }
        }
        record.kind == SessionKind.UNDO && record.failed > 0 ->
            Text(stringResource(R.string.plan_result_undo_failed), style = MaterialTheme.typography.bodyMedium)
        OutcomeStatus.BLOCKED_BY_FIRMWARE in statuses -> {
            val blocked = record.freezeBlocked().size
            val uninstall = blocked == 0 && record.results.any {
                it.status == OutcomeStatus.BLOCKED_BY_FIRMWARE && it.action == ActionType.UNINSTALL
            }
            Text(
                stringResource(if (uninstall) R.string.plan_result_uninstall_blocked else R.string.plan_result_firmware),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (blocked > 0) {
                FilledTonalButton(onClick = { onRestrictBlocked(record) }) {
                    Text(pluralStringResource(R.plurals.plan_run_restrict, blocked, blocked))
                }
            }
        }
        record.kind == SessionKind.BATCH && record.succeeded > 0 ->
            Text(stringResource(R.string.plan_result_reboot), style = MaterialTheme.typography.bodyMedium)
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f, fill = false)) {
        // Błędy na górze: to one wymagają uwagi.
        items(record.results.sortedBy { it.status.isGood }, key = { "${it.pkg}/${it.action}" }) { ResultRow(it) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val undoable = record.succeeded > 0 && record.kind != SessionKind.UNDO && record.kind != SessionKind.ART
        if (undoable && record.kind != SessionKind.RESTORE) {
            OutlinedButton(onClick = { onUndo(record) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.plan_result_undo))
            }
        }
        Button(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.setup_done)) }
    }
}

@Composable
fun ResultRow(result: OperationResult, showCommands: Boolean = false) {
    val texts = LekkosTheme.texts
    val good = result.status.isGood
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        AppSymbol(
            if (good) R.drawable.ic_check_circle else R.drawable.ic_error,
            Modifier.padding(top = 2.dp),
            size = 20.dp,
            tint = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${texts.action(result.action)}: ${result.label}", style = MaterialTheme.typography.titleSmall)
            Text(
                texts.outcome(result.status) + (result.protection?.let { ": ${texts.protection(it)}" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (showCommands || !good) {
                result.commands.forEach { log ->
                    Text(
                        "${log.command}\n→ ${log.output.ifBlank { log.exitCode?.toString() ?: "?" }}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}
