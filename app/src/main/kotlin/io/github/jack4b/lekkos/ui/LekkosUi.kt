package io.github.jack4b.lekkos.ui

import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass
import io.github.jack4b.lekkos.AppGraph
import io.github.jack4b.lekkos.Message
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.ScanState
import io.github.jack4b.lekkos.SessionState
import io.github.jack4b.lekkos.core.analysis.PackageAudit
import io.github.jack4b.lekkos.core.analysis.PackageFilter
import io.github.jack4b.lekkos.core.engine.SessionProgress
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.report.Lang
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.data.SnapshotHeader
import io.github.jack4b.lekkos.data.ThemeMode
import io.github.jack4b.lekkos.ui.audit.AuditScreen
import io.github.jack4b.lekkos.ui.audit.failureText
import io.github.jack4b.lekkos.ui.audit.profileName
import io.github.jack4b.lekkos.ui.debloat.DebloatScreen
import io.github.jack4b.lekkos.ui.debloat.DebloatViewModel
import io.github.jack4b.lekkos.ui.debloat.PackageSheet
import io.github.jack4b.lekkos.ui.export.ExportRequest
import io.github.jack4b.lekkos.ui.export.ExportSheet
import io.github.jack4b.lekkos.ui.export.ExportViewModel
import io.github.jack4b.lekkos.ui.plan.PlanSheet
import io.github.jack4b.lekkos.ui.plan.PlanState
import io.github.jack4b.lekkos.ui.plan.PlanViewModel
import io.github.jack4b.lekkos.ui.plan.canRunDirectly
import io.github.jack4b.lekkos.ui.reports.ReportsScreen
import io.github.jack4b.lekkos.ui.reports.ReportsViewModel
import io.github.jack4b.lekkos.ui.reports.SessionScreen
import io.github.jack4b.lekkos.ui.safety.BugReportViewModel
import io.github.jack4b.lekkos.ui.safety.SampleViewModel
import io.github.jack4b.lekkos.ui.safety.TextReportScreen
import io.github.jack4b.lekkos.ui.safety.SafetyActions
import io.github.jack4b.lekkos.ui.safety.SafetyScreen
import io.github.jack4b.lekkos.ui.safety.SafetyViewModel
import io.github.jack4b.lekkos.ui.setup.SetupScreen
import io.github.jack4b.lekkos.ui.setup.unlockTexts
import io.github.jack4b.lekkos.ui.theme.LekkosTheme
import kotlinx.serialization.Serializable

@Serializable
data object AuditKey : NavKey

@Serializable
data object DebloatKey : NavKey

@Serializable
data object ReportsKey : NavKey

@Serializable
data object SafetyKey : NavKey

@Serializable
data object SetupKey : NavKey

@Serializable
data object BugReportKey : NavKey

@Serializable
data object SampleKey : NavKey

@Serializable
data class SessionKey(val id: String) : NavKey

enum class Tab(val key: NavKey, @param:StringRes val label: Int, @param:DrawableRes val icon: Int, @param:DrawableRes val selected: Int) {
    AUDIT(AuditKey, R.string.tab_audit, R.drawable.ic_monitor_heart, R.drawable.ic_monitor_heart_filled),
    DEBLOAT(DebloatKey, R.string.tab_debloat, R.drawable.ic_apps, R.drawable.ic_apps_filled),
    REPORTS(ReportsKey, R.string.tab_reports, R.drawable.ic_bar_chart, R.drawable.ic_bar_chart_filled),
    SAFETY(SafetyKey, R.string.tab_safety, R.drawable.ic_shield, R.drawable.ic_shield_filled),
}

/** Audyt zawsze leży na dnie stosu, więc „wstecz” z innej zakładki wraca na start. */
private fun NavBackStack<NavKey>.openTab(tab: Tab) {
    while (size > 1) removeAt(lastIndex)
    if (tab != Tab.AUDIT) add(tab.key)
}

private fun NavBackStack<NavKey>.open(key: NavKey) {
    if (lastOrNull() != key) add(key)
}

