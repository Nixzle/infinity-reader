package app.infinityreader.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A backup file: settings and library, encrypted with a password.
 * AES-256-GCM, with the key made by PBKDF2-HMAC-SHA256. The header is authenticated too.
 */
object Backup {
    private val MAGIC = "INFBK1\n".toByteArray()
    private const val ITERATIONS = 310_000
    private const val SALT = 16
    private const val IV = 12
    private const val MAX_SIZE = 32 * 1024 * 1024

    class WrongPassword : Exception("That password does not open this backup")
    class NotABackup : Exception("This file is not a backup from this app")

    data class Contents(val settings: AppSettings, val library: LibraryData)

    fun seal(contents: Contents, password: CharArray, random: SecureRandom = SecureRandom()): ByteArray {
        require(password.size >= 8) { "Use at least 8 characters" }
        val salt = ByteArray(SALT).also(random::nextBytes)
        val iv = ByteArray(IV).also(random::nextBytes)
        val header = MAGIC + ByteBuffer.allocate(4).putInt(ITERATIONS).array() + salt + iv
        val plain = buildJsonObject {
            put("format", JsonPrimitive(1))
            put("settings", SettingsCodec.toJson(contents.settings))
            put("library", LibraryCodec.toJson(contents.library))
        }.toString().toByteArray()
        return header + cipher(Cipher.ENCRYPT_MODE, password, salt, iv, ITERATIONS, header).doFinal(plain)
    }

    fun open(bytes: ByteArray, password: CharArray): Contents {
        val headerSize = MAGIC.size + 4 + SALT + IV
        if (bytes.size <= headerSize + 16 || bytes.size > MAX_SIZE || !bytes.copyOf(MAGIC.size).contentEquals(MAGIC)) throw NotABackup()
        val b = ByteBuffer.wrap(bytes, MAGIC.size, headerSize - MAGIC.size)
        val rounds = b.int
        // The count comes from the file, so a hostile file must not be able to ask for hours of work.
        if (rounds !in 100_000..2_000_000) throw NotABackup()
        val salt = ByteArray(SALT).also { b.get(it) }
        val iv = ByteArray(IV).also { b.get(it) }
        val plain = try {
            cipher(Cipher.DECRYPT_MODE, password, salt, iv, rounds, bytes.copyOf(headerSize)).doFinal(bytes, headerSize, bytes.size - headerSize)
        } catch (e: AEADBadTagException) {
            throw WrongPassword()
        }
        val o = runCatching { Json.parseToJsonElement(String(plain)) as JsonObject }.getOrElse { throw NotABackup() }
        return Contents(SettingsCodec.fromJson(o["settings"].orEmptyObject()), LibraryCodec.fromJson(o["library"].orEmptyObject()))
    }

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, iv: ByteArray, rounds: Int, header: ByteArray): Cipher {
        val spec = PBEKeySpec(password, salt, rounds, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD(header)
        }
    }
}
