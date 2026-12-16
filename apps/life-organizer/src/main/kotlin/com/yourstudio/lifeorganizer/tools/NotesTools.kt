package com.yourstudio.lifeorganizer.tools

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.lifeorganizer.data.LifeDatabase
import com.yourstudio.lifeorganizer.data.NoteEntity
import com.yourstudio.lifeorganizer.data.StickyNoteEntity
import com.yourstudio.lifeorganizer.domain.RichText
import com.yourstudio.lifeorganizer.widget.StickyNotesWidget
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SearchBar
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

// ================================================================ Quick Notes

@HiltViewModel
class NotesViewModel @Inject constructor(
    private val db: LifeDatabase,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: Context,
    private val syncRepo: com.yourstudio.lifeorganizer.data.NotesSyncRepository,
) : ViewModel() {
    // ------------------------------------------------ cloud sync
    val syncCode = MutableStateFlow(syncRepo.code())
    val syncMessage = MutableStateFlow<String?>(null)
    val syncBusy = MutableStateFlow(false)

    /** Syncs now if sync is on. [quiet] keeps routine syncs from replacing the last message unless something changed or failed. */
    fun sync(quiet: Boolean = false) {
        if (syncRepo.code() == null || syncBusy.value) return
        viewModelScope.launch {
            syncBusy.value = true
            runCatching { syncRepo.sync() }
                .onSuccess { o -> if (!quiet || o.added + o.updated + o.removed + o.unreadable > 0) syncMessage.value = o.message() }
                .onFailure { syncMessage.value = "Couldn't sync: ${if (it is java.io.IOException) "check your internet connection" else it.message ?: "unknown error"}. Your notes are safe on this phone." }
            syncBusy.value = false
        }
    }

    fun startSync(code: String) { syncRepo.enable(code); syncCode.value = code; sync() }
    fun stopSync() { syncRepo.disable(); syncCode.value = null; syncMessage.value = "Sync is off. Notes stay on this phone; copies already in the cloud are left for your other phones." }

    /** Result of the last backup or restore, shown once as a message. */
    val backupMessage = MutableStateFlow<String?>(null)
    val backupBusy = MutableStateFlow(false)

    /** Writes every note (archived ones too) to [uri], encrypted with [password]. */
    fun exportBackup(uri: android.net.Uri, password: CharArray) = viewModelScope.launch {
        backupBusy.value = true
        backupMessage.value = runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val notes = db.notes().allNotes()
                val bytes = com.yourstudio.lifeorganizer.domain.NotesBackup.encrypt(com.yourstudio.lifeorganizer.domain.NotesBackup.toJson(notes), password)
                appContext.contentResolver.openOutputStream(uri, "w")!!.use { it.write(bytes) }
                notes.size
            }
        }.fold({ "Backed up $it note${if (it == 1) "" else "s"}. Keep the password safe: without it the backup can't be opened." }, { it.message ?: "Couldn't save the backup" })
        password.fill(' ')
        backupBusy.value = false
    }

    /** Adds notes from a backup; notes already here are skipped. */
    fun importBackup(uri: android.net.Uri, password: CharArray) = viewModelScope.launch {
        backupBusy.value = true
        backupMessage.value = runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val bytes = appContext.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                val incoming = com.yourstudio.lifeorganizer.domain.NotesBackup.fromJson(com.yourstudio.lifeorganizer.domain.NotesBackup.decrypt(bytes, password))
                val fresh = com.yourstudio.lifeorganizer.domain.NotesBackup.newOnly(db.notes().allNotes(), incoming)
                db.notes().insertAll(fresh)
                fresh.size to incoming.size
            }
        }.fold({ (added, total) -> if (added == 0) "All $total notes in this backup are already here." else "Restored $added note${if (added == 1) "" else "s"}." }, { it.message ?: "Couldn't read the backup" })
        password.fill(' ')
        backupBusy.value = false
    }

    val archived = MutableStateFlow(false)
    val query = MutableStateFlow("")
    val category = MutableStateFlow<String?>(null)
    val categories = db.notes().categories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val notes = combine(archived.flatMapLatest { db.notes().notes(it) }, query, category) { list, q, c ->
        list.filter { n ->
            (c == null || n.category.equals(c, true)) &&
                (q.isBlank() || n.title.contains(q, true) || RichText.plain(n.body).contains(q, true) || n.category.contains(q, true))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val saveLock = Mutex()

    /**
     * Saves an edit. A brand-new note is inserted on its first non-empty save; empty new
     * notes are never stored. Returns the note id (0 if nothing was saved).
     */
    suspend fun save(id: Long, title: String, body: String, category: String): Long = saveLock.withLock {
        val now = System.currentTimeMillis()
        if (id == 0L) {
            if (title.isBlank() && body.isBlank()) return 0
            return db.notes().insert(NoteEntity(title = title.trim(), body = body, category = category.trim(), createdAt = now, updatedAt = now))
        }
        val old = db.notes().get(id) ?: return id
        if (old.title != title.trim() || old.body != body || old.category != category.trim())
            db.notes().update(old.copy(title = title.trim(), body = body, category = category.trim(), updatedAt = now))
        id
    }

    suspend fun get(id: Long) = db.notes().get(id)
    fun setPinned(id: Long, pinned: Boolean) = viewModelScope.launch { db.notes().get(id)?.let { db.notes().update(it.copy(pinned = pinned, updatedAt = System.currentTimeMillis())) }; sync(quiet = true) }
    fun setArchived(id: Long, value: Boolean) = viewModelScope.launch { db.notes().get(id)?.let { db.notes().update(it.copy(archived = value, pinned = false, updatedAt = System.currentTimeMillis())) }; sync(quiet = true) }
    fun delete(id: Long) = viewModelScope.launch { db.notes().delete(id); sync(quiet = true) }
}

@Composable
internal fun NotesScreen(host: ToolHost, vm: NotesViewModel = hiltViewModel()) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) } // 0 = new note
    val e = editing
    if (e != null) { NoteEditor(e, vm, host, onClose = { editing = null; vm.sync(quiet = true) }); return }
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.sync(quiet = true) }

    val notes by vm.notes.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val archived by vm.archived.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selectedCategory by vm.category.collectAsStateWithLifecycle()

    WithFab("New note", onAdd = { editing = 0 }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SearchBar(query, { vm.query.value = it }, placeholder = "Search notes") }
            item { SegmentedPicker(listOf(false, true), archived, { if (it) "Archive" else "Notes" }, { vm.archived.value = it }) }
            if (categories.isNotEmpty()) item {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { c -> FilterChip(selectedCategory == c, { vm.category.value = if (selectedCategory == c) null else c }, label = { Text(c) }) }
                }
            }
            val list = notes
            if (list != null && list.isEmpty()) item {
                EmptyState(
                    if (query.isNotBlank() || selectedCategory != null) "No matching notes" else if (archived) "Archive is empty" else "No notes yet",
                    if (archived) "Archived notes are kept here, out of the way." else "Tap “New note” to write something down. Notes save as you type.",
                )
            }
            if (!archived) item(key = "sync-card") { NotesSyncCard(vm) }
            if (!archived) item(key = "backup-card") { NotesBackupCard(vm) }
            items(list.orEmpty(), key = { it.id }) { n ->
                Surface(onClick = { editing = n.id }, shape = MaterialTheme.shapes.large, color = Portfolio.colors.surface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Portfolio.colors.border), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(n.title.ifBlank { RichText.plain(n.body).lineSequence().firstOrNull().orEmpty().ifBlank { "Untitled" } },
                                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (n.pinned) Icon(Icons.Filled.PushPin, "Pinned", Modifier.size(16.dp), tint = Portfolio.colors.primary)
                        }
                        val preview = RichText.plain(n.body).trim()
                        if (preview.isNotEmpty()) Text(preview, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(listOf(n.category, ago(n.updatedAt)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
    }
}

@OptIn(FlowPreview::class)
@Composable
private fun NoteEditor(initialId: Long, vm: NotesViewModel, host: ToolHost, onClose: () -> Unit) {
    var id by rememberSaveable { mutableStateOf(initialId) }
    var loaded by rememberSaveable { mutableStateOf(initialId == 0L) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by remember { mutableStateOf(TextFieldValue("")) }
    var category by rememberSaveable { mutableStateOf("") }
    var pinned by rememberSaveable { mutableStateOf(false) }
    var archived by rememberSaveable { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(initialId) {
        if (initialId != 0L && !loaded) vm.get(initialId)?.let { n ->
            title = n.title; body = TextFieldValue(n.body); category = n.category; pinned = n.pinned; archived = n.archived
        }
        loaded = true
    }
    // Auto-save 600 ms after the last keystroke.
    LaunchedEffect(loaded) {
        if (!loaded) return@LaunchedEffect
        snapshotFlow { Triple(title, body.text, category) }.drop(1).debounce(600).collect { (t, b, c) -> id = vm.save(id, t, b, c) }
    }
    fun close() { scope.launch { vm.save(id, title, body.text, category); onClose() } }
    BackHandler { close() }
    if (!loaded) return

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { preview = !preview }) { Icon(if (preview) Icons.Outlined.Edit else Icons.Outlined.Visibility, if (preview) "Edit" else "Preview") }
            if (!preview) {
                FormatButton(Icons.Outlined.FormatBold, "Bold") { body = wrap(body, "**") }
                FormatButton(Icons.Outlined.FormatItalic, "Italic") { body = wrap(body, "_") }
                FormatButton(Icons.Outlined.FormatStrikethrough, "Strikethrough") { body = wrap(body, "~~") }
                FormatButton(Icons.Outlined.Title, "Heading") { body = prefix(body, "# ") }
                FormatButton(Icons.AutoMirrored.Outlined.FormatListBulleted, "Bullet list") { body = prefix(body, "- ") }
                FormatButton(Icons.Outlined.CheckBox, "Checklist item") { body = prefix(body, "[ ] ") }
            }
            Box(Modifier.weight(1f))
            if (id != 0L) {
                IconButton(onClick = { pinned = !pinned; vm.setPinned(id, pinned) }) { Icon(if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, if (pinned) "Unpin" else "Pin") }
                IconButton(onClick = { scope.launch { vm.save(id, title, body.text, category); vm.setArchived(id, !archived); onClose() } }) {
                    Icon(if (archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, if (archived) "Unarchive" else "Archive")
                }
                IconButton(onClick = { host.share(listOf(title, RichText.plain(body.text)).filter { it.isNotBlank() }.joinToString("\n\n"), title.ifBlank { "Note" }) }) { Icon(Icons.Outlined.Share, "Share note") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete note") }
            }
        }
        HorizontalDivider(color = Portfolio.colors.border)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicTextField(title, { title = it }, textStyle = MaterialTheme.typography.headlineSmall.copy(color = Portfolio.colors.textPrimary),
                cursorBrush = SolidColor(Portfolio.colors.primary), modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner -> if (title.isEmpty()) Text("Title", style = MaterialTheme.typography.headlineSmall, color = Portfolio.colors.textSecondary); inner() })
            InputField(category, { category = it }, "Category (optional)")
            if (preview) {
                body.text.lines().forEachIndexed { i, line ->
                    val isTask = line.startsWith("[ ] ") || line.startsWith("[x] ", true)
                    Text(RichText.render(line), style = MaterialTheme.typography.bodyLarge,
                        modifier = if (isTask) Modifier.fillMaxWidth().clickable { body = TextFieldValue(RichText.toggleTask(body.text, i)) } else Modifier)
                }
            } else {
                BasicTextField(body, { body = it }, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Portfolio.colors.textPrimary),
                    cursorBrush = SolidColor(Portfolio.colors.primary), modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp),
                    decorationBox = { inner -> if (body.text.isEmpty()) Text("Start writing…  (**bold**, _italic_, - list, [ ] task)", color = Portfolio.colors.textSecondary); inner() })
            }
        }
    }
    if (confirmDelete) ConfirmationDialog("Delete note?", "This permanently deletes the note.", "Delete", { vm.delete(id); onClose() }, { confirmDelete = false }, destructive = true)
}

