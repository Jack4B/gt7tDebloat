package io.github.jack4b.lekkos.core.platform

import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.RomRegion

/** Wskazówka pokazywana, gdy producent blokuje powłoce zapis. Tekst żyje w zasobach aplikacji. */
enum class ShellUnlockHint { OPLUS_PERMISSION_MONITORING }

/** Ile wolno na danym systemie. */
enum class SupportLevel {
    /** Rozpoznany, ale bez sprawdzonych czerwonych linii: skan, kopie i przywracanie, żadnego zamrażania. */
    READ_ONLY,

    /** Ma czerwone linie i bazę pakietów, więc wolno sprzątać. */
    FULL,
}

data class RomInfo(
    val name: String,
    val version: String,
    val region: RomRegion,
    /** Oznaczenie kompilacji, jeśli `ro.build.display.id` go nie zawiera. */
    val buildId: String? = null,
)

/**
 * Wszystko, co aplikacja musi wiedzieć o jednej rodzinie systemów. Nowy system = nowa
 * implementacja + baza pakietów w `assets` + wpis w [PlatformRegistry]. Silnik, raporty,
 * kopie i interfejs nie znają żadnego producenta z nazwy.
 *
 * Kontrakt pilnuje `PlatformContractTest`, który przechodzi po wszystkich zarejestrowanych
 * platformach. Szczegóły: `docs/PLATFORMY.md`.
 */
interface OemPlatform {
    /** Stabilny identyfikator zapisywany w snapshotach i bazie. Nie zmieniać po wydaniu. */
    val id: String
    val displayName: String

    val support: SupportLevel

    /** Plik z bazą pakietów w `assets/`; wymagany przy [SupportLevel.FULL]. */
    val catalogAsset: String?

    /** `null`, dopóki nie sprawdzimy na telefonie, co na tym systemie blokuje powłokę. */
    val unlockHint: ShellUnlockHint?

    /** Pakiety, których ruszenie grozi bootloopem, utratą sieci albo blokadą ekranu. */
    val criticalRules: PackageRules

    /** Pakiety interfejsu warte rekompilacji ART po aktualizacji OTA. */
    val artPackages: List<PackageName>

    fun matches(props: Map<String, String>): Boolean

    fun describe(props: Map<String, String>): RomInfo
}

val OemPlatform?.canModify: Boolean get() = this?.support == SupportLevel.FULL
