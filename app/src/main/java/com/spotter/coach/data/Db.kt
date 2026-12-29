package com.spotter.coach.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable @Entity
data class Session(@PrimaryKey(autoGenerate = true) val id: Long = 0, val startedAt: Long, val endedAt: Long? = null, val title: String, val note: String = "", val day: String = "")

@Serializable @Entity(foreignKeys = [ForeignKey(entity = Session::class, parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE)], indices = [Index("sessionId"), Index("exerciseId")])
data class SetEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val sessionId: Long, val exerciseId: String, val exerciseOrder: Int, val setIndex: Int,
    val weightKg: Float = 0f, val reps: Int = 0, val seconds: Int = 0, val distanceKm: Float = 0f, val done: Boolean = false, val at: Long = 0,
)

@Serializable @Entity
data class BodyWeight(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val kg: Float)

/** One conversation with the coach. */
@Serializable @Entity
data class ChatThread(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val createdAt: Long, val updatedAt: Long, @ColumnInfo(defaultValue = "0") val pinned: Boolean = false)

/** [blocks] holds everything the answer shows (thinking, steps, live cards). [wire] holds the messages exactly as DeepSeek needs them back. */
@Serializable @Entity(indices = [Index("threadId")])
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val fromUser: Boolean, val text: String, val imagePath: String? = null, val failed: Boolean = false,
    @ColumnInfo(defaultValue = "0") val threadId: Long = 0, @ColumnInfo(defaultValue = "") val blocks: String = "", @ColumnInfo(defaultValue = "") val wire: String = "",
)

/** Something the coach should remember, for example "prefers morning training". */
@Serializable @Entity
data class CoachNote(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val text: String)

/** Live heart rate that was measured during a workout. */
@Serializable @Entity(indices = [Index("at")])
data class HeartSample(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val bpm: Int)

/** Photos and notes the user saves with a machine, for example "seat on 4". */
@Serializable @Entity
data class MachineNote(@PrimaryKey val equipmentId: String, val note: String = "", val photoPath: String? = null, val inMyGym: Boolean = false)

@Serializable @Entity
data class ProgressPhoto(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val path: String)

data class ExerciseBest(val exerciseId: String, val maxWeight: Float, val maxReps: Int, val lastAt: Long)

@Dao
interface SpotterDao {
    @Insert suspend fun insert(s: Session): Long
    @Update suspend fun update(s: Session)
    @Query("DELETE FROM Session WHERE id = :id") suspend fun deleteSession(id: Long)
    @Query("SELECT * FROM Session WHERE endedAt IS NOT NULL AND startedAt BETWEEN :from AND :to ORDER BY startedAt DESC") suspend fun sessionsBetween(from: Long, to: Long): List<Session>
    @Query("DELETE FROM SetEntry WHERE sessionId = :id") suspend fun deleteSets(id: Long)
    @Transaction suspend fun replaceSets(id: Long, l: List<SetEntry>) { deleteSets(id); insertSets(l) }
    @Transaction suspend fun restore(s: Session, l: List<SetEntry>) { insert(s); insertSets(l) }
    @Query("SELECT * FROM Session WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1") fun activeSession(): Flow<Session?>
    @Query("SELECT * FROM Session WHERE endedAt IS NOT NULL ORDER BY startedAt DESC") fun finishedSessions(): Flow<List<Session>>
    @Query("SELECT * FROM Session WHERE id = :id") suspend fun session(id: Long): Session?
    @Query("SELECT COUNT(*) FROM Session WHERE endedAt IS NOT NULL AND startedAt >= :from") suspend fun countSince(from: Long): Int
    @Query("SELECT MAX(startedAt) FROM Session WHERE endedAt IS NOT NULL") suspend fun lastSessionAt(): Long?

