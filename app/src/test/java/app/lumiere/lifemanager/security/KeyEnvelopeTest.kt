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
        val generated = KeyEnvelope.create(oldMaster)

        val rotated = KeyEnvelope.rewrap(
            generated.envelope,
            oldMaster,
            newMaster
        )

        val recovered = KeyEnvelope.unwrap(rotated, newMaster)

        assertArrayEquals(generated.key.encoded, recovered.encoded)
        assertEquals(generated.keyId, rotated.keyId)
    }

    @Test
    fun rewrapRejectsIncorrectOldMasterKey() {
        val generated = KeyEnvelope.create(masterKey(7))

        assertThrows(AEADBadTagException::class.java) {
            KeyEnvelope.rewrap(
                generated.envelope,
                masterKey(8),
                masterKey(9)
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
            newMaster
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
    fun eachGeneratedDataKeyHasDifferentIdentifier() {
        val master = masterKey(7)

        val first = KeyEnvelope.create(master)
        val second = KeyEnvelope.create(master)

        assertEquals(false, first.keyId == second.keyId)
    }
}
