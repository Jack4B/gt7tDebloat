package io.github.jack4b.lekkos.core.safety

import io.github.jack4b.lekkos.core.catalog.CatalogEntry
import io.github.jack4b.lekkos.core.model.InstalledPackage
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.core.platform.SupportLevel
import io.github.jack4b.lekkos.core.session.ActionType
import kotlinx.serialization.Serializable

@Serializable
enum class ProtectionReason {
    /** Producent odrzuca zamrożenie w tej wersji systemu; działa tylko ograniczenie w tle. */
    FIRMWARE_LOCKED,

    /** Twarda lista w kodzie. */
    CRITICAL,

    /** Overlay zasobów (RRO) — jego brak psuje wygląd lub start systemu. */
    OVERLAY,

    /** Nieznany pakiet dzielący UID z rdzeniem Androida. */
    CORE_UID,

    /** Aktualnie używany launcher, klawiatura, telefon, SMS, WebView, dostępność albo administrator. */
    ACTIVE_ROLE,

    /** Ta aplikacja lub Shizuku. */
    SELF,

    /** Lista „Chronione przeze mnie”. */
    USER_PROTECTED,

    /** Aplikacja bez kopii w partycji systemowej: po odinstalowaniu nie dałoby się jej przywrócić. */
    IRREVERSIBLE,

    /** Nieznany pakiet systemowy: wolno go zamrozić na próbę, ale nie odinstalować. */
    UNKNOWN_FREEZE_ONLY,

    /** Nierozpoznany albo niesprawdzony system: tylko odczyt i przywracanie. */
    UNSUPPORTED_PLATFORM,

    /** Świeżo dodany system: na razie wolno zamrażać tylko pozycje bezpieczne. */
    TRIAL_PLATFORM,

    NOT_FOUND,
}

sealed interface GuardDecision {
    data object Allowed : GuardDecision
    data class Denied(val reason: ProtectionReason) : GuardDecision
}

/** Fakty zależne od telefonu, zbierane tuż przed wykonaniem operacji. */
data class GuardContext(
    val support: SupportLevel,
    val selfPackages: Set<PackageName>,
    val activeRoles: Set<PackageName>,
    val userProtected: Set<PackageName>,
)

object BootloopGuard {

    /** Powód pełnej ochrony albo `null`, jeśli pakiet wolno w ogóle ograniczać. */
    fun protection(
        pkg: InstalledPackage,
        entry: CatalogEntry?,
        context: GuardContext,
    ): ProtectionReason? = when {
        PlatformRegistry.isCriticalAnywhere(pkg.name) || entry?.risk == Risk.PROTECTED -> ProtectionReason.CRITICAL
        pkg.name in context.selfPackages -> ProtectionReason.SELF
        pkg.isOverlay -> ProtectionReason.OVERLAY
        pkg.sharesCoreUid && entry == null -> ProtectionReason.CORE_UID
        pkg.name in context.activeRoles -> ProtectionReason.ACTIVE_ROLE
        pkg.name in context.userProtected -> ProtectionReason.USER_PROTECTED
        context.support == SupportLevel.TRIAL && entry?.risk != Risk.SAFE -> ProtectionReason.TRIAL_PLATFORM
        else -> null
    }

    fun evaluate(
        action: ActionType,
        pkg: InstalledPackage?,
        entry: CatalogEntry?,
        context: GuardContext,
    ): GuardDecision {
        // Cofanie zmian nigdy nie jest blokowane, także na nieznanym systemie.
        if (!action.restrictive) return GuardDecision.Allowed
        if (pkg == null) return GuardDecision.Denied(ProtectionReason.NOT_FOUND)
        if (!context.support.canModify) return GuardDecision.Denied(ProtectionReason.UNSUPPORTED_PLATFORM)
        protection(pkg, entry, context)?.let { return GuardDecision.Denied(it) }

        if (action == ActionType.UNINSTALL && !context.support.canUninstall) {
            return GuardDecision.Denied(ProtectionReason.TRIAL_PLATFORM)
        }
        if (action == ActionType.UNINSTALL && pkg.state != PackageState.NOT_INSTALLED) {
            // `install-existing` wymaga APK w partycji systemowej. Dla zwykłej aplikacji
            // `pm uninstall -k --user 0` usuwa APK bezpowrotnie.
            if (!pkg.system) return GuardDecision.Denied(ProtectionReason.IRREVERSIBLE)
            if (entry == null) return GuardDecision.Denied(ProtectionReason.UNKNOWN_FREEZE_ONLY)
        }
        return GuardDecision.Allowed
    }
}