    @Insert suspend fun insert(s: SetEntry): Long
    @Update suspend fun update(s: SetEntry)
    @Delete suspend fun delete(s: SetEntry)
    @Query("DELETE FROM SetEntry WHERE sessionId = :session AND exerciseId = :exercise") suspend fun deleteExercise(session: Long, exercise: String)
    @Query("DELETE FROM SetEntry WHERE sessionId = :session AND done = 0") suspend fun deleteUndone(session: Long)
    @Query("SELECT * FROM SetEntry WHERE sessionId = :id ORDER BY exerciseOrder, setIndex") fun setsFlow(id: Long): Flow<List<SetEntry>>
    @Query("SELECT * FROM SetEntry WHERE sessionId = :id ORDER BY exerciseOrder, setIndex") suspend fun sets(id: Long): List<SetEntry>
    @Query("SELECT * FROM SetEntry WHERE done = 1 ORDER BY at") fun allDoneSets(): Flow<List<SetEntry>>
    @Query("SELECT e.* FROM SetEntry e JOIN Session s ON s.id = e.sessionId WHERE e.exerciseId = :ex AND e.done = 1 AND s.endedAt IS NOT NULL ORDER BY s.startedAt DESC, e.setIndex LIMIT 40") suspend fun recentSets(ex: String): List<SetEntry>
    @Query("SELECT MAX(weightKg) FROM SetEntry WHERE exerciseId = :ex AND done = 1 AND sessionId != :notIn") suspend fun bestWeight(ex: String, notIn: Long): Float?

    @Insert suspend fun insert(w: BodyWeight): Long
    @Query("SELECT * FROM BodyWeight ORDER BY at") fun bodyWeights(): Flow<List<BodyWeight>>
    @Query("DELETE FROM BodyWeight WHERE id = :id") suspend fun deleteWeight(id: Long)

    @Insert suspend fun insert(t: ChatThread): Long
    @Update suspend fun update(t: ChatThread)
    @Query("SELECT * FROM ChatThread ORDER BY pinned DESC, updatedAt DESC") fun threads(): Flow<List<ChatThread>>
    @Query("SELECT * FROM ChatThread WHERE id = :id") suspend fun thread(id: Long): ChatThread?
    @Query("DELETE FROM ChatThread WHERE id = :id") suspend fun deleteThreadRow(id: Long)
    @Query("DELETE FROM ChatMessage WHERE threadId = :id") suspend fun deleteMessages(id: Long)
    @Transaction suspend fun deleteThread(id: Long) { deleteMessages(id); deleteThreadRow(id) }
    @Query("DELETE FROM ChatThread") suspend fun wipeThreads()
    @Query("DELETE FROM ChatMessage") suspend fun clearChat()
    @Insert suspend fun insert(m: ChatMessage): Long
    @Update suspend fun update(m: ChatMessage)
    @Query("DELETE FROM ChatMessage WHERE id >= :id AND threadId = :thread") suspend fun deleteFrom(thread: Long, id: Long)
    @Query("SELECT * FROM ChatMessage WHERE threadId = :thread ORDER BY id") fun chat(thread: Long): Flow<List<ChatMessage>>
    @Query("SELECT * FROM ChatMessage WHERE id = :id") suspend fun message(id: Long): ChatMessage?
    @Query("SELECT * FROM (SELECT * FROM ChatMessage WHERE threadId = :thread ORDER BY id DESC LIMIT :n) ORDER BY id") suspend fun recentChat(thread: Long, n: Int): List<ChatMessage>
    @Query("SELECT DISTINCT threadId FROM ChatMessage WHERE text LIKE '%' || :q || '%'") suspend fun findThreads(q: String): List<Long>
    @Query("SELECT * FROM CoachNote ORDER BY at") fun coachNotes(): Flow<List<CoachNote>>
    @Insert suspend fun insert(n: CoachNote): Long
    @Query("DELETE FROM CoachNote WHERE id = :id") suspend fun deleteCoachNote(id: Long)

    @Insert suspend fun insert(h: HeartSample): Long
    @Query("SELECT * FROM HeartSample WHERE at BETWEEN :from AND :to ORDER BY at") suspend fun heart(from: Long, to: Long): List<HeartSample>
    @Query("DELETE FROM HeartSample WHERE at < :before") suspend fun forgetHeart(before: Long)

