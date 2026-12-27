package io.github.jack4b.lekkos.ui.safety

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jack4b.lekkos.diagnostics.DiagnosticsReporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BugReportViewModel(private val diagnostics: DiagnosticsReporter) : ViewModel() {
    private val mutableText = MutableStateFlow<String?>(null)

    /** Dokładnie ten tekst, który trafi do pliku; `null` w trakcie przygotowania. */
    val text: StateFlow<String?> = mutableText.asStateFlow()

    init {
        viewModelScope.launch {
            mutableText.value = diagnostics.build()
            diagnostics.markCrashSeen()
        }
    }
}
