package io.github.jack4b.lekkos.core.snapshot

import io.github.jack4b.lekkos.core.model.DeviceInfo
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.StandbyBucket
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class SnapshotKind {
    /** „Punkt Zero”: stan sprzed pierwszej zmiany. Nigdy nie jest usuwany automatycznie. */
    BASELINE,
    SESSION,
    MANUAL,
    IMPORTED,
}

@Serializable
data class PackageSnapshot(
    val name: PackageName,
    val state: PackageState,
    val system: Boolean,
    val bucket: StandbyBucket? = null,
    val backgroundRestricted: Boolean = false,
    val dozeWhitelisted: Boolean = false,
    val dozeSystem: Boolean = false,
)

@Serializable
data class Snapshot(
    val schema: Int = SCHEMA,
    val id: String,
    val createdAt: Long,
    val kind: SnapshotKind,
    val description: String,
    val device: DeviceInfo,
    val packages: List<PackageSnapshot>,
) {
    companion object {
        const val SCHEMA = 1
    }
}

object SnapshotCodec {
    private const val MAX_LENGTH = 16 * 1024 * 1024
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun encode(snapshot: Snapshot): String = json.encodeToString(snapshot)

    /**
     * Nazwy pakietów waliduje sam typ [PackageName], więc spreparowany plik nie przemyci komendy.
     * @throws IllegalArgumentException gdy plik nie jest poprawnym snapshotem.
     */
    fun decode(text: String): Snapshot {
        require(text.length <= MAX_LENGTH) { "Plik jest zbyt duży" }
        val snapshot = json.decodeFromString<Snapshot>(text)
        require(snapshot.schema == Snapshot.SCHEMA) { "Nieobsługiwana wersja kopii: ${snapshot.schema}" }
        require(snapshot.packages.isNotEmpty()) { "Kopia nie zawiera pakietów" }
        return snapshot
    }
}

data class SnapshotChange(val name: PackageName, val before: PackageSnapshot, val after: PackageSnapshot?) {
    val stateChanged: Boolean get() = before.state != (after?.state ?: PackageState.NOT_INSTALLED)
    val backgroundChanged: Boolean get() = after != null && before.backgroundRestricted != after.backgroundRestricted
    val dozeChanged: Boolean get() = after != null && before.dozeWhitelisted != after.dozeWhitelisted
}

object SnapshotDiff {
    /**
     * Kubełek App Standby celowo nie liczy się jako różnica: system zmienia go sam wiele razy
     * dziennie, więc każdy diff byłby pełen szumu.
     */
    fun between(before: Snapshot, after: Snapshot): List<SnapshotChange> {
        val current = after.packages.associateBy { it.name }
        return before.packages
            .map { SnapshotChange(it.name, it, current[it.name]) }
            .filter { it.stateChanged || it.backgroundChanged || it.dozeChanged }
            .sortedBy { it.name }
    }
}
