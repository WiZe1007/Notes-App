package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.api.GeminiHelper
import com.example.data.Note
import com.example.data.SyncLog
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.NotesViewModel
import com.example.viewmodel.SortOrder
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                MainScreen()
            }
        }
    }
}

// Define accessible palette colors for Notes (dynamic pastel combinations)
val NoteColors = listOf(
    "#FFFFFF", // White
    "#FFCDD2", // Pastel Coral
    "#FFE0B2", // Pastel Peach
    "#FFF9C4", // Pastel Yellow
    "#C8E6C9", // Pastel Mint
    "#B2EBF2", // Pastel Blue-Cyan
    "#E1BEE7", // Pastel Lavender
    "#F8BBD0"  // Pastel Pink
)

// Helper to safely parse hex color
fun parseColor(hex: String, isDark: Boolean): Color {
    return try {
        val parsed = Color(android.graphics.Color.parseColor(hex))
        if (isDark) {
            // Darken/blend color for dark theme eye safety
            Color(
                red = parsed.red * 0.25f + 0.12f,
                green = parsed.green * 0.25f + 0.12f,
                blue = parsed.blue * 0.25f + 0.12f,
                alpha = 1.0f
            )
        } else {
            parsed
        }
    } catch (e: Exception) {
        if (isDark) Color(0xFF1E1E1E) else Color.White
    }
}

