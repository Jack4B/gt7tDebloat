package io.github.jack4b.lekkos.ui.audit

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.jack4b.lekkos.Failure
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.ScanState
import io.github.jack4b.lekkos.SessionState
import io.github.jack4b.lekkos.core.analysis.AuditReport
import io.github.jack4b.lekkos.core.analysis.PackageAudit
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.analysis.PackageFilter
import io.github.jack4b.lekkos.core.catalog.Profile
import io.github.jack4b.lekkos.core.engine.ScanStep
import io.github.jack4b.lekkos.core.model.RomRegion
import io.github.jack4b.lekkos.shizuku.ShizukuState
import io.github.jack4b.lekkos.ui.AppState
import io.github.jack4b.lekkos.ui.components.AppSymbol
import io.github.jack4b.lekkos.ui.components.HealthGauge
import io.github.jack4b.lekkos.ui.components.IconTextButton
import io.github.jack4b.lekkos.ui.components.NoticeCard
import io.github.jack4b.lekkos.ui.components.PackageCard
import io.github.jack4b.lekkos.ui.components.PrimaryButton
import io.github.jack4b.lekkos.ui.components.ScreenList
import io.github.jack4b.lekkos.ui.components.ScreenTitle
import io.github.jack4b.lekkos.ui.components.SectionTitle
import io.github.jack4b.lekkos.ui.components.ShimmerList
import io.github.jack4b.lekkos.ui.components.StatusChip
import io.github.jack4b.lekkos.ui.components.formatTime
import io.github.jack4b.lekkos.ui.setup.unlockTexts
import io.github.jack4b.lekkos.ui.theme.LekkosTheme
import kotlin.math.roundToInt