private fun NavBackStack<NavKey>.back() {
    if (size > 1) removeAt(lastIndex)
}

@Composable
fun LekkosUi(graph: AppGraph, model: AppViewModel, state: AppState) {
    val context = LocalContext.current
    val lang = LekkosTheme.texts.lang
    val stack = rememberNavBackStack(AuditKey)
    val snackbar = remember { SnackbarHostState() }

    val plan: PlanViewModel = viewModel { PlanViewModel(graph) }
    val export: ExportViewModel = viewModel { ExportViewModel(graph) }
    val debloat: DebloatViewModel = viewModel { DebloatViewModel(graph.audits) }
    val planState by plan.state.collectAsStateWithLifecycle()
    var opened by rememberSaveable { mutableStateOf<String?>(null) }

    Messages(graph, snackbar, onUndo = plan::undo, onSetup = { stack.open(SetupKey) }, onBugReport = { stack.open(BugReportKey) })

    AppScaffold(
        current = stack.lastOrNull(),
        onTab = stack::openTab,
        snackbar = snackbar,
        status = { if (planState == PlanState.Hidden) RunningStatus(state.session) },
    ) { padding ->
        NavDisplay(
            backStack = stack,
            onBack = stack::back,
            entryProvider = entryProvider {
                entry<AuditKey> {
                    val resources = LocalResources.current
                    AuditScreen(
                        state = state,
                        padding = padding,
                        onScan = model::scan,
                        onSetup = { stack.open(SetupKey) },
                        onSample = { stack.open(SampleKey) },
                        onBackups = { stack.openTab(Tab.SAFETY) },
                        onProfile = { profile, items -> plan.previewProfile(items, resources.getString(profileName(profile))) },
                        onPackage = { opened = it.name.value },
                        onShowAll = {
                            debloat.setFilter(PackageFilter.RECOMMENDED)
                            stack.openTab(Tab.DEBLOAT)
                        },
                    )
                }
                entry<DebloatKey> {
                    val resources = LocalResources.current
                    val list by debloat.state.collectAsStateWithLifecycle()
                    DebloatScreen(
                        state = list,
                        canChange = state.canModify,
                        scanning = state.scan is ScanState.Running,
                        padding = padding,
                        onSearch = debloat::search,
                        onFilter = debloat::setFilter,
                        onToggle = debloat::toggle,
                        onSelectVisible = debloat::selectVisible,
                        onClearSelection = debloat::clearSelection,
                        onPreview = {
                            val items = debloat.selectedItems()
                            val description = resources.getQuantityString(R.plurals.batch_description, items.size, items.size)
                            if (list.filter == PackageFilter.INACTIVE) {
                                plan.previewReactivate(items, description)
                            } else {
                                plan.previewChange(items, description)
                            }
                        },
                        onPackage = { opened = it.name.value },
                        onScan = model::scan,
                    )
                }
                entry<ReportsKey> {
                    val reports: ReportsViewModel = viewModel { ReportsViewModel(graph.audits, graph.history) }
                    val shown by reports.state.collectAsStateWithLifecycle()
                    ReportsScreen(
                        state = shown,
                        padding = padding,
                        onExport = { export.open(ExportRequest.Report()) },
                        onSession = { stack.open(SessionKey(it.id)) },
                    )
                }
                entry<SafetyKey> {
                    val safety: SafetyViewModel = viewModel { SafetyViewModel(graph) }
                    val busy by safety.busy.collectAsStateWithLifecycle()
                    val art = stringResource(R.string.art_title)
                    SafetyScreen(state, busy, padding, remember(safety, art) { safetyActions(model, safety, plan, export, stack, art) })
                }
                entry<SetupKey> {
                    SetupScreen(
                        shizuku = state.shizuku,
                        writeAccess = state.writeAccess,
                        unlock = unlockTexts(state.platform),
                        onRequestPermission = model::requestPermission,
                        onCheckAgain = model::onResume,
                        onBack = stack::back,
                    )
                }
                entry<SessionKey> { key ->
                    val reports: ReportsViewModel = viewModel { ReportsViewModel(graph.audits, graph.history) }
                    val shown by reports.state.collectAsStateWithLifecycle()
                    val undoText = stringResource(R.string.undo)
                    SessionScreen(
                        session = shown.sessions.firstOrNull { it.id == key.id },
                        onBack = stack::back,
                        onUndo = { plan.undo(it, undoText) },
                        onExport = { export.open(ExportRequest.Report(it)) },
                    )
                }
                entry<BugReportKey> {
                    val bug: BugReportViewModel = viewModel { BugReportViewModel(graph.diagnostics) }
                    val text by bug.text.collectAsStateWithLifecycle()
                    TextReportScreen(
                        title = stringResource(R.string.bug_title),
                        body = stringResource(R.string.bug_body),
                        text = text,
                        onBack = stack::back,
                        onExport = { export.open(ExportRequest.Bug(it)) },
                    )
                }
                entry<SampleKey> {
                    val sample: SampleViewModel = viewModel { SampleViewModel(graph.samples) }
                    val shown by sample.state.collectAsStateWithLifecycle()
                    TextReportScreen(
                        title = stringResource(R.string.sample_title),
                        body = stringResource(R.string.sample_body),
                        text = shown.text,
                        onBack = stack::back,
                        onExport = { export.open(ExportRequest.Sample(it)) },
                        failure = shown.failure?.let { stringResource(failureText(it)) },
                    )
                }
            },
        )
    }

    state.report?.packages?.firstOrNull { it.name.value == opened }?.let { item ->
        PackageSheet(
            item = item,
            entry = state.catalog?.get(item.name),
            canChange = state.canModify,
            canUninstall = state.canUninstall,
            loadDetails = model::details,
            onAction = { action ->
                opened = null
                plan.start(item, action)
            },
            onProtect = { model.setProtected(item.name, item.label, it) },
            onCopy = model::copy,
            onDismiss = { opened = null },
        )
    }

    val undoText = stringResource(R.string.undo)
    val restrictText = stringResource(R.string.plan_restrict_blocked)
    PlanSheet(
        state = planState,
        unlock = unlockTexts(state.platform),
        canUninstall = state.canUninstall,
        describe = { pkg -> state.catalog?.get(pkg)?.let { if (lang == Lang.PL) it.descriptionPl else it.descriptionEn } },
        onSwitch = plan::switchAction,
        onToggle = plan::toggle,
        onConfirm = {
            debloat.clearSelection()
            plan.confirm()
        },
        onUndo = { plan.undo(it, undoText) },
        onRestrictBlocked = { plan.previewRestrictBlocked(it, restrictText) },
        onSetup = {
            plan.dismiss()
            stack.open(SetupKey)
        },
        onDismiss = plan::dismiss,
    )

    val request by export.request.collectAsStateWithLifecycle()
    ExportSheet(
        request = request,
        onShare = { export.share(it, lang, context::startActivity) },
        onSave = { export.save(it, lang) },
        onCopy = { export.copy(it, lang) },
        onDismiss = export::close,
    )
}

