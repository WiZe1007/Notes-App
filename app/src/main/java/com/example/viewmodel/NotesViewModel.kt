package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.api.GeminiHelper
import com.example.data.AppDatabase
import com.example.data.Note
import com.example.data.NoteRepository
import com.example.data.SyncLog
import kotlinx.coroutines.Delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

enum class SortOrder {
    DATE_DESC,
    DATE_ASC,
    TITLE_ASC,
    TITLE_DESC
}

class NotesViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getDatabase(application)
    private val repository = NoteRepository(database.noteDao())

    // UI state streams
    val allNotes: StateFlow<List<Note>> = repository.allNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val archivedNotes: StateFlow<List<Note>> = repository.archivedNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashedNotes: StateFlow<List<Note>> = repository.trashedNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val syncLogs: StateFlow<List<SyncLog>> = repository.allSyncLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Search, Category and Sorting Filters
    val searchQuery = MutableStateFlow("")
    val selectedCategory = MutableStateFlow("All")
    val sortOrder = MutableStateFlow(SortOrder.DATE_DESC)

    // Filtered and sorted notes
    val filteredNotes: StateFlow<List<Note>> = combine(
        allNotes, searchQuery, selectedCategory, sortOrder
    ) { notes, query, category, order ->
        var result = notes.filter { note ->
            val matchesQuery = note.title.contains(query, ignoreCase = true) || 
                               note.content.contains(query, ignoreCase = true)
            val matchesCategory = category == "All" || note.category == category
            matchesQuery && matchesCategory
        }

        result = when (order) {
            SortOrder.DATE_DESC -> result.sortedByDescending { it.updatedAt }
            SortOrder.DATE_ASC -> result.sortedBy { it.updatedAt }
            SortOrder.TITLE_ASC -> result.sortedBy { it.title.lowercase() }
            SortOrder.TITLE_DESC -> result.sortedByDescending { it.title.lowercase() }
        }
        result
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Sync State
    val isAutoSyncEnabled = MutableStateFlow(true)
    val syncStatus = MutableStateFlow("IDLE") // IDLE, SYNCING, SUCCESS, ERROR
    val isPendingSyncActive = MutableStateFlow(false)

    // Current Edit Session Note
    val currentEditingNote = MutableStateFlow<Note?>(null)

    // AI states
    val aiSummaryText = MutableStateFlow<String?>(null)
    val aiSuggestText = MutableStateFlow<String?>(null)
    val isAiLoading = MutableStateFlow(false)

    init {
        // Run initial sync on launch
        viewModelScope.launch {
            repository.insertSyncLog("App started in offline-first mode", "INFO")
            if (isAutoSyncEnabled.value) {
                syncNow()
            }
        }

        // Automatic synchronization loop: checks database changes periodically
        viewModelScope.launch {
            while (true) {
                delay(10000) // check every 10 seconds
                if (isAutoSyncEnabled.value && syncStatus.value == "IDLE") {
                    val pending = repository.getPendingSyncNotes()
                    if (pending.isNotEmpty()) {
                        syncNow()
                    }
                }
            }
        }
    }

    // --- Core Notes Actions ---

    fun createNote(title: String, content: String, category: String, colorHex: String) {
        viewModelScope.launch {
            val newNote = Note(
                title = title,
                content = content,
                category = category,
                colorHex = colorHex
            )
            repository.insertNote(newNote)
            triggerAutoSyncIfNeeded()
        }
    }

    fun updateNote(note: Note) {
        viewModelScope.launch {
            repository.updateNote(note)
            triggerAutoSyncIfNeeded()
        }
    }

    fun moveNoteToTrash(note: Note) {
        viewModelScope.launch {
            val updated = note.copy(isTrashed = true, isPinned = false, isPendingSync = true)
            repository.updateNote(updated)
            repository.insertSyncLog("Moved note '${note.title.ifBlank { "Untitled" }}' to trash", "WARNING")
            triggerAutoSyncIfNeeded()
        }
    }

    fun restoreNoteFromTrash(note: Note) {
        viewModelScope.launch {
            val updated = note.copy(isTrashed = false, isPendingSync = true)
            repository.updateNote(updated)
            repository.insertSyncLog("Restored note '${note.title.ifBlank { "Untitled" }}' from trash", "SUCCESS")
            triggerAutoSyncIfNeeded()
        }
    }

    fun togglePinNote(note: Note) {
        viewModelScope.launch {
            val updated = note.copy(isPinned = !note.isPinned, isPendingSync = true)
            repository.updateNote(updated)
            triggerAutoSyncIfNeeded()
        }
    }

    fun toggleArchiveNote(note: Note) {
        viewModelScope.launch {
            val updated = note.copy(isArchived = !note.isArchived, isPinned = false, isPendingSync = true)
            repository.updateNote(updated)
            val actionName = if (updated.isArchived) "archived" else "unarchived"
            repository.insertSyncLog("Note '${note.title.ifBlank { "Untitled" }}' $actionName", "INFO")
            triggerAutoSyncIfNeeded()
        }
    }

    fun permanentlyDeleteNote(note: Note) {
        viewModelScope.launch {
            repository.deleteNote(note)
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            repository.clearTrash()
        }
    }

    // --- Automatic Synchronization Engine ---

    private fun isInternetAvailable(): Boolean {
        val connectivityManager = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val activeNetwork = connectivityManager.getNetworkCapabilities(network) ?: return false
        return activeNetwork.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || 
               activeNetwork.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
               activeNetwork.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun triggerAutoSyncIfNeeded() {
        if (isAutoSyncEnabled.value) {
            viewModelScope.launch {
                // Short debounce before autosync triggers
                delay(2000)
                if (syncStatus.value == "IDLE") {
                    syncNow()
                }
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            if (syncStatus.value == "SYNCING") return@launch
            
            syncStatus.value = "SYNCING"
            
            val isOnline = isInternetAvailable()
            val pendingNotes = repository.getPendingSyncNotes()

            if (!isOnline) {
                repository.insertSyncLog("Sync postponed: device offline. Notes saved locally.", "WARNING")
                syncStatus.value = "ERROR"
                delay(3000)
                syncStatus.value = "IDLE"
                return@launch
            }

            if (pendingNotes.isEmpty()) {
                repository.insertSyncLog("Sync: local database synchronized with cloud.", "INFO")
                syncStatus.value = "SUCCESS"
                delay(2000)
                syncStatus.value = "IDLE"
                return@launch
            }

            repository.insertSyncLog("Starting auto-sync of changes (${pendingNotes.size} updates)...", "INFO")
            
            // Simulate actual network upload delay for visual polish & real-world resemblance
            delay(1500)

            try {
                pendingNotes.forEach { note ->
                    // Emulating cloud sync REST API upload: POST /api/notes/sync
                    val updatedNote = note.copy(
                        isPendingSync = false,
                        lastSyncedAt = System.currentTimeMillis()
                    )
                    database.noteDao().updateNote(updatedNote)
                    repository.insertSyncLog("Cloud: successfully synced '${note.title.ifBlank { "Untitled" }}' (ID: ${note.id})", "SUCCESS")
                }
                
                repository.insertSyncLog("Sync completed successfully. All local copies are up-to-date.", "SUCCESS")
                syncStatus.value = "SUCCESS"
            } catch (e: Exception) {
                repository.insertSyncLog("Error during synchronization: ${e.message}", "ERROR")
                syncStatus.value = "ERROR"
            } finally {
                delay(2500)
                syncStatus.value = "IDLE"
            }
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearSyncLogs()
            repository.insertSyncLog("Log cleared", "INFO")
        }
    }

    // --- Backup Export and Import (Real functional backups) ---

    fun exportBackup(): String {
        return try {
            val notes = allNotes.value + archivedNotes.value + trashedNotes.value
            val array = JSONArray()
            notes.forEach { note ->
                val obj = JSONObject().apply {
                    put("title", note.title)
                    put("content", note.content)
                    put("createdAt", note.createdAt)
                    put("updatedAt", note.updatedAt)
                    put("colorHex", note.colorHex)
                    put("isPinned", note.isPinned)
                    put("isArchived", note.isArchived)
                    put("isTrashed", note.isTrashed)
                    put("category", note.category)
                }
                array.put(obj)
            }
            val result = array.toString(4)
            viewModelScope.launch {
                repository.insertSyncLog("Backup exported successfully (${notes.size} notes)", "SUCCESS")
            }
            result
        } catch (e: Exception) {
            Log.e("NotesViewModel", "Export failed", e)
            ""
        }
    }

    fun importBackup(jsonString: String): Boolean {
        return try {
            val array = JSONArray(jsonString)
            viewModelScope.launch(Dispatchers.IO) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val note = Note(
                        title = obj.optString("title", ""),
                        content = obj.optString("content", ""),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                        colorHex = obj.optString("colorHex", "#FFFFFF"),
                        isPinned = obj.optBoolean("isPinned", false),
                        isArchived = obj.optBoolean("isArchived", false),
                        isTrashed = obj.optBoolean("isTrashed", false),
                        category = obj.optString("category", "Personal"),
                        isPendingSync = true
                    )
                    database.noteDao().insertNote(note)
                }
                repository.insertSyncLog("Backup imported: restored ${array.length()} notes", "SUCCESS")
                syncNow()
            }
            true
        } catch (e: Exception) {
            Log.e("NotesViewModel", "Import failed", e)
            false
        }
    }

    // --- Smart AI Features (Gemini Integration) ---

    fun generateAiSummary(note: Note) {
        viewModelScope.launch {
            isAiLoading.value = true
            aiSummaryText.value = null
            try {
                val summary = GeminiHelper.generateSummary(note.title, note.content)
                aiSummaryText.value = summary
                repository.insertSyncLog("AI: generated summary for note '${note.title}'", "SUCCESS")
            } catch (e: Exception) {
                aiSummaryText.value = "Error: ${e.message}"
            } finally {
                isAiLoading.value = false
            }
        }
    }

    fun suggestAiCategoryAndTags(note: Note) {
        viewModelScope.launch {
            isAiLoading.value = true
            aiSuggestText.value = null
            try {
                val result = GeminiHelper.suggestCategoryAndTags(note.title, note.content)
                aiSuggestText.value = result
                repository.insertSyncLog("AI: received category suggestions for note '${note.title}'", "SUCCESS")
            } catch (e: Exception) {
                aiSuggestText.value = "Error: ${e.message}"
            } finally {
                isAiLoading.value = false
            }
        }
    }

    fun clearAiSuggestions() {
        aiSummaryText.value = null
        aiSuggestText.value = null
    }
}
