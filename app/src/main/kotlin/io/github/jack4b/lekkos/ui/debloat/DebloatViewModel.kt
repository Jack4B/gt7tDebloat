package io.github.jack4b.lekkos.ui.debloat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jack4b.lekkos.AuditController
import io.github.jack4b.lekkos.core.analysis.PackageAudit
import io.github.jack4b.lekkos.core.analysis.PackageFilter
import io.github.jack4b.lekkos.core.model.PackageName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class DebloatState(
    val hasReport: Boolean = false,
    val query: String = "",
    val filter: PackageFilter = PackageFilter.RECOMMENDED,
    val filters: List<PackageFilter> = PackageFilter.entries,
    val items: List<PackageAudit> = emptyList(),
    val counts: Map<PackageFilter, Int> = emptyMap(),
    val selected: Set<PackageName> = emptySet(),
) {
    val selecting: Boolean get() = selected.isNotEmpty()
}

class DebloatViewModel(private val audits: AuditController) : ViewModel() {
    private data class Input(val query: String = "", val filter: PackageFilter = PackageFilter.RECOMMENDED)

    private val input = MutableStateFlow(Input())
    private val selected = MutableStateFlow(emptySet<PackageName>())

    val state: StateFlow<DebloatState> = combine(audits.latest, input, selected) { report, input, selected ->
        val packages = report?.packages.orEmpty()
        val filters = PackageFilter.available(rated = report?.rated != false)
        val filter = input.filter.takeIf { it in filters } ?: PackageFilter.BACKGROUND
        DebloatState(
            hasReport = report != null,
            query = input.query,
            filter = filter,
            filters = filters,
            items = PackageFilter.select(packages, filter, input.query),
            counts = filters.associateWith { filter -> packages.count(filter::matches) },
            selected = selected,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DebloatState())

    fun search(query: String) = input.update { it.copy(query = query) }

    /** Zaznaczenie z innego filtra byłoby niewidoczne, a trafiłoby do planu. */
    fun setFilter(filter: PackageFilter) {
        input.value = Input(filter = filter)
        clearSelection()
    }

    fun toggle(pkg: PackageName) = selected.update { if (pkg in it) it - pkg else it + pkg }

    fun selectVisible() {
        selected.value = state.value.items.filter { it.protection == null }.mapTo(LinkedHashSet()) { it.name }
    }

    fun clearSelection() {
        selected.value = emptySet()
    }

    fun selectedItems(): List<PackageAudit> {
        val names = selected.value
        return audits.latest.value?.packages.orEmpty().filter { it.name in names }
    }
}
