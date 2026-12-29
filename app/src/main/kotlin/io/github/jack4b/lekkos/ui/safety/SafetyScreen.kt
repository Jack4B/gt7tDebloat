package io.github.jack4b.lekkos.ui.safety

import android.app.LocaleManager
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.jack4b.lekkos.BuildConfig
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.report.Lang
import io.github.jack4b.lekkos.core.snapshot.SnapshotKind
import io.github.jack4b.lekkos.data.SnapshotHeader
import io.github.jack4b.lekkos.data.ThemeMode
import io.github.jack4b.lekkos.ui.AppState
import io.github.jack4b.lekkos.ui.components.AppSymbol
import io.github.jack4b.lekkos.ui.components.DetailScreen
import io.github.jack4b.lekkos.ui.components.IconTextButton
import io.github.jack4b.lekkos.ui.components.PrimaryButton
import io.github.jack4b.lekkos.ui.components.ScreenList
import io.github.jack4b.lekkos.ui.components.ScreenTitle
import io.github.jack4b.lekkos.ui.components.SectionTitle
import io.github.jack4b.lekkos.ui.components.ShimmerList
import io.github.jack4b.lekkos.ui.components.SoftCard
import io.github.jack4b.lekkos.ui.components.formatTime
import io.github.jack4b.lekkos.ui.theme.LekkosTheme

/** Zdarzenia ekranu zebrane razem, bo jest ich więcej, niż wygodnie mieści lista parametrów. */
interface SafetyActions {
    fun createBaseline()
    fun createManual()
    fun restore(snapshot: SnapshotHeader, title: String)
    fun exportSnapshot(snapshot: SnapshotHeader)
    fun exportRescue(snapshot: SnapshotHeader)
    fun delete(snapshot: SnapshotHeader)
    fun importSnapshot(uri: Uri)
    fun importCatalog(uri: Uri)
    fun unprotect(pkg: PackageName, label: String)
    fun optimizeArt()
    fun setTheme(value: ThemeMode)
    fun setDynamicColor(value: Boolean)
    fun bugReport()
}

@Composable
fun SafetyScreen(state: AppState, busy: Boolean, padding: PaddingValues, actions: SafetyActions) {
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val pickSnapshot = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(actions::importSnapshot)
    }
    val pickCatalog = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(actions::importCatalog)
    }
    // Menedżery plików różnie opisują .json, więc filtr nie może ograniczać się do jednego typu.
    val jsonTypes = arrayOf("application/json", "text/*", "application/octet-stream")

    ScreenList(padding) {
        item { ScreenTitle(stringResource(R.string.safety_title)) }
        item { BaselineCard(state.baseline, busy, actions) }

        item { SectionTitle(stringResource(R.string.snapshots_title)) }
        val snapshots = state.snapshots.filter { it.kind != SnapshotKind.BASELINE.name }
        if (snapshots.isEmpty()) {
            item { Text(stringResource(R.string.snapshots_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(snapshots, key = { it.id }) { snapshot ->
            SnapshotRow(snapshot, actions, onDelete = { deleting = snapshot.id })
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconTextButton(stringResource(R.string.snapshot_create), R.drawable.ic_add_moderator, actions::createManual, enabled = !busy)
                IconTextButton(stringResource(R.string.snapshot_import), R.drawable.ic_upload_file, { pickSnapshot.launch(jsonTypes) })
            }
        }

        item { SectionTitle(stringResource(R.string.protected_title)) }
        item { ProtectedList(state, actions) }

        if (state.canModify) {
            item {
                ToolCard(
                    icon = R.drawable.ic_rocket_launch,
                    title = stringResource(R.string.art_title),
                    body = stringResource(R.string.art_body),
                    action = stringResource(R.string.art_action),
                    onAction = actions::optimizeArt,
                )
            }
        }
        item {
            ToolCard(
                icon = R.drawable.ic_data_object,
                title = stringResource(R.string.catalog_title),
                body = state.catalog?.let { stringResource(R.string.catalog_body, it.version, it.packages.size) }
                    ?: stringResource(R.string.catalog_none),
                action = stringResource(R.string.catalog_import).takeIf { state.catalog != null },
                onAction = { pickCatalog.launch(jsonTypes) },
            )
        }
        item { Appearance(state, actions) }
        item {
            ToolCard(
                icon = R.drawable.ic_bug_report,
                title = stringResource(R.string.bug_title),
                body = stringResource(R.string.bug_body),
                action = stringResource(R.string.bug_action),
                onAction = actions::bugReport,
            )
        }
        item {
            Text(
                stringResource(R.string.about, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }

    state.snapshots.firstOrNull { it.id == deleting }?.let { snapshot ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.snapshot_delete_title)) },
            text = { Text(stringResource(R.string.snapshot_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    actions.delete(snapshot)
                    deleting = null
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun BaselineCard(baseline: SnapshotHeader?, busy: Boolean, actions: SafetyActions) {
    SoftCard(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppSymbol(if (baseline == null) R.drawable.ic_shield else R.drawable.ic_shield_filled, size = 28.dp)
            Text(stringResource(R.string.baseline_title), style = MaterialTheme.typography.headlineSmall)
        }
        if (baseline == null) {
            Text(stringResource(R.string.baseline_missing), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = actions::createBaseline, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.baseline_create))
            }
            return@SoftCard
        }
        Text(
            stringResource(R.string.baseline_info, formatTime(baseline.createdAt), baseline.activePackages),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(stringResource(R.string.baseline_body), style = MaterialTheme.typography.bodyMedium)
        val title = stringResource(R.string.baseline_title)
        Button(onClick = { actions.exportRescue(baseline) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            AppSymbol(R.drawable.ic_terminal, Modifier.padding(end = 8.dp), size = 20.dp)
            Text(stringResource(R.string.rescue_action))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconTextButton(stringResource(R.string.baseline_restore), R.drawable.ic_settings_backup_restore, { actions.restore(baseline, title) })
            IconTextButton(stringResource(R.string.export), R.drawable.ic_share, { actions.exportSnapshot(baseline) })
        }
    }
}

@Composable
private fun SnapshotRow(snapshot: SnapshotHeader, actions: SafetyActions, onDelete: () -> Unit) {
    val title = when (snapshot.kind) {
        SnapshotKind.MANUAL.name -> stringResource(R.string.snapshot_manual)
        SnapshotKind.IMPORTED.name -> stringResource(R.string.snapshot_imported)
        else -> stringResource(R.string.snapshot_session, snapshot.description)
    }
    SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    formatTime(snapshot.createdAt) + " · " + stringResource(R.string.snapshot_active, snapshot.activePackages),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { actions.exportSnapshot(snapshot) }) {
                Icon(painterResource(R.drawable.ic_share), stringResource(R.string.export))
            }
            IconButton(onClick = onDelete) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete)) }
        }
        FilledTonalButton(onClick = { actions.restore(snapshot, title) }) { Text(stringResource(R.string.restore)) }
    }
}

