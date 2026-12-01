package com.yourstudio.filemaster.engine

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.yourstudio.filemaster.domain.Candidate
import com.yourstudio.filemaster.domain.Duplicates
import com.yourstudio.filemaster.domain.ZipPaths
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.FileHeader
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

// ================================================================ Storage Access Framework

/** A file or folder inside a folder tree the user granted. */
data class Node(
    val treeUri: Uri,
    val docId: String,
    val name: String,
    val mime: String,
    val size: Long,
    val modified: Long,
    val flags: Int,
) {
    val isDir get() = mime == Document.MIME_TYPE_DIR
    val uri: Uri get() = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
    val canDelete get() = flags and Document.FLAG_SUPPORTS_DELETE != 0
    val canRename get() = flags and Document.FLAG_SUPPORTS_RENAME != 0
    val canWrite get() = flags and (Document.FLAG_DIR_SUPPORTS_CREATE or Document.FLAG_SUPPORTS_WRITE) != 0
}

/**
 * File operations through the system's documents providers. The app only sees folders the user
 * picked, and only for as long as that access is kept (no all-files permission).
 */
class SafEngine(private val resolver: ContentResolver) {
    private val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS)

    fun root(tree: Uri): Node = node(tree, DocumentsContract.getTreeDocumentId(tree)) ?: throw IOException("This folder is no longer available")

    fun node(tree: Uri, docId: String): Node? =
        resolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, docId), projection, null, null, null)?.use { c -> if (c.moveToFirst()) read(tree, c) else null }

    /** Folders first, then files, each A–Z. */
    fun children(dir: Node): List<Node> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(dir.treeUri, dir.docId)
        val out = mutableListOf<Node>()
        resolver.query(uri, projection, null, null, null)?.use { c -> while (c.moveToNext()) out += read(dir.treeUri, c) }
        return out.sortedWith(compareBy<Node>({ !it.isDir }, { it.name.lowercase() }))
    }

    private fun read(tree: Uri, c: android.database.Cursor) = Node(
        tree, c.getString(0), c.getString(1) ?: "?", c.getString(2) ?: "application/octet-stream",
        if (c.isNull(3)) -1 else c.getLong(3), if (c.isNull(4)) 0 else c.getLong(4), c.getInt(5),
    )

    fun createFolder(parent: Node, name: String): Uri =
        DocumentsContract.createDocument(resolver, parent.uri, Document.MIME_TYPE_DIR, name) ?: throw IOException("Couldn't create the folder")

    fun rename(n: Node, name: String): Uri = DocumentsContract.renameDocument(resolver, n.uri, name) ?: throw IOException("Couldn't rename")

    /** Deletes one document (folders with their contents). Only called after the user confirms. */
    fun delete(n: Node) { if (!DocumentsContract.deleteDocument(resolver, n.uri)) throw IOException("Couldn't delete ${n.name}") }

    /** Copies [n] (recursively for folders) into [dest], streaming the bytes. */
    fun copy(n: Node, dest: Node, onBytes: (Long) -> Unit = {}) {
        if (n.isDir) {
            val folder = DocumentsContract.createDocument(resolver, dest.uri, Document.MIME_TYPE_DIR, n.name) ?: throw IOException("Couldn't create ${n.name}")
            val newDest = node(dest.treeUri, DocumentsContract.getDocumentId(folder)) ?: throw IOException("Couldn't open ${n.name}")
            children(n).forEach { copy(it, newDest, onBytes) }
        } else {
            val target = DocumentsContract.createDocument(resolver, dest.uri, n.mime, n.name) ?: throw IOException("Couldn't create ${n.name}")
            resolver.openInputStream(n.uri)!!.use { input ->
                resolver.openOutputStream(target, "w")!!.use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) { val r = input.read(buf); if (r < 0) break; out.write(buf, 0, r); onBytes(r.toLong()) }
                }
            }
        }
    }

    /** Moves within the same provider when it supports it; otherwise copies, then deletes the original. */
    fun move(n: Node, from: Node, dest: Node) {
        if (n.flags and Document.FLAG_SUPPORTS_MOVE != 0 && n.treeUri.authority == dest.treeUri.authority) {
            val moved = runCatching { DocumentsContract.moveDocument(resolver, n.uri, from.uri, dest.uri) }.getOrNull()
            if (moved != null) return
        }
        copy(n, dest)
        delete(n)
    }

    /** Files and folders whose name contains [query], searching below [dir]; stops after [limit] matches. */
    fun search(dir: Node, query: String, limit: Int = 300, isCancelled: () -> Boolean = { false }): List<Pair<Node, String>> {
        val q = query.trim().lowercase()
        val out = mutableListOf<Pair<Node, String>>()
        val queue = ArrayDeque(listOf(dir to ""))
        while (queue.isNotEmpty() && out.size < limit && !isCancelled()) {
            val (d, path) = queue.removeFirst()
            for (c in runCatching { children(d) }.getOrDefault(emptyList())) {
                if (c.name.lowercase().contains(q)) out += c to path
                if (c.isDir) queue += c to (if (path.isEmpty()) c.name else "$path/${c.name}")
            }
        }
        return out
    }

    /** Every file below [dir] with its folder path, for the duplicate finder. */
    fun walk(dir: Node, isCancelled: () -> Boolean, onFolder: (String) -> Unit = {}): List<Pair<Node, String>> {
        val out = mutableListOf<Pair<Node, String>>()
        val queue = ArrayDeque(listOf(dir to dir.name))
        while (queue.isNotEmpty() && !isCancelled()) {
            val (d, path) = queue.removeFirst()
            onFolder(path)
            for (c in runCatching { children(d) }.getOrDefault(emptyList())) {
                if (c.isDir) queue += c to "$path/${c.name}" else out += c to path
            }
        }
        return out
    }
}

