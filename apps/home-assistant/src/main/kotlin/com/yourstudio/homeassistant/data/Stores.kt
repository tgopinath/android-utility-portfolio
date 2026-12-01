package com.yourstudio.homeassistant.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.waterStore by preferencesDataStore("water")

data class WaterSettings(
    val targetMl: Int = 2000,
    /** Quick-add buttons. */
    val cups: List<Int> = listOf(150, 250, 500),
    val remind: Boolean = false,
    val from: LocalTime = LocalTime.of(9, 0),
    val to: LocalTime = LocalTime.of(21, 0),
    val everyMinutes: Int = 120,
    /** No more reminders once today's target is reached. */
    val quietWhenDone: Boolean = true,
)

@Singleton
class WaterSettingsStore @Inject constructor(@ApplicationContext private val context: Context) {
    private object K {
        val target = intPreferencesKey("target_ml")
        val cups = stringPreferencesKey("cups")
        val remind = booleanPreferencesKey("remind")
        val from = stringPreferencesKey("from")
        val to = stringPreferencesKey("to")
        val every = intPreferencesKey("every_minutes")
        val quiet = booleanPreferencesKey("quiet_when_done")
    }

    val settings: Flow<WaterSettings> = context.waterStore.data.catch { emit(emptyPreferences()) }.map { p ->
        val d = WaterSettings()
        WaterSettings(
            targetMl = p[K.target] ?: d.targetMl,
            cups = p[K.cups]?.split(",")?.mapNotNull { it.toIntOrNull() }?.filter { it > 0 }?.takeIf { it.isNotEmpty() } ?: d.cups,
            remind = p[K.remind] ?: d.remind,
            from = p[K.from]?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: d.from,
            to = p[K.to]?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: d.to,
            everyMinutes = p[K.every] ?: d.everyMinutes,
            quietWhenDone = p[K.quiet] ?: d.quietWhenDone,
        )
    }

    suspend fun current() = settings.first()

    suspend fun save(s: WaterSettings) = context.waterStore.edit {
        it[K.target] = s.targetMl; it[K.cups] = s.cups.joinToString(","); it[K.remind] = s.remind
        it[K.from] = s.from.toString(); it[K.to] = s.to.toString(); it[K.every] = s.everyMinutes; it[K.quiet] = s.quietWhenDone
    }

    suspend fun clear() = context.waterStore.edit { it.clear() }
}

/**
 * Receipt photos and PDFs, copied into app-private storage so they survive the original
 * being deleted from the gallery. They leave the app only when the user taps Open or Share.
 */
@Singleton
class ReceiptStore @Inject constructor(@ApplicationContext private val context: Context) {
    val dir: File get() = File(context.filesDir, "receipts").apply { mkdirs() }
    private val cameraDir: File get() = File(context.cacheDir, "camera").apply { mkdirs() }

    fun file(name: String) = File(dir, name)
    fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)

    /** A fresh file the system camera app writes a receipt photo into. */
    fun newCameraTarget(): Pair<File, Uri> = File(cameraDir, "receipt-${UUID.randomUUID()}.jpg").let { it to uriFor(it) }

    /** Copies a picked or captured receipt in. Returns the stored file name and MIME type. */
    suspend fun importFrom(uri: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri) ?: if (uri.path?.endsWith(".jpg") == true) "image/jpeg" else "application/octet-stream"
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: if (mime == "image/jpeg") "jpg" else "bin"
        val name = "receipt-${UUID.randomUUID()}.$ext"
        context.contentResolver.openInputStream(uri)!!.use { input -> file(name).outputStream().use { input.copyTo(it) } }
        name to mime
    }

    fun delete(name: String?) { if (name != null) file(name).delete() }

    fun viewIntent(name: String, mime: String): Intent =
        Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(file(name)), mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    fun shareIntent(name: String, mime: String, title: String): Intent {
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uriFor(file(name))).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun deleteAll() { dir.deleteRecursively(); cameraDir.deleteRecursively() }
    fun clearCamera() { cameraDir.listFiles()?.forEach { it.delete() } }
}
