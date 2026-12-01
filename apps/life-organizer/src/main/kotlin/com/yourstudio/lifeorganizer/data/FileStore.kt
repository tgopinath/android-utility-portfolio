package com.yourstudio.lifeorganizer.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-private storage for recordings and scanned PDFs (filesDir, not visible to other
 * apps). Files leave the app only when the user taps Share or Open, via FileProvider.
 */
@Singleton
class FileStore @Inject constructor(@ApplicationContext private val context: Context) {
    val voiceDir: File get() = File(context.filesDir, "voice").apply { mkdirs() }
    val documentsDir: File get() = File(context.filesDir, "documents").apply { mkdirs() }
    val shareDir: File get() = File(context.cacheDir, "shared").apply { mkdirs() }

    fun voiceFile(name: String) = File(voiceDir, name)
    fun documentFile(name: String) = File(documentsDir, name)

    fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)

    fun shareIntent(file: File, mime: String, title: String): Intent {
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uriFor(file)).putExtra(Intent.EXTRA_SUBJECT, title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun viewIntent(file: File, mime: String): Intent =
        Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(file), mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Copies content from a scanner/picker URI into private storage. */
    fun copyIn(uri: Uri, target: File) {
        context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
    }

    fun deleteAll() { voiceDir.deleteRecursively(); documentsDir.deleteRecursively(); shareDir.deleteRecursively() }
}
