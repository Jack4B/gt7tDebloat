package io.github.jack4b.lekkos.ui.safety

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jack4b.lekkos.Failure
import io.github.jack4b.lekkos.core.engine.SampleCollector
import io.github.jack4b.lekkos.core.engine.ScanException
import io.github.jack4b.lekkos.core.shell.ShellUnavailableException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SampleState(val text: String? = null, val failure: Failure? = null)

/** Próbka danych z telefonu, którego system dopiero dodajemy. */
class SampleViewModel(private val samples: SampleCollector) : ViewModel() {
    private val mutableState = MutableStateFlow(SampleState())

    /** Oba pola puste oznaczają, że zbieranie trwa. */
    val state: StateFlow<SampleState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.Default) {
            mutableState.value = try {
                SampleState(text = samples.collect())
            } catch (_: ShellUnavailableException) {
                SampleState(failure = Failure.SHIZUKU)
            } catch (_: ScanException) {
                SampleState(failure = Failure.SCAN)
            }
        }
    }
}
