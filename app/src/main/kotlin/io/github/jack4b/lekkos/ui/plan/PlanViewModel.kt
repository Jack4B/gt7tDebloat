package io.github.jack4b.lekkos.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jack4b.lekkos.AppGraph
import io.github.jack4b.lekkos.Failure
import io.github.jack4b.lekkos.Message
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.SessionState
import io.github.jack4b.lekkos.core.analysis.PackageAudit
import io.github.jack4b.lekkos.core.engine.ScanException
import io.github.jack4b.lekkos.core.engine.SessionProgress
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.ChangePlan
import io.github.jack4b.lekkos.core.session.ChangePlanner
import io.github.jack4b.lekkos.core.session.OperationFactory
import io.github.jack4b.lekkos.core.session.SessionKind
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.core.shell.ShellUnavailableException
import io.github.jack4b.lekkos.core.snapshot.RestorePlanner
import io.github.jack4b.lekkos.shizuku.ShizukuState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Arkusz podglądu: jedyne miejsce, z którego ruszają zmiany zbiorcze i przywracanie. */
sealed interface PlanState {
    data object Hidden : PlanState
    data object Building : PlanState

    /**
     * [action] istnieje tylko przy sprzątaniu i daje się przełączyć w podglądzie.
     * [used] to aplikacje, które profil zostawił odznaczone, bo właściciel ich używa.
     */
    data class Preview(
        val kind: SessionKind,
        val description: String,
        val plan: ChangePlan,
        val action: ActionType?,
        val used: Set<PackageName> = emptySet(),
        val excluded: Set<PackageName> = used,
    ) : PlanState {
        val selected: ChangePlan get() = plan.without(excluded)
    }

    data class Running(val progress: SessionProgress) : PlanState
    data class Result(val record: SessionRecord) : PlanState
    data class Failed(val reason: Failure) : PlanState
}

class PlanViewModel(private val graph: AppGraph) : ViewModel() {
    private sealed interface Sheet {
        data object Hidden : Sheet
        data object Building : Sheet
        data class Preview(val state: PlanState.Preview, val items: List<PackageAudit>) : Sheet

        /** Arkusz pokazuje sesję, którą prowadzi [io.github.jack4b.lekkos.SessionController]. */
        data object Session : Sheet
        data class Failed(val reason: Failure) : Sheet
    }

    private val sheet = MutableStateFlow<Sheet>(Sheet.Hidden)
    private var building: Job? = null