@Composable
private fun FormatButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) { Icon(icon, label) }

private fun wrap(v: TextFieldValue, marker: String): TextFieldValue {
    val (text, sel) = RichText.wrap(v.text, v.selection.start, v.selection.end, marker)
    return TextFieldValue(text, TextRange(sel.first, sel.last))
}
private fun prefix(v: TextFieldValue, p: String): TextFieldValue {
    val (text, cursor) = RichText.toggleLinePrefix(v.text, v.selection.start, p)
    return TextFieldValue(text, TextRange(cursor))
}

// ================================================================ Sticky Notes

/** Pastel note colours; all keep the dark text above 7:1 contrast. Index stored in the database. */
val StickyColors = listOf(Color(0xFFFFF3B0), Color(0xFFFFD6D6), Color(0xFFD7F5DD), Color(0xFFD6E6FF), Color(0xFFEBDDFF), Color(0xFFFFE2C2))
val StickyText = Color(0xFF1F2430)

@HiltViewModel
class StickyViewModel @Inject constructor(private val db: LifeDatabase, @ApplicationContext private val context: Context) : ViewModel() {
    val notes = db.sticky().all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private fun refreshWidget() = viewModelScope.launch { runCatching { StickyNotesWidget().updateAll(context) } }
    fun save(n: StickyNoteEntity) = viewModelScope.launch { db.sticky().upsert(n.copy(updatedAt = System.currentTimeMillis())); refreshWidget() }
    fun delete(id: Long) = viewModelScope.launch { db.sticky().delete(id); refreshWidget() }
}

