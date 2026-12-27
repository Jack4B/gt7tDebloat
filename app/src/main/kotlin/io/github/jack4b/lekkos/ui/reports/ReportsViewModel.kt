package io.github.jack4b.lekkos.ui.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jack4b.lekkos.AuditController
import io.github.jack4b.lekkos.core.analysis.AuditComparator
import io.github.jack4b.lekkos.core.analysis.AuditComparison
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.data.HistoryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ReportsState(
    val hasReport: Boolean = false,
    val comparison: AuditComparison? = null,
    val sessions: List<SessionRecord> = emptyList(),
)

class ReportsViewModel(audits: AuditController, history: HistoryRepository) : ViewModel() {
    val state: StateFlow<ReportsState> = combine(audits.latest, history.sessions) { latest, sessions ->
        // „Przed” to zawsze pierwszy skan w historii, więc raport pokazuje sumę wszystkich zmian.
        val first = latest?.let { history.firstAudit() }
        ReportsState(
            hasReport = latest != null,
            comparison = if (latest == null || first == null || first.id == latest.id) null else AuditComparator.compare(first, latest),
            sessions = sessions,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReportsState())
}
