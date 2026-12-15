package com.yourstudio.lifeorganizer.domain

import com.yourstudio.lifeorganizer.data.NoteEntity
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupException(message: String) : Exception(message)

/**
 * Password-protected backup of Quick Notes, kept in a file the user saves wherever they like
 * (Drive, a computer, another phone). Nothing is uploaded by the app.
 *
 * File: "LONOTES1" | iterations (int) | salt (16) | IV (12) | AES-256-GCM ciphertext of the JSON.
 * The key comes from the password with PBKDF2-HMAC-SHA256. GCM detects a wrong password or any change to the file.
 */
object NotesBackup {
    private val MAGIC = "LONOTES1".toByteArray(Charsets.US_ASCII)
    const val ITERATIONS = 210_000
    const val MIN_PASSWORD = 8

    fun encrypt(plain: ByteArray, password: CharArray, iterations: Int = ITERATIONS, random: SecureRandom = SecureRandom()): ByteArray {
        if (password.size < MIN_PASSWORD) throw BackupException("Use a password of at least $MIN_PASSWORD characters")
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
        cipher.updateAAD(MAGIC)
        val body = cipher.doFinal(plain)
        return ByteBuffer.allocate(MAGIC.size + 4 + salt.size + iv.size + body.size)
            .put(MAGIC).putInt(iterations).put(salt).put(iv).put(body).array()
    }

    fun decrypt(file: ByteArray, password: CharArray): ByteArray {
        if (file.size < MAGIC.size + 4 + 16 + 12 + 16 || !file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw BackupException("This isn't a Life Organizer notes backup")
        val buf = ByteBuffer.wrap(file, MAGIC.size, file.size - MAGIC.size)
        val iterations = buf.int
        if (iterations !in 10_000..5_000_000) throw BackupException("This backup file is damaged")
        val salt = ByteArray(16).also { buf.get(it) }
        val iv = ByteArray(12).also { buf.get(it) }
        val body = ByteArray(buf.remaining()).also { buf.get(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
        cipher.updateAAD(MAGIC)
        return try { cipher.doFinal(body) } catch (_: AEADBadTagException) { throw BackupException("Wrong password, or the file has been changed") }
    }

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try { return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
    }

    fun toJson(notes: List<NoteEntity>): ByteArray = JSONObject()
        .put("format", 1).put("app", "Life Organizer").put("notes", JSONArray().apply {
            notes.forEach { n ->
                put(JSONObject().put("title", n.title).put("body", n.body).put("category", n.category).put("pinned", n.pinned)
                    .put("archived", n.archived).put("createdAt", n.createdAt).put("updatedAt", n.updatedAt))
            }
        }).toString().toByteArray(Charsets.UTF_8)

    fun fromJson(bytes: ByteArray): List<NoteEntity> {
        val o = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrElse { throw BackupException("This backup file is damaged") }
        if (o.optInt("format") != 1) throw BackupException("This backup was made by a newer version of the app")
        val a = o.getJSONArray("notes")
        return (0 until a.length()).map { i ->
            val n = a.getJSONObject(i)
            NoteEntity(title = n.optString("title"), body = n.optString("body"), category = n.optString("category"), pinned = n.optBoolean("pinned"),
                archived = n.optBoolean("archived"), createdAt = n.optLong("createdAt"), updatedAt = n.optLong("updatedAt"))
        }
    }

    /** Notes from the backup that aren't already here (same title, text and creation time), so importing twice adds nothing. */
    fun newOnly(existing: List<NoteEntity>, incoming: List<NoteEntity>): List<NoteEntity> {
        val have = existing.map { Triple(it.title, it.body, it.createdAt) }.toHashSet()
        return incoming.filter { have.add(Triple(it.title, it.body, it.createdAt)) }
    }
}
