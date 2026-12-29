package io.github.jack4b.lekkos.core.report

import io.github.jack4b.lekkos.core.analysis.ComparedMetric
import io.github.jack4b.lekkos.core.analysis.MetricSource
import io.github.jack4b.lekkos.core.model.Category
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.safety.ProtectionReason
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.session.SessionKind
import io.github.jack4b.lekkos.core.shell.OutcomeStatus
import kotlin.math.abs

enum class Lang { PL, EN }

/** Odmiana liczebnikowa. Angielski używa tylko [one] i [many]. */
fun Lang.plural(count: Int, one: String, few: String, many: String): String = when {
    abs(count) == 1 -> one
    this == Lang.EN -> many
    abs(count) % 10 in 2..4 && abs(count) % 100 !in 12..14 -> few
    else -> many
}

/**
 * Teksty raportów i wyjaśnień. Leżą w `:core`, a nie w zasobach Androida, bo raport ma dać się
 * wygenerować i przetestować bez telefonu. `when` bez gałęzi `else` pilnuje kompletności tłumaczeń.
 */
class Texts(val lang: Lang) {
    fun t(pl: String, en: String): String = if (lang == Lang.PL) pl else en

    fun risk(value: Risk?): String = when (value) {
        Risk.SAFE -> t("Bezpieczne", "Safe")
        Risk.RECOMMENDED -> t("Zalecane", "Recommended")
        Risk.ADVANCED -> t("Zaawansowane", "Advanced")
        Risk.EXPERT -> t("Ekspert", "Expert")
        Risk.PROTECTED -> t("Chronione", "Protected")
        null -> t("Nieznane", "Unknown")
    }

    fun category(value: Category): String = when (value) {
        Category.ADS -> t("Reklamy i rekomendacje", "Ads and recommendations")
        Category.TELEMETRY -> t("Telemetria i analityka", "Telemetry and analytics")
        Category.OEM_BLOAT -> t("Dodatki producenta", "Manufacturer extras")
        Category.AI -> t("Usługi AI", "AI services")
        Category.GOOGLE -> t("Dodatki Google", "Google extras")
        Category.PARTNERS -> t("Partnerzy i operatorzy", "Partners and carriers")
        Category.SYSTEM -> t("System", "System")
        Category.UNKNOWN -> t("Nieznane", "Unknown")
    }

    fun state(value: PackageState): String = when (value) {
        PackageState.ENABLED -> t("aktywna", "active")
        PackageState.DISABLED -> t("zamrożona", "frozen")
        PackageState.NOT_INSTALLED -> t("odinstalowana", "uninstalled")
    }

    fun action(value: ActionType): String = when (value) {
        ActionType.FREEZE -> t("Zamroź", "Freeze")
        ActionType.UNFREEZE -> t("Odmroź", "Unfreeze")
        ActionType.UNINSTALL -> t("Odinstaluj", "Uninstall")
        ActionType.REINSTALL -> t("Przywróć", "Reinstall")
        ActionType.RESTRICT_BACKGROUND -> t("Ogranicz w tle", "Restrict background")
        ActionType.ALLOW_BACKGROUND -> t("Zdejmij ograniczenie tła", "Allow background")
        ActionType.DOZE_REMOVE -> t("Usuń z białej listy Doze", "Remove from Doze whitelist")
        ActionType.DOZE_ADD -> t("Dodaj do białej listy Doze", "Add to Doze whitelist")
        ActionType.OPTIMIZE_ART -> t("Optymalizuj ART", "Optimise ART")
    }

    /** „Zamrażam Browser…” w trakcie pojedynczej zmiany. */
    fun running(value: ActionType): String = when (value) {
        ActionType.FREEZE -> t("Zamrażam", "Freezing")
        ActionType.UNFREEZE -> t("Odmrażam", "Unfreezing")
        ActionType.UNINSTALL -> t("Odinstalowuję", "Uninstalling")
        ActionType.REINSTALL -> t("Przywracam", "Reinstalling")
        ActionType.RESTRICT_BACKGROUND -> t("Ograniczam w tle", "Restricting")
        ActionType.ALLOW_BACKGROUND -> t("Zdejmuję ograniczenie", "Allowing background for")
        ActionType.DOZE_REMOVE, ActionType.DOZE_ADD -> t("Zmieniam białą listę Doze", "Updating the Doze whitelist")
        ActionType.OPTIMIZE_ART -> t("Optymalizuję", "Optimising")
    }

    /** „Zamrożono: Browser” po udanej zmianie. */
    fun done(value: ActionType): String = when (value) {
        ActionType.FREEZE -> t("Zamrożono", "Frozen")
        ActionType.UNFREEZE -> t("Odmrożono", "Unfrozen")
        ActionType.UNINSTALL -> t("Odinstalowano", "Uninstalled")
        ActionType.REINSTALL -> t("Przywrócono", "Reinstalled")
        ActionType.RESTRICT_BACKGROUND -> t("Ograniczono w tle", "Background restricted")
        ActionType.ALLOW_BACKGROUND -> t("Zdjęto ograniczenie tła", "Background allowed")
        ActionType.DOZE_REMOVE -> t("Usunięto z białej listy Doze", "Removed from Doze whitelist")
        ActionType.DOZE_ADD -> t("Dodano do białej listy Doze", "Added to Doze whitelist")
        ActionType.OPTIMIZE_ART -> t("Zoptymalizowano", "Optimised")
    }

