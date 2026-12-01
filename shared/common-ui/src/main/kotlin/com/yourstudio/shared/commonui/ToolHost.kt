package com.yourstudio.shared.commonui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.core.content.getSystemService
import com.yourstudio.shared.core.tool.ToolDefinition

/**
 * What a tool screen can ask of the shared host. Tools stay free of navigation,
 * database and ad code.
 */
@Stable
interface ToolHost {
    val tool: ToolDefinition
    /** Payload of the history entry the user reopened, or null. */
    val restoredPayload: String?
    /** Saves a result to History (same inputs are de-duplicated). [announce] shows a "Saved" toast. */
    fun saveToHistory(summary: String, detail: String, payload: String, announce: Boolean = true)
    fun copy(label: String, text: String)
    fun share(text: String, subject: String? = null)
    fun toast(message: String)
}

/** Each app implements this to draw its tools. */
interface ToolContentProvider {
    @Composable
    fun Content(toolId: String, host: ToolHost)
}

/** Optional per-app hook so "Delete all data" also wipes the app's feature database and files. */
interface AppDataEraser {
    suspend fun eraseAll()
}

internal object SystemActions {
    fun copy(context: Context, label: String, text: String) {
        context.getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(label, text))
        // Android 13+ shows its own confirmation; older versions get a toast.
        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }

    fun share(context: Context, text: String, subject: String?) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        if (subject != null) send.putExtra(Intent.EXTRA_SUBJECT, subject)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
