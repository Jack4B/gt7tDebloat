package io.github.jack4b.lekkos.data

import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** Treść trzymamy jako JSON, a w kolumnach tylko to, po czym lista sortuje i filtruje. */
@Entity(tableName = "snapshots")
data class SnapshotRow(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val kind: String,
    val description: String,
    val activePackages: Int,
    val payload: String,
)

data class SnapshotHeader(
    val id: String,
    val createdAt: Long,
    val kind: String,
    val description: String,
    val activePackages: Int,
)

@Entity(tableName = "audits")
data class AuditRow(@PrimaryKey val id: String, val createdAt: Long, val payload: String)

@Entity(tableName = "sessions")
data class SessionRow(@PrimaryKey val id: String, val startedAt: Long, val payload: String)

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: SnapshotRow)

    @Query("SELECT id, createdAt, kind, description, activePackages FROM snapshots ORDER BY createdAt DESC")
    fun snapshotHeaders(): Flow<List<SnapshotHeader>>

    @Query("SELECT payload FROM snapshots WHERE id = :id")
    suspend fun snapshot(id: String): String?

    @Query("SELECT payload FROM snapshots WHERE kind = 'BASELINE' ORDER BY createdAt LIMIT 1")
    suspend fun baseline(): String?

    @Query("DELETE FROM snapshots WHERE id = :id AND kind != 'BASELINE'")
    suspend fun deleteSnapshot(id: String)

    @Query(
        "DELETE FROM snapshots WHERE kind = 'SESSION' AND id NOT IN " +
            "(SELECT id FROM snapshots WHERE kind = 'SESSION' ORDER BY createdAt DESC LIMIT :keep)",
    )
    suspend fun pruneSessionSnapshots(keep: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: AuditRow)

    @Query("SELECT payload FROM audits ORDER BY createdAt DESC LIMIT 1")
    fun latestAudit(): Flow<String?>

    @Query("SELECT payload FROM audits ORDER BY createdAt ASC LIMIT 1")
    suspend fun firstAudit(): String?

    /** Pierwszy audyt zostaje na zawsze: to punkt odniesienia dla „Przed”. */
    @Query(
        "DELETE FROM audits WHERE id NOT IN (SELECT id FROM audits ORDER BY createdAt DESC LIMIT :keep) " +
            "AND id NOT IN (SELECT id FROM audits ORDER BY createdAt ASC LIMIT 1)",
    )
    suspend fun pruneAudits(keep: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: SessionRow)

    @Query("SELECT payload FROM sessions ORDER BY startedAt DESC LIMIT 100")
    fun sessions(): Flow<List<String>>
}

@Database(entities = [SnapshotRow::class, AuditRow::class, SessionRow::class], version = 1)
abstract class LekkosDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao
}
