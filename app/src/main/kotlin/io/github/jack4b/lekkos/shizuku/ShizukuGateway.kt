package io.github.jack4b.lekkos.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import io.github.jack4b.lekkos.BuildConfig
import io.github.jack4b.lekkos.core.shell.ShellCommand
import io.github.jack4b.lekkos.core.shell.ShellResult
import io.github.jack4b.lekkos.core.shell.ShellRunner
import io.github.jack4b.lekkos.core.shell.ShellUnavailableException
import io.github.jack4b.lekkos.diagnostics.DiagnosticsLog
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

sealed interface ShizukuState {
    data object NotInstalled : ShizukuState
    data object NotRunning : ShizukuState

    /** [permanentlyDenied]: użytkownik zaznaczył „nie pytaj”, zgodę da się nadać tylko w Shizuku. */
    data class NoPermission(val permanentlyDenied: Boolean) : ShizukuState
    data class Ready(val uid: Int) : ShizukuState
}

/** Jedyny punkt styku z Shizuku: stan usługi, zgoda i wykonywanie komend. */
class ShizukuGateway(
    private val context: Context,
    private val log: DiagnosticsLog,
) : ShellRunner {

    private val mutableState = MutableStateFlow<ShizukuState>(ShizukuState.NotRunning)
    val state: StateFlow<ShizukuState> = mutableState.asStateFlow()

    private val binding = Mutex()

    @Volatile
    private var remote: IRemoteShell? = null
    private var pending: CompletableDeferred<IRemoteShell>? = null

    private val serviceArgs = Shizuku.UserServiceArgs(ComponentName(context, RemoteShellService::class.java))
        .daemon(false)
        .processNameSuffix("shell")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val shell = service?.takeIf { it.pingBinder() }?.let(IRemoteShell.Stub::asInterface) ?: return
            remote = shell
            pending?.complete(shell)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remote = null
        }
    }

    fun start() {
        Shizuku.addBinderReceivedListenerSticky { refresh() }
        Shizuku.addBinderDeadListener {
            remote = null
            log.add("shizuku", "Usługa Shizuku przestała działać")
            refresh()
        }
        Shizuku.addRequestPermissionResultListener { _, _ -> refresh() }
        refresh()
    }

    /** Tani odczyt; wywoływany też przy każdym powrocie do aplikacji. */
    fun refresh() {
        mutableState.value = readState()
    }

    private fun readState(): ShizukuState = try {
        when {
            !Shizuku.pingBinder() -> if (isInstalled()) ShizukuState.NotRunning else ShizukuState.NotInstalled
            Shizuku.isPreV11() -> ShizukuState.NotRunning
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuState.Ready(Shizuku.getUid())
            else -> ShizukuState.NoPermission(Shizuku.shouldShowRequestPermissionRationale())
        }
    } catch (e: IllegalStateException) { // binder zniknął między sprawdzeniami
        log.add("shizuku", "Odczyt stanu: ${e.message}")
        ShizukuState.NotRunning
    }

    private fun isInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(MANAGER_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun requestPermission() {
        if (state.value is ShizukuState.NoPermission) Shizuku.requestPermission(REQUEST_CODE)
    }

    private suspend fun service(): IRemoteShell = binding.withLock {
        remote?.takeIf { it.asBinder().pingBinder() }?.let { return it }
        if (readState() !is ShizukuState.Ready) {
            refresh()
            throw ShellUnavailableException("Shizuku nie jest gotowe")
        }
        val waiting = CompletableDeferred<IRemoteShell>()
        pending = waiting
        try {
            withContext(Dispatchers.Main) { Shizuku.bindUserService(serviceArgs, connection) }
            withTimeoutOrNull(BIND_TIMEOUT) { waiting.await() }
                ?: throw ShellUnavailableException("Shizuku nie uruchomiło usługi na czas")
        } catch (e: IllegalStateException) {
            throw ShellUnavailableException("Shizuku odrzuciło połączenie", e)
        } finally {
            pending = null
        }
    }

    override suspend fun run(command: ShellCommand): ShellResult = withContext(Dispatchers.IO) {
        val shell = service()
        val result = try {
            execute(shell, command)
        } catch (e: RemoteException) {
            throw lost(command, e)
        } catch (e: IOException) {
            throw lost(command, e)
        }
        if (!result.ok) log.add("shell", "${command.display} → ${result.exitCode}: ${result.combined.take(300)}")
        result
    }

    private fun lost(command: ShellCommand, cause: Exception): ShellUnavailableException {
        remote = null
        refresh()
        log.add("shell", "${command.display} → utracono połączenie: ${cause.message}")
        return ShellUnavailableException("Utracono połączenie z Shizuku", cause)
    }

    private suspend fun execute(shell: IRemoteShell, command: ShellCommand): ShellResult = coroutineScope {
        val (outRead, outWrite) = ParcelFileDescriptor.createPipe()
        val (errRead, errWrite) = ParcelFileDescriptor.createPipe()
        val stdout = async(Dispatchers.IO) { drain(outRead, MAX_STDOUT) }
        val stderr = async(Dispatchers.IO) { drain(errRead, MAX_STDERR) }
        val exit = try {
            shell.run(command.argv.toTypedArray(), outWrite, errWrite, command.timeoutMs)
        } finally {
            // Czytelnicy dostaną koniec pliku dopiero po zamknięciu także naszej kopii deskryptorów.
            outWrite.close()
            errWrite.close()
        }
        val out = stdout.await()
        ShellResult(
            exitCode = exit,
            stdout = out.text,
            stderr = stderr.await().text,
            timedOut = exit == RemoteShellService.EXIT_TIMEOUT,
            truncated = out.truncated,
        )
    }

    private class Drained(val text: String, val truncated: Boolean)

    /** Po przekroczeniu limitu dalej czyta i porzuca dane, żeby nie zablokować procesu po drugiej stronie. */
    private fun drain(source: ParcelFileDescriptor, limit: Int): Drained {
        val text = StringBuilder()
        var truncated = false
        ParcelFileDescriptor.AutoCloseInputStream(source).reader().use { reader ->
            val buffer = CharArray(BUFFER)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                val room = limit - text.length
                if (count > room) truncated = true
                if (room > 0) text.append(buffer, 0, minOf(count, room))
            }
        }
        return Drained(text.toString(), truncated)
    }

    companion object {
        const val MANAGER_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 1700
        private const val BUFFER = 32 * 1024
        private const val MAX_STDOUT = 24 * 1024 * 1024
        private const val MAX_STDERR = 256 * 1024
        private val BIND_TIMEOUT = 15.seconds
    }
}

private operator fun Array<ParcelFileDescriptor>.component1() = this[0]
private operator fun Array<ParcelFileDescriptor>.component2() = this[1]