@Composable
fun MainScreen(viewModel: NotesViewModel = viewModel()) {
    val context = LocalContext.current
    
    // Core state observation
    val notes by viewModel.filteredNotes.collectAsState()
    val archivedNotes by viewModel.archivedNotes.collectAsState()
    val trashedNotes by viewModel.trashedNotes.collectAsState()
    val syncLogs by viewModel.syncLogs.collectAsState()
    
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val isAutoSyncEnabled by viewModel.isAutoSyncEnabled.collectAsState()
    val syncStatus by viewModel.syncStatus.collectAsState()
    val currentEditingNote by viewModel.currentEditingNote.collectAsState()

    // Sliding overlay states
    var isEditorOpen by remember { mutableStateOf(false) }
    var isSyncPanelOpen by remember { mutableStateOf(false) }

    // Backup import paste text state
    var importTextState by remember { mutableStateOf("") }
    var showImportDialog by remember { mutableStateOf(false) }

    // Categories list
    val categories = listOf("All", "Personal", "Work", "Ideas", "Shopping", "Education", "Sport", "Archive", "Trash")

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                MaterialTheme.colorScheme.background
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                // Top Brand Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = "Logo",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Notes Sync",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Offline-first",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                            )
                        }
                    }

                    // Sync Status Indicator
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { isSyncPanelOpen = true }
                            .background(
                                when (syncStatus) {
                                    "SYNCING" -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f)
                                    "SUCCESS" -> Color(0xFFE8F5E9)
                                    "ERROR" -> Color(0xFFFFEBEE)
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        val statusText = when (syncStatus) {
                            "SYNCING" -> "Syncing..."
                            "SUCCESS" -> "Synced"
                            "ERROR" -> "Offline Mode"
                            else -> "Cloud"
                        }
                        val statusColor = when (syncStatus) {
                            "SYNCING" -> MaterialTheme.colorScheme.tertiary
                            "SUCCESS" -> Color(0xFF2E7D32)
                            "ERROR" -> Color(0xFFC62828)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        if (syncStatus == "SYNCING") {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                color = statusColor,
                                strokeWidth = 1.5.dp
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = statusText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = statusColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Search & Filter Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.searchQuery.value = it },
                    placeholder = { Text("Search notes or categories...", fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.searchQuery.value = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input"),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Scrollable Category Selection Bar
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 4.dp)
                ) {
                    items(categories) { category ->
                        val isSelected = selectedCategory == category
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.selectedCategory.value = category },
                            label = { Text(category) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = Color.Transparent,
                                selectedBorderColor = Color.Transparent
                            )
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    viewModel.currentEditingNote.value = null
                    isEditorOpen = true
                },
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("add_note_fab"),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create note", modifier = Modifier.size(28.dp))
            }
        }
    ) { innerPadding ->
        // Main list container
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val displayedNotes = when (selectedCategory) {
                "Archive" -> archivedNotes
                "Trash" -> trashedNotes
                else -> notes
            }

            if (displayedNotes.isEmpty()) {
                // Polished empty state with our generated illustration
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(220.dp)
                            .clip(RoundedCornerShape(32.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(32.dp))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.empty_notes_illustration),
                            contentDescription = "No Notes",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = when (selectedCategory) {
                            "Archive" -> "Archive is empty"
                            "Trash" -> "Trash is empty"
                            else -> "Create your first note"
                        },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = when (selectedCategory) {
                            "Archive" -> "Your archived notes will appear here."
                            "Trash" -> "Notes in trash will be stored locally."
                            else -> "All notes are stored on the device and sync automatically when internet is available."
                        },
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth(0.85f),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            } else {
                // Header sorting row
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Notes: ${displayedNotes.size}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Sort by: ",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                            )
                            Text(
                                text = when (sortOrder) {
                                    SortOrder.DATE_DESC -> "Newest first"
                                    SortOrder.DATE_ASC -> "Oldest first"
                                    SortOrder.TITLE_ASC -> "A-Z"
                                    SortOrder.TITLE_DESC -> "Z-A"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable {
                                        viewModel.sortOrder.value = when (sortOrder) {
                                            SortOrder.DATE_DESC -> SortOrder.DATE_ASC
                                            SortOrder.DATE_ASC -> SortOrder.TITLE_ASC
                                            SortOrder.TITLE_ASC -> SortOrder.TITLE_DESC
                                            SortOrder.TITLE_DESC -> SortOrder.DATE_DESC
                                        }
                                    }
                                    .padding(4.dp)
                            )
                        }
                    }

                    // Flexible Notes list (Grid representation)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(displayedNotes, key = { it.id }) { note ->
                            NoteCard(
                                note = note,
                                isDarkTheme = isSystemInDarkTheme(),
                                onClick = {
                                    viewModel.currentEditingNote.value = note
                                    isEditorOpen = true
                                },
                                onPinClick = { viewModel.togglePinNote(note) }
                            )
                        }
                    }
                }
            }
        }
    }

    // --- Note Editor Overlay (Slide-In Panel) ---
    AnimatedVisibility(
        visible = isEditorOpen,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        NoteEditorPanel(
            note = currentEditingNote,
            viewModel = viewModel,
            onDismiss = {
                isEditorOpen = false
                viewModel.clearAiSuggestions()
            }
        )
    }

    // --- Sync & Backup Settings Overlay (Slide-In Panel) ---
    AnimatedVisibility(
        visible = isSyncPanelOpen,
        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        SyncSettingsPanel(
            viewModel = viewModel,
            logs = syncLogs,
            isAutoSyncEnabled = isAutoSyncEnabled,
            onAutoSyncChanged = { viewModel.isAutoSyncEnabled.value = it },
            onDismiss = { isSyncPanelOpen = false },
            onExportBackup = {
                val json = viewModel.exportBackup()
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Notes Sync Backup", json))
                Toast.makeText(context, "Backup JSON copied to clipboard!", Toast.LENGTH_LONG).show()
            },
            onImportBackup = {
                importTextState = ""
                showImportDialog = true
            }
        )
    }

    // Backup Import Dialog
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Backup", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "Paste backup JSON string to restore notes:",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = importTextState,
                        onValueChange = { importTextState = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                        placeholder = { Text("[{...}, {...}]", fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (importTextState.isNotBlank()) {
                            val success = viewModel.importBackup(importTextState)
                            if (success) {
                                Toast.makeText(context, "Notes imported successfully!", Toast.LENGTH_SHORT).show()
                                showImportDialog = false
                            } else {
                                Toast.makeText(context, "Import failed! Please check the JSON format.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

// --- Note Grid Item Composable ---
@Composable
fun NoteCard(
    note: Note,
    isDarkTheme: Boolean,
    onClick: () -> Unit,
    onPinClick: () -> Unit
) {
    val cardColor = parseColor(note.colorHex, isDarkTheme)
    val formattedDate = remember(note.updatedAt) {
        val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
        sdf.format(Date(note.updatedAt))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("note_item_card_${note.id}")
            .clickable { onClick() }
            .border(
                width = if (note.isPinned) 2.dp else 1.dp,
                color = if (note.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                shape = RoundedCornerShape(16.dp)
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // Category Tag
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = note.category,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Pin Status Button
                IconButton(
                    onClick = { onPinClick() },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = if (note.isPinned) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Pin",
                        tint = if (note.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Note Title
            Text(
                text = note.title.ifBlank { "Untitled" },
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Note Content Snippet
            Text(
                text = note.content,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 16.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Footer (Sync Status icon & Date)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formattedDate,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                )

                Icon(
                    imageVector = if (note.isPendingSync) Icons.Default.CloudQueue else Icons.Default.CloudDone,
                    contentDescription = "Sync state",
                    tint = if (note.isPendingSync) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f) else Color(0xFF4CAF50),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

// --- Note Editor Custom Panel ---
@Composable
fun NoteEditorPanel(
    note: Note?,
    viewModel: NotesViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(note?.title ?: "") }
    var content by remember { mutableStateOf(note?.content ?: "") }
    var category by remember { mutableStateOf(note?.category ?: "Personal") }
    var colorHex by remember { mutableStateOf(note?.colorHex ?: "#FFFFFF") }

    val aiSummary by viewModel.aiSummaryText.collectAsState()
    val aiSuggest by viewModel.aiSuggestText.collectAsState()
    val isAiLoading by viewModel.isAiLoading.collectAsState()

    val categories = listOf("Personal", "Work", "Ideas", "Shopping", "Education", "Sport")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable { /* Dismiss prevent */ }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding()
        ) {
            // Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (note == null) Icons.Default.Add else Icons.Default.Edit,
                        contentDescription = "Edit",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (note == null) "New Note" else "Edit Note",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                IconButton(onClick = { onDismiss() }) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            // Form container
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Title Field
                item {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Note Title") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("note_title_input"),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                    )
                }

                // Category Selector Chips
                item {
                    Text("Category", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(categories) { cat ->
                            val isSelected = category == cat
                            FilterChip(
                                selected = isSelected,
                                onClick = { category = cat },
                                label = { Text(cat) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }

                // Color Picker Row
                item {
                    Text("Card color", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NoteColors.forEach { colorStr ->
                            val isSelected = colorHex == colorStr
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(android.graphics.Color.parseColor(colorStr)))
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.LightGray.copy(alpha = 0.5f),
                                        shape = CircleShape
                                    )
                                    .clickable { colorHex = colorStr }
                            )
                        }
                    }
                }

                // Content Field
                item {
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Note content") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 150.dp)
                            .testTag("note_content_input"),
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                    )
                }

                // AI Smart Assistant Card
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), RoundedCornerShape(16.dp)),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "AI",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Gemini AI Assistant", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }

                            if (GeminiHelper.isApiKeyConfigured()) {
                                Text(
                                    "AI will help analyze the note, generate a short summary, or automatically suggest a category.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        onClick = {
                                            if (content.isNotBlank()) {
                                                viewModel.generateAiSummary(Note(title = title, content = content))
                                            } else {
                                                Toast.makeText(context, "Please enter the note content first!", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                    ) {
                                        Text("Summarize", fontSize = 11.sp)
                                    }

                                    Button(
                                        onClick = {
                                            if (content.isNotBlank()) {
                                                viewModel.suggestAiCategoryAndTags(Note(title = title, content = content))
                                            } else {
                                                Toast.makeText(context, "Please enter the note content first!", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                                    ) {
                                        Text("Suggest tags", fontSize = 11.sp)
                                    }
                                }

                                if (isAiLoading) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text("Gemini is processing...", fontSize = 12.sp)
                                    }
                                }

                                // AI summary outcome
                                aiSummary?.let { sum ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                                            .padding(10.dp)
                                    ) {
                                        Text("Generated Summary:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(sum, fontSize = 12.sp)
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Button(
                                            onClick = {
                                                content = "$content\n\n📝 AI Summary: $sum"
                                                viewModel.clearAiSuggestions()
                                            },
                                            modifier = Modifier.align(Alignment.End),
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer)
                                        ) {
                                            Text("Insert into note", fontSize = 10.sp)
                                        }
                                    }
                                }

                                // AI tag suggesting outcome
                                aiSuggest?.let { sugg ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                                            .padding(10.dp)
                                    ) {
                                        Text("Gemini suggestions:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(sugg, fontSize = 12.sp)
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Button(
                                            onClick = {
                                                // Extract category if matched
                                                categories.forEach { cat ->
                                                    if (sugg.contains(cat, ignoreCase = true)) {
                                                        category = cat
                                                    }
                                                }
                                                // Extract tags and append to content
                                                val tagsIndex = sugg.indexOf("Tags:")
                                                if (tagsIndex != -1) {
                                                    val tags = sugg.substring(tagsIndex)
                                                    content = "$content\n\n$tags"
                                                }
                                                viewModel.clearAiSuggestions()
                                            },
                                            modifier = Modifier.align(Alignment.End),
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer)
                                        ) {
                                            Text("Apply", fontSize = 10.sp)
                                        }
                                    }
                                }

                            } else {
                                // Inform about missing API key
                                Text(
                                    "✨ Smart AI Features Disabled",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    "Configure your Gemini API key in the Cloud panel to enable automatic summaries, category generation, and real-time note analysis.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }

            // Footer controls Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (note != null) {
                    // Archive action
                    IconButton(
                        onClick = {
                            viewModel.toggleArchiveNote(note)
                            onDismiss()
                        }
                    ) {
                        Icon(
                            imageVector = if (note.isArchived) Icons.Default.Unarchive else Icons.Default.Archive,
                            contentDescription = "Archive",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Trash action
                    IconButton(
                        onClick = {
                            if (note.isTrashed) {
                                viewModel.permanentlyDeleteNote(note)
                            } else {
                                viewModel.moveNoteToTrash(note)
                            }
                            onDismiss()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }

                    if (note.isTrashed) {
                        // Restore button
                        Button(
                            onClick = {
                                viewModel.restoreNoteFromTrash(note)
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                        ) {
                            Text("Restore")
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                // Cancel Button
                TextButton(onClick = { onDismiss() }) {
                    Text("Cancel")
                }

                // Save/Apply Button
                Button(
                    onClick = {
                        if (title.isNotBlank() || content.isNotBlank()) {
                            if (note == null) {
                                viewModel.createNote(title, content, category, colorHex)
                            } else {
                                val updated = note.copy(
                                    title = title,
                                    content = content,
                                    category = category,
                                    colorHex = colorHex,
                                    isArchived = if (category == "Archive") true else note.isArchived,
                                    isTrashed = if (category == "Trash") true else note.isTrashed,
                                    isPendingSync = true
                                )
                                viewModel.updateNote(updated)
                            }
                            onDismiss()
                        } else {
                            Toast.makeText(context, "Enter a title or note content!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.testTag("save_note_button")
                ) {
                    Text("Save")
                }
            }
        }
    }
}

// --- Sync Activity & Backup Management Panel ---
@Composable
fun SyncSettingsPanel(
    viewModel: NotesViewModel,
    logs: List<SyncLog>,
    isAutoSyncEnabled: Boolean,
    onAutoSyncChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    val syncStatusState by viewModel.syncStatus.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable { onDismiss() }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(MaterialTheme.colorScheme.surface)
                .clickable { /* Prevent dismiss on interior tap */ }
                .navigationBarsPadding()
        ) {
            // Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Cloud, contentDescription = "Sync", tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cloud Synchronization", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = { onDismiss() }) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Config Toggle Row
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Automatic Synchronization", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text("Instantly sync local notes to the cloud", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = isAutoSyncEnabled,
                                    onCheckedChange = { onAutoSyncChanged(it) }
                                )
                            }
                        }
                    }
                }

                // API Key Status Notification
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (GeminiHelper.isApiKeyConfigured()) 
                                Color(0xFFE8F5E9) else Color(0xFFFFF3E0)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (GeminiHelper.isApiKeyConfigured()) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = "API status",
                                tint = if (GeminiHelper.isApiKeyConfigured()) Color(0xFF2E7D32) else Color(0xFFE65100),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (GeminiHelper.isApiKeyConfigured()) "Gemini API key is active" else "Gemini API key is not configured",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (GeminiHelper.isApiKeyConfigured()) Color(0xFF2E7D32) else Color(0xFFE65100)
                                )
                                Text(
                                    text = if (GeminiHelper.isApiKeyConfigured()) "Smart AI summaries and auto tags are available!" else "To enable AI features, add your GEMINI_API_KEY to Secrets.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }

                // Backup Actions Card
                item {
                    Text("Backup & Restore", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onExportBackup() },
                            modifier = Modifier.weight(1.5f),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Export", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export (JSON)", fontSize = 12.sp)
                        }

                        Button(
                            onClick = { onImportBackup() },
                            modifier = Modifier.weight(1.5f),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = "Import", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import (JSON)", fontSize = 12.sp)
                        }
                    }
                }

                // Sync Logs Dashboard
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sync Activity Log", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        Text(
                            "Clear",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .clickable { viewModel.clearLogs() }
                                .padding(4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    if (logs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No activity records", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                        }
                    } else {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(logs) { log ->
                                    val formattedTime = remember(log.timestamp) {
                                        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                                        sdf.format(Date(log.timestamp))
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp, horizontal = 6.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = formattedTime,
                                            fontSize = 9.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                            modifier = Modifier.width(55.dp)
                                        )

                                        Text(
                                            text = log.action,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = when (log.status) {
                                                "SUCCESS" -> Color(0xFF2E7D32)
                                                "WARNING" -> Color(0xFFE65100)
                                                "ERROR" -> Color(0xFFC62828)
                                                else -> MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sync Button Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    .padding(16.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = { viewModel.syncNow() },
                    enabled = syncStatusState != "SYNCING",
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Sync Now")
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sync Now")
                }
            }
        }
    }
}
