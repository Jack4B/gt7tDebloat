package io.github.jack4b.lekkos.ui.setup

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.shizuku.ShizukuGateway
import io.github.jack4b.lekkos.shizuku.ShizukuState
import io.github.jack4b.lekkos.ui.components.AppSymbol
import io.github.jack4b.lekkos.ui.components.DetailScreen
import io.github.jack4b.lekkos.ui.components.IconTextButton
import io.github.jack4b.lekkos.ui.components.ScreenList
import io.github.jack4b.lekkos.ui.components.SoftCard

/** Kroki konfiguracji. Zrobione odhaczają się same, więc widać, na którym etapie stoi telefon. */
@Composable
fun SetupScreen(
    shizuku: ShizukuState,
    writeAccess: Boolean?,
    unlock: UnlockTexts,
    onRequestPermission: () -> Unit,
    onCheckAgain: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val installed = shizuku != ShizukuState.NotInstalled
    val running = shizuku is ShizukuState.Ready || shizuku is ShizukuState.NoPermission
    val allowed = shizuku is ShizukuState.Ready
    val denied = (shizuku as? ShizukuState.NoPermission)?.permanentlyDenied == true

    DetailScreen(stringResource(R.string.setup_title), onBack) { padding ->
        ScreenList(padding) {
            if (allowed && writeAccess == true) {
                item {
                    SoftCard(color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(stringResource(R.string.setup_all_done), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.setup_all_done_body), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item { Step(1, installed, R.string.setup_step_install, R.string.setup_step_install_body) }
            item {
                Step(2, running, R.string.setup_step_developer, R.string.setup_step_developer_body) {
                    FilledTonalButton(onClick = { context.openDeveloperOptions() }) {
                        Text(stringResource(R.string.setup_open_developer))
                    }
                }
            }
            item {
                Step(3, running, R.string.setup_step_start, R.string.setup_step_start_body) {
                    if (installed) {
                        FilledTonalButton(onClick = { context.openShizuku() }) { Text(stringResource(R.string.setup_open_shizuku)) }
                    }
                }
            }
            item {
                Step(
                    4,
                    allowed,
                    R.string.setup_step_permission,
                    if (denied) R.string.setup_step_permission_denied else R.string.setup_step_permission_body,
                ) {
                    if (denied) {
                        FilledTonalButton(onClick = { context.openShizuku() }) { Text(stringResource(R.string.setup_open_shizuku)) }
                    } else if (running) {
                        FilledTonalButton(onClick = onRequestPermission) { Text(stringResource(R.string.setup_request)) }
                    }
                }
            }
            item {
                Step(5, writeAccess == true, unlock.title, unlock.steps) {
                    FilledTonalButton(onClick = { context.openDeveloperOptions() }) {
                        Text(stringResource(R.string.setup_open_developer))
                    }
                }
            }
            item { IconTextButton(stringResource(R.string.setup_check_again), R.drawable.ic_refresh, onCheckAgain) }
        }
    }
}

@Composable
private fun Step(number: Int, done: Boolean, title: Int, body: Int, action: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    SoftCard {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(
                shape = CircleShape,
                color = if (done) colors.primary else colors.surfaceContainerHighest,
                contentColor = if (done) colors.onPrimary else colors.onSurfaceVariant,
            ) {
                Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                    if (done) AppSymbol(R.drawable.ic_check, size = 20.dp) else Text("$number", style = MaterialTheme.typography.titleSmall)
                }
            }
            Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                if (!done) {
                    Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    action()
                }
            }
        }
    }
}

private fun Context.openShizuku() {
    packageManager.getLaunchIntentForPackage(ShizukuGateway.MANAGER_PACKAGE)?.let(::startActivity)
}

/** Dopóki opcje programisty są wyłączone, ich ekran nie istnieje; wtedy pomaga ekran „O telefonie”. */
private fun Context.openDeveloperOptions() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
    }
}
