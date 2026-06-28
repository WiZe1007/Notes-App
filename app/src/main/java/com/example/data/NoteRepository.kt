package com.example.data

import kotlinx.coroutines.flow.Flow

class NoteRepository(private val noteDao: NoteDao) {
    val allNotes: Flow<List<Note>> = noteDao.getAllNotes()
    val archivedNotes: Flow<List<Note>> = noteDao.getArchivedNotes()
    val trashedNotes: Flow<List<Note>> = noteDao.getTrashedNotes()
    val allSyncLogs: Flow<List<SyncLog>> = noteDao.getAllSyncLogs()

    fun getNoteById(id: Int): Flow<Note?> = noteDao.getNoteById(id)

    suspend fun getNoteByIdSuspend(id: Int): Note? = noteDao.getNoteByIdSuspend(id)

    suspend fun insertNote(note: Note): Long {
        val noteToSave = note.copy(
            updatedAt = System.currentTimeMillis(),
            isPendingSync = true
        )
        val id = noteDao.insertNote(noteToSave)
        insertSyncLog("Added/updated local note '${note.title.ifBlank { "Untitled" }}'", "INFO")
        return id
    }

    suspend fun updateNote(note: Note) {
        val noteToUpdate = note.copy(
            updatedAt = System.currentTimeMillis(),
            isPendingSync = true
        )
        noteDao.updateNote(noteToUpdate)
        insertSyncLog("Updated local note '${note.title.ifBlank { "Untitled" }}'", "INFO")
    }

    suspend fun deleteNote(note: Note) {
        noteDao.deleteNote(note)
        insertSyncLog("Removed note from database '${note.title.ifBlank { "Untitled" }}'", "WARNING")
    }

    suspend fun deleteNoteById(id: Int) {
        noteDao.deleteNoteById(id)
    }

    suspend fun clearTrash() {
        noteDao.clearTrash()
        insertSyncLog("Trash cleared", "WARNING")
    }

    suspend fun getPendingSyncNotes(): List<Note> = noteDao.getPendingSyncNotes()

    suspend fun insertSyncLog(action: String, status: String) {
        noteDao.insertSyncLog(SyncLog(action = action, status = status))
    }

    suspend fun clearSyncLogs() {
        noteDao.clearSyncLogs()
    }
}
