package io.github.jack4b.lekkos.ui.setup

import androidx.annotation.StringRes
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.platform.OemPlatform
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.core.platform.ShellUnlockHint

/** Jak na danym systemie pozwolić powłoce na zmiany. Nowa platforma dodaje tu swoją gałąź. */
class UnlockTexts(@param:StringRes val title: Int, @param:StringRes val steps: Int, @param:StringRes val blocked: Int)

/** Przed pierwszym skanem system nie jest jeszcze rozpoznany; wtedy pokazujemy pierwszy z rejestru. */
fun unlockTexts(platform: OemPlatform?): UnlockTexts = when ((platform ?: PlatformRegistry.all.first()).unlockHint) {
    ShellUnlockHint.OPLUS_PERMISSION_MONITORING ->
        UnlockTexts(R.string.setup_step_monitoring, R.string.setup_step_monitoring_body, R.string.blocked_body)
    null -> UnlockTexts(R.string.setup_step_writes, R.string.setup_step_writes_body, R.string.blocked_body_generic)
}
