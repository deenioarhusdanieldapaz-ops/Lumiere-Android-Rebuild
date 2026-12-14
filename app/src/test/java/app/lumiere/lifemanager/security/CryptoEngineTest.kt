package app.lumiere.lifemanager.security

import javax.crypto.AEADBadTagException
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CryptoEngineTest {

    private fun newKey(seed: Byte = 1): SecretKeySpec {
        return SecretKeySpec(ByteArray(32) { (it + seed).toByte() }, "AES")
    }

    @Test
    fun encryptAndDecryptReturnsOriginalData() {
        val original = "Dados privados Lumière".toByteArray()
        val key = newKey()

        val encrypted = CryptoEngine.encrypt(original, key, "test-key-1")
        val decrypted = CryptoEngine.decrypt(encrypted, key, "test-key-1")

        assertArrayEquals(original, decrypted)
    }

    @Test
    fun encryptionUsesTwelveByteNonce() {
        val encrypted = CryptoEngine.encrypt(
            "nonce validation".toByteArray(),
            newKey(),
            "test-key-1"
        )

        assertEquals(12, encrypted.nonce.size)
    }

    @Test
    fun eachEncryptionUsesANewNonce() {
        val key = newKey()
        val data = "same data".toByteArray()

        val first = CryptoEngine.encrypt(data, key, "test-key-1")
        val second = CryptoEngine.encrypt(data, key, "test-key-1")

        assertNotEquals(
            first.nonce.toList(),
            second.nonce.toList()
        )
    }

    @Test
    fun modifiedCiphertextIsRejected() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            "confidential".toByteArray(),
            key,
            "test-key-1"
        )
        val altered = encrypted.ciphertext.copyOf()
        altered[0] = (altered[0].toInt() xor 1).toByte()

        val tampered = encrypted.copy(ciphertext = altered)

        assertThrows(AEADBadTagException::class.java) {
            CryptoEngine.decrypt(tampered, key, "test-key-1")
        }
    }

    @Test
    fun wrongKeyIsRejected() {
        val encrypted = CryptoEngine.encrypt(
            "private".toByteArray(),
            newKey(1),
            "test-key-1"
        )

        assertThrows(AEADBadTagException::class.java) {
            CryptoEngine.decrypt(encrypted, newKey(2), "test-key-1")
        }
    }

    @Test
    fun wrongKeyIdentifierIsRejected() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            "private".toByteArray(),
            key,
            "test-key-1"
        )

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.decrypt(encrypted, key, "test-key-2")
        }
    }

    @Test
    fun blankExpectedKeyIdentifierIsRejected() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            "private".toByteArray(),
            key,
            "test-key-1"
        )

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.decrypt(encrypted, key, "")
        }
    }

    @Test
    fun oversizedExpectedKeyIdentifierIsRejected() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            "private".toByteArray(),
            key,
            "test-key-1"
        )

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.decrypt(encrypted, key, "x".repeat(129))
        }
    }

    @Test
    fun unsupportedPayloadVersionIsRejected() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            "private".toByteArray(), key, "test-key-1"
        )

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.decrypt(encrypted.copy(formatVersion = 99), key, "test-key-1")
        }
    }

    @Test
    fun invalidNonceSizeIsRejected() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            "private".toByteArray(), key, "test-key-1"
        )

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.decrypt(encrypted.copy(nonce = ByteArray(11)), key, "test-key-1")
        }
    }

    @Test
    fun ciphertextShorterThanAuthenticationTagIsRejected() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            "private".toByteArray(), key, "test-key-1"
        )

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.decrypt(encrypted.copy(ciphertext = ByteArray(15)), key, "test-key-1")
        }
    }

    @Test
    fun blankPayloadKeyIdentifierIsRejected() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            "private".toByteArray(), key, "test-key-1"
        )

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.decrypt(encrypted.copy(keyId = ""), key, "test-key-1")
        }
    }

    @Test
    fun oversizedPayloadKeyIdentifierIsRejected() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            "private".toByteArray(), key, "test-key-1"
        )

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.decrypt(encrypted.copy(keyId = "x".repeat(129)), key, "test-key-1")
        }
    }


    @Test
    fun encryptRejectsAes128Key() {
        val weakKey = SecretKeySpec(ByteArray(16), "AES")

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.encrypt(byteArrayOf(1, 2, 3), weakKey, "test-key-1")
        }
    }

    @Test
    fun encryptRejectsNonAesKey() {
        val invalidKey = SecretKeySpec(ByteArray(32), "HmacSHA256")

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.encrypt(byteArrayOf(1, 2, 3), invalidKey, "test-key-1")
        }
    }

    @Test
    fun decryptRejectsAes128Key() {
        val validKey = newKey()
        val encrypted = CryptoEngine.encrypt(
            byteArrayOf(1, 2, 3), validKey, "test-key-1"
        )
        val weakKey = SecretKeySpec(ByteArray(16), "AES")

        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.decrypt(encrypted, weakKey, "test-key-1")
        }
    }

    @Test
    fun emptyDataCanBeEncryptedAndDecrypted() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            byteArrayOf(),
            key,
            "test-key-1"
        )

        assertArrayEquals(
            byteArrayOf(),
            CryptoEngine.decrypt(encrypted, key, "test-key-1")
        )
    }

    @Test
    fun encryptRejectsBlankKeyIdentifier() {
        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.encrypt(byteArrayOf(1, 2, 3), newKey(), "")
        }
    }

    @Test
    fun encryptRejectsOversizedKeyIdentifier() {
        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.encrypt(
                byteArrayOf(1, 2, 3),
                newKey(),
                "x".repeat(129)
            )
        }
    }



    @Test
    fun authenticatedContextRejectsChangesToFormMetadata() {
        val key = newKey()
        val originalContext = listOf(
            "draft-9", "module-a", "form-a", "schema-2",
            "payload-1", "L2", "FULL", "created-100", "expires-900"
        ).joinToString("|").toByteArray()
        val encrypted = CryptoEngine.encrypt(
            "sensitive form values".toByteArray(),
            key,
            "draft-key",
            originalContext
        )

        val changedContexts = listOf(
            "draft-10|module-a|form-a|schema-2|payload-1|L2|FULL|created-100|expires-900",
            "draft-9|module-b|form-a|schema-2|payload-1|L2|FULL|created-100|expires-900",
            "draft-9|module-a|form-b|schema-2|payload-1|L2|FULL|created-100|expires-900",
            "draft-9|module-a|form-a|schema-3|payload-1|L2|FULL|created-100|expires-900",
            "draft-9|module-a|form-a|schema-2|payload-1|L3|FULL|created-100|expires-900",
            "draft-9|module-a|form-a|schema-2|payload-1|L2|QUICK|created-100|expires-900",
            "draft-9|module-a|form-a|schema-2|payload-1|L2|FULL|created-101|expires-900",
            "draft-9|module-a|form-a|schema-2|payload-1|L2|FULL|created-100|expires-901"
        )

        changedContexts.forEach { context ->
            assertThrows(AEADBadTagException::class.java) {
                CryptoEngine.decrypt(
                    encrypted,
                    key,
                    "draft-key",
                    context.toByteArray()
                )
            }
        }
    }

    @Test
    fun authenticatedContextCannotExceedMaximumSize() {
        val key = newKey()
        assertThrows(IllegalArgumentException::class.java) {
            CryptoEngine.encrypt(
                byteArrayOf(1),
                key,
                "draft-key",
                ByteArray(4097)
            )
        }
    }

    @Test
    fun authenticatedContextBindsCiphertextToDraftIdentityAndVersion() {
        val key = newKey()
        val encrypted = CryptoEngine.encrypt(
            "draft payload".toByteArray(),
            key,
            "draft-key",
            "draft-1|module-a|form-a|1".toByteArray()
        )

        assertArrayEquals(
            "draft payload".toByteArray(),
            CryptoEngine.decrypt(
                encrypted,
                key,
                "draft-key",
                "draft-1|module-a|form-a|1".toByteArray()
            )
        )
        assertThrows(AEADBadTagException::class.java) {
            CryptoEngine.decrypt(
                encrypted,
                key,
                "draft-key",
                "draft-2|module-a|form-a|1".toByteArray()
            )
        }
        assertThrows(AEADBadTagException::class.java) {
            CryptoEngine.decrypt(
                encrypted,
                key,
                "draft-key",
                "draft-1|module-a|form-a|2".toByteArray()
            )
        }
    }

}
