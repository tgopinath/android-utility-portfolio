package com.yourstudio.filemaster.domain

import org.json.JSONArray
import org.json.JSONObject

/**
 * Sent first, as a small bytes payload, before the files themselves, so the receiving phone knows
 * each file's name, size and type. File payloads are matched to entries by payload id.
 */
data class TransferManifest(val files: List<Entry>) {
    data class Entry(val payloadId: Long, val name: String, val size: Long, val mime: String)

    val totalBytes get() = files.sumOf { it.size.coerceAtLeast(0) }

    fun encode(): ByteArray = JSONObject().put("app", APP).put("v", 1).put("files", JSONArray().apply {
        files.forEach { put(JSONObject().put("id", it.payloadId).put("name", it.name).put("size", it.size).put("mime", it.mime)) }
    }).toString().toByteArray(Charsets.UTF_8)

    companion object {
        private const val APP = "filemaster-share"
        const val MAX_FILES = 500

        /** Null for anything that isn't a manifest from this app (bytes payloads aren't used for anything else). */
        fun decode(bytes: ByteArray): TransferManifest? = runCatching {
            val o = JSONObject(String(bytes, Charsets.UTF_8))
            if (o.optString("app") != APP || o.optInt("v") != 1) return null
            val a = o.getJSONArray("files")
            if (a.length() > MAX_FILES) return null
            TransferManifest((0 until a.length()).map { i ->
                val f = a.getJSONObject(i)
                Entry(f.getLong("id"), safeIncomingName(f.optString("name")), f.optLong("size", -1), f.optString("mime").ifBlank { "application/octet-stream" })
            })
        }.getOrNull()

        /** A name from another phone is only a label: strip any folder part and characters that aren't allowed in file names. */
        fun safeIncomingName(name: String): String {
            val base = name.substringAfterLast('/').substringAfterLast('\\')
            val clean = base.replace(Regex("""[:*?"<>|\u0000-\u001F]"""), "_").trim().trimStart('.').take(120)
            return clean.ifBlank { "file" }
        }
    }
}