@Composable
fun AuditScreen(
    state: AppState,
    padding: PaddingValues,
    onScan: () -> Unit,
    onSetup: () -> Unit,
    onSample: () -> Unit,
    onBackups: () -> Unit,
    onProfile: (Profile, List<PackageAudit>) -> Unit,
    onPackage: (PackageAudit) -> Unit,
    onShowAll: () -> Unit,
) {
    val report = state.report
    val scanning = state.scan is ScanState.Running
    ScreenList(
        padding = padding,
        bottomAction = {
            PrimaryButton(
                text = stringResource(
                    when {
                        scanning -> R.string.audit_scanning
                        report == null -> R.string.audit_scan
                        else -> R.string.audit_rescan
                    },
                ),
                icon = if (report == null) R.drawable.ic_monitor_heart_filled else R.drawable.ic_refresh,
                onClick = onScan,
                enabled = !scanning && state.session !is SessionState.Running,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        item { Header(state, onSetup, onBackups) }
        notices(state, onSetup, onSample)
        item(key = "hero") { Hero(state) }

        if (report == null) {
            if (scanning) item { ShimmerList(rows = 3) }
            return@ScreenList
        }
        if (state.canModify) {
            item { SectionTitle(stringResource(R.string.audit_profiles)) }
            item {
                Text(
                    stringResource(R.string.audit_profiles_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { Profiles(state, onProfile) }
        }

        val top = report.packages
            .filter { if (report.rated) it.isActiveBloat else PackageFilter.BACKGROUND.matches(it) }
            .sortedByDescending { it.impact }.take(TOP_COUNT)
        item { SectionTitle(stringResource(if (report.rated) R.string.audit_top else R.string.audit_top_unrated)) }
        if (top.isEmpty()) {
            item { Text(stringResource(R.string.audit_top_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(top, key = { it.name.value }) { item ->
                PackageCard(item, state.canModify, onClick = { onPackage(item) }, modifier = Modifier.animateItem())
            }
            item {
                IconTextButton(stringResource(R.string.audit_show_all), R.drawable.ic_arrow_forward, onShowAll)
            }
        }
    }
}

private const val TOP_COUNT = 5

@Composable
private fun Header(state: AppState, onSetup: () -> Unit, onBackups: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle(stringResource(R.string.audit_title))
        state.report?.device?.let { device ->
            val region = when (device.region) {
                RomRegion.GLOBAL -> "Global"
                RomRegion.CHINA -> "CN"
                RomRegion.UNKNOWN -> null
            }
            Text(
                listOfNotNull(device.displayName, "${device.romName} ${device.romVersion}".trim(), region).joinToString(" · "),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(
                text = stringResource(shizukuLabel(state.shizuku)),
                icon = if (state.ready) R.drawable.ic_check_circle else R.drawable.ic_error,
                good = state.ready,
                onClick = onSetup,
            )
            val last = state.snapshots.maxByOrNull { it.createdAt }
            StatusChip(
                text = if (last == null) {
                    stringResource(R.string.snapshot_none)
                } else {
                    stringResource(R.string.snapshot_last, formatTime(last.createdAt))
                },
                icon = if (last == null) R.drawable.ic_shield else R.drawable.ic_shield_filled,
                good = last != null,
                onClick = onBackups,
            )
        }
    }
}

@StringRes
private fun shizukuLabel(state: ShizukuState): Int = when (state) {
    is ShizukuState.Ready -> if (state.uid == 0) R.string.shizuku_ready_root else R.string.shizuku_ready
    is ShizukuState.NoPermission -> R.string.shizuku_no_permission
    ShizukuState.NotRunning -> R.string.shizuku_not_running
    ShizukuState.NotInstalled -> R.string.shizuku_not_installed
}

private fun LazyListScope.notices(state: AppState, onSetup: () -> Unit, onSample: () -> Unit) {
    if (!state.ready) {
        item(key = "setup") {
            NoticeCard(
                title = stringResource(R.string.setup_card_title),
                body = stringResource(R.string.setup_card_body),
                action = stringResource(
                    if (state.shizuku is ShizukuState.NoPermission) R.string.setup_card_permission else R.string.setup_card_action,
                ),
                onAction = onSetup,
            )
        }
    } else if (state.writeAccess == false) {
        item(key = "blocked") {
            NoticeCard(
                title = stringResource(R.string.blocked_title),
                body = stringResource(unlockTexts(state.platform).blocked),
                action = stringResource(R.string.setup_card_action),
                onAction = onSetup,
            )
        }
    }
    if (state.report != null && !state.canModify) {
        item(key = "unsupported") {
            val name = state.platform?.displayName
            NoticeCard(
                title = if (name == null) stringResource(R.string.unsupported_title) else stringResource(R.string.read_only_title, name),
                body = stringResource(if (name == null) R.string.unsupported_body else R.string.read_only_body),
                action = stringResource(R.string.sample_action),
                onAction = onSample,
            )
        }
    }
    (state.scan as? ScanState.Failed)?.let { failed ->
        item(key = "failed") { NoticeCard(stringResource(R.string.plan_result_failed), stringResource(failureText(failed.reason))) }
    }
}

@StringRes
fun failureText(reason: Failure): Int = when (reason) {
    Failure.SHIZUKU -> R.string.fail_shizuku
    Failure.SCAN -> R.string.fail_scan
    Failure.STORAGE -> R.string.fail_storage
}

/** Kontener bohatera: przed skanem zachęta, w trakcie postęp, potem wynik. */
@Composable
private fun Hero(state: AppState) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        val stage = when {
            state.scan is ScanState.Running -> HeroStage.SCANNING
            state.report == null -> HeroStage.EMPTY
            else -> HeroStage.RESULT
        }
        AnimatedContent(stage, label = "hero", modifier = Modifier.padding(24.dp)) { shown ->
            when (shown) {
                HeroStage.EMPTY -> HeroEmpty()
                HeroStage.SCANNING -> HeroScanning((state.scan as? ScanState.Running)?.step ?: ScanStep.SCORING)
                HeroStage.RESULT -> state.report?.let { HeroResult(it) }
            }
        }
    }
}

private enum class HeroStage { EMPTY, SCANNING, RESULT }

@Composable
private fun HeroEmpty() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        AppSymbol(R.drawable.ic_monitor_heart, size = 40.dp)
        Text(stringResource(R.string.audit_empty_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.audit_empty_body), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun HeroScanning(step: ScanStep) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(stepLabel(step)),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        LinearWavyProgressIndicator(
            progress = { (step.ordinal + 1f) / ScanStep.entries.size },
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.18f),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@StringRes
private fun stepLabel(step: ScanStep): Int = when (step) {
    ScanStep.DEVICE -> R.string.step_device
    ScanStep.PACKAGES -> R.string.step_packages
    ScanStep.POLICIES -> R.string.step_policies
    ScanStep.ALARMS -> R.string.step_alarms
    ScanStep.JOBS -> R.string.step_jobs
    ScanStep.POWER -> R.string.step_power
    ScanStep.BATTERY -> R.string.step_battery
    ScanStep.MEMORY -> R.string.step_memory
    ScanStep.CPU -> R.string.step_cpu
    ScanStep.SCORING -> R.string.step_scoring
}

@Composable
private fun HeroResult(report: AuditReport) {
    val s = report.summary
    val score = s.healthScore
    val texts = LekkosTheme.texts
    val rom = report.device.romName
    val title = if (rom.isBlank()) {
        stringResource(R.string.audit_health_generic)
    } else {
        stringResource(R.string.audit_health, "$rom ${report.device.romVersion.substringBefore('.')}".trim())
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (score == null) {
            Text(stringResource(R.string.audit_unrated_title), style = MaterialTheme.typography.headlineSmall)
        } else Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            HealthGauge(score, "$title: $score/100", size = 128.dp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(
                        when {
                            score >= 85 -> R.string.audit_verdict_clean
                            score >= 55 -> R.string.audit_verdict_ok
                            else -> R.string.audit_verdict_heavy
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (score == null) {
                Stat("${report.packages.count { it.pkg.state == PackageState.ENABLED }}", R.string.audit_stat_enabled, Modifier.weight(1f))
                Stat("${report.packages.count(PackageFilter.BACKGROUND::matches)}", R.string.audit_stat_background, Modifier.weight(1f))
                s.freeRamKb?.let { Stat(texts.megabytes(it), R.string.audit_stat_free_ram, Modifier.weight(1f)) }
            } else {
                Stat("${s.activeBloat}", R.string.audit_stat_bloat, Modifier.weight(1f))
                s.bloatRamKb?.let { Stat(texts.megabytes(it), R.string.audit_stat_ram, Modifier.weight(1f)) }
                s.bloatWakeupsPerHour?.let { Stat("${it.roundToInt()}", R.string.audit_stat_wakeups, Modifier.weight(1f)) }
            }
        }
        Text(stringResource(R.string.audit_scanned_at, formatTime(report.createdAt)), style = MaterialTheme.typography.bodySmall)
        if (report.missingSources.isNotEmpty()) {
            Text(
                stringResource(R.string.audit_missing, report.missingSources.sorted().map { texts.source(it) }.joinToString()),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun Stat(value: String, @StringRes label: Int, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(label), style = MaterialTheme.typography.bodySmall)
    }
}

private class ProfileLook(@param:StringRes val name: Int, @param:StringRes val body: Int, @param:DrawableRes val icon: Int)

private fun look(profile: Profile) = when (profile) {
    Profile.MINIMAL -> ProfileLook(R.string.profile_minimal, R.string.profile_minimal_body, R.drawable.ic_check_circle)
    Profile.RECOMMENDED -> ProfileLook(R.string.profile_recommended, R.string.profile_recommended_body, R.drawable.ic_verified_user)
    Profile.AI -> ProfileLook(R.string.profile_ai, R.string.profile_ai_body, R.drawable.ic_block)
    Profile.GOOGLE -> ProfileLook(R.string.profile_google, R.string.profile_google_body, R.drawable.ic_apps)
    Profile.AGGRESSIVE -> ProfileLook(R.string.profile_aggressive, R.string.profile_aggressive_body, R.drawable.ic_bolt)
}

@StringRes
fun profileName(profile: Profile): Int = look(profile).name

@Composable
private fun Profiles(state: AppState, onProfile: (Profile, List<PackageAudit>) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        Profile.entries.forEach { profile ->
            val look = look(profile)
            val items = state.profilePackages(profile)
            // Tyle będzie zaznaczone w podglądzie: bez aplikacji w użyciu i bez zablokowanych przez producenta.
            val count = items.count { !it.inUse && !it.freezeBlocked }
            Card(
                onClick = { onProfile(profile, items) },
                enabled = count > 0,
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.width(184.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppSymbol(look.icon, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(look.name), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(look.body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        minLines = 3,
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    Text(
                        if (count == 0) {
                            stringResource(R.string.profile_empty)
                        } else {
                            pluralStringResource(R.plurals.profile_count, count, count)
                        },
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
