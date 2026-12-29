package io.github.jack4b.lekkos.ui.debloat

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.analysis.PackageAudit
import io.github.jack4b.lekkos.core.catalog.CatalogEntry
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.model.StandbyBucket
import io.github.jack4b.lekkos.core.parse.PackageDetails
import io.github.jack4b.lekkos.core.report.Lang
import io.github.jack4b.lekkos.core.safety.ProtectionReason
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.OperationFactory
import io.github.jack4b.lekkos.ui.components.AppIcon
import io.github.jack4b.lekkos.ui.components.AppSheet
import io.github.jack4b.lekkos.ui.components.AppSymbol
import io.github.jack4b.lekkos.ui.components.IconTextButton
import io.github.jack4b.lekkos.ui.components.ImpactMeter
import io.github.jack4b.lekkos.ui.components.Pill
import io.github.jack4b.lekkos.ui.components.RiskPill
import io.github.jack4b.lekkos.ui.theme.LekkosTheme

@Composable
fun PackageSheet(
    item: PackageAudit,
    entry: CatalogEntry?,
    canChange: Boolean,
    canUninstall: Boolean,
    loadDetails: suspend (PackageName) -> PackageDetails?,
    onAction: (ActionType) -> Unit,
    onProtect: (Boolean) -> Unit,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AppSheet(onDismiss) {
        PackageDetailsContent(item, entry, canChange, canUninstall, loadDetails, onAction, onProtect, onCopy)
    }
}

@Composable
fun PackageDetailsContent(
    item: PackageAudit,
    entry: CatalogEntry?,
    canChange: Boolean,
    canUninstall: Boolean,
    loadDetails: suspend (PackageName) -> PackageDetails?,
    onAction: (ActionType) -> Unit,
    onProtect: (Boolean) -> Unit,
    onCopy: (String) -> Unit,
) {
    val texts = LekkosTheme.texts
    val details by produceState<PackageDetails?>(null, item.name) { value = loadDetails(item.name) }
    Column {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(item.name, active = item.pkg.state == PackageState.ENABLED, size = 56.dp)
                Column {
                    Text(item.label, style = MaterialTheme.typography.headlineSmall)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.heightIn(min = 32.dp).clickable(onClickLabel = stringResource(R.string.export_copy)) {
                            onCopy(item.name.value)
                        },
                    ) {
                        Text(
                            item.name.value,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        AppSymbol(R.drawable.ic_content_copy, size = 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RiskPill(if (item.protection != null) Risk.PROTECTED else item.risk)
                val neutral = LekkosTheme.tone(null)
                Pill(texts.category(item.category), null, neutral.container, neutral.content)
                Pill(texts.state(item.pkg.state), null, neutral.container, neutral.content)
                if (item.policy.backgroundRestricted) {
                    Pill(stringResource(R.string.details_restricted), R.drawable.ic_bedtime, neutral.container, neutral.content)
                }
            }
            Text(description(item, entry, canChange), style = MaterialTheme.typography.bodyLarge)
            item.protection?.let { ReasonRow(R.drawable.ic_lock, texts.protection(it)) }
            if (item.freezeBlocked) ReasonRow(R.drawable.ic_lock, texts.protection(ProtectionReason.FIRMWARE_LOCKED))
            if (item.policy.dozeWhitelisted) ReasonRow(R.drawable.ic_bedtime, stringResource(R.string.details_doze))
            if (details?.startsOnBoot == true) ReasonRow(R.drawable.ic_bolt, stringResource(R.string.details_boot))

            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (item.pkg.state == PackageState.ENABLED) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.impact_label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            ImpactMeter(item.impact, Modifier.weight(1f))
                        }
                    }
                    Facts(item, details)
                }
            }
            if (item.protection == null && canChange) CommandPreview(item)
        }
        Actions(item, canChange, canUninstall, onAction, onProtect)
    }
}

@Composable
private fun description(item: PackageAudit, entry: CatalogEntry?, canChange: Boolean): String = when {
    entry != null -> if (LekkosTheme.texts.lang == Lang.PL) entry.descriptionPl else entry.descriptionEn
    item.pkg.system -> stringResource(if (canChange) R.string.details_unknown else R.string.details_unknown_read_only)
    else -> stringResource(R.string.details_unknown_user)
}

