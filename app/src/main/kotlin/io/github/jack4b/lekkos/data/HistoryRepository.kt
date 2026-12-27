package io.github.jack4b.lekkos.data

import io.github.jack4b.lekkos.core.analysis.AuditReport
import io.github.jack4b.lekkos.core.engine.HistoryStore
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.core.snapshot.Snapshot
import io.github.jack4b.lekkos.core.snapshot.SnapshotCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

class HistoryRepository(private val dao: HistoryDao) : HistoryStore {
    private val json = Json { ignoreUnknownKeys = true }

    val snapshots: Flow<List<SnapshotHeader>> = dao.snapshotHeaders()

    val latestAudit: Flow<AuditReport?> = dao.latestAudit()
        .map { payload -> payload?.let { json.decodeFromString<AuditReport>(it) } }
        .flowOn(Dispatchers.Default)

    val sessions: Flow<List<SessionRecord>> = dao.sessions()
        .map { rows -> rows.map { json.decodeFromString<SessionRecord>(it) } }
        .flowOn(Dispatchers.Default)

    override suspend fun baseline(): Snapshot? = decode(dao.baseline())

    override suspend fun snapshot(id: String): Snapshot? = decode(dao.snapshot(id))

    private suspend fun decode(payload: String?): Snapshot? =
        payload?.let { withContext(Dispatchers.Default) { SnapshotCodec.decode(it) } }

    override suspend fun saveSnapshot(snapshot: Snapshot) {
        val payload = withContext(Dispatchers.Default) { SnapshotCodec.encode(snapshot) }
        dao.insert(
            SnapshotRow(
                id = snapshot.id,
                createdAt = snapshot.createdAt,
                kind = snapshot.kind.name,
                description = snapshot.description,
                activePackages = snapshot.packages.count { it.state == PackageState.ENABLED },
                payload = payload,
            ),
        )
        dao.pruneSessionSnapshots(KEEP_SESSION_SNAPSHOTS)
    }

    suspend fun deleteSnapshot(id: String) = dao.deleteSnapshot(id)

    override suspend fun saveSession(session: SessionRecord) =
        dao.insert(SessionRow(session.id, session.startedAt, json.encodeToString(session)))

    suspend fun saveAudit(report: AuditReport) {
        dao.insert(AuditRow(report.id, report.createdAt, withContext(Dispatchers.Default) { json.encodeToString(report) }))
        dao.pruneAudits(KEEP_AUDITS)
    }

    suspend fun firstAudit(): AuditReport? = dao.firstAudit()?.let { json.decodeFromString(it) }

    private companion object {
        const val KEEP_SESSION_SNAPSHOTS = 30
        const val KEEP_AUDITS = 20
    }
}
