package com.yourstudio.lifeorganizer.tools

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.yourstudio.lifeorganizer.data.DocumentEntity
import com.yourstudio.lifeorganizer.data.FileStore
import com.yourstudio.lifeorganizer.data.LifeDatabase
import com.yourstudio.lifeorganizer.data.VoiceNoteEntity
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

internal fun clock(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }
private fun stamp() = SimpleDateFormat("d MMM yyyy, HH.mm", Locale.getDefault()).format(Date())

// ================================================================ Document Scanner

@HiltViewModel
class DocumentsViewModel @Inject constructor(private val db: LifeDatabase, private val files: FileStore, @ApplicationContext private val context: Context) : ViewModel() {
    val documents = db.files().documents().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Full-featured scanner from Play services: edge detection, crop, perspective fix, filters, multi-page; runs on the device. */
    suspend fun startIntent(activity: Activity) = GmsDocumentScanning.getClient(
        GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(30)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build(),
    ).getStartScanIntent(activity).await()

    fun save(result: GmsDocumentScanningResult, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        val pdf = result.pdf ?: return@launch onDone(false)
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val name = "Scan ${stamp()}"
                val fileName = "scan-${System.currentTimeMillis()}.pdf"
                files.copyIn(pdf.uri, files.documentFile(fileName))
                db.files().insertDocument(DocumentEntity(name = name, fileName = fileName, pages = pdf.pageCount, createdAt = System.currentTimeMillis()))
            }.isSuccess
        }
        onDone(ok)
    }

    fun rename(d: DocumentEntity, name: String) = viewModelScope.launch { db.files().updateDocument(d.copy(name = name)) }
    fun delete(d: DocumentEntity) = viewModelScope.launch { withContext(Dispatchers.IO) { files.documentFile(d.fileName).delete() }; db.files().deleteDocument(d.id) }
    fun open(d: DocumentEntity) = runCatching { context.startActivity(files.viewIntent(files.documentFile(d.fileName), "application/pdf")) }.isSuccess
    fun share(d: DocumentEntity) = context.startActivity(files.shareIntent(files.documentFile(d.fileName), "application/pdf", d.name))
    fun sizeKb(d: DocumentEntity) = files.documentFile(d.fileName).length() / 1024
}

@Composable
internal fun DocumentScannerScreen(host: ToolHost, vm: DocumentsViewModel = hiltViewModel()) {
    val docs by vm.documents.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<DocumentEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<DocumentEntity?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.let { result ->
            vm.save(result) { ok -> host.toast(if (ok) "Document saved" else "Couldn't save the scan") }
        }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            PrimaryButton("Scan a document", icon = Icons.Outlined.DocumentScanner, enabled = activity != null, onClick = {
                scope.launch {
                    error = null
                    runCatching { vm.startIntent(activity!!) }
                        .onSuccess { launcher.launch(IntentSenderRequest.Builder(it).build()) }
                        .onFailure { error = "The scanner isn't available. It needs Google Play services and downloads once on first use — check your connection and try again." }
                }
            })
        }
        item { InfoBanner("Finds the page edges, straightens and crops it, and lets you add filters and more pages. Scanning happens on your phone; PDFs are kept privately in the app until you share them.") }
        error?.let { item { InfoBanner(it, tone = BannerTone.Error) } }
        val list = docs.orEmpty()
        if (docs != null && list.isEmpty()) item { EmptyState("No scanned documents", "Scan receipts, notes or forms into PDFs.", icon = Icons.Outlined.DocumentScanner) }
        if (list.isNotEmpty()) item { SectionTitle("Your documents") }
        items(list, key = { it.id }) { d ->
            PortfolioCard(Modifier.fillMaxWidth()) {
                Text(d.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${d.pages} page${if (d.pages == 1) "" else "s"} · ${vm.sizeKb(d)} KB · ${ago(d.createdAt)}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                Row {
                    IconButton(onClick = { if (!vm.open(d)) host.toast("No app on this phone can open PDFs") }) { Icon(Icons.Outlined.OpenInNew, "Open ${d.name}") }
                    IconButton(onClick = { vm.share(d) }) { Icon(Icons.Outlined.Share, "Share ${d.name}") }
                    IconButton(onClick = { renaming = d }) { Icon(Icons.Outlined.Edit, "Rename ${d.name}") }
                    IconButton(onClick = { confirmDelete = d }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${d.name}") }
                }
            }
        }
    }
    renaming?.let { d -> NameSheet("Rename document", "Name", d.name, { renaming = null }) { vm.rename(d, it); renaming = null } }
    confirmDelete?.let { d -> ConfirmationDialog("Delete “${d.name}”?", "The PDF is deleted from this phone.", "Delete", { vm.delete(d) }, { confirmDelete = null }, destructive = true) }
}

