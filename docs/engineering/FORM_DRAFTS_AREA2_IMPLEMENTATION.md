# Área 2 — Etapa 4: Rascunhos de formulários

## Âmbito

Implementação da persistência cifrada de rascunhos na base Room existente. Um rascunho não é um registo oficial, não confirma submissão e não executa operações do módulo proprietário.

## Estrutura persistente

A entidade `FormDraftEntity` guarda apenas identidade e metadados operacionais em claro: identificadores do módulo/formulário/rascunho, versão do esquema, modo, classificação de privacidade, identificador da DEK, versão do formato, nonce, ciphertext, datas e estado. Os valores dos campos, estado de edição, secção atual e secções validadas ficam no payload cifrado.

A tabela `form_drafts` é adicionada pela migração aditiva Room 9→10, com índices para listagem por módulo/estado/data e expiração/estado.

## Cifragem e gestão de chaves

Os rascunhos usam o mecanismo existente `KeyRotationManager` e envelopes persistidos em `security_keys`, com finalidade exclusiva `form_drafts`. A DEK é recuperada pelo identificador e a finalidade é verificada antes do unwrap. A rotação existente continua a reproteger o envelope sem substituir a DEK.

O `CryptoEngine` mantém compatibilidade com chamadas anteriores e aceita contexto autenticado adicional. O repositório vincula o ciphertext ao ID do rascunho, módulo, formulário, versão do esquema, versão do payload, classificação, modo e datas de criação/expiração; uma alteração desses metadados invalida a autenticação.

A chave mestra inicial só é criada na primeira utilização quando não existem envelopes nem registos de rotação. Se houver histórico e a chave mestra estiver ausente, a operação falha fechada; não é criada uma chave substituta.

## Payload e compatibilidade

O codec guarda valores tipados, preservando a representação decimal exata e apenas referências tipadas para anexos. Tipos de valor desconhecidos são preservados como JSON opaco. Não são aceites estados de sessão que permitam retomar diretamente para submissão.

Se a versão do esquema não corresponder à versão solicitada, o repositório devolve indisponibilidade sem reescrever ou eliminar o ciphertext. Não existe migração automática de payload nesta etapa.

## Ciclo de vida

Estados persistidos: ACTIVE, EXPIRED e SUBMITTED. A expiração atualiza o estado e não elimina o registo. O descarte só ocorre através da operação explícita. A transição para SUBMITTED exige confirmação explícita de persistência pelo módulo proprietário; guardar ou recuperar um rascunho nunca submete automaticamente.

## Backups

O gestor valida backups SQLite das versões 9 e 10. Ao restaurar um backup v9 numa aplicação v10, a reabertura Room aplica a migração 9→10. Versões anteriores não suportadas ou futuras continuam rejeitadas. A cópia de rollback existente permanece ativa para falhas durante instalação/reabertura.

O backup da base não contém a master key do Android Keystore. A recuperação noutro dispositivo não é garantida.

## Testes adicionados ou atualizados

- Codec: round-trip de valores tipados, precisão decimal e preservação de campos desconhecidos.
- CryptoEngine: contexto autenticado impede reutilização de ciphertext com outro ID/versão.
- Gestão de chaves: recuperação por ID/finalidade, preservação após rotação e provisionamento inicial condicionado à ausência de histórico.
- DAO: persistência, expiração, submissão explícita e descarte.
- Room: migração 9→10, colunas/índices e preservação de dados existentes.
- Backup: aceitação de v9 e restauro com migração para v10, mantendo os testes de rollback existentes.

## Limites

Não foram introduzidos módulos produtores, UI de formulários, sincronização externa, WorkManager, dependências novas ou uma base de dados paralela. Não há submissão automática nem escrita em tabelas de módulos proprietários.
