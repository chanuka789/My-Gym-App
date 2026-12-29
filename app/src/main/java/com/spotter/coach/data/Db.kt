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

@Serializable @Entity
data class ChatMessage(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val fromUser: Boolean, val text: String, val imagePath: String? = null, val failed: Boolean = false)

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

    @Insert suspend fun insert(m: ChatMessage): Long
    @Update suspend fun update(m: ChatMessage)
    @Query("SELECT * FROM ChatMessage ORDER BY id") fun chat(): Flow<List<ChatMessage>>
    @Query("SELECT * FROM (SELECT * FROM ChatMessage ORDER BY id DESC LIMIT :n) ORDER BY id") suspend fun recentChat(n: Int): List<ChatMessage>
    @Query("DELETE FROM ChatMessage") suspend fun clearChat()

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

@Database(entities = [Session::class, SetEntry::class, BodyWeight::class, ChatMessage::class, MachineNote::class, ProgressPhoto::class], version = 1, exportSchema = true)
abstract class SpotterDb : RoomDatabase() {
    abstract fun dao(): SpotterDao
    companion object {
        /** Never use destructive migration here. An app update must keep every workout. */
        fun open(context: Context): SpotterDb = Room.databaseBuilder(context, SpotterDb::class.java, "spotter.db").build()
    }
}
