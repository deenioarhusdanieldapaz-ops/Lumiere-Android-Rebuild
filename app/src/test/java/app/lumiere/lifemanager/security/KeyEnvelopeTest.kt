package app.lumiere.lifemanager.security

import javax.crypto.AEADBadTagException
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class KeyEnvelopeTest {

    private fun masterKey(value: Byte): SecretKeySpec {
        return SecretKeySpec(ByteArray(32) { value }, "AES")
    }

    @Test
    fun wrappedDataKeyCanBeRecovered() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master)

        val recovered = KeyEnvelope.unwrap(generated.envelope, master)

        assertArrayEquals(generated.key.encoded, recovered.encoded)
        assertEquals(generated.keyId, generated.envelope.keyId)
    }

    @Test
    fun changingPurposeInvalidatesEnvelopeAuthentication() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master, purpose = "form_drafts")
        val tampered = generated.envelope.copy(purpose = "other_purpose")
        assertThrows(AEADBadTagException::class.java) {
            KeyEnvelope.unwrap(tampered, master)
        }
    }

    @Test
    fun wrongMasterKeyCannotUnwrapDataKey() {
        val generated = KeyEnvelope.create(masterKey(7))

        assertThrows(AEADBadTagException::class.java) {
            KeyEnvelope.unwrap(generated.envelope, masterKey(9))
        }
    }

    @Test
    fun modifiedWrappedKeyIsRejected() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master)
        val altered = generated.envelope.encryptedKey.copyOf()
        altered[0] = (altered[0].toInt() xor 1).toByte()

        val tampered = generated.envelope.copy(encryptedKey = altered)

        assertThrows(AEADBadTagException::class.java) {
            KeyEnvelope.unwrap(tampered, master)
        }
    }

    @Test
    fun unsupportedEnvelopeVersionIsRejected() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master)
        val invalid = generated.envelope.copy(formatVersion = 99)

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.unwrap(invalid, master)
        }
    }

    @Test
    fun rewrapPreservesDataKeyAndIdentifier() {
        val oldMaster = masterKey(7)
        val newMaster = masterKey(9)
        val generated = KeyEnvelope.create(oldMaster, purpose = "form_drafts")

        val rotated = KeyEnvelope.rewrap(
            generated.envelope,
            oldMaster,
            newMaster,
            2
        )

        val recovered = KeyEnvelope.unwrap(rotated, newMaster)

        assertArrayEquals(generated.key.encoded, recovered.encoded)
        assertEquals(generated.keyId, rotated.keyId)
        assertEquals(2, rotated.wrappingKeyVersion)
        assertEquals("form_drafts", rotated.purpose)
    }

    @Test
    fun rewrapRejectsIncorrectOldMasterKey() {
        val generated = KeyEnvelope.create(masterKey(7))

        assertThrows(AEADBadTagException::class.java) {
            KeyEnvelope.rewrap(
                generated.envelope,
                masterKey(8),
                masterKey(9),
                2
            )
        }
    }

    @Test
    fun rewrapUsesFreshNonceAndPreservesOldEnvelope() {
        val oldMaster = masterKey(7)
        val newMaster = masterKey(9)
        val generated = KeyEnvelope.create(oldMaster)

        val rotated = KeyEnvelope.rewrap(
            generated.envelope,
            oldMaster,
            newMaster,
            2
        )

        assertNotEquals(
            generated.envelope.nonce.toList(),
            rotated.nonce.toList()
        )

        val oldRecovered = KeyEnvelope.unwrap(
            generated.envelope,
            oldMaster
        )
        val newRecovered = KeyEnvelope.unwrap(
            rotated,
            newMaster
        )

        assertArrayEquals(generated.key.encoded, oldRecovered.encoded)
        assertArrayEquals(generated.key.encoded, newRecovered.encoded)

        assertThrows(AEADBadTagException::class.java) {
            KeyEnvelope.unwrap(rotated, oldMaster)
        }
    }


    @Test
    fun createStoresWrappingKeyVersion() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master, 3)

        assertEquals(3, generated.envelope.wrappingKeyVersion)

        val recovered = KeyEnvelope.unwrap(generated.envelope, master)
        assertArrayEquals(generated.key.encoded, recovered.encoded)
    }

    @Test
    fun alteredWrappingKeyVersionIsRejected() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master, 1)
        val altered = generated.envelope.copy(wrappingKeyVersion = 2)

        assertThrows(AEADBadTagException::class.java) {
            KeyEnvelope.unwrap(altered, master)
        }
    }

    @Test
    fun createRejectsInvalidWrappingKeyVersion() {
        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.create(masterKey(7), 0)
        }
    }

    @Test
    fun rewrapRejectsInvalidNewMasterKeyVersion() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master)

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.rewrap(
                generated.envelope,
                master,
                masterKey(9),
                0
            )
        }
    }


    @Test
    fun unwrapRejectsAes128MasterKey() {
        val generated = KeyEnvelope.create(masterKey(7))
        val weakKey = SecretKeySpec(ByteArray(16), "AES")

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.unwrap(generated.envelope, weakKey)
        }
    }

    @Test
    fun rewrapRejectsAes128OldMasterKey() {
        val generated = KeyEnvelope.create(masterKey(7))
        val weakOldMaster = SecretKeySpec(ByteArray(16), "AES")

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.rewrap(
                generated.envelope,
                weakOldMaster,
                masterKey(9),
                2
            )
        }
    }

    @Test
    fun createRejectsAes128MasterKey() {
        val weakKey = SecretKeySpec(ByteArray(16), "AES")

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.create(weakKey)
        }
    }

    @Test
    fun createRejectsNonAesMasterKey() {
        val invalidKey = SecretKeySpec(ByteArray(32), "HmacSHA256")

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.create(invalidKey)
        }
    }

    @Test
    fun rewrapRejectsInvalidNewMasterKey() {
        val oldMaster = masterKey(7)
        val generated = KeyEnvelope.create(oldMaster)
        val weakKey = SecretKeySpec(ByteArray(16), "AES")

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.rewrap(generated.envelope, oldMaster, weakKey, 2)
        }
    }

    @Test
    fun eachGeneratedDataKeyHasDifferentIdentifier() {
        val master = masterKey(7)

        val first = KeyEnvelope.create(master)
        val second = KeyEnvelope.create(master)

        assertEquals(false, first.keyId == second.keyId)
    }

    @Test
    fun unwrapRejectsBlankKeyIdentifier() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master)
        val invalid = generated.envelope.copy(keyId = "")

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.unwrap(invalid, master)
        }
    }

    @Test
    fun unwrapRejectsOversizedKeyIdentifier() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master)
        val invalid = generated.envelope.copy(keyId = "x".repeat(129))

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.unwrap(invalid, master)
        }
    }

    @Test
    fun unwrapRejectsInvalidNonceSize() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master)
        val invalid = generated.envelope.copy(nonce = ByteArray(11))

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.unwrap(invalid, master)
        }
    }

    @Test
    fun unwrapRejectsCiphertextShorterThanAuthenticationTag() {
        val master = masterKey(7)
        val generated = KeyEnvelope.create(master)
        val invalid = generated.envelope.copy(encryptedKey = ByteArray(15))

        assertThrows(IllegalArgumentException::class.java) {
            KeyEnvelope.unwrap(invalid, master)
        }
    }

}
