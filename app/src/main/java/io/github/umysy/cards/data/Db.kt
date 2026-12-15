package io.github.umysy.cards.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.withTransaction
import io.github.umysy.cards.core.CardProgress
import io.github.umysy.cards.core.FsrsState
import io.github.umysy.cards.core.Grade
import io.github.umysy.cards.core.ProgressStore
import io.github.umysy.cards.core.ReviewRecord

@Entity(tableName = "progress")
data class ProgressRow(
    @PrimaryKey val cardId: String,
    val fsrsState: String?,
    val step: Int?,
    val stability: Double?,
    val difficulty: Double?,
    val due: Long?,
    val lastReview: Long?,
    val starred: Boolean,
    val flagged: Boolean,
    val seen: Boolean,
    /** 版本 2 加的列：上次复习时的答案，见 CardProgress.answerKey。 */
    val answerKey: String? = null,
    /** 版本 3 加的列，见 CardProgress.lapsesSince。 */
    val lapsesSince: Long? = null,
) {
    fun toModel() = CardProgress(
        cardId,
        fsrsState?.let { FsrsState(it, step, stability, difficulty, due!!, lastReview) },
        starred, flagged, seen, answerKey, lapsesSince,
    )

    companion object {
        fun of(p: CardProgress) = ProgressRow(
            p.cardId, p.fsrs?.state, p.fsrs?.step, p.fsrs?.stability, p.fsrs?.difficulty,
            p.fsrs?.due, p.fsrs?.lastReview, p.starred, p.flagged, p.seen, p.answerKey, p.lapsesSince,
        )
    }
}

@Entity(tableName = "review_log")
data class LogRow(@PrimaryKey(autoGenerate = true) val id: Long, val cardId: String, val grade: String, val at: Long) {
    fun toModel() = ReviewRecord(id, cardId, Grade.valueOf(grade), at)

    companion object {
        fun of(r: ReviewRecord) = LogRow(r.id, r.cardId, r.grade.name, r.at)
    }
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM progress") suspend fun progress(): List<ProgressRow>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(row: ProgressRow)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putAll(rows: List<ProgressRow>)
    @Insert suspend fun addLog(row: LogRow): Long
    @Insert suspend fun addLogs(rows: List<LogRow>)
    @Update suspend fun updateLog(row: LogRow)
    @Query("SELECT * FROM review_log ORDER BY id") suspend fun logs(): List<LogRow>
    @Query("DELETE FROM progress") suspend fun clearProgress()
    @Query("DELETE FROM review_log") suspend fun clearLogs()
}

@Database(
    entities = [ProgressRow::class, LogRow::class],
    version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class CardsDb : RoomDatabase() {
    abstract fun dao(): ProgressDao

    companion object {
        fun open(context: Context) = Room.databaseBuilder(context, CardsDb::class.java, "cards.db").build()
    }
}

class RoomProgressStore(private val db: CardsDb) : ProgressStore {
    private val dao = db.dao()
    override suspend fun all() = dao.progress().associate { it.cardId to it.toModel() }
    override suspend fun put(p: CardProgress) = dao.put(ProgressRow.of(p))
    override suspend fun addLog(r: ReviewRecord) = dao.addLog(LogRow.of(r.copy(id = 0)))
    override suspend fun updateLog(r: ReviewRecord) = dao.updateLog(LogRow.of(r))
    override suspend fun logs() = dao.logs().map { it.toModel() }
    override suspend fun review(p: CardProgress, r: ReviewRecord): Long = db.withTransaction { put(p); addLog(r) }
    override suspend fun regrade(p: CardProgress?, r: ReviewRecord) = db.withTransaction { p?.let { put(it) }; updateLog(r) }
    override suspend fun replaceAll(progress: List<CardProgress>, logs: List<ReviewRecord>) = db.withTransaction {
        dao.clearProgress(); dao.clearLogs()
        dao.putAll(progress.map(ProgressRow::of)); dao.addLogs(logs.map(LogRow::of))
    }
}
