package cn.jiangu.app.data.supabase

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.security.KeyStore
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidEncryptedSessionStorageTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val fileName = "supabase-session-storage-test.enc"
    private val keyAlias = "cn.jiangu.test.session.storage"
    private lateinit var storage: AndroidEncryptedSessionStorage
    private val payload =
        """{"access_token":"access-secret","refresh_token":"refresh-secret"}"""
            .toByteArray(Charsets.UTF_8)

    @Before fun setUp() {
        storage = AndroidEncryptedSessionStorage(context, fileName, keyAlias)
        storage.delete()
    }

    @After fun tearDown() {
        storage.delete()
    }

    @Test fun rejectsUnsafeSessionFileNames() {
        listOf(".", "..", "../session.enc", "nested/session.enc", "nested\\session.enc", "").forEach {
            assertThrows(IllegalArgumentException::class.java) {
                AndroidEncryptedSessionStorage(context, it, keyAlias)
            }
        }
    }

    @Test fun storesCiphertextAndRestoresOriginalPayload() {
        storage.save(payload)
        val file = File(context.noBackupFilesDir, fileName)
        assertTrue(file.exists())
        val stored = file.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(stored.contains("access-secret"))
        assertFalse(stored.contains("refresh-secret"))
        assertArrayEquals(payload, storage.load())
    }

    @Test fun missingSessionLoadsAsNull() {
        assertNull(storage.load())
    }

    @Test fun tamperedCiphertextIsErasedAndNeverRestored() {
        storage.save(payload)
        val file = File(context.noBackupFilesDir, fileName)
        val corrupted = file.readBytes()
        corrupted[corrupted.lastIndex] = (corrupted.last().toInt() xor 1).toByte()
        file.writeBytes(corrupted)

        assertNull(storage.load())
        assertFalse(file.exists())
        assertNull(storage.load())
        storage.save(payload)
        assertArrayEquals(payload, storage.load())
    }

    @Test fun malformedEnvelopeIsErasedAndTreatedAsSignedOut() {
        val file = File(context.noBackupFilesDir, fileName)
        file.writeBytes(ByteArray(28) { 0 })

        assertNull(storage.load())
        assertFalse(file.exists())
    }

    @Test fun transientSessionFileReadFailureDoesNotEraseStoredPathOrKey() {
        val file = File(context.noBackupFilesDir, fileName)
        assertTrue(file.mkdir())

        assertThrows(IOException::class.java) {
            storage.load()
        }
        assertTrue("A transient read failure must not trigger invalid-state cleanup", file.isDirectory)
    }

    @Test fun missingKeystoreKeyErasesPersistedSession() {
        storage.save(payload)
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertTrue(keyStore.containsAlias(keyAlias))
        keyStore.deleteEntry(keyAlias)

        assertNull(storage.load())
        assertFalse(File(context.noBackupFilesDir, fileName).exists())
    }

    @Test fun deleteRemovesEncryptedBlobAndKeystoreKey() {
        storage.save(payload)
        storage.delete()

        assertFalse(File(context.noBackupFilesDir, fileName).exists())
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertFalse(keyStore.containsAlias(keyAlias))
        assertNull(storage.load())
    }
}
