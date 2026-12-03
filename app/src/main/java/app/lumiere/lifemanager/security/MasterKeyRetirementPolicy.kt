package app.lumiere.lifemanager.security

/**
 * Política de segurança para futura eliminação de versões antigas.
 *
 * Uma chave só pode ser aposentada quando não existem envelopes
 * dependentes e existe uma cópia de segurança verificada.
 */
object MasterKeyRetirementPolicy {

    fun canRetire(
        dependentEnvelopeCount: Int,
        verifiedBackupExists: Boolean
    ): Boolean {
        require(dependentEnvelopeCount >= 0) {
            "A quantidade de envelopes não pode ser negativa."
        }

        return dependentEnvelopeCount == 0 && verifiedBackupExists
    }
}
