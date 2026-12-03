package app.lumiere.lifemanager.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class MasterKeyRetirementPolicyTest {

    @Test
    fun keyCannotRetireWhileEnvelopesDependOnIt() {
        assertFalse(
            MasterKeyRetirementPolicy.canRetire(
                dependentEnvelopeCount = 1,
                verifiedBackupExists = true
            )
        )
    }

    @Test
    fun keyCannotRetireWithoutVerifiedBackup() {
        assertFalse(
            MasterKeyRetirementPolicy.canRetire(
                dependentEnvelopeCount = 0,
                verifiedBackupExists = false
            )
        )
    }

    @Test
    fun keyCanRetireOnlyWithNoDependenciesAndVerifiedBackup() {
        assertTrue(
            MasterKeyRetirementPolicy.canRetire(
                dependentEnvelopeCount = 0,
                verifiedBackupExists = true
            )
        )
    }

    @Test
    fun negativeDependencyCountIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            MasterKeyRetirementPolicy.canRetire(
                dependentEnvelopeCount = -1,
                verifiedBackupExists = true
            )
        }
    }
}