    val state: StateFlow<PlanState> = combine(sheet, graph.sessions.state) { sheet, session ->
        when (sheet) {
            Sheet.Hidden -> PlanState.Hidden
            Sheet.Building -> PlanState.Building
            is Sheet.Preview -> sheet.state
            is Sheet.Failed -> PlanState.Failed(sheet.reason)
            Sheet.Session -> when (session) {
                SessionState.Idle -> PlanState.Hidden
                is SessionState.Running -> PlanState.Running(session.progress)
                is SessionState.Finished -> PlanState.Result(session.record)
                is SessionState.Failed -> PlanState.Failed(session.reason)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PlanState.Hidden)

    init {
        viewModelScope.launch { graph.sessions.finished.collect(::onFinished) }
        viewModelScope.launch {
            // Awaria poza arkuszem (pojedyncza zmiana) musi być równie widoczna.
            graph.sessions.state.collect { if (it is SessionState.Failed) sheet.value = Sheet.Session }
        }
    }

    private fun onFinished(record: SessionRecord) {
        if (sheet.value == Sheet.Session) return
        when {
            record.results.any { !it.status.isGood } -> sheet.value = Sheet.Session
            record.kind == SessionKind.UNDO -> graph.messages.send(R.string.snack_undone)
            else -> graph.messages.send(Message.Changed(record))
        }
    }

    fun previewChange(items: List<PackageAudit>, description: String, action: ActionType = ActionType.FREEZE) = build {
        Sheet.Preview(PlanState.Preview(SessionKind.BATCH, description, change(items, action), action), items)
    }

    /** Profil wybiera za użytkownika, więc aplikacje w użyciu zostawia odznaczone. */
    fun previewProfile(items: List<PackageAudit>, description: String) = build {
        val used = items.filter { it.inUse }.mapTo(HashSet()) { it.name }
        Sheet.Preview(
            PlanState.Preview(SessionKind.BATCH, description, change(items, ActionType.FREEZE), ActionType.FREEZE, used),
            items,
        )
    }

    /** Dla pakietów, których producent nie dał zamrozić, zostaje ograniczenie w tle. */
    fun previewRestrictBlocked(record: SessionRecord, description: String) {
        val blocked = record.freezeBlocked()
        previewChange(
            graph.audits.latest.value?.packages.orEmpty().filter { it.name in blocked },
            description,
            ActionType.RESTRICT_BACKGROUND,
        )
    }

    fun toggle(pkg: PackageName) = sheet.update { current ->
        if (current !is Sheet.Preview) return@update current
        val excluded = current.state.excluded
        current.copy(state = current.state.copy(excluded = if (pkg in excluded) excluded - pkg else excluded + pkg))
    }

    fun switchAction(action: ActionType) {
        val items = (sheet.value as? Sheet.Preview ?: return).items
        viewModelScope.launch {
            val plan = change(items, action)
            sheet.update { current ->
                if (current !is Sheet.Preview || current.items != items) return@update current
                current.copy(state = current.state.copy(plan = plan, action = action))
            }
        }
    }

    private suspend fun change(items: List<PackageAudit>, action: ActionType): ChangePlan {
        val device = graph.audits.latest.value?.device
        return ChangePlanner.plan(
            items = items,
            action = action,
            catalog = device?.platformId?.let { graph.catalogs.catalogFor(it) },
            guard = graph.inspector.guardContext(device?.platformId),
            sdk = device?.sdk ?: 0,
        )
    }

    fun previewReactivate(items: List<PackageAudit>, description: String) = build {
        fixed(SessionKind.RESTORE, description, ChangePlanner.reactivate(items))
    }

    fun previewSnapshot(id: String, description: String) = build {
        val target = checkNotNull(graph.history.snapshot(id)) { "Brak kopii $id" }
        val labels = graph.audits.latest.value?.packages.orEmpty().associate { it.name to it.label }
        val operations = RestorePlanner.plan(target, graph.sessions.current(), labels = { labels[it] ?: it.value })
        fixed(SessionKind.RESTORE, description, ChangePlan(operations))
    }

    fun previewArt(description: String) = build {
        val report = graph.audits.latest.value
        val installed = report?.packages.orEmpty().associateBy { it.name }
        val platform = PlatformRegistry.byId(report?.device?.platformId)
        val names = (platform?.artPackages.orEmpty() + graph.host.activeRoles()).distinct().filter { it in installed }
        val operations = names.map { OperationFactory.create(ActionType.OPTIMIZE_ART, it, installed.getValue(it).label) }
        fixed(SessionKind.ART, description, ChangePlan(operations))
    }

    private fun fixed(kind: SessionKind, description: String, plan: ChangePlan) =
        Sheet.Preview(PlanState.Preview(kind, description, plan, action = null), emptyList())

    private fun build(block: suspend () -> Sheet) {
        if (!requireShizuku() || graph.sessions.state.value is SessionState.Running) return
        building?.cancel()
        sheet.value = Sheet.Building
        building = viewModelScope.launch {
            sheet.value = try {
                block()
            } catch (_: ShellUnavailableException) {
                Sheet.Failed(Failure.SHIZUKU)
            } catch (_: ScanException) {
                Sheet.Failed(Failure.SCAN)
            }
        }
    }

    fun confirm() {
        val preview = (sheet.value as? Sheet.Preview)?.state ?: return
        val operations = preview.selected.operations
        if (operations.isEmpty()) return
        sheet.value = Sheet.Session
        graph.sessions.execute(operations, preview.kind, preview.description)
    }

    /** Pojedyncza, łatwo odwracalna zmiana: bez arkusza, za to z „Cofnij” w Snackbarze. */
    fun runSingle(item: PackageAudit, action: ActionType) {
        if (!requireShizuku()) return
        viewModelScope.launch {
            val plan = change(listOf(item), action)
            if (plan.operations.isNotEmpty()) {
                graph.sessions.execute(plan.operations, SessionKind.SINGLE, item.label)
            } else {
                sheet.value = Sheet.Preview(PlanState.Preview(SessionKind.SINGLE, item.label, plan, null), emptyList())
            }
        }
    }

    fun undo(record: SessionRecord, description: String) {
        if (!requireShizuku()) return
        sheet.value = Sheet.Hidden
        graph.sessions.undo(record, description)
    }

    fun dismiss() {
        building?.cancel()
        sheet.value = Sheet.Hidden
        graph.sessions.acknowledge()
    }

    private fun requireShizuku(): Boolean {
        val ready = graph.shizuku.state.value is ShizukuState.Ready
        if (!ready) graph.messages.send(Message.NeedsShizuku)
        return ready
    }
}

/** Zmiany, po których zostaje pełny ślad i które cofa jedno dotknięcie, nie potrzebują podglądu. */
fun PackageAudit.canRunDirectly(action: ActionType): Boolean =
    !action.restrictive || (action != ActionType.UNINSTALL && (risk ?: Risk.PROTECTED) <= Risk.RECOMMENDED)
