package com.yourstudio.filemaster.tools

import androidx.core.net.toUri
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.filemaster.data.FileDatabase
import com.yourstudio.filemaster.data.FolderEntity
import com.yourstudio.filemaster.data.OutputStore
import com.yourstudio.filemaster.domain.Candidate
import com.yourstudio.filemaster.domain.Duplicates
import com.yourstudio.filemaster.domain.Sizes
import com.yourstudio.filemaster.engine.DuplicateScanner
import com.yourstudio.filemaster.engine.Node
import com.yourstudio.filemaster.engine.SafEngine
import com.yourstudio.filemaster.engine.ScanFile
import com.yourstudio.filemaster.engine.WrongPassword
import com.yourstudio.filemaster.engine.ZipEngine
import com.yourstudio.filemaster.engine.ZipItem
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.ListRow
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SearchBar
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import javax.inject.Inject

internal fun iconFor(mime: String, isDir: Boolean): ImageVector = when {
    isDir -> Icons.Outlined.Folder
    mime.startsWith("image/") -> Icons.Outlined.Image
    mime.startsWith("video/") -> Icons.Outlined.VideoFile
    mime.startsWith("audio/") -> Icons.Outlined.AudioFile
    mime == "application/pdf" -> Icons.Outlined.PictureAsPdf
    mime.contains("zip") || mime.contains("compressed") || mime.contains("x-7z") || mime.contains("x-rar") -> Icons.Outlined.Archive
    mime.startsWith("text/") || mime.contains("document") || mime.contains("msword") || mime.contains("sheet") || mime.contains("presentation") -> Icons.Outlined.Description
    else -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

private enum class TypeFilter(val label: String, val test: (String) -> Boolean) {
    All("All", { true }), Docs("Documents", { it == "application/pdf" || it.startsWith("text/") || it.contains("document") || it.contains("sheet") || it.contains("presentation") || it.contains("msword") }),
    Images("Images", { it.startsWith("image/") }), Media("Audio & video", { it.startsWith("audio/") || it.startsWith("video/") }), Archives("Archives", { it.contains("zip") || it.contains("compressed") })
}

/** Folders granted through the system picker, kept across restarts. [context] is the application context (injected with @ApplicationContext). */
@SuppressLint("StaticFieldLeak")
abstract class FolderAccessViewModel(protected val context: Context, protected val db: FileDatabase) : WorkViewModel() {
    protected val saf = SafEngine(context.contentResolver)
    val folders = db.dao().folders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun addFolder(tree: Uri) = launchWork("Adding folder…") {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        db.dao().addFolder(FolderEntity(tree.toString(), saf.root(tree).name, System.currentTimeMillis()))
        Work.Idle
    }

    /** Gives the folder back: the app can no longer see it. Files are not touched. */
    fun forget(f: FolderEntity) = viewModelScope.launch {
        runCatching { context.contentResolver.releasePersistableUriPermission(f.uri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        db.dao().removeFolder(f.uri)
    }
}

@Composable
private fun FolderPicker(vm: FolderAccessViewModel, label: String = "Add a folder") {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::addFolder) }
    SecondaryButton(label, { pick.launch(null) }, Modifier.fillMaxWidth())
}

// ================================================================ 81 File Manager

/** A copy or move waiting for the user to choose where to paste. */
data class Clip(val node: Node, val parent: Node, val move: Boolean)

@HiltViewModel
class FileManagerViewModel @Inject constructor(@ApplicationContext context: Context, db: FileDatabase) : FolderAccessViewModel(context, db) {
    val stack = MutableStateFlow<List<Node>>(emptyList())
    val children = MutableStateFlow<List<Node>?>(null)
    val clip = MutableStateFlow<Clip?>(null)
    val searchResults = MutableStateFlow<List<Pair<Node, String>>?>(null)

    private fun reload() {
        val dir = stack.value.lastOrNull() ?: run { children.value = null; return }
        launchWork("Loading…") { children.value = saf.children(dir); Work.Idle }
    }

    fun openRoot(f: FolderEntity) = launchWork("Opening ${f.name}…") {
        stack.value = listOf(saf.root(f.uri.toUri())); searchResults.value = null
        children.value = saf.children(stack.value.last()); Work.Idle
    }
    fun enter(n: Node) { stack.value = stack.value + n; searchResults.value = null; reload() }
    fun up() { stack.value = stack.value.dropLast(1); searchResults.value = null; reload() }
    fun goTo(i: Int) { stack.value = stack.value.take(i + 1); searchResults.value = null; reload() }
    fun close() { stack.value = emptyList(); children.value = null; searchResults.value = null }

    private fun act(label: String, block: () -> Unit) = launchWork(label) { block(); children.value = stack.value.lastOrNull()?.let(saf::children); Work.Idle }

    fun newFolder(name: String) = stack.value.lastOrNull()?.let { dir -> act("Creating folder…") { saf.createFolder(dir, name.trim()) } }
    fun rename(n: Node, name: String) = act("Renaming…") { saf.rename(n, name.trim()) }
    fun delete(n: Node) = act("Deleting…") { saf.delete(n) }
    fun copy(n: Node) { clip.value = Clip(n, stack.value.last(), move = false) }
    fun cut(n: Node) { clip.value = Clip(n, stack.value.last(), move = true) }
    fun cancelClip() { clip.value = null }
    fun paste() {
        val c = clip.value ?: return
        val dest = stack.value.lastOrNull() ?: return
        act(if (c.move) "Moving ${c.node.name}…" else "Copying ${c.node.name}…") {
            if (c.node.isDir && stack.value.any { it.docId == c.node.docId && it.treeUri == c.node.treeUri }) throw IllegalArgumentException("A folder can't be copied into itself")
            if (c.move) saf.move(c.node, c.parent, dest) else saf.copy(c.node, dest)
            clip.value = null
        }
    }
    fun search(q: String) {
        val dir = stack.value.lastOrNull() ?: return
        if (q.isBlank()) { searchResults.value = null; return }
        launchWork("Searching “$q”…") {
            val ctx = kotlinx.coroutines.currentCoroutineContext()
            searchResults.value = saf.search(dir, q) { !ctx.isActive }; Work.Idle
        }
    }
}

@Composable
internal fun FileManagerScreen(host: ToolHost, vm: FileManagerViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val folders by vm.folders.collectAsStateWithLifecycle()
    val stack by vm.stack.collectAsStateWithLifecycle()
    val children by vm.children.collectAsStateWithLifecycle()
    val clip by vm.clip.collectAsStateWithLifecycle()
    val results by vm.searchResults.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(TypeFilter.All) }
    var actionsFor by remember { mutableStateOf<Node?>(null) }
    var renaming by remember { mutableStateOf<Node?>(null) }
    var deleting by remember { mutableStateOf<Node?>(null) }
    var creating by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf<FolderEntity?>(null) }
    BackHandler(enabled = stack.isNotEmpty()) { if (stack.size > 1) vm.up() else vm.close() }

    ToolBody("Browse folders you choose, and copy, move, rename, share or delete files. File Master only sees the folders you add here.") {
        if (stack.isEmpty()) {
            FolderPicker(vm)
            val list = folders.orEmpty()
            if (folders != null && list.isEmpty()) EmptyState("No folders yet", "Add a folder like Download or Documents. Android asks you to confirm access.", icon = Icons.Outlined.FolderOpen)
            list.forEach { f ->
                ItemCard({ vm.openRoot(f) }) {
                    Icon(Icons.Outlined.Folder, null, tint = Portfolio.colors.primary)
                    TitleBlock(f.name, "Added ${dateTime(f.addedAt)}")
                    IconButton(onClick = { forgetting = f }) { Icon(Icons.Outlined.Close, "Remove access to ${f.name}") }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth()) {
                TertiaryButton("All folders", vm::close)
                stack.forEachIndexed { i, n -> TertiaryButton("› " + n.name.take(16), { vm.goTo(i) }) }
            }
            SearchBar(query, { query = it; if (it.isBlank()) vm.search("") }, placeholder = "Search in ${stack.last().name}")
            TertiaryButton("Search", { vm.search(query) })
            clip?.let { c ->
                PortfolioCard(Modifier.fillMaxWidth()) {
                    Text("${if (c.move) "Moving" else "Copying"} “${c.node.name}”. Open the destination folder, then paste.", style = MaterialTheme.typography.bodyMedium)
                    Row { TertiaryButton("Paste here", vm::paste); TertiaryButton("Cancel", vm::cancelClip) }
                }
            }
            Row { TertiaryButton("New folder", { creating = true }); TertiaryButton("Refresh", { vm.goTo(stack.lastIndex) }) }
            ChipPicker(TypeFilter.entries, filter, { it.label }, { filter = it })
            val shown = (results?.map { it.first to it.second } ?: children.orEmpty().map { it to "" }).filter { (n, _) -> n.isDir || filter.test(n.mime) }
            if (results != null) Text("${results!!.size} found" + if (results!!.size >= 300) " (first 300)" else "", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            if (children != null && shown.isEmpty()) Text("Nothing here.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
            shown.take(1000).forEach { (n, path) ->
                ItemCard({ if (n.isDir) vm.enter(n) else openUri(context, n.uri, n.mime, host) }) {
                    Icon(iconFor(n.mime, n.isDir), null, tint = if (n.isDir) Portfolio.colors.primary else Portfolio.colors.textSecondary)
                    TitleBlock(n.name, listOfNotNull(path.takeIf { it.isNotEmpty() }, if (!n.isDir && n.size >= 0) Sizes.format(n.size) else null, dateTime(n.modified).takeIf { n.modified > 0 }).joinToString(" · "))
                    IconButton(onClick = { actionsFor = n }) { Icon(Icons.Outlined.MoreVert, "Actions for ${n.name}") }
                }
            }
            if (shown.size > 1000) Text("Showing the first 1,000 items. Use search to find others.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        }
        WorkPanel(work, OutputStore(context), host, vm::cancel, vm::dismiss)
    }

    actionsFor?.let { n ->
        BottomSheet({ actionsFor = null }, n.name) {
            Text(listOfNotNull(if (n.isDir) "Folder" else n.mime, if (!n.isDir && n.size >= 0) Sizes.format(n.size) else null, dateTime(n.modified).takeIf { n.modified > 0 }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            if (!n.isDir) ListRow("Open", onClick = { openUri(context, n.uri, n.mime, host); actionsFor = null })
            if (!n.isDir) ListRow("Share", onClick = {
                context.startSafely(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(n.mime).putExtra(Intent.EXTRA_STREAM, n.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), host); actionsFor = null
            })
            ListRow("Copy", subtitle = "Then open a folder and paste", onClick = { vm.copy(n); actionsFor = null })
            if (n.canDelete) ListRow("Move", subtitle = "Then open a folder and paste", onClick = { vm.cut(n); actionsFor = null })
            if (n.canRename) ListRow("Rename", onClick = { renaming = n; actionsFor = null })
            if (n.canDelete) ListRow("Delete", onClick = { deleting = n; actionsFor = null })
        }
    }
    renaming?.let { n ->
        var name by remember(n) { mutableStateOf(n.name) }
        BottomSheet({ renaming = null }, "Rename") {
            InputField(name, { name = it }, "New name", error = if (name.any { it in "/\\:*?\"<>|" }) "Can't contain / \\ : * ? \" < > |" else null)
            PrimaryButton("Rename", { vm.rename(n, name); renaming = null }, enabled = name.isNotBlank() && name != n.name && name.none { it in "/\\:*?\"<>|" })
        }
    }
    if (creating) {
        var name by remember { mutableStateOf("") }
        BottomSheet({ creating = false }, "New folder") {
            InputField(name, { name = it }, "Folder name")
            PrimaryButton("Create", { vm.newFolder(name); creating = false }, enabled = name.isNotBlank() && name.none { it in "/\\:*?\"<>|" })
        }
    }
    deleting?.let { n ->
        ConfirmationDialog("Delete “${n.name}”?", if (n.isDir) "The folder and everything in it will be deleted. This can't be undone." else "This file will be deleted from your phone. This can't be undone.",
            "Delete", { vm.delete(n) }, { deleting = null }, destructive = true)
    }
    forgetting?.let { f ->
        ConfirmationDialog("Remove ${f.name}?", "File Master stops having access to this folder. Nothing in it is deleted.", "Remove", { vm.forget(f) }, { forgetting = null })
    }
}

// ================================================================ 82 Duplicate File Finder

data class DupFile(val node: Node, val path: String)

@HiltViewModel
class DuplicatesViewModel @Inject constructor(@ApplicationContext context: Context, db: FileDatabase) : FolderAccessViewModel(context, db) {
    val groups = MutableStateFlow<List<List<DupFile>>?>(null)
    val selected = MutableStateFlow<Set<String>>(emptySet())
    val scannedFiles = MutableStateFlow(0)

    private fun id(n: Node) = n.treeUri.toString() + "|" + n.docId

    fun scan(roots: List<FolderEntity>) = launchWork("Looking through folders…") {
        selected.value = emptySet(); groups.value = null
        val ctx = kotlinx.coroutines.currentCoroutineContext()
        val cancelled = { !ctx.isActive }
        val all = roots.flatMap { f ->
            saf.walk(saf.root(f.uri.toUri()), cancelled) { path -> progress("Looking in $path…", null) }
        }.distinctBy { id(it.first) }
        scannedFiles.value = all.size
        val byId = all.associateBy { id(it.first) }
        if (cancelled()) return@launchWork Work.Idle
        val found = DuplicateScanner.scan(all.map { (n, _) -> ScanFile(id(n), n.size) { context.contentResolver.openInputStream(n.uri)!! } }, cancelled,
            progress = { done, total -> progress("Comparing files… $done of $total", if (total == 0) null else done / total.toFloat()) })
        groups.value = found.map { g -> g.map { c -> byId.getValue(c.id).let { (n, p) -> DupFile(n, p) } } }
        Work.Idle
    }

    fun toggle(f: DupFile) { val k = id(f.node); selected.value = if (k in selected.value) selected.value - k else selected.value + k }
    fun isSelected(f: DupFile) = id(f.node) in selected.value

    /** Ticks every copy except the oldest in each group. Nothing is deleted until the user confirms. */
    fun selectAllButOldest() {
        selected.value = groups.value.orEmpty().flatMap { g -> g.sortedBy { it.node.modified }.drop(1).map { id(it.node) } }.toSet()
    }
    fun clearSelection() { selected.value = emptySet() }

    fun deleteSelected() {
        val ids = selected.value
        launchWork("Deleting ${ids.size} files…") {
            val failed = mutableListOf<String>()
            val left = groups.value.orEmpty().map { g ->
                g.filter { f -> if (id(f.node) in ids) { runCatching { saf.delete(f.node) }.isFailure.also { if (it) failed += f.node.name } } else true }
            }.filter { it.size > 1 }
            groups.value = left; selected.value = emptySet()
            if (failed.isNotEmpty()) throw java.io.IOException("Couldn't delete: ${failed.joinToString()}")
            Work.Idle
        }
    }
}

@Composable
internal fun DuplicatesScreen(host: ToolHost, vm: DuplicatesViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val folders by vm.folders.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val scanned by vm.scannedFiles.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var chosen by rememberSaveable { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf(false) }

    ToolBody("Find files with exactly the same content, compared by a SHA-256 fingerprint, not just the name. Nothing is deleted unless you select it and confirm.") {
        val list = folders.orEmpty()
        SectionTitle("Folders to scan")
        list.forEach { f ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(f.uri in chosen, { chosen = if (it) chosen + f.uri else chosen - f.uri })
                Text(f.name, Modifier.weight(1f))
            }
        }
        FolderPicker(vm, if (list.isEmpty()) "Choose a folder" else "Add another folder")
        PrimaryButton("Find duplicates", { vm.scan(list.filter { it.uri in chosen }) }, enabled = chosen.any { c -> list.any { it.uri == c } } && work !is Work.Running)

        groups?.let { gs ->
            val wasted = Duplicates.wasted(gs.map { g -> g.map { Candidate(it.node.docId, it.node.size) } })
            InfoBanner(if (gs.isEmpty()) "No duplicates among $scanned files." else "${gs.size} groups of identical files among $scanned files · ${Sizes.format(wasted)} could be freed.",
                tone = if (gs.isEmpty()) BannerTone.Success else BannerTone.Info)
            if (gs.isNotEmpty()) Row { TertiaryButton("Select all but the oldest", vm::selectAllButOldest); TertiaryButton("Clear", vm::clearSelection) }
            gs.forEach { g ->
                SectionTitle("${g.size} copies · ${Sizes.format(g.first().node.size)} each")
                val keepOne = g.count { vm.isSelected(it) } >= g.size - 1
                g.forEach { f ->
                    val sel = vm.isSelected(f)
                    ItemCard({ openUri(context, f.node.uri, f.node.mime, host) }, selected = sel) {
                        Checkbox(sel, { vm.toggle(f) }, enabled = sel || !keepOne)
                        Icon(iconFor(f.node.mime, false), null, Modifier.size(20.dp), tint = Portfolio.colors.textSecondary)
                        TitleBlock(f.node.name, "${f.path} · ${dateTime(f.node.modified)}")
                    }
                }
                if (keepOne && g.size > 1) Text("One copy in each group always stays unselected, so you keep it.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary, modifier = Modifier.padding(start = 4.dp))
            }
            if (selected.isNotEmpty()) {
                val bytes = gs.flatten().filter { vm.isSelected(it) }.sumOf { it.node.size }
                PrimaryButton("Delete ${selected.size} selected (${Sizes.format(bytes)})", { confirm = true })
            }
        }
        WorkPanel(work, OutputStore(context), host, vm::cancel, vm::dismiss)
    }
    if (confirm) ConfirmationDialog("Delete ${selected.size} files?", "These copies will be permanently deleted from your phone. One copy of each file is kept. This can't be undone.",
        "Delete", vm::deleteSelected, { confirm = false }, destructive = true)
}

// ================================================================ 83 ZIP Extractor

@HiltViewModel
class ZipViewModel @Inject constructor(@ApplicationContext private val context: Context, val output: OutputStore) : WorkViewModel() {
    private var engine: ZipEngine? = null
    val name = MutableStateFlow<String?>(null)
    val items = MutableStateFlow<List<ZipItem>>(emptyList())
    val encrypted = MutableStateFlow(false)
    val selected = MutableStateFlow<Set<String>>(emptySet())
    val passwordError = MutableStateFlow<String?>(null)

    fun open(uri: Uri) = launchWork("Reading archive…") {
        engine?.close()
        val picked = output.describe(uri)
        val f = File(output.dir, "zip-${UUID.randomUUID()}.zip")
        output.resolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        val e = ZipEngine(f)
        val list = e.items()
        engine = e; name.value = picked.name; items.value = list; encrypted.value = list.any { it.encrypted }
        selected.value = list.filter { !it.isDir && it.safePath != null }.map { it.path }.toSet(); passwordError.value = null
        Work.Idle
    }

    fun toggle(p: String) { selected.value = if (p in selected.value) selected.value - p else selected.value + p }
    fun selectAll(on: Boolean) { selected.value = if (on) items.value.filter { !it.isDir && it.safePath != null }.map { it.path }.toSet() else emptySet() }

    /** Writes the selected entries into the folder the user picked, recreating sub-folders. */
    fun extract(tree: Uri, password: String) {
        val e = engine ?: return
        val paths = selected.value
        launchWork("Extracting…") {
            if (password.isNotEmpty()) e.setPassword(password)
            val root = DocumentFile.fromTreeUri(context, tree) ?: throw java.io.IOException("Can't open that folder")
            val dirs = mutableMapOf("" to root)
            fun dirFor(path: String): DocumentFile {
                if (path.isEmpty()) return root
                return dirs.getOrPut(path) {
                    val parent = dirFor(path.substringBeforeLast('/', ""))
                    val name = path.substringAfterLast('/')
                    parent.findFile(name)?.takeIf { it.isDirectory } ?: parent.createDirectory(name) ?: throw java.io.IOException("Couldn't create folder $name")
                }
            }
            var count = 0
            val ctx = kotlinx.coroutines.currentCoroutineContext()
            try {
                e.extract(paths, { path, input ->
                    val dir = dirFor(path.substringBeforeLast('/', ""))
                    val name = path.substringAfterLast('/')
                    val doc = dir.createFile("application/octet-stream", name) ?: throw java.io.IOException("Couldn't create $name")
                    context.contentResolver.openOutputStream(doc.uri, "w")!!.use { input.copyTo(it) }
                    count++
                }, { !ctx.isActive }) { done, total -> progress("Extracting… ${Sizes.format(done)} of ${Sizes.format(total)}", done / total.toFloat()) }
            } catch (w: WrongPassword) { passwordError.value = w.message; throw java.io.IOException(w.message) }
            passwordError.value = null
            Work.Done(emptyList(), "", "Extracted $count file${if (count == 1) "" else "s"} to ${root.name ?: "the folder"}")
        }
    }

    override fun onCleared() { engine?.close() }
}

@Composable
internal fun ZipScreen(host: ToolHost, vm: ZipViewModel = hiltViewModel()) {
    val name by vm.name.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val encrypted by vm.encrypted.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val pwError by vm.passwordError.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var password by rememberSaveable { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> password = ""; vm.open(u) } }
    val dest = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let { t -> vm.extract(t, password) } }
    ToolBody("Look inside ZIP files and extract all or some of their contents to a folder you choose. Password-protected ZIPs are supported.") {
        SecondaryButton(if (name == null) "Choose a ZIP file" else "Choose another ZIP", { pick.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }, Modifier.fillMaxWidth())
        name?.let { n ->
            val files = items.filter { !it.isDir }
            Text("$n · ${files.size} files · ${Sizes.format(files.sumOf { it.size })} unpacked", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
            if (encrypted) InputField(password, { password = it }, "Archive password", keyboardType = KeyboardType.Password, error = pwError)
            val unsafe = files.count { it.safePath == null }
            if (unsafe > 0) InfoBanner("$unsafe item${if (unsafe == 1) "" else "s"} with unsafe paths (like ../) will be skipped to protect your other files.", tone = BannerTone.Warning)
            Row { TertiaryButton("Select all", { vm.selectAll(true) }); TertiaryButton("Select none", { vm.selectAll(false) }) }
            files.take(500).forEach { z ->
                ItemCard({ if (z.safePath != null) vm.toggle(z.path) }, selected = z.path in selected) {
                    Checkbox(z.path in selected, { vm.toggle(z.path) }, enabled = z.safePath != null)
                    TitleBlock(z.path.substringAfterLast('/'), listOfNotNull(z.path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }, Sizes.format(z.size)).joinToString(" · "))
                    if (z.encrypted) Icon(Icons.Outlined.Lock, "Password-protected", Modifier.padding(end = 8.dp), tint = Portfolio.colors.textSecondary)
                }
            }
            if (files.size > 500) Text("Showing 500 of ${files.size} files. All selected files are extracted.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            PrimaryButton("Extract ${selected.size} file${if (selected.size == 1) "" else "s"} to…", { dest.launch(null) },
                enabled = selected.isNotEmpty() && (!encrypted || password.isNotEmpty()) && work !is Work.Running)
        }
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
    }
}

