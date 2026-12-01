package com.yourstudio.lifeorganizer.tools

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.LocalGroceryStore
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.runtime.Composable
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolCategory
import com.yourstudio.shared.core.tool.ToolDefinition

object LifeOrganizerTools {
    val Notes = ToolCategory("notes", "Notes")
    val Plan = ToolCategory("plan", "Plan")
    val Lists = ToolCategory("lists", "Lists")
    val Utilities = ToolCategory("utilities", "Utilities")
    val categories = listOf(Notes, Plan, Lists, Utilities)

    val all = listOf(
        ToolDefinition("notes", "Quick Notes", "Notes with formatting, pins, categories and archive; saves as you type", Notes, Icons.AutoMirrored.Outlined.Notes,
            keywords = listOf("note", "memo", "write", "journal", "diary", "checklist", "archive"), featured = true),
        ToolDefinition("sticky", "Sticky Notes", "Colourful quick notes, with a home-screen widget", Notes, Icons.Outlined.StickyNote2,
            keywords = listOf("post-it", "postit", "widget", "colour", "color", "memo")),
        ToolDefinition("todo", "Daily To-Do", "Tasks with priorities, due dates and categories", Plan, Icons.Outlined.TaskAlt,
            keywords = listOf("task", "todo", "to do", "checklist", "due", "priority", "deadline"), featured = true),
        ToolDefinition("habits", "Habit Tracker", "Daily habits with streaks, a weekly view and monthly calendar", Plan, Icons.Outlined.Whatshot,
            keywords = listOf("habit", "streak", "routine", "goal", "daily", "track")),
        ToolDefinition("planner", "Daily Planner", "Hour-by-hour schedule and goals for each day", Plan, Icons.Outlined.EventNote,
            keywords = listOf("schedule", "timeline", "day", "agenda", "time block", "goals")),
        ToolDefinition("reminders", "Reminders", "One-time and repeating reminders with snooze", Plan, Icons.Outlined.NotificationsActive,
            keywords = listOf("remind", "alert", "notification", "recurring", "snooze", "alarm"), featured = true),
        ToolDefinition("shopping", "Shopping List", "Lists with quantities, prices and an estimated total", Lists, Icons.Outlined.ShoppingCart,
            keywords = listOf("buy", "shop", "list", "budget", "price", "store")),
        ToolDefinition("grocery", "Grocery Checklist", "Groceries by category, with frequently bought items", Lists, Icons.Outlined.LocalGroceryStore,
            keywords = listOf("kirana", "vegetables", "fruits", "dairy", "pantry", "staples", "groceries")),
        ToolDefinition("clipboard", "Clipboard Manager", "Save text snippets and copy them back with one tap", Utilities, Icons.Outlined.ContentPaste,
            keywords = listOf("copy", "paste", "clipboard", "snippet", "text")),
        ToolDefinition("textcount", "Text Counter", "Words, characters, sentences and reading time", Utilities, Icons.Outlined.TextFields,
            keywords = listOf("word count", "character", "letters", "count", "essay", "reading time")),
        ToolDefinition("password", "Password Generator", "Strong random passwords, made on your phone", Utilities, Icons.Outlined.Password,
            keywords = listOf("password", "secure", "random", "passphrase", "generate", "security")),
        ToolDefinition("qrgen", "QR Code Generator", "QR codes for text, links, Wi-Fi, contacts, email and phone", Utilities, Icons.Outlined.QrCode2,
            keywords = listOf("qr", "code", "wifi", "share", "link", "vcard", "generate")),
        ToolDefinition("qrscan", "QR Scanner", "Scan QR codes and barcodes from the camera or a photo", Utilities, Icons.Outlined.QrCodeScanner,
            keywords = listOf("qr", "scan", "barcode", "reader", "camera", "upi"), featured = true),
        ToolDefinition("docscan", "Document Scanner", "Scan pages into a PDF with auto edge detection", Utilities, Icons.Outlined.DocumentScanner,
            keywords = listOf("scan", "pdf", "document", "camera", "receipt", "crop")),
        ToolDefinition("voice", "Voice Notes", "Record, play back and share audio notes", Notes, Icons.Outlined.Mic,
            keywords = listOf("record", "audio", "voice", "memo", "recorder", "microphone")),
    )
}

object LifeOrganizerContent : ToolContentProvider {
    @Composable
    override fun Content(toolId: String, host: ToolHost) {
        when (toolId) {
            "notes" -> NotesScreen(host)
            "sticky" -> StickyNotesScreen(host)
            "todo" -> TodoScreen(host)
            "habits" -> HabitsScreen(host)
            "planner" -> PlannerScreen(host)
            "reminders" -> RemindersScreen(host)
            "shopping" -> ShoppingScreen(host)
            "grocery" -> GroceryScreen(host)
            "clipboard" -> ClipboardScreen(host)
            "textcount" -> TextCounterScreen(host)
            "password" -> PasswordScreen(host)
            "qrgen" -> QrGeneratorScreen(host)
            "qrscan" -> QrScannerScreen(host)
            "docscan" -> DocumentScannerScreen(host)
            "voice" -> VoiceNotesScreen(host)
        }
    }
}