@Composable
private fun ProtectedList(state: AppState, actions: SafetyActions) {
    val packages = state.settings.protectedPackages
    if (packages.isEmpty()) {
        Text(stringResource(R.string.protected_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        packages.forEach { pkg ->
            val label = state.report?.packages?.firstOrNull { it.name == pkg }?.label ?: pkg.value
            val description = stringResource(R.string.protected_remove, label)
            InputChip(
                selected = true,
                onClick = { actions.unprotect(pkg, label) },
                label = { Text(label) },
                leadingIcon = { AppSymbol(R.drawable.ic_lock, size = 18.dp) },
                trailingIcon = { AppSymbol(R.drawable.ic_close, size = 18.dp) },
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
    }
}

@Composable
private fun ToolCard(icon: Int, title: String, body: String, action: String?, onAction: () -> Unit) {
    SoftCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppSymbol(icon, tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) FilledTonalButton(onClick = onAction) { Text(action) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Appearance(state: AppState, actions: SafetyActions) {
    SoftCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppSymbol(R.drawable.ic_palette, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.appearance_title), style = MaterialTheme.typography.titleMedium)
        }
        // Cztery nazwy nie mieszczą się w jednym rzędzie przy większej czcionce, a etykiety zawijają się same.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                ThemeMode.DARK to R.string.theme_dark,
                ThemeMode.AMOLED to R.string.theme_amoled,
                ThemeMode.LIGHT to R.string.theme_light,
                ThemeMode.SYSTEM to R.string.theme_system,
            ).forEach { (mode, label) ->
                FilterChip(
                    selected = mode == state.settings.theme,
                    onClick = { actions.setTheme(mode) },
                    label = { Text(stringResource(label)) },
                )
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(state.settings.dynamicColor, role = Role.Switch, onValueChange = actions::setDynamicColor),
            ) {
                Text(stringResource(R.string.dynamic_color), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = state.settings.dynamicColor, onCheckedChange = null)
            }
        }
        // Starsze wersje Androida nie mają języka per aplikacja; tam obowiązuje język telefonu.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val context = LocalContext.current
            Text(stringResource(R.string.language_title), style = MaterialTheme.typography.titleSmall)
            Choice(
                options = listOf(
                    Lang.PL to stringResource(R.string.language_pl),
                    Lang.EN to stringResource(R.string.language_en),
                ),
                selected = LekkosTheme.texts.lang,
                onSelect = { lang ->
                    context.getSystemService(LocaleManager::class.java).applicationLocales =
                        LocaleList.forLanguageTags(if (lang == Lang.PL) "pl" else "en")
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label, maxLines = 1) }
        }
    }
}

/** Podgląd raportu lub próbki: właściciel widzi cały tekst, zanim komukolwiek go wyśle. */
@Composable
fun TextReportScreen(
    title: String,
    body: String,
    text: String?,
    onBack: () -> Unit,
    onExport: (String) -> Unit,
    failure: String? = null,
) {
    DetailScreen(title, onBack) { padding ->
        ScreenList(
            padding = padding,
            bottomAction = text?.let {
                { PrimaryButton(stringResource(R.string.export), R.drawable.ic_share, { onExport(it) }, Modifier.fillMaxWidth()) }
            },
        ) {
            item { Text(body, style = MaterialTheme.typography.bodyMedium) }
            if (failure != null) {
                item { Text(failure, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error) }
            } else if (text == null) {
                item { ShimmerList(rows = 4) }
            } else {
                item {
                    SelectionContainer {
                        Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}
