package com.yourstudio.filemaster.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.yourstudio.shared.commonui.AppDataEraser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Name, size and type of a picked document. */
data class PickedFile(val uri: Uri, val name: String, val size: Long, val mime: String)

/**
 * Results are first written to the app's private cache (`cache/output`). They leave the app only
 * when the user taps Share (FileProvider) or Save (a location they pick with the system picker).
 */
@Singleton
class OutputStore @Inject constructor(@ApplicationContext private val context: Context) {
    val resolver: ContentResolver get() = context.contentResolver
    val dir: File get() = File(context.cacheDir, "output").apply { mkdirs() }
    private val cameraDir: File get() = File(context.cacheDir, "camera").apply { mkdirs() }

    /** A new empty output file; a short random folder keeps the user's chosen name intact. */
    fun newFile(name: String): File = File(File(dir, UUID.randomUUID().toString().take(8)).apply { mkdirs() }, safeName(name))

    fun newCameraTarget(): Pair<File, Uri> = File(cameraDir, "photo-${UUID.randomUUID()}.jpg").let { it to uriFor(it) }

    fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)

    fun shareIntent(files: List<File>, mime: String): Intent {
        val uris = ArrayList(files.map(::uriFor))
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        send.setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Copies [file] to a location the user created with the system "Save as" picker. */
    suspend fun saveTo(file: File, target: Uri) = withContext(Dispatchers.IO) {
        resolver.openOutputStream(target, "w")!!.use { out -> file.inputStream().use { it.copyTo(out) } }
    }

    /** Copies several files into a folder the user picked. Existing names get " (1)" etc. from the provider. */
    suspend fun saveAllTo(files: List<File>, tree: Uri, mime: String): Int = withContext(Dispatchers.IO) {
        val folder = DocumentFile.fromTreeUri(context, tree) ?: error("Can't open that folder")
        files.count { f ->
            val doc = folder.createFile(mime, f.nameWithoutExtension) ?: return@count false
            resolver.openOutputStream(doc.uri, "w")!!.use { out -> f.inputStream().use { it.copyTo(out) } }
            true
        }
    }

    fun describe(uri: Uri): PickedFile {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        return PickedFile(uri, name, size, resolver.getType(uri) ?: "application/octet-stream")
    }

    fun clear() { dir.deleteRecursively(); cameraDir.deleteRecursively() }
    fun clearCamera() { cameraDir.listFiles()?.forEach { it.delete() } }

    companion object {
        fun safeName(name: String): String = name.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_").trim().take(120).ifBlank { "file" }
        fun baseName(name: String) = name.substringBeforeLast('.', name)
    }
}

/** "Delete all my data": saved texts, folder access the app was given, and every cached result. */
@Singleton
class FileEraser @Inject constructor(
    private val db: FileDatabase,
    private val output: OutputStore,
    @ApplicationContext private val context: Context,
) : AppDataEraser {
    override suspend fun eraseAll() = withContext(Dispatchers.IO) {
        db.dao().allFolders().forEach { f ->
            runCatching { context.contentResolver.releasePersistableUriPermission(f.uri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        }
        db.clearAllTables()
        output.clear()
    }
}
