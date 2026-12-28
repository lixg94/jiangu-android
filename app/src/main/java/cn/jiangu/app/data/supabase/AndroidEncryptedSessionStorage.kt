package cn.jiangu.app.data.supabase

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypted app-private storage for an opaque serialized Supabase session. */
internal class AndroidEncryptedSessionStorage(
    context: Context,
    private val fileName: String = DEFAULT_FILE_NAME,
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) {
    private val directory = context.applicationContext.noBackupFilesDir
    private val sessionFile = File(directory, fileName)

    init {
        require(
            fileName.isNotBlank() &&
                fileName != "." &&
                fileName != ".." &&
                '/' !in fileName &&
                '\\' !in fileName &&
                '\u0000' !in fileName
        ) { "Session file name must be a single safe path component" }
        require(keyAlias.isNotBlank())
    }

    @Synchronized
    @Throws(IOException::class, GeneralSecurityException::class)
    fun save(plaintext: ByteArray) {
        require(plaintext.isNotEmpty())
        require(plaintext.size <= MAX_CIPHERTEXT_BYTES - GCM_TAG_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val envelope = encodeEnvelope(cipher.iv, cipher.doFinal(plaintext))

        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Unable to create private session directory")
        }
        val temporary = File(directory, "$fileName.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(envelope)
                output.fd.sync()
            }
            try {
                Files.move(temporary.toPath(), sessionFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), sessionFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    /** Invalid persisted state is erased and treated as signed out. */
    @Synchronized
    fun load(): ByteArray? {
        if (!sessionFile.exists()) return null
        return try {
            val encoded = sessionFile.readBytes()
            require(encoded.size in MIN_ENVELOPE_BYTES..MAX_ENVELOPE_BYTES)
            val (iv, ciphertext) = decodeEnvelope(encoded)
            Cipher.getInstance(TRANSFORMATION).run {
                init(Cipher.DECRYPT_MODE, getExistingKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
                doFinal(ciphertext)
            }
        } catch (_: Exception) {
            clearAfterInvalidState()
            null
        }
    }

    @Synchronized
    @Throws(IOException::class, GeneralSecurityException::class)
    fun delete() {
        if (sessionFile.exists() && !sessionFile.delete()) {
            throw IOException("Unable to delete encrypted session file")
        }
        val keyStore = loadKeyStore()
        if (keyStore.containsAlias(keyAlias)) keyStore.deleteEntry(keyAlias)
    }

    private fun encodeEnvelope(iv: ByteArray, ciphertext: ByteArray): ByteArray {
        require(iv.size == GCM_IV_BYTES)
        require(ciphertext.size in GCM_TAG_BYTES..MAX_CIPHERTEXT_BYTES)
        return ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { output ->
                output.write(MAGIC)
                output.writeInt(iv.size)
                output.write(iv)
                output.writeInt(ciphertext.size)
                output.write(ciphertext)
            }
            bytes.toByteArray()
        }
    }

    private fun decodeEnvelope(encoded: ByteArray): Pair<ByteArray, ByteArray> {
        DataInputStream(ByteArrayInputStream(encoded)).use { input ->
            val magic = ByteArray(MAGIC.size).also(input::readFully)
            require(magic.contentEquals(MAGIC))
            val ivLength = input.readInt()
            require(ivLength == GCM_IV_BYTES)
            val iv = ByteArray(ivLength).also(input::readFully)
            val ciphertextLength = input.readInt()
            require(ciphertextLength in GCM_TAG_BYTES..MAX_CIPHERTEXT_BYTES)
            require(ciphertextLength == input.available())
            val ciphertext = ByteArray(ciphertextLength).also(input::readFully)
            return iv to ciphertext
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = loadKeyStore()
        val existing = keyStore.getKey(keyAlias, null)
        if (existing != null) return existing as? SecretKey
            ?: throw GeneralSecurityException("Unexpected Android Keystore key type")
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun getExistingKey(): SecretKey {
        val key = loadKeyStore().getKey(keyAlias, null)
            ?: throw GeneralSecurityException("Android Keystore session key is missing")
        return key as? SecretKey
            ?: throw GeneralSecurityException("Unexpected Android Keystore key type")
    }

    private fun loadKeyStore(): KeyStore =
        KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    private fun clearAfterInvalidState() {
        runCatching { if (sessionFile.exists()) sessionFile.delete() }
        runCatching {
            val keyStore = loadKeyStore()
            if (keyStore.containsAlias(keyAlias)) keyStore.deleteEntry(keyAlias)
        }
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
        const val GCM_IV_BYTES = 12
        const val MAX_CIPHERTEXT_BYTES = 1_048_576
        const val MIN_ENVELOPE_BYTES = 8 + 4 + GCM_IV_BYTES + 4 + GCM_TAG_BYTES
        const val MAX_ENVELOPE_BYTES = 8 + 4 + GCM_IV_BYTES + 4 + MAX_CIPHERTEXT_BYTES
        val MAGIC = byteArrayOf(0x4A, 0x47, 0x53, 0x45, 0x53, 0x53, 0x30, 0x31)
        const val DEFAULT_FILE_NAME = "supabase-session.enc"
        const val DEFAULT_KEY_ALIAS = "cn.jiangu.supabase.session.v1"
    }
}
