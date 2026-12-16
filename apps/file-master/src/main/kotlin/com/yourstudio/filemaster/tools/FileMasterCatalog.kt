package com.yourstudio.filemaster.tools

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Abc
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Description
import androidx.compose.runtime.Composable
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolCategory
import com.yourstudio.shared.core.tool.ToolDefinition

object FileMasterTools {
    val Pdf = ToolCategory("pdf", "PDF")
    val Images = ToolCategory("images", "Images")
    val Files = ToolCategory("files", "Files")
    val Text = ToolCategory("text", "Text & speech")
    val categories = listOf(Pdf, Images, Files, Text)

    val all = listOf(
        ToolDefinition("pdftools", "PDF Tools", "Merge, split, rotate, reorder, delete and extract pages", Pdf, Icons.Outlined.PictureAsPdf,
            keywords = listOf("pdf", "merge pdf", "split pdf", "combine", "rotate pdf", "delete pages", "extract pages", "pdf info"), featured = true),
        ToolDefinition("phototopdf", "Photo to PDF", "Combine photos into one PDF", Pdf, Icons.Outlined.Collections,
            keywords = listOf("jpg to pdf", "image to pdf", "photos to pdf", "scan to pdf", "convert to pdf"), featured = true),
        ToolDefinition("pdftoimage", "PDF to Image", "Save PDF pages as PNG or JPEG", Pdf, Icons.Outlined.Image,
            keywords = listOf("pdf to jpg", "pdf to png", "pdf to image", "convert pdf")),
        ToolDefinition("signpdf", "Sign PDF", "Draw your signature and place it on a page", Pdf, Icons.Outlined.Draw,
            keywords = listOf("sign", "signature", "sign pdf", "e-sign", "autograph", "fill form")),
        ToolDefinition("annotatepdf", "Annotate PDF", "Draw, highlight and add text notes on pages", Pdf, Icons.Outlined.EditNote,
            keywords = listOf("annotate", "highlight", "markup", "draw on pdf", "write on pdf", "comment", "notes", "pen")),
        ToolDefinition("officetopdf", "Office to PDF", "Convert Word, Excel and PowerPoint files to PDF", Pdf, Icons.Outlined.Description,
            keywords = listOf("word to pdf", "docx to pdf", "excel to pdf", "xlsx to pdf", "ppt to pdf", "pptx to pdf", "powerpoint", "convert to pdf", "office", "document")),
        ToolDefinition("compress", "Image Compressor", "Make photos smaller to send or upload", Images, Icons.Outlined.Compress,
            keywords = listOf("compress", "reduce size", "kb", "shrink photo", "image size", "optimize")),
        ToolDefinition("resize", "Image Resizer", "Change width and height, one or many images", Images, Icons.Outlined.PhotoSizeSelectLarge,
            keywords = listOf("resize", "pixels", "dimensions", "passport photo size", "scale image")),
        ToolDefinition("metadata", "Metadata Viewer", "File details, EXIF and photo location", Images, Icons.Outlined.Info,
            keywords = listOf("exif", "metadata", "photo info", "gps", "location", "file info", "properties")),
        ToolDefinition("files", "File Manager", "Browse, copy, move, rename and share files", Files, Icons.Outlined.FolderOpen,
            keywords = listOf("files", "folders", "file explorer", "browse", "rename", "move", "copy"), featured = true),
        ToolDefinition("duplicates", "Duplicate File Finder", "Find identical files and free up space", Files, Icons.Outlined.ContentCopy,
            keywords = listOf("duplicate", "same files", "free space", "clean up", "copies")),
        ToolDefinition("junk", "Junk Cleaner", "Find temporary, large and old files to remove", Files, Icons.Outlined.CleaningServices,
            keywords = listOf("junk", "clean", "cleaner", "cache", "free space", "temp", "large files", "old files", "storage full", "apk")),
        ToolDefinition("sharefiles", "Share Files Nearby", "Send files phone to phone with no internet", Files, Icons.Outlined.NearMe,
            keywords = listOf("share", "send", "nearby share", "quick share", "bluetooth", "offline", "transfer", "shareit", "xender")),
        ToolDefinition("zip", "ZIP Extractor", "Open and extract ZIP files, with passwords", Files, Icons.Outlined.Archive,
            keywords = listOf("zip", "unzip", "extract", "archive", "compressed")),
        ToolDefinition("tts", "Text to Speech", "Read text aloud and save as audio", Text, Icons.Outlined.RecordVoiceOver,
            keywords = listOf("text to speech", "read aloud", "tts", "voice", "speak")),
        ToolDefinition("stt", "Speech to Text", "Speak and get an editable transcript", Text, Icons.Outlined.Mic,
            keywords = listOf("speech to text", "voice typing", "dictation", "transcribe", "voice to text")),
        ToolDefinition("ocr", "Image to Text (OCR)", "Copy text from photos and documents", Text, Icons.Outlined.DocumentScanner,
            keywords = listOf("ocr", "image to text", "scan text", "extract text", "photo to text"), featured = true),
        ToolDefinition("unicode", "Unicode Converter", "Inspect characters and convert escapes", Text, Icons.Outlined.Abc,
            keywords = listOf("unicode", "emoji code", "utf-8", "character code", "html entity", "escape")),
        ToolDefinition("case", "Case Converter", "UPPER, lower, Title and Sentence case", Text, Icons.Outlined.TextFields,
            keywords = listOf("uppercase", "lowercase", "title case", "capitalize", "sentence case", "camel case")),
        ToolDefinition("barcode", "Barcode Generator", "EAN, UPC, Code 128, QR and more as PNG", Text, Icons.Outlined.QrCode2,
            keywords = listOf("barcode", "ean", "upc", "qr code", "code 128", "generate barcode", "product code")),
    )
}

object FileMasterContent : ToolContentProvider {
    @Composable
    override fun Content(toolId: String, host: ToolHost) {
        when (toolId) {
            "pdftools" -> PdfToolsScreen(host)
            "phototopdf" -> PhotoToPdfScreen(host)
            "pdftoimage" -> PdfToImageScreen(host)
            "compress" -> CompressScreen(host)
            "resize" -> ResizeScreen(host)
            "metadata" -> MetadataScreen(host)
            "files" -> FileManagerScreen(host)
            "duplicates" -> DuplicatesScreen(host)
            "zip" -> ZipScreen(host)
            "signpdf" -> SignPdfScreen(host)
            "annotatepdf" -> AnnotatePdfScreen(host)
            "officetopdf" -> OfficeToPdfScreen(host)
            "junk" -> JunkCleanerScreen(host)
            "sharefiles" -> ShareFilesScreen(host)
            "tts" -> TtsScreen(host)
            "stt" -> SttScreen(host)
            "ocr" -> OcrScreen(host)
            "unicode" -> UnicodeScreen(host)
            "case" -> CaseScreen(host)
            "barcode" -> BarcodeScreen(host)
        }
    }
}
