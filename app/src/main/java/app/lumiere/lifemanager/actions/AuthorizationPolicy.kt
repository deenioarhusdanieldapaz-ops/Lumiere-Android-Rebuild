package app.lumiere.lifemanager.actions

data class AuthorizationContext(
    val actionId: String,
    val actionVersion: Long,
    val dataRevision: Long,
    val purpose: String,
    val principalId: String,
    val scopeId: String,
    val mode: SubmissionMode,
    val nowEpochMillis: Long
)

data class AuthorizationEvidence(
    val evidenceId: String,
    val policyId: String,
    val policyVersion: Long,
    val actionId: String,
    val actionVersion: Long,
    val dataRevision: Long,
    val purpose: String,
    val principalId: String,
    val scopeId: String,
    val expiresAtEpochMillis: Long
)

sealed interface AuthorizationDecision {
    data class Authorized(val evidence: AuthorizationEvidence) : AuthorizationDecision
    data object RequiresApproval : AuthorizationDecision
    data object Denied : AuthorizationDecision
    data object Conflict : AuthorizationDecision
}

/**
 * Implementado pelo módulo proprietário da ação.
 * O provider verifica identidade, âmbito, permissões, conflitos e validade.
 * Não deve confiar no principalId, scopeId nem no relógio fornecidos no contexto:
 * deve confirmar identidade/escopo por fonte confiável e usar o seu próprio relógio.
 * presentedEvidenceId exige a revalidação da mesma evidência, sem confiar no chamador.
 */
fun interface ActionAuthorizationProvider {
    suspend fun evaluate(
        context: AuthorizationContext,
        presentedEvidenceId: String?
    ): AuthorizationDecision
}

/** Sem provider confiável integrado, nenhuma execução é autorizada. */
object DenyByDefaultAuthorizationProvider : ActionAuthorizationProvider {
    override suspend fun evaluate(
        context: AuthorizationContext,
        presentedEvidenceId: String?
    ): AuthorizationDecision = AuthorizationDecision.Denied
}

enum class SubmissionStatus {
    PENDING_APPROVAL,
    AUTOMATICALLY_AUTHORIZED,
    BLOCKED,
    CONFLICT
}

data class SubmissionOutcome(
    val status: SubmissionStatus,
    val approvalId: String? = null,
    val authorizationEvidenceId: String? = null,
    val reasonCode: String? = null
)

internal fun AuthorizationEvidence.matches(context: AuthorizationContext): Boolean =
    evidenceId.isNotBlank() &&
        policyId.isNotBlank() &&
        policyVersion > 0L &&
        actionId == context.actionId &&
        actionVersion == context.actionVersion &&
        dataRevision == context.dataRevision &&
        purpose == context.purpose &&
        principalId == context.principalId &&
        scopeId == context.scopeId &&
        expiresAtEpochMillis > context.nowEpochMillis
