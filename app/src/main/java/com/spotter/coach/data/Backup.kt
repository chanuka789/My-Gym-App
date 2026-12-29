package com.spotter.coach.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One readable file with all workouts, body weights, machine notes and settings. The DeepSeek key and photos are left out. */
@Serializable
data class BackupFile(val app: String = "spotter", val version: Int = 1, val createdAt: Long, val prefs: Prefs, val sessions: List<Session>, val sets: List<SetEntry>, val weights: List<BodyWeight>, val notes: List<MachineNote>)

object Backup {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }
    fun encode(b: BackupFile): String = json.encodeToString(BackupFile.serializer(), b)
    /** Checks the whole file before anything on the phone is changed. */
    fun decode(text: String): BackupFile {
        val b = json.decodeFromString(BackupFile.serializer(), text)
        require(b.app == "spotter") { "This is not a Spotter backup." }
        val ids = b.sessions.map { it.id }.toSet()
        require(b.sets.all { it.sessionId in ids }) { "The backup file is damaged." }
        return b
    }
    suspend fun create(dao: SpotterDao, prefs: Prefs, now: Long) = BackupFile(createdAt = now, prefs = prefs, sessions = dao.allSessions(), sets = dao.allSets(), weights = dao.allWeights(), notes = dao.allNotes().map { it.copy(photoPath = null) })
    suspend fun restore(dao: SpotterDao, settings: SettingsStore, b: BackupFile) { dao.replaceAll(b.sessions, b.sets, b.weights, b.notes); settings.update { b.prefs } }
}