// ================================================================ Voice Notes

enum class RecState { Idle, Recording, Paused }

@HiltViewModel
class VoiceViewModel @Inject constructor(private val db: LifeDatabase, private val files: FileStore, @ApplicationContext private val context: Context) : ViewModel() {
    val notes = db.files().voiceNotes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _state = MutableStateFlow(RecState.Idle); val state = _state.asStateFlow()
    private val _elapsed = MutableStateFlow(0L); val elapsed = _elapsed.asStateFlow()
    private val _playingId = MutableStateFlow<Long?>(null); val playingId = _playingId.asStateFlow()
    private val _progress = MutableStateFlow(0f); val progress = _progress.asStateFlow()
    private val _paused = MutableStateFlow(false); val playbackPaused = _paused.asStateFlow()

    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var accumulated = 0L
    private var segmentStart = 0L
    private var ticker: Job? = null
    private var player: MediaPlayer? = null
    private var progressJob: Job? = null

    fun start(): Boolean {
        stopPlayback()
        val f = files.voiceFile("voice-${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44_100); r.setAudioEncodingBitRate(96_000)
            r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            recorder = r; file = f; accumulated = 0; segmentStart = SystemClock.elapsedRealtime()
            _state.value = RecState.Recording; tick(); true
        } catch (e: Exception) { r.release(); f.delete(); false }
    }

    fun pause() { if (_state.value != RecState.Recording) return; recorder?.pause(); accumulated += SystemClock.elapsedRealtime() - segmentStart; _state.value = RecState.Paused }
    fun resume() { if (_state.value != RecState.Paused) return; recorder?.resume(); segmentStart = SystemClock.elapsedRealtime(); _state.value = RecState.Recording }

    /** Stops and saves. Recordings shorter than half a second are discarded. */
    fun stop() {
        val r = recorder ?: return
        val f = file
        if (_state.value == RecState.Recording) accumulated += SystemClock.elapsedRealtime() - segmentStart
        val duration = accumulated
        val ok = runCatching { r.stop() }.isSuccess
        r.release(); recorder = null; file = null; ticker?.cancel(); _state.value = RecState.Idle; _elapsed.value = 0
        if (f == null) return
        if (!ok || duration < 500) { f.delete(); return }
        viewModelScope.launch { db.files().insertVoice(VoiceNoteEntity(name = "Voice note ${stamp()}", fileName = f.name, durationMs = duration, createdAt = System.currentTimeMillis())) }
    }

    private fun tick() { ticker?.cancel(); ticker = viewModelScope.launch { while (true) { _elapsed.value = accumulated + if (_state.value == RecState.Recording) SystemClock.elapsedRealtime() - segmentStart else 0; delay(200) } } }

    fun play(v: VoiceNoteEntity) {
        if (_playingId.value == v.id && player != null) { // toggle pause/resume
            if (player!!.isPlaying) { player!!.pause(); _paused.value = true } else { player!!.start(); _paused.value = false }
            return
        }
        stopPlayback()
        val p = MediaPlayer()
        try { p.setDataSource(files.voiceFile(v.fileName).absolutePath); p.prepare(); p.start() } catch (e: Exception) { p.release(); return }
        p.setOnCompletionListener { stopPlayback() }
        player = p; _playingId.value = v.id; _paused.value = false
        progressJob = viewModelScope.launch { while (true) { player?.let { if (it.duration > 0) _progress.value = it.currentPosition / it.duration.toFloat() }; delay(200) } }
    }

    fun stopPlayback() { progressJob?.cancel(); player?.release(); player = null; _playingId.value = null; _progress.value = 0f; _paused.value = false }

    fun rename(v: VoiceNoteEntity, name: String) = viewModelScope.launch { db.files().updateVoice(v.copy(name = name)) }
    fun delete(v: VoiceNoteEntity) = viewModelScope.launch {
        if (_playingId.value == v.id) stopPlayback()
        withContext(Dispatchers.IO) { files.voiceFile(v.fileName).delete() }; db.files().deleteVoice(v.id)
    }
    fun share(v: VoiceNoteEntity) = context.startActivity(files.shareIntent(files.voiceFile(v.fileName), "audio/mp4", v.name))

