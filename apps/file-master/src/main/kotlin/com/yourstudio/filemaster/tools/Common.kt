package com.yourstudio.filemaster.tools

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.yourstudio.filemaster.data.OutputStore
import com.yourstudio.filemaster.domain.Sizes
import com.yourstudio.filemaster.engine.PasswordNeeded
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.theme.Portfolio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date

// ================================================================ background work

sealed interface Work {
    data object Idle : Work
    data class Running(val label: String, val progress: Float? = null) : Work
    data class Done(val files: List<File>, val mime: String, val summary: String) : Work
    data class Failed(val message: String, val needsPassword: Boolean = false) : Work
}

/**
 * One long-running job at a time per tool, off the main thread, cancellable, with readable errors.
 * The block returns [Work.Done] to show results, or [Work.Idle] to finish quietly (e.g. after opening a file).
 */
abstract class WorkViewModel : ViewModel() {
    private val _work = MutableStateFlow<Work>(Work.Idle)
    val work: StateFlow<Work> = _work
    private var job: Job? = null

    protected fun progress(label: String, p: Float?) { _work.value = Work.Running(label, p?.coerceIn(0f, 1f)) }

    protected fun launchWork(label: String, block: suspend () -> Work) {
        job?.cancel()
        _work.value = Work.Running(label)
        job = viewModelScope.launch {
            _work.value = try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: CancellationException) { Work.Idle
            } catch (e: java.util.concurrent.CancellationException) { Work.Idle
            } catch (e: PasswordNeeded) { Work.Failed(e.message ?: "Password needed", needsPassword = true)
            } catch (e: OutOfMemoryError) { Work.Failed("Not enough memory for this. Try fewer or smaller files.")
            } catch (e: IOException) { Work.Failed(e.message ?: "Couldn't read or write the file")
            } catch (e: IllegalArgumentException) { Work.Failed(e.message ?: "Check the options")
            } catch (e: SecurityException) { Work.Failed("Access to that file was lost. Pick it again.")
            } catch (e: Exception) { Work.Failed("Something went wrong: ${e.message ?: e.javaClass.simpleName}") }
        }
    }

    fun cancel() { job?.cancel(); _work.value = Work.Idle }
    fun dismiss() { if (_work.value !is Work.Running) _work.value = Work.Idle }
}

/** Progress, error, or the finished files with Share / Save / Open. */
@Composable
internal fun WorkPanel(work: Work, output: OutputStore, host: ToolHost, onCancel: () -> Unit, onDismiss: () -> Unit) {
    when (work) {
        Work.Idle -> Unit
        is Work.Running -> PortfolioCard(Modifier.fillMaxWidth()) {
            Text(work.label, style = MaterialTheme.typography.titleSmall)
            if (work.progress != null) LinearProgressIndicator(progress = { work.progress }, Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Portfolio.colors.primary)
            else LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Portfolio.colors.primary)
            TertiaryButton("Cancel", onCancel)
        }
        is Work.Failed -> PortfolioCard(Modifier.fillMaxWidth()) {
            InfoBanner(work.message, tone = BannerTone.Error)
            TertiaryButton("OK", onDismiss)
        }
        is Work.Done -> PortfolioCard(Modifier.fillMaxWidth()) {
            Text(work.summary, style = MaterialTheme.typography.titleSmall)
            if (work.files.size in 2..8) work.files.forEach { Text("• ${it.name} · ${Sizes.format(it.length())}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary) }
            OutputActions(work.files, work.mime, output, host)
            TertiaryButton("Done", onDismiss)
        }
    }
}

/** Share, Save (one file: "Save as"; several: into a folder) and Open. Nothing leaves the app unless tapped. */
@Composable
internal fun OutputActions(files: List<File>, mime: String, output: OutputStore, host: ToolHost) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saveOne = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        if (uri != null) scope.launch { runCatching { output.saveTo(files.first(), uri) }.onSuccess { host.toast("Saved") }.onFailure { host.toast("Couldn't save") } }
    }
    val saveMany = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) scope.launch { runCatching { output.saveAllTo(files, tree, mime) }.onSuccess { host.toast("Saved $it files") }.onFailure { host.toast("Couldn't save there") } }
    }
    if (files.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        SecondaryButton(if (files.size == 1) "Save" else "Save all", { if (files.size == 1) saveOne.launch(files.first().name) else saveMany.launch(null) }, Modifier.weight(1f))
        SecondaryButton("Share", { context.startSafely(output.shareIntent(files, mime), host) }, Modifier.weight(1f))
        if (files.size == 1) SecondaryButton("Open", {
            context.startSafely(Intent(Intent.ACTION_VIEW).setDataAndType(output.uriFor(files.first()), mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK), host)
        }, Modifier.weight(1f))
    }
}

internal fun Context.startSafely(intent: Intent, host: ToolHost) {
    try { startActivity(intent) } catch (_: ActivityNotFoundException) { host.toast("No app on this phone can open this") }
}

internal fun openUri(context: Context, uri: Uri, mime: String, host: ToolHost) =
    context.startSafely(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK), host)

// ================================================================ small UI pieces

@Composable
internal fun ItemCard(onClick: (() -> Unit)?, selected: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val color = if (selected) Portfolio.colors.primaryContainer else Portfolio.colors.surface
    val border = BorderStroke(1.dp, Portfolio.colors.border)
    val body: @Composable () -> Unit = { Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, content = content) }
    if (onClick != null) Surface(onClick = onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = color, border = border) { body() }
    else Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = color, border = border) { body() }
}

@Composable
internal fun RowScope.TitleBlock(title: String, subtitle: String?) {
    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
        if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
    }
}

/** A thumbnail loaded off the main thread; a grey box while loading or when it can't be made. */
@Composable
internal fun Thumb(key: Any, size: Dp = 56.dp, load: suspend () -> Bitmap?) {
    val bmp by produceState<Bitmap?>(null, key) { value = withContext(Dispatchers.IO) { runCatching { load() }.getOrNull() } }
    Box(Modifier.size(size).background(Portfolio.colors.surfaceMuted, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.size(size), contentScale = ContentScale.Fit) }
    }
}

@Composable
internal fun currentLocale(): java.util.Locale = LocalConfiguration.current.locales[0]

internal fun dateTime(ms: Long): String = if (ms <= 0) "—" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

/** Runs [onResume] now and every time the screen comes back. */
@Composable
internal fun OnResume(onResume: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(onResume)
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) latest() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

/** Moves the item at [from] one place up (-1) or down (+1). */
internal fun <T> List<T>.moved(from: Int, by: Int): List<T> {
    val to = from + by
    if (to !in indices) return this
    return toMutableList().also { val x = it.removeAt(from); it.add(to, x) }
}
