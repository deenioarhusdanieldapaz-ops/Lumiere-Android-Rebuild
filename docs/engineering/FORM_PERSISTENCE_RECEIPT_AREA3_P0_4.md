# Fase 4 — Bloco 1 — Área 3
## Contrato de confirmação de persistência (P0.4)

### Objetivo

Impedir que a sessão seja marcada como `SUBMITTED` apenas porque o chamador emitiu um evento genérico. A confirmação deve estar vinculada à operação em curso e à revisão persistida pelo módulo proprietário.

### Contrato

- `SubmissionStarted` transporta `operationId`, `idempotencyKey` e `expectedRevision`.
- A sessão guarda esses identificadores enquanto a operação está em curso.
- `PersistenceConfirmed` exige um `FormPersistenceReceipt` opaco.
- O recibo contém apenas identidade e metadados de revisão: módulo, formulário, schema, operação, chave de idempotência, revisão esperada, revisão persistida e instante de commit.
- O recibo não contém valores do formulário, anexos, credenciais ou conteúdo L2/L3.
- O recibo só corresponde à sessão quando todos os identificadores coincidem e a revisão persistida avança relativamente à revisão esperada.
- Uma confirmação repetida é rejeitada porque o resultado da submissão já deixou de estar `IN_FLIGHT`.
- Se o acesso for revogado durante a operação, a sessão mantém `ACCESS_DENIED`; o resultado persistido é registado separadamente sem revelar conteúdo protegido.
- Retomar a edição limpa o contexto da submissão anterior.

### Fronteira de confiança

`FormPersistenceReceipt` tem construtor privado e é emitido pela função interna `issueAfterCommit`. Esta função é uma fronteira de API do módulo Kotlin, não uma fronteira criptográfica ou de isolamento entre módulos Android compilados no mesmo módulo Gradle.

O adaptador do módulo proprietário deve chamar a emissão apenas depois de a transação de persistência ter sido confirmada. Não deve emitir recibos para gravações pendentes, falhadas, conflitantes ou apenas aceites em memória.

### Integração ainda necessária

O repositório atual contém o contrato da sessão e o mecanismo de drafts, mas não demonstra adaptadores reais de submissão dos módulos proprietários ligados a este recibo. Portanto:

- o reducer consegue rejeitar recibos incompatíveis;
- os testes unitários verificam identidade, revisão, idempotência e repetição;
- a confirmação end-to-end continua pendente até existirem adaptadores reais que emitam o recibo após commit confirmado.

Não criar um adaptador fictício para fazer a integração parecer concluída.

### Testes

- submissão só começa com contexto válido;
- recibo correto confirma a persistência;
- recibos com módulo, formulário, schema, operação, idempotência ou revisão divergentes são rejeitados;
- confirmação sem operação em curso é rejeitada;
- repetição de confirmação é rejeitada;
- revogação de acesso durante submissão preserva o estado protegido e regista o resultado durável.

### Limites

Este contrato não substitui autorização, validação de domínio, aprovação STRICT/APPROVAL, transação Room, idempotência no repositório nem controlo de concorrência. O módulo proprietário continua responsável por todos esses pontos.
