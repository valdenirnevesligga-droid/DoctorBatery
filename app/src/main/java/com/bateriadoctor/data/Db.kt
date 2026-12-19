package com.bateriadoctor.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** Uma sessão de carregamento (kind = CHARGE) ou de descarga (kind = DISCHARGE). */
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val startMs: Long,
    val endMs: Long,
    val source: String,
    val startPct: Int,
    val endPct: Int,
    val avgW: Double = 0.0,
    val maxW: Double = 0.0,
    val avgV: Double = 0.0,
    val avgMa: Double = 0.0,
    val maxTempC: Double? = null,
    val nickname: String? = null,
    val suspect: Boolean = false,
)

/** Amostras (a cada ~5 s) de um carregamento, usadas para o gráfico da sessão. */
@Entity(tableName = "samples", indices = [Index("sessionId")])
data class SampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val tMs: Long,
    val pct: Int,
    val watts: Double,
    val volts: Double,
    val milliAmps: Double,
    val tempC: Double?,
)

/** Potência média por (fonte, faixa de %) em cada sessão. Dela sai o "melhor valor". */
@Entity(tableName = "band_stats", indices = [Index("source", "band")])
data class BandStatEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val source: String,
    val band: Int,
    val avgW: Double,
    val maxW: Double,
)

data class RankRow(val nickname: String, val avgW: Double, val n: Int)

@Dao
interface AppDao {
    @Insert suspend fun insertSession(s: SessionEntity): Long
    @Insert suspend fun insertSamples(list: List<SampleEntity>)
    @Insert suspend fun insertBandStats(list: List<BandStatEntity>)

    @Query("SELECT * FROM sessions WHERE kind = 'CHARGE' ORDER BY startMs DESC")
    fun chargeSessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE kind = 'DISCHARGE' ORDER BY startMs DESC LIMIT 5")
    fun dischargeSessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE kind = 'CHARGE' ORDER BY startMs")
    suspend fun allChargeSessions(): List<SessionEntity>

    @Query("SELECT * FROM samples WHERE sessionId = :id ORDER BY tMs")
    fun samples(id: Long): Flow<List<SampleEntity>>

    @Query("SELECT MAX(avgW) FROM band_stats WHERE source = :source AND band = :band")
    suspend fun bestAvg(source: String, band: Int): Double?

    @Query("UPDATE sessions SET nickname = :nick WHERE id = :id")
    suspend fun setNickname(id: Long, nick: String?)

    @Query(
        "SELECT nickname AS nickname, AVG(avgW) AS avgW, COUNT(*) AS n FROM sessions " +
            "WHERE kind = 'CHARGE' AND nickname IS NOT NULL AND nickname != '' " +
            "GROUP BY nickname ORDER BY AVG(avgW) DESC"
    )
    fun ranking(): Flow<List<RankRow>>

    @Query("DELETE FROM sessions") suspend fun clearSessions()
    @Query("DELETE FROM samples") suspend fun clearSamples()
    @Query("DELETE FROM band_stats") suspend fun clearBandStats()
}

@Database(
    entities = [SessionEntity::class, SampleEntity::class, BandStatEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile
        private var instance: AppDb? = null

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDb::class.java,
                "bateria-doctor.db",
            ).build().also { instance = it }
        }
    }
}