    fun outcome(value: OutcomeStatus): String = when (value) {
        OutcomeStatus.SUCCESS -> t("Wykonano i sprawdzono", "Done and verified")
        OutcomeStatus.ALREADY -> t("Bez zmian, stan był już taki", "No change needed")
        OutcomeStatus.BLOCKED_BY_FIRMWARE -> t("Zablokowane przez producenta", "Blocked by the manufacturer")
        OutcomeStatus.PERMISSION_DENIED -> t("Brak uprawnień powłoki", "Shell permission denied")
        OutcomeStatus.FAILED -> t("Błąd", "Failed")
        OutcomeStatus.SKIPPED_PROTECTED -> t("Pominięto, pakiet chroniony", "Skipped, protected package")
        OutcomeStatus.NOT_EXECUTED -> t("Nie wykonano", "Not executed")
    }

    fun protection(value: ProtectionReason): String = when (value) {
        ProtectionReason.CRITICAL -> t("Pakiet krytyczny: bez niego telefon może nie wstać", "Critical package: the phone may not boot without it")
        ProtectionReason.OVERLAY -> t("Nakładka wyglądu systemu", "System appearance overlay")
        ProtectionReason.CORE_UID -> t("Nieznany pakiet działający na prawach rdzenia Androida", "Unknown package running with Android core privileges")
        ProtectionReason.ACTIVE_ROLE -> t("Używane teraz jako launcher, klawiatura, telefon, SMS, WebView, dostępność lub administrator", "In use right now as launcher, keyboard, phone, SMS, WebView, accessibility or admin")
        ProtectionReason.SELF -> t("LekkOS lub Shizuku", "LekkOS or Shizuku")
        ProtectionReason.USER_PROTECTED -> t("Na Twojej liście chronionych", "On your protected list")
        ProtectionReason.IRREVERSIBLE -> t("Nie ma kopii w systemie, więc odinstalowania nie dałoby się cofnąć", "No system copy exists, so an uninstall could not be undone")
        ProtectionReason.UNKNOWN_FREEZE_ONLY -> t("Nieznany pakiet systemowy: można go tylko zamrozić", "Unknown system package: it can only be frozen")
        ProtectionReason.UNSUPPORTED_PLATFORM -> t("Ten system nie jest jeszcze obsługiwany, dostępny jest tylko odczyt", "This system is not supported yet, read-only mode")
        ProtectionReason.TRIAL_PLATFORM -> t("Na tym systemie LekkOS zamraża na razie tylko pozycje bezpieczne", "On this system LekkOS only freezes safe items for now")
        ProtectionReason.FIRMWARE_LOCKED -> t("Producent nie pozwala tego zamrozić. Możesz ograniczyć pracę w tle", "The manufacturer blocks freezing this. You can limit its background work")
        ProtectionReason.NOT_FOUND -> t("Nie ma takiego pakietu", "Package not found")
    }

    fun source(value: MetricSource): String = when (value) {
        MetricSource.BATTERY -> t("bateria", "battery")
        MetricSource.WAKELOCKS -> t("blokady uśpienia", "wakelocks")
        MetricSource.DOZE -> "Doze"
        MetricSource.ALARMS -> t("alarmy", "alarms")
        MetricSource.JOBS -> t("zadania cykliczne", "scheduled jobs")
        MetricSource.MEMORY -> t("pamięć RAM", "RAM")
        MetricSource.CPU -> t("procesor", "CPU")
        MetricSource.STANDBY -> "App Standby"
        MetricSource.APPOPS -> "AppOps"
        MetricSource.USAGE -> t("czas używania aplikacji", "app usage time")
    }

    fun metric(value: ComparedMetric): String = when (value) {
        ComparedMetric.HEALTH -> t("Kondycja systemu", "System health")
        ComparedMetric.ACTIVE_BLOAT -> t("Aktywne zbędne pakiety", "Active bloatware")
        ComparedMetric.BLOAT_RAM_KB -> t("RAM zajęty przez zbędne pakiety", "RAM used by bloatware")
        ComparedMetric.WAKEUPS_PER_HOUR -> t("Wybudzenia na godzinę", "Wakeups per hour")
        ComparedMetric.BLOAT_JOBS -> t("Zadania w tle", "Background jobs")
    }

    fun metricValue(metric: ComparedMetric, value: Double): String = when (metric) {
        ComparedMetric.HEALTH -> "${value.toInt()}/100"
        ComparedMetric.ACTIVE_BLOAT, ComparedMetric.BLOAT_JOBS -> value.toInt().toString()
        ComparedMetric.BLOAT_RAM_KB -> megabytes(value.toLong())
        ComparedMetric.WAKEUPS_PER_HOUR -> decimal(value)
    }

    fun session(value: SessionKind): String = when (value) {
        SessionKind.SINGLE -> t("Pojedyncza zmiana", "Single change")
        SessionKind.BATCH -> t("Zmiana zbiorcza", "Batch change")
        SessionKind.RESTORE -> t("Przywracanie", "Restore")
        SessionKind.UNDO -> t("Cofnięcie", "Undo")
        SessionKind.ART -> t("Optymalizacja ART", "ART optimisation")
    }

    fun megabytes(kb: Long): String {
        val mb = kb / 1024.0
        return if (mb >= 1024) "${decimal(mb / 1024)} GB" else "${mb.toInt()} MB"
    }

    /** Jedno miejsce po przecinku, separator zgodny z językiem raportu, a nie z ustawieniami JVM. */
    fun decimal(value: Double): String {
        val tenths = Math.round(value * 10)
        val sign = if (tenths < 0) "-" else ""
        val whole = abs(tenths) / 10
        val rest = abs(tenths) % 10
        return if (rest == 0L) "$sign$whole" else "$sign$whole${t(",", ".")}$rest"
    }
}
