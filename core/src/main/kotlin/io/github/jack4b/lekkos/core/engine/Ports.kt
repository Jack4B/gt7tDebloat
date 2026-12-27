package io.github.jack4b.lekkos.core.engine

import io.github.jack4b.lekkos.core.catalog.Catalog
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.core.snapshot.Snapshot

/** Trwały magazyn kopii i historii. */
interface HistoryStore {
    suspend fun baseline(): Snapshot?
    suspend fun saveSnapshot(snapshot: Snapshot)
    suspend fun snapshot(id: String): Snapshot?
    suspend fun saveSession(session: SessionRecord)
}

/** Fakty o telefonie dostępne tylko przez API Androida. */
interface HostFacts {
    suspend fun label(pkg: PackageName): String?

    /** Launcher, klawiatura, telefon, SMS, WebView, dostępność, administratorzy urządzenia. */
    suspend fun activeRoles(): Set<PackageName>
    suspend fun userProtected(): Set<PackageName>
    val selfPackages: Set<PackageName>
    fun uptimeMs(): Long
    fun bootCount(): Int
    fun now(): Long
}

fun interface CatalogSource {
    suspend fun catalogFor(platformId: String): Catalog?
}