/** Łagodna, odwracalna zmiana rusza od razu; reszta najpierw pokazuje podgląd. */
private fun PlanViewModel.start(item: PackageAudit, action: ActionType) =
    if (item.canRunDirectly(action)) runSingle(item, action) else previewChange(listOf(item), item.label, action)

private fun safetyActions(
    model: AppViewModel,
    safety: SafetyViewModel,
    plan: PlanViewModel,
    export: ExportViewModel,
    stack: NavBackStack<NavKey>,
    artTitle: String,
) = object : SafetyActions {
    override fun createBaseline() = safety.createBaseline()
    override fun createManual() = safety.createManual()
    override fun restore(snapshot: SnapshotHeader, title: String) = plan.previewSnapshot(snapshot.id, title)
    override fun exportSnapshot(snapshot: SnapshotHeader) = export.open(ExportRequest.SnapshotFile(snapshot.id))
    override fun exportRescue(snapshot: SnapshotHeader) = export.open(ExportRequest.Rescue(snapshot.id))
    override fun delete(snapshot: SnapshotHeader) = safety.delete(snapshot.id)
    override fun importSnapshot(uri: Uri) = safety.importSnapshot(uri)
    override fun importCatalog(uri: Uri) = safety.importCatalog(uri)
    override fun unprotect(pkg: PackageName, label: String) = model.setProtected(pkg, label, false)
    override fun optimizeArt() = plan.previewArt(artTitle)
    override fun setTheme(value: ThemeMode) = safety.setTheme(value)
    override fun setDynamicColor(value: Boolean) = safety.setDynamicColor(value)
    override fun bugReport() = stack.open(BugReportKey)
}

