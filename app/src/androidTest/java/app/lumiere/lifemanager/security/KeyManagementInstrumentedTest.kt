package app.lumiere.lifemanager.security

import android.security.keystore.KeyInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeyManagementInstrumentedTest {

    private lateinit var keyManagement: KeyManagement
    private lateinit var testAliasPrefix: String

    @Before
    fun setUp() {
        testAliasPrefix = "lumiere.test.${UUID.randomUUID()}"
        keyManagement = KeyManagement(aliasPrefix = testAliasPrefix)
    }

    @After
    fun cleanUpTestKeys() {
        val store = KeyStore.getInstance("AndroidKeyStore")
        store.load(null)

        val aliases = store.aliases()
        while (aliases.hasMoreElements()) {
            val alias = aliases.nextElement()
            if (alias.startsWith("$testAliasPrefix.")) {
                store.deleteEntry(alias)
            }
        }
    }

    @Test
    fun missingMasterKeyIsNotCreatedAutomatically() {
        assertFalse(keyManagement.hasMasterKey(1))
        assertTrue(keyManagement.getExistingMasterKey(1) == null)
        assertFalse(keyManagement.hasMasterKey(1))
    }

    @Test
    fun createdMasterKeyCanBeRetrievedAndUsed() {
        val created = keyManagement.createMasterKey(1)

        assertTrue(keyManagement.hasMasterKey(1))

        val recovered = keyManagement.getExistingMasterKey(1)
        assertNotNull(recovered)

        assertCanDecrypt(created, recovered!!)
    }


    @Test
    fun createdAndRecoveredMasterKeysAreAes256() {
        val created = keyManagement.createMasterKey(1)
        val recovered = keyManagement.getExistingMasterKey(1)!!

        val factory = SecretKeyFactory.getInstance(
            "AES",
            "AndroidKeyStore"
        )
        val createdInfo = factory.getKeySpec(created, KeyInfo::class.java) as KeyInfo
        val recoveredInfo = factory.getKeySpec(recovered, KeyInfo::class.java) as KeyInfo

        assertEquals(256, createdInfo.keySize)
        assertEquals(256, recoveredInfo.keySize)
        Aes256KeyValidator.requireAes256(created)
        Aes256KeyValidator.requireAes256(recovered)
    }

    @Test
    fun existingVersionCannotBeReplaced() {
        val original = keyManagement.createMasterKey(1)

        assertThrows(IllegalStateException::class.java) {
            keyManagement.createMasterKey(1)
        }

        val recovered = keyManagement.getExistingMasterKey(1)
        assertNotNull(recovered)

        assertCanDecrypt(original, recovered!!)
    }

    @Test
    fun differentVersionsCreateIndependentMasterKeys() {
        val first = keyManagement.createMasterKey(1)
        val second = keyManagement.createMasterKey(2)

        assertTrue(keyManagement.hasMasterKey(1))
        assertTrue(keyManagement.hasMasterKey(2))

        val recoveredFirst = keyManagement.getExistingMasterKey(1)!!
        val recoveredSecond = keyManagement.getExistingMasterKey(2)!!

        assertCanDecrypt(first, recoveredFirst)
        assertCanDecrypt(second, recoveredSecond)

        assertThrows(GeneralSecurityException::class.java) {
            encryptAndDecrypt(first, recoveredSecond)
        }
    }

    private fun assertCanDecrypt(
        original: SecretKey,
        recovered: SecretKey
    ) {
        val plaintext = byteArrayOf(11, 22, 33, 44)
        val ciphertext = encryptAndDecrypt(original, recovered)

        assertArrayEquals(plaintext, ciphertext)
    }

    private fun encryptAndDecrypt(
        encryptionKey: SecretKey,
        decryptionKey: SecretKey
    ): ByteArray {
        val plaintext = byteArrayOf(11, 22, 33, 44)

        val encryptor = Cipher.getInstance("AES/GCM/NoPadding")
        encryptor.init(Cipher.ENCRYPT_MODE, encryptionKey)

        val nonce = encryptor.iv
        val encrypted = encryptor.doFinal(plaintext)

        val decryptor = Cipher.getInstance("AES/GCM/NoPadding")
        decryptor.init(
            Cipher.DECRYPT_MODE,
            decryptionKey,
            GCMParameterSpec(128, nonce)
        )

        return decryptor.doFinal(encrypted)
    }
}