@Composable
internal fun StickyNotesScreen(host: ToolHost, vm: StickyViewModel = hiltViewModel()) {
    val notes by vm.notes.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<StickyNoteEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<Long?>(null) }
    WithFab("New sticky", onAdd = { editing = StickyNoteEntity(text = "", color = 0, updatedAt = 0) }) {
        val list = notes ?: return@WithFab
        if (list.isEmpty()) {
            EmptyState("No sticky notes", "Quick coloured notes. Pin one and add the “Sticky notes” widget to your home screen to see it there.", icon = Icons.Outlined.StickyNote2)
            return@WithFab
        }
        LazyVerticalGrid(GridCells.Adaptive(160.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { n ->
                Surface(onClick = { editing = n }, shape = MaterialTheme.shapes.medium, color = StickyColors[n.color.coerceIn(StickyColors.indices)], modifier = Modifier.heightIn(min = 120.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        if (n.pinned) Icon(Icons.Filled.PushPin, "Pinned", Modifier.size(16.dp).align(Alignment.End), tint = StickyText)
                        Text(n.text, color = StickyText, style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    editing?.let { n ->
        var text by remember(n.id) { mutableStateOf(n.text) }
        var color by remember(n.id) { mutableStateOf(n.color) }
        var pinned by remember(n.id) { mutableStateOf(n.pinned) }
        BottomSheet(onDismiss = { editing = null }, title = if (n.id == 0L) "New sticky note" else "Edit sticky note") {
            InputField(text, { text = it.take(500) }, "Note", singleLine = false, minLines = 3, supporting = "${text.length}/500")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StickyColors.forEachIndexed { i, c ->
                    Box(Modifier.size(36.dp).background(c, CircleShape).clickable { color = i }
                        .then(if (i == color) Modifier.background(Color.Black.copy(alpha = 0.12f), CircleShape) else Modifier),
                        contentAlignment = Alignment.Center) { if (i == color) Text("✓", color = StickyText) }
                }
            }
            com.yourstudio.shared.designsystem.component.SwitchRow("Pin (shows first, and on the widget)", pinned, { pinned = it })
            PrimaryButton("Save", enabled = text.isNotBlank(), onClick = { vm.save(n.copy(text = text.trim(), color = color, pinned = pinned)); editing = null })
            if (n.id != 0L) com.yourstudio.shared.designsystem.component.SecondaryButton("Delete", { confirmDelete = n.id; editing = null }, Modifier.fillMaxWidth(), icon = Icons.Outlined.DeleteOutline)
        }
    }
    confirmDelete?.let { id -> ConfirmationDialog("Delete sticky note?", "This permanently deletes it.", "Delete", { vm.delete(id) }, { confirmDelete = null }, destructive = true) }
    @Suppress("UNUSED_EXPRESSION") host
}

// ---------------------------------------------------------------- cloud sync

@Composable
private fun NotesSyncCard(vm: NotesViewModel) {
    val code by vm.syncCode.collectAsStateWithLifecycle()
    val message by vm.syncMessage.collectAsStateWithLifecycle()
    val busy by vm.syncBusy.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) } // "start" | "join" | "show" | "stop"
    var typed by rememberSaveable { mutableStateOf("") }
    var fresh by rememberSaveable { mutableStateOf("") }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    Surface(shape = MaterialTheme.shapes.large, color = Portfolio.colors.surfaceMuted, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(if (code == null) "Sync notes between phones" else "Cloud sync is on", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            Text(
                if (code == null) "Keep notes the same on all your phones. Notes are encrypted on the phone before upload; only phones with your sync code can read them. No account needed."
                else "Notes sync when you open them and after each change. Use the same sync code on your other phones.",
                style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary, modifier = Modifier.padding(vertical = 6.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (code == null) {
                    com.yourstudio.shared.designsystem.component.SecondaryButton("Turn on", { fresh = com.yourstudio.lifeorganizer.domain.NotesSync.newCode(); dialog = "start" })
                    com.yourstudio.shared.designsystem.component.SecondaryButton("I have a code", { typed = ""; dialog = "join" })
                } else {
                    com.yourstudio.shared.designsystem.component.SecondaryButton("Sync now", { vm.sync() }, enabled = !busy)
                    com.yourstudio.shared.designsystem.component.SecondaryButton("Sync code", { dialog = "show" })
                    com.yourstudio.shared.designsystem.component.SecondaryButton("Turn off", { dialog = "stop" })
                }
            }
            message?.let { m -> Text(m, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp).clickable { vm.syncMessage.value = null }) }
        }
    }
    when (dialog) {
        "start", "show" -> {
            val shown = if (dialog == "start") fresh else code.orEmpty()
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(if (dialog == "start") "Your sync code" else "Sync code") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(com.yourstudio.lifeorganizer.domain.NotesSync.pretty(shown), style = MaterialTheme.typography.titleMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
                        Text("Enter this code on your other phones with “I have a code”. Anyone with it can read your notes, and it can't be recovered: keep a copy somewhere safe.",
                            style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { if (dialog == "start") vm.startSync(shown); dialog = null }) { Text(if (dialog == "start") "Start syncing" else "Done") }
                },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(shown)) }) { Text("Copy") } },
            )
        }
        "join" -> {
            val valid = com.yourstudio.lifeorganizer.domain.NotesSync.normalise(typed)
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Enter your sync code") },
                text = {
                    com.yourstudio.shared.designsystem.component.InputField(typed, { typed = it }, "Sync code", keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii,
                        supporting = "From “Sync code” on your other phone. Notes on this phone are added to the synced ones.",
                        error = if (typed.isNotBlank() && valid == null) "That code isn't complete" else null)
                },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { valid?.let(vm::startSync); dialog = null }, enabled = valid != null) { Text("Join") } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { dialog = null }) { Text("Cancel") } },
            )
        }
        "stop" -> androidx.compose.material3.AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Turn off sync?") },
            text = { Text("Notes stay on this phone. Changes here will no longer reach your other phones.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.stopSync(); dialog = null }) { Text("Turn off") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
    }
}

