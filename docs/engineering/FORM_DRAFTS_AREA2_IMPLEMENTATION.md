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

Estados persistidos: ACTIVE, EXPIRED e SUBMITTED. A expiração atualiza o estado e não elimina o registo. O descarte só ocorre através da operação explícita. A leitura e o descarte são condicionados simultaneamente por draftId, moduleId e formId; uma identidade divergente não revela nem altera o rascunho. Não existe operação DAO nem API do repositório para mudar um rascunho para SUBMITTED. Essa transição fica bloqueada até existir um recibo/capability não forjável emitido pelo módulo proprietário após persistência confirmada. Guardar ou recuperar um rascunho nunca submete automaticamente.

As gravações concorrentes são protegidas por uma transação Room que abrange leitura, criação/recuperação da DEK, cifra e persistência do rascunho. Novas identidades usam INSERT OR IGNORE condicionado a status ACTIVE (sem substituir registos existentes nem permitir inserir SUBMITTED); atualizações usam compare-and-set sobre identidade, estado ACTIVE, prazo, createdAt, timestamp, keyId, nonce e ciphertext da versão lida. O descarte é uma operação SQL atómica que serializa com a transação. Uma gravação baseada num snapshot alterado falha em vez de sobrescrever. A proteção não depende de Mutex local do repositório. Quando KeyRotationManager é construído com a mesma DatabaseLifecycleManager, o coordenador reutiliza a sessão ativa e o envelope DEK e o rascunho participam da mesma transação Room. Essa configuração é uma precondição obrigatória para a futura composição de produção; o wiring continua pendente e ainda não foi demonstrado.

## Backups

O gestor valida backups SQLite das versões 9 e 10. Ao restaurar um backup v9 numa aplicação v10, a reabertura Room aplica a migração 9→10. Versões anteriores não suportadas ou futuras continuam rejeitadas. A cópia de rollback existente permanece ativa para falhas durante instalação/reabertura.

O backup da base não contém a master key do Android Keystore. A recuperação noutro dispositivo não é garantida.

## Testes adicionados ou atualizados

- Codec: round-trip de valores tipados, precisão decimal e preservação de campos desconhecidos.
- CryptoEngine: contexto autenticado impede reutilização de ciphertext com outro ID/versão.
- Gestão de chaves: recuperação por ID/finalidade, preservação após rotação e provisionamento inicial condicionado à ausência de histórico.
- DAO: inserção apenas ACTIVE e sem substituição, recusa de inserção SUBMITTED, expiração, isolamento por módulo/formulário, compare-and-set com dois escritores simultâneos e descarte concorrente com atualização/criação transacional. Não há API DAO para SUBMITTED.
- Room: migração 9→10, colunas/índices e preservação de dados existentes.
- Backup: aceitação de v9 e restauro com migração para v10, mantendo os testes de rollback existentes.

## Pendências técnicas verificadas

- O schema 10 versionado ainda contém `identityHash` provisório (`pending-room-export`). Só a execução do processador Room/KSP pode gerar o hash real; este ficheiro não deve ser preenchido manualmente.
- O repositório não tem ainda uma API de conclusão SUBMITTED: falta definir um recibo/capability emitido pelo módulo proprietário após persistência confirmada. A API anterior baseada em Boolean foi removida para não aceitar uma confirmação arbitrária.
- Ainda não existem testes de integração do FormDraftRepository para save/load cifrado, divergência de AAD/metadados, falha de persistência e lifecycle completo.
- A transação do rascunho está implementada. A atomicidade conjunta do envelope depende da precondição de wiring acima: KeyRotationManager tem de receber a mesma DatabaseLifecycleManager. A chave mestra Android Keystore, se provisionada pela primeira vez, não é transacional com SQLite; uma falha pode deixar a chave mestra inicial provisionada, mas sem envelope de dados persistido.
- A construção/wiring de produção de KeyRotationManager e FormDraftRepository continua por integrar num ponto de composição da aplicação.

## Limites

Não foram introduzidos módulos produtores, UI de formulários, sincronização externa, WorkManager, dependências novas ou uma base de dados paralela. Não há submissão automática nem escrita em tabelas de módulos proprietários.