@Composable
private fun ReasonRow(icon: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        AppSymbol(icon, size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Facts(item: PackageAudit, details: PackageDetails?) {
    val texts = LekkosTheme.texts
    val m = item.metrics
    val none = stringResource(R.string.details_no_data)
    Fact(R.string.details_ram, m.ramKb?.let(texts::megabytes) ?: none)
    Fact(
        R.string.details_wakeups,
        m.wakeups?.let { stringResource(R.string.details_wakeups_value, it, texts.decimal(m.wakeupsPerHour ?: 0.0)) } ?: none,
    )
    Fact(R.string.details_jobs, m.jobs?.toString() ?: none)
    Fact(R.string.details_power, (m.backgroundPowerMah ?: m.powerMah)?.let { "${texts.decimal(it)} mAh" } ?: none)
    Fact(R.string.details_standby, item.policy.bucket?.let { stringResource(bucket(it)) } ?: none)
    details?.versionName?.let { Fact(R.string.details_version, it) }
    details?.firstInstall?.let { Fact(R.string.details_installed, it.substringBefore(' ')) }
}

@Composable
private fun Fact(@StringRes label: Int, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
    }
}

@StringRes
private fun bucket(value: StandbyBucket): Int = when (value) {
    StandbyBucket.EXEMPTED -> R.string.bucket_exempted
    StandbyBucket.ACTIVE -> R.string.bucket_active
    StandbyBucket.WORKING_SET -> R.string.bucket_working_set
    StandbyBucket.FREQUENT -> R.string.bucket_frequent
    StandbyBucket.RARE -> R.string.bucket_rare
    StandbyBucket.RESTRICTED -> R.string.bucket_restricted
    StandbyBucket.NEVER -> R.string.bucket_never
}

private fun backgroundAction(item: PackageAudit): ActionType =
    if (item.policy.backgroundRestricted) ActionType.ALLOW_BACKGROUND else ActionType.RESTRICT_BACKGROUND

/** Główna akcja karty: zamrożenie (albo ograniczenie, gdy producent je blokuje) lub powrót do działania. */
private fun mainAction(item: PackageAudit): ActionType = when (item.pkg.state) {
    PackageState.ENABLED -> if (item.freezeBlocked) backgroundAction(item) else ActionType.FREEZE
    PackageState.DISABLED -> ActionType.UNFREEZE
    PackageState.NOT_INSTALLED -> ActionType.REINSTALL
}

@DrawableRes
private fun mainIcon(action: ActionType): Int = when (action) {
    ActionType.FREEZE -> R.drawable.ic_ac_unit
    ActionType.RESTRICT_BACKGROUND -> R.drawable.ic_bedtime
    else -> R.drawable.ic_undo
}

@Composable
private fun CommandPreview(item: PackageAudit) {
    val command = OperationFactory.create(mainAction(item), item.name).commands.first().display
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.details_command),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(command, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun Actions(
    item: PackageAudit,
    canChange: Boolean,
    canUninstall: Boolean,
    onAction: (ActionType) -> Unit,
    onProtect: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val run: (ActionType) -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        onAction(it)
    }
    val texts = LekkosTheme.texts
    val free = item.protection == null && canChange
    val active = item.pkg.state == PackageState.ENABLED
    val byUser = item.protection == ProtectionReason.USER_PROTECTED
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        if (free || !active) {
            val main = mainAction(item)
            Button(onClick = { run(main) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                AppSymbol(mainIcon(main), Modifier.padding(end = 8.dp), size = 20.dp)
                Text(texts.action(main))
            }
        }
        if (free && active) {
            // Przy dużej czcionce przyciski przechodzą do osobnych rzędów zamiast łamać napisy.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val background = backgroundAction(item)
                if (!item.freezeBlocked) {
                    FilledTonalButton(onClick = { run(background) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(texts.action(background))
                    }
                }
                if (canUninstall && item.pkg.system && item.known) {
                    OutlinedButton(onClick = { run(ActionType.UNINSTALL) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(texts.action(ActionType.UNINSTALL))
                    }
                }
            }
            if (item.policy.dozeWhitelisted) {
                IconTextButton(texts.action(ActionType.DOZE_REMOVE), R.drawable.ic_bedtime, { run(ActionType.DOZE_REMOVE) })
            }
        }
        if (item.protection == null || byUser) {
            IconTextButton(
                text = stringResource(if (byUser) R.string.details_unprotect else R.string.details_protect),
                icon = if (byUser) R.drawable.ic_remove_moderator else R.drawable.ic_add_moderator,
                onClick = { onProtect(!byUser) },
            )
        }
    }
}