// ---------------------------------------------------------------- encrypted backup

@Composable
private fun NotesBackupCard(vm: NotesViewModel) {
    val message by vm.backupMessage.collectAsStateWithLifecycle()
    val busy by vm.backupBusy.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf<String?>(null) } // "export" | "import"
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<CharArray?>(null) }
    val create = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pw = pending; pending = null
        if (uri != null && pw != null) vm.exportBackup(uri, pw)
    }
    val open = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        val pw = pending; pending = null
        if (uri != null && pw != null) vm.importBackup(uri, pw)
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = Portfolio.colors.surfaceMuted, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
                Text("Back up notes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(if (expanded) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = Portfolio.colors.primary)
            }
            if (expanded) {
                Text("Save a password-protected backup file, for example to Drive, and restore it on any phone.",
                    style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary, modifier = Modifier.padding(vertical = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.yourstudio.shared.designsystem.component.SecondaryButton("Save backup", { password = ""; confirm = ""; asking = "export" }, enabled = !busy)
                    com.yourstudio.shared.designsystem.component.SecondaryButton("Restore", { password = ""; asking = "import" }, enabled = !busy)
                }
            }
            message?.let { m ->
                Text(m, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp).clickable { vm.backupMessage.value = null })
            }
        }
    }
    val mode = asking ?: return
    val export = mode == "export"
    val short = password.length < com.yourstudio.lifeorganizer.domain.NotesBackup.MIN_PASSWORD
    val mismatch = export && confirm != password
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { asking = null },
        title = { Text(if (export) "Protect the backup" else "Backup password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                com.yourstudio.shared.designsystem.component.InputField(password, { password = it }, "Password", keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                    supporting = if (export) "At least ${com.yourstudio.lifeorganizer.domain.NotesBackup.MIN_PASSWORD} characters. It can't be recovered if you forget it." else null)
                if (export) com.yourstudio.shared.designsystem.component.InputField(confirm, { confirm = it }, "Type it again", keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                    error = if (confirm.isNotEmpty() && mismatch) "Passwords don't match" else null)
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                pending = password.toCharArray(); asking = null; password = ""; confirm = ""
                if (export) create.launch("notes-backup-${java.time.LocalDate.now()}.lonotes") else open.launch(arrayOf("*/*"))
            }, enabled = !short && !mismatch) { Text(if (export) "Choose where to save" else "Choose the file") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { asking = null }) { Text("Cancel") } },
    )
}