    override fun onCleared() { stop(); stopPlayback() }
}

@Composable
internal fun VoiceNotesScreen(host: ToolHost, vm: VoiceViewModel = hiltViewModel()) {
    val notes by vm.notes.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val elapsed by vm.elapsed.collectAsStateWithLifecycle()
    val playingId by vm.playingId.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val playbackPaused by vm.playbackPaused.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var rationale by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<VoiceNoteEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<VoiceNoteEntity?>(null) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { if (!vm.start()) host.toast("Couldn't start recording") } else host.toast("Microphone access is needed to record. You can allow it in system settings.")
    }
    fun record() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { if (!vm.start()) host.toast("Couldn't start recording") }
        else rationale = true
    }
    // Recording only while the app is on screen: leaving the app stops and saves it.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) { vm.stop(); vm.stopPlayback() } }
        lifecycle.addObserver(obs); onDispose { lifecycle.removeObserver(obs) }
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            PortfolioCard(Modifier.fillMaxWidth()) {
                Text(clock(elapsed), style = MaterialTheme.typography.displaySmall.merge(NumericStyle), modifier = Modifier.align(Alignment.CenterHorizontally))
                Text(when (state) { RecState.Idle -> "Ready to record"; RecState.Recording -> "Recording…"; RecState.Paused -> "Paused" },
                    color = if (state == RecState.Recording) Portfolio.colors.errorText else Portfolio.colors.textSecondary, modifier = Modifier.align(Alignment.CenterHorizontally))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (state) {
                        RecState.Idle -> PrimaryButton("Record", ::record, Modifier.weight(1f), icon = Icons.Outlined.Mic)
                        RecState.Recording -> { SecondaryButton("Pause", vm::pause, Modifier.weight(1f), icon = Icons.Outlined.Pause); PrimaryButton("Stop & save", vm::stop, Modifier.weight(1f), icon = Icons.Outlined.Stop) }
                        RecState.Paused -> { SecondaryButton("Resume", vm::resume, Modifier.weight(1f), icon = Icons.Outlined.FiberManualRecord); PrimaryButton("Stop & save", vm::stop, Modifier.weight(1f), icon = Icons.Outlined.Stop) }
                    }
                }
            }
        }
        item { InfoBanner("Recordings are stored privately on this phone. Recording stops and saves if you leave the app.") }
        val list = notes.orEmpty()
        if (notes != null && list.isEmpty()) item { EmptyState("No voice notes", "Tap Record to capture a thought, a reminder or a meeting.", icon = Icons.Outlined.Mic) }
        if (list.isNotEmpty()) item { SectionTitle("Recordings") }
        items(list, key = { it.id }) { v ->
            val playing = playingId == v.id
            Surface(shape = MaterialTheme.shapes.medium, color = Portfolio.colors.surface, border = BorderStroke(1.dp, Portfolio.colors.border)) {
                Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { vm.play(v) }, enabled = state == RecState.Idle) {
                            Icon(if (playing && !playbackPaused) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (playing && !playbackPaused) "Pause ${v.name}" else "Play ${v.name}")
                        }
                        Column(Modifier.weight(1f)) {
                            Text(v.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(clock(v.durationMs), style = MaterialTheme.typography.labelMedium.merge(NumericStyle), color = Portfolio.colors.textSecondary)
                        }
                        IconButton(onClick = { renaming = v }) { Icon(Icons.Outlined.Edit, "Rename") }
                        IconButton(onClick = { vm.share(v) }) { Icon(Icons.Outlined.Share, "Share") }
                        IconButton(onClick = { confirmDelete = v }) { Icon(Icons.Outlined.DeleteOutline, "Delete") }
                    }
                    if (playing) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), color = Portfolio.colors.primary, trackColor = Portfolio.colors.surfaceMuted)
                }
            }
        }
    }
    if (rationale) ConfirmationDialog("Allow the microphone?", "Voice Notes records only while you're on this screen and you tap Record. Recordings stay on your phone.", "Continue",
        { micPermission.launch(Manifest.permission.RECORD_AUDIO) }, { rationale = false })
    renaming?.let { v -> NameSheet("Rename recording", "Name", v.name, { renaming = null }) { vm.rename(v, it); renaming = null } }
    confirmDelete?.let { v -> ConfirmationDialog("Delete recording?", "“${v.name}” is deleted from this phone.", "Delete", { vm.delete(v) }, { confirmDelete = null }, destructive = true) }
}
