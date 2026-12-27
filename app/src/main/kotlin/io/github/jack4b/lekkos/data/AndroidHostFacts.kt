package io.github.jack4b.lekkos.data

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings.Global
import android.provider.Settings.Secure
import android.provider.Telephony
import android.telecom.TelecomManager
import android.webkit.WebView
import io.github.jack4b.lekkos.core.engine.HostFacts
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.shizuku.ShizukuGateway
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class AndroidHostFacts(
    private val context: Context,
    private val settings: SettingsStore,
) : HostFacts {
    private val labels = ConcurrentHashMap<PackageName, String>()

    override val selfPackages: Set<PackageName> =
        setOf(PackageName(context.packageName), PackageName(ShizukuGateway.MANAGER_PACKAGE))

    override suspend fun label(pkg: PackageName): String? = labels[pkg] ?: withContext(Dispatchers.IO) {
        try {
            context.packageManager.run { applicationInfo(pkg.value).loadLabel(this).toString() }
                .trim()
                // Pakiety bez etykiety zwracają własną nazwę; wtedy lepsza jest nazwa z naszej bazy.
                .takeUnless { it.isEmpty() || it == pkg.value || it.startsWith("${pkg.value}.") }
                ?.also { labels[pkg] = it }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    override suspend fun activeRoles(): Set<PackageName> = withContext(Dispatchers.IO) {
        val home = context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY,
        )?.activityInfo?.packageName
        val keyboard = Secure.getString(context.contentResolver, Secure.DEFAULT_INPUT_METHOD)
            ?.let(ComponentName::unflattenFromString)?.packageName
        val accessibility = Secure.getString(context.contentResolver, Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').mapNotNull { ComponentName.unflattenFromString(it)?.packageName }
        val admins = context.getSystemService(DevicePolicyManager::class.java)?.activeAdmins.orEmpty()
            .map { it.packageName }

        val single = listOf(
            home,
            keyboard,
            context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage,
            Telephony.Sms.getDefaultSmsPackage(context),
            WebView.getCurrentWebViewPackage()?.packageName,
        )
        (single.filterNotNull() + accessibility + admins).mapNotNullTo(HashSet(), PackageName::parse)
    }

    override suspend fun userProtected(): Set<PackageName> = settings.settings.first().protectedPackages

    override fun uptimeMs(): Long = SystemClock.elapsedRealtime()

    override fun bootCount(): Int = Global.getInt(context.contentResolver, Global.BOOT_COUNT, 0)

    override fun now(): Long = System.currentTimeMillis()
}

/** Znajduje też aplikacje odinstalowane dla użytkownika 0, których APK nadal leży w systemie. */
fun PackageManager.applicationInfo(name: String): ApplicationInfo =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getApplicationInfo(name, PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong()))
    } else {
        getApplicationInfo(name, PackageManager.MATCH_UNINSTALLED_PACKAGES)
    }