// ================================================================ duplicates

/** A file the duplicate finder can read. */
data class ScanFile(val id: String, val size: Long, val open: () -> InputStream)

object DuplicateScanner {
    private const val PARTIAL = 64 * 1024

    private fun sha256(input: InputStream, limit: Long = Long.MAX_VALUE, isCancelled: () -> Boolean): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        var left = limit
        input.use {
            while (left > 0) {
                if (isCancelled()) throw java.util.concurrent.CancellationException()
                val r = it.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (r < 0) break
                md.update(buf, 0, r); left -= r
            }
        }
        return Duplicates.hex(md.digest())
    }

    /**
     * Finds files with identical content: same size → same hash of the first 64 KB → same SHA-256
     * of the whole file. Only the last step proves two files are identical. Files that can't be
     * read are skipped. Returns groups of ids, largest wasted space first.
     */
    fun scan(files: List<ScanFile>, isCancelled: () -> Boolean = { false }, progress: (done: Int, total: Int) -> Unit = { _, _ -> }): List<List<Candidate>> {
        val byId = files.associateBy { it.id }
        val sameSize = Duplicates.sameSize(files.map { Candidate(it.id, it.size) })
        val toHash = sameSize.flatten()
        var done = 0
        val partial = sameSize.flatMap { g ->
            g.mapNotNull { c ->
                val h = runCatching { sha256(byId.getValue(c.id).open(), PARTIAL.toLong(), isCancelled) }.getOrNull()
                progress(++done, toHash.size * 2)
                h?.let { c.copy(hash = it) }
            }.groupBy { it.hash }.values.filter { it.size > 1 }
        }
        val stillCandidates = partial.flatten()
        done = toHash.size * 2 - stillCandidates.size
        val full = stillCandidates.mapNotNull { c ->
            val f = byId.getValue(c.id)
            // Files no bigger than the partial read are already fully hashed.
            val h = if (c.size <= PARTIAL) c.hash else runCatching { sha256(f.open(), Long.MAX_VALUE, isCancelled) }.getOrNull()
            progress(++done, toHash.size * 2)
            h?.let { c.copy(hash = it) }
        }
        return Duplicates.groups(full)
    }
}

// ================================================================ zip

data class ZipItem(val path: String, val safePath: String?, val size: Long, val compressed: Long, val encrypted: Boolean, val isDir: Boolean, val modified: Long)

class WrongPassword(message: String) : IOException(message)

/**
 * Reads ZIP archives with zip4j, which also opens password-protected ones (ZipCrypto and AES).
 * Entries whose paths would escape the destination ("zip slip") are refused.
 */
class ZipEngine(private val file: File) {
    private val zip = ZipFile(file)

    val isEncrypted: Boolean get() = runCatching { zip.isEncrypted }.getOrDefault(false)

    fun items(): List<ZipItem> = try {
        zip.fileHeaders.map { h -> ZipItem(h.fileName, ZipPaths.safe(h.fileName), h.uncompressedSize, h.compressedSize, h.isEncrypted, h.isDirectory, h.lastModifiedTimeEpoch) }
    } catch (e: ZipException) { throw IOException("This isn't a ZIP file, or it's damaged", e) }

    fun setPassword(p: String) = zip.setPassword(p.toCharArray())

    /**
     * Streams each selected entry to [write] (given its safe relative path). [progress] gets bytes
     * done of the total. Throws [WrongPassword] for a missing or wrong password.
     */
    fun extract(paths: Set<String>, write: (path: String, input: InputStream) -> Unit, isCancelled: () -> Boolean, progress: (Long, Long) -> Unit) {
        val headers: List<FileHeader> = zip.fileHeaders.filter { !it.isDirectory && it.fileName in paths }
        val total = headers.sumOf { it.uncompressedSize }.coerceAtLeast(1)
        var done = 0L
        for (h in headers) {
            if (isCancelled()) throw java.util.concurrent.CancellationException()
            val safe = ZipPaths.safe(h.fileName) ?: continue
            try {
                zip.getInputStream(h).use { raw ->
                    val counting = object : java.io.FilterInputStream(raw) {
                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            if (isCancelled()) throw java.util.concurrent.CancellationException()
                            val r = super.read(b, off, len); if (r > 0) { done += r; progress(done, total) }; return r
                        }
                    }
                    write(safe, counting)
                }
            } catch (e: ZipException) {
                if (e.type == ZipException.Type.WRONG_PASSWORD || h.isEncrypted) throw WrongPassword(if (zip.isEncrypted && e.type == ZipException.Type.WRONG_PASSWORD) "That password isn't right" else "Enter the archive's password")
                throw IOException("Couldn't extract ${h.fileName}: ${e.message}", e)
            }
        }
        progress(total, total)
    }

    fun close() = runCatching { zip.close() }
}