@Composable
private fun Messages(
    graph: AppGraph,
    snackbar: SnackbarHostState,
    onUndo: (SessionRecord, String) -> Unit,
    onSetup: () -> Unit,
    onBugReport: () -> Unit,
) {
    val resources by rememberUpdatedState(LocalResources.current)
    val texts by rememberUpdatedState(LekkosTheme.texts)
    LaunchedEffect(graph, snackbar) {
        graph.messages.messages.collect { message ->
            when (message) {
                is Message.Text -> snackbar.showSnackbar(resources.getString(message.text, *message.args))
                is Message.Changed -> {
                    val change = message.record.results.first()
                    val undo = resources.getString(R.string.undo)
                    val result = snackbar.showSnackbar(
                        message = resources.getString(R.string.snack_done, texts.done(change.action), change.label),
                        actionLabel = undo,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) onUndo(message.record, undo)
                }
                Message.NeedsShizuku -> {
                    val result = snackbar.showSnackbar(
                        resources.getString(R.string.snack_need_shizuku), resources.getString(R.string.setup_card_action),
                    )
                    if (result == SnackbarResult.ActionPerformed) onSetup()
                }
                Message.CrashFound -> {
                    val result = snackbar.showSnackbar(
                        resources.getString(R.string.snack_crash), resources.getString(R.string.snack_crash_action),
                    )
                    if (result == SnackbarResult.ActionPerformed) onBugReport()
                }
            }
        }
    }
}

/** Pasek na dole w telefonie, szyna z boku na szerokim ekranie. */
@Composable
fun AppScaffold(
    current: NavKey?,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    status: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    val wide = currentWindowAdaptiveInfoV2().windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val topLevel = Tab.entries.firstOrNull { it.key == current }
    Row(Modifier.fillMaxSize()) {
        if (wide) {
            NavigationRail {
                Tab.entries.forEach { tab ->
                    NavigationRailItem(
                        selected = tab == topLevel,
                        onClick = { onTab(tab) },
                        icon = { TabIcon(tab, tab == topLevel) },
                        label = { Text(stringResource(tab.label)) },
                    )
                }
            }
        }
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    status()
                    if (!wide && topLevel != null) {
                        ShortNavigationBar {
                            Tab.entries.forEach { tab ->
                                ShortNavigationBarItem(
                                    selected = tab == topLevel,
                                    onClick = { onTab(tab) },
                                    icon = { TabIcon(tab, tab == topLevel) },
                                    label = { Text(stringResource(tab.label)) },
                                )
                            }
                        }
                    }
                }
            },
            modifier = Modifier.weight(1f),
        ) { padding -> Box { content(padding) } }
    }
}

@Composable
private fun TabIcon(tab: Tab, selected: Boolean) {
    Icon(painterResource(if (selected) tab.selected else tab.icon), contentDescription = null)
}

/** Pojedyncza zmiana nie otwiera arkusza, więc postęp widać nad paskiem nawigacji. */
@Composable
fun RunningStatus(session: SessionState) {
    val progress = (session as? SessionState.Running)?.progress
    AnimatedVisibility(visible = progress != null) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(
                    when (progress) {
                        is SessionProgress.Running ->
                            "${LekkosTheme.texts.running(progress.operation.action)} ${progress.operation.label}"
                        SessionProgress.Baseline -> stringResource(R.string.plan_baseline)
                        SessionProgress.SessionSnapshot, null -> stringResource(R.string.plan_snapshot)
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
