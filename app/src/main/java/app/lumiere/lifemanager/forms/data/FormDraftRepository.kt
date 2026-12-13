package app.lumiere.lifemanager.forms.data

import app.lumiere.lifemanager.DatabaseLifecycleManager
import androidx.room.withTransaction
import app.lumiere.lifemanager.forms.domain.FormMode
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.security.CryptoEngine
import app.lumiere.lifemanager.security.EncryptedPayload
import app.lumiere.lifemanager.security.KeyRotationManager
import java.nio.charset.StandardCharsets
import java.util.UUID

sealed interface FormDraftLoadResult {
    data class Available(
        val entity: FormDraftEntity,
        val payload: FormDraftPayload
    ) : FormDraftLoadResult
    data object NotFound : FormDraftLoadResult
    data object Expired : FormDraftLoadResult
    data object Submitted : FormDraftLoadResult
    data object SchemaUnavailable : FormDraftLoadResult
}

class FormDraftRepository(
    private val lifecycleManager: DatabaseLifecycleManager,
    private val keyRotationManager: KeyRotationManager,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val defaultLifetimeMillis: Long = DEFAULT_LIFETIME_MILLIS
) {
    init {
        require(defaultLifetimeMillis in MIN_LIFETIME_MILLIS..MAX_LIFETIME_MILLIS)
    }

    suspend fun saveDraft(
        draftId: String = UUID.randomUUID().toString(),
        moduleId: String,
        formId: String,
        schemaVersion: Int,
        mode: FormMode,
        privacyLevel: FormPrivacyLevel,
        payload: FormDraftPayload,
        expiresAtEpochMillis: Long = clock() + defaultLifetimeMillis
    ): FormDraftEntity {
        requireValidIdentifier(draftId)
        requireValidIdentifier(moduleId)
        requireValidIdentifier(formId)
        require(schemaVersion >= 1)
        val payloadBytes = FormDraftPayloadCodec.encode(payload)
        val requestedAt = clock()
        require(
            expiresAtEpochMillis > requestedAt &&
                expiresAtEpochMillis <= requestedAt + MAX_LIFETIME_MILLIS
        ) { "Prazo de validade do rascunho inválido." }

        val savedEntity = lifecycleManager.withOperation { session ->
            session.database.withTransaction {
                val now = clock()
                require(expiresAtEpochMillis > now) { "Prazo de validade do rascunho inválido." }
                val dao = session.database.formDraftDao()
                val existing = dao.findByIdForWrite(draftId)

                if (existing != null && existing.status == STATUS_ACTIVE &&
                    existing.expiresAtEpochMillis <= now
                ) {
                    dao.expireDue(now)
                    null
                } else {
                    require(existing == null || existing.status == STATUS_ACTIVE) {
                        "O rascunho não está disponível para atualização."
                    }
                    if (existing != null) {
                        require(existing.moduleId == moduleId && existing.formId == formId) {
                            "A identidade do rascunho não pode ser alterada."
                        }
                        require(existing.schemaVersion == schemaVersion) {
                            "A versão do esquema do rascunho não pode mudar sem migração explícita."
                        }
                    }

                    val key = if (existing == null) {
                        keyRotationManager.createDataKey(KEY_PURPOSE)
                    } else {
                        keyRotationManager.getDataKey(existing.keyId, KEY_PURPOSE)
                    }
                    val payloadFormatVersion = FormDraftPayloadCodec.FORMAT_VERSION
                    val createdAt = existing?.createdAtEpochMillis ?: now
                    val context = authenticatedContext(
                        draftId,
                        moduleId,
                        formId,
                        schemaVersion,
                        payloadFormatVersion,
                        privacyLevel.name,
                        mode.name,
                        createdAt,
                        expiresAtEpochMillis
                    )
                    val encrypted = CryptoEngine.encrypt(
                        plainText = payloadBytes,
                        dataKey = key.key,
                        keyId = key.keyId,
                        authenticatedContext = context
                    )
                    val writeNow = clock()
                    require(expiresAtEpochMillis > writeNow) {
                        "Prazo de validade do rascunho expirou durante a gravação."
                    }
                    val entity = FormDraftEntity(
                        draftId = draftId,
                        moduleId = moduleId,
                        formId = formId,
                        schemaVersion = schemaVersion,
                        mode = mode.name,
                        privacyLevel = privacyLevel.name,
                        keyId = key.keyId,
                        payloadFormatVersion = payloadFormatVersion,
                        nonce = encrypted.nonce,
                        ciphertext = encrypted.ciphertext,
                        createdAtEpochMillis = createdAt,
                        updatedAtEpochMillis = writeNow,
                        expiresAtEpochMillis = expiresAtEpochMillis,
                        status = STATUS_ACTIVE
                    )

                    val writeResult = if (existing == null) {
                        dao.insertActiveIfAbsent(
                            draftId = entity.draftId,
                            moduleId = entity.moduleId,
                            formId = entity.formId,
                            schemaVersion = entity.schemaVersion,
                            mode = entity.mode,
                            privacyLevel = entity.privacyLevel,
                            keyId = entity.keyId,
                            payloadFormatVersion = entity.payloadFormatVersion,
                            nonce = entity.nonce,
                            ciphertext = entity.ciphertext,
                            createdAtEpochMillis = entity.createdAtEpochMillis,
                            updatedAtEpochMillis = entity.updatedAtEpochMillis,
                            expiresAtEpochMillis = entity.expiresAtEpochMillis,
                            status = entity.status
                        )
                    } else {
                        dao.updateIfUnchanged(
                            draftId = entity.draftId,
                            moduleId = entity.moduleId,
                            formId = entity.formId,
                            schemaVersion = entity.schemaVersion,
                            mode = entity.mode,
                            privacyLevel = entity.privacyLevel,
                            keyId = entity.keyId,
                            payloadFormatVersion = entity.payloadFormatVersion,
                            nonce = entity.nonce,
                            ciphertext = entity.ciphertext,
                            updatedAtEpochMillis = entity.updatedAtEpochMillis,
                            expiresAtEpochMillis = entity.expiresAtEpochMillis,
                            nowEpochMillis = writeNow,
                            expectedCreatedAtEpochMillis = existing.createdAtEpochMillis,
                            expectedUpdatedAtEpochMillis = existing.updatedAtEpochMillis,
                            expectedKeyId = existing.keyId,
                            expectedNonce = existing.nonce,
                            expectedCiphertext = existing.ciphertext
                        ).toLong()
                    }
                    check(writeResult > 0L) {
                        "O rascunho foi alterado, descartado, expirado ou criado em simultâneo. Recarregue antes de tentar novamente."
                    }
                    entity
                }
            }
        }
        return checkNotNull(savedEntity) {
            "O rascunho expirou e não pode ser substituído."
        }
    }

    suspend fun loadDraft(
        draftId: String,
        moduleId: String,
        formId: String,
        expectedSchemaVersion: Int? = null
    ): FormDraftLoadResult {
        requireValidIdentifier(draftId)
        requireValidIdentifier(moduleId)
        requireValidIdentifier(formId)
        val entity = lifecycleManager.withOperation {
            it.database.formDraftDao().findByIdentity(draftId, moduleId, formId)
        } ?: return FormDraftLoadResult.NotFound

        if (entity.status == STATUS_SUBMITTED) return FormDraftLoadResult.Submitted
        if (entity.status == STATUS_EXPIRED || entity.expiresAtEpochMillis <= clock()) {
            lifecycleManager.withOperation {
                it.database.formDraftDao().expireDue(clock())
            }
            return FormDraftLoadResult.Expired
        }
        if (entity.status != STATUS_ACTIVE) return FormDraftLoadResult.SchemaUnavailable
        if (expectedSchemaVersion != null && expectedSchemaVersion != entity.schemaVersion) {
            return FormDraftLoadResult.SchemaUnavailable
        }
        if (entity.payloadFormatVersion != FormDraftPayloadCodec.FORMAT_VERSION ||
            runCatching { FormMode.valueOf(entity.mode) }.isFailure ||
            runCatching { FormPrivacyLevel.valueOf(entity.privacyLevel) }.isFailure
        ) {
            return FormDraftLoadResult.SchemaUnavailable
        }

        val key = keyRotationManager.getDataKey(entity.keyId, KEY_PURPOSE)
        val decrypted = CryptoEngine.decrypt(
            payload = EncryptedPayload(
                formatVersion = CryptoEngine.FORMAT_VERSION,
                keyId = entity.keyId,
                nonce = entity.nonce,
                ciphertext = entity.ciphertext
            ),
            dataKey = key.key,
            expectedKeyId = entity.keyId,
            authenticatedContext = authenticatedContext(
                entity.draftId,
                entity.moduleId,
                entity.formId,
                entity.schemaVersion,
                entity.payloadFormatVersion,
                entity.privacyLevel,
                entity.mode,
                entity.createdAtEpochMillis,
                entity.expiresAtEpochMillis
            )
        )
        return FormDraftLoadResult.Available(
            entity,
            FormDraftPayloadCodec.decode(decrypted)
        )
    }

    suspend fun listDrafts(moduleId: String, limit: Int = 100): List<FormDraftEntity> {
        requireValidIdentifier(moduleId)
        require(limit in 1..500)
        expireDueDrafts()
        return lifecycleManager.withOperation {
            it.database.formDraftDao().listForModule(moduleId, limit)
        }
    }

    suspend fun expireDueDrafts(): Int {
        val now = clock()
        return lifecycleManager.withOperation {
            it.database.formDraftDao().expireDue(now)
        }
    }

    /**
     * Submission completion remains unavailable until the owning module supplies a
     * non-forgeable persistence receipt through its approved module-owned contract.
     * This repository deliberately does not accept a caller-provided Boolean.
     */

    suspend fun discardExplicitly(
        draftId: String,
        moduleId: String,
        formId: String
    ): Boolean {
        requireValidIdentifier(draftId)
        requireValidIdentifier(moduleId)
        requireValidIdentifier(formId)
        return lifecycleManager.withOperation {
            it.database.formDraftDao().deleteExplicitly(draftId, moduleId, formId) == 1
        }
    }

    private fun authenticatedContext(
        draftId: String,
        moduleId: String,
        formId: String,
        schemaVersion: Int,
        payloadFormatVersion: Int,
        privacyLevel: String,
        mode: String,
        createdAtEpochMillis: Long,
        expiresAtEpochMillis: Long
    ): ByteArray = listOf(
        "lumiere:form-draft:v1",
        draftId,
        moduleId,
        formId,
        schemaVersion.toString(),
        payloadFormatVersion.toString(),
        privacyLevel,
        mode,
        createdAtEpochMillis.toString(),
        expiresAtEpochMillis.toString()
    ).joinToString("|").toByteArray(StandardCharsets.UTF_8)

    private fun requireValidIdentifier(value: String) {
        require(value.length in 1..128 && value.matches(Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")))
    }

    companion object {
        const val KEY_PURPOSE = "form_drafts"
        private const val STATUS_ACTIVE = "ACTIVE"
        private const val STATUS_EXPIRED = "EXPIRED"
        private const val STATUS_SUBMITTED = "SUBMITTED"
        private const val DEFAULT_LIFETIME_MILLIS = 30L * 24 * 60 * 60 * 1000
        private const val MIN_LIFETIME_MILLIS = 60_000L
        private const val MAX_LIFETIME_MILLIS = 365L * 24 * 60 * 60 * 1000
    }
}
