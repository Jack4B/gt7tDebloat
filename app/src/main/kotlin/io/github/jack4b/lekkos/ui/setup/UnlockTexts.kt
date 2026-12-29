package io.github.jack4b.lekkos.ui.setup

import android.os.Build
import androidx.annotation.StringRes
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.platform.OemPlatform
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.core.platform.ShellUnlockHint

/** Jak na danym systemie uruchomić Shizuku i pozwolić powłoce na zmiany. Nowa platforma dodaje tu swoją gałąź. */
class UnlockTexts(
    @param:StringRes val title: Int,
    @param:StringRes val steps: Int,
    @param:StringRes val blocked: Int,
    @param:StringRes val developer: Int = R.string.setup_step_developer_body,
    @param:StringRes val start: Int = R.string.setup_step_start_body,
)

/** Przed pierwszym skanem system nie jest jeszcze rozpoznany, więc instrukcję dobiera nazwa producenta. */
fun unlockTexts(platform: OemPlatform?): UnlockTexts {
    val shown = platform ?: PlatformRegistry.byManufacturer(Build.MANUFACTURER) ?: PlatformRegistry.all.first()
    return when (shown.unlockHint) {
        ShellUnlockHint.OPLUS_PERMISSION_MONITORING ->
            UnlockTexts(R.string.setup_step_monitoring, R.string.setup_step_monitoring_body, R.string.blocked_body)
        ShellUnlockHint.XIAOMI_SECURITY_SETTINGS -> UnlockTexts(
            title = R.string.setup_step_xiaomi,
            steps = R.string.setup_step_xiaomi_body,
            blocked = R.string.blocked_body_xiaomi,
            developer = R.string.setup_step_developer_xiaomi,
            start = R.string.setup_step_start_xiaomi,
        )
        null -> UnlockTexts(R.string.setup_step_writes, R.string.setup_step_writes_body, R.string.blocked_body_generic)
    }
}