    @Upsert suspend fun upsert(n: MachineNote)
    @Query("SELECT * FROM MachineNote") fun machineNotes(): Flow<List<MachineNote>>
    @Query("SELECT * FROM MachineNote WHERE equipmentId = :id") suspend fun machineNote(id: String): MachineNote?

    @Insert suspend fun insert(p: ProgressPhoto): Long
    @Delete suspend fun delete(p: ProgressPhoto)
    @Query("SELECT * FROM ProgressPhoto ORDER BY at DESC") fun progressPhotos(): Flow<List<ProgressPhoto>>

    // backup
    @Query("SELECT * FROM Session") suspend fun allSessions(): List<Session>
    @Query("SELECT * FROM SetEntry") suspend fun allSets(): List<SetEntry>
    @Query("SELECT * FROM BodyWeight") suspend fun allWeights(): List<BodyWeight>
    @Query("SELECT * FROM MachineNote") suspend fun allNotes(): List<MachineNote>
    @Query("DELETE FROM Session") suspend fun wipeSessions()
    @Query("DELETE FROM BodyWeight") suspend fun wipeWeights()
    @Query("DELETE FROM MachineNote") suspend fun wipeNotes()
    @Insert suspend fun insertSessions(l: List<Session>)
    @Insert suspend fun insertSets(l: List<SetEntry>)
    @Insert suspend fun insertWeights(l: List<BodyWeight>)
    @Insert suspend fun insertNotes(l: List<MachineNote>)
    @Transaction suspend fun replaceAll(s: List<Session>, e: List<SetEntry>, w: List<BodyWeight>, n: List<MachineNote>) {
        wipeSessions(); wipeWeights(); wipeNotes(); insertSessions(s); insertSets(e); insertWeights(w); insertNotes(n)
    }
}

@Database(entities = [Session::class, SetEntry::class, BodyWeight::class, ChatMessage::class, MachineNote::class, ProgressPhoto::class, ChatThread::class, CoachNote::class, HeartSample::class], version = 2, exportSchema = true)
abstract class SpotterDb : RoomDatabase() {
    abstract fun dao(): SpotterDao
    companion object {
        /** Never use destructive migration here. An app update must keep every workout. */
        fun open(context: Context): SpotterDb = Room.databaseBuilder(context, SpotterDb::class.java, "spotter.db").addMigrations(ONE_TO_TWO).build()

        /** Version 2: chats have threads, the coach remembers notes, and live heart rate is saved. The old chat becomes the first thread. */
        val ONE_TO_TWO = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `ChatThread` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `pinned` INTEGER NOT NULL DEFAULT 0)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `CoachNote` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `at` INTEGER NOT NULL, `text` TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `HeartSample` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `at` INTEGER NOT NULL, `bpm` INTEGER NOT NULL)"); db.execSQL("CREATE INDEX IF NOT EXISTS `index_HeartSample_at` ON `HeartSample` (`at`)")
                db.execSQL("ALTER TABLE `ChatMessage` ADD COLUMN `threadId` INTEGER NOT NULL DEFAULT 0"); db.execSQL("ALTER TABLE `ChatMessage` ADD COLUMN `blocks` TEXT NOT NULL DEFAULT ''"); db.execSQL("ALTER TABLE `ChatMessage` ADD COLUMN `wire` TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ChatMessage_threadId` ON `ChatMessage` (`threadId`)")
                db.execSQL("INSERT INTO `ChatThread` (`title`, `createdAt`, `updatedAt`, `pinned`) SELECT 'Earlier chat', MIN(`at`), MAX(`at`), 0 FROM `ChatMessage` HAVING COUNT(*) > 0")
                db.execSQL("UPDATE `ChatMessage` SET `threadId` = COALESCE((SELECT MAX(`id`) FROM `ChatThread`), 0)")
            }
        }
    }
}
