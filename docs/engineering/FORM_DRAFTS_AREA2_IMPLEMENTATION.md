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

As gravações concorrentes são protegidas por uma transação Room que abrange leitura, criação/recuperação da DEK, cifra e persistência do rascunho. Novas identidades usam INSERT OR IGNORE condicionado a status ACTIVE (sem substituir registos existentes nem permitir inserir SUBMITTED); atualizações usam compare-and-set sobre identidade, estado ACTIVE, prazo, createdAt, timestamp, keyId, nonce e ciphertext da versão lida. O descarte é uma operação SQL atómica que serializa com a transação. Uma gravação baseada num snapshot alterado falha em vez de sobrescrever. A proteção não depende de Mutex local do repositório. Na composição de produção, `LumiereApplication` inicializa uma única `DatabaseLifecycleManager`, constrói `KeyRotationManager` com esse mesmo gestor e constrói `FormDraftRepository` com a mesma instância de ambos. O `KeyRotationManager` recebe o DAO da instância Room inicial, mas as operações de produção resolvem o DAO pela sessão ativa do gestor; assim, a substituição controlada da base não deixa o gestor a operar sobre o DAO antigo. A sessão de coroutine é reutilizada em chamadas aninhadas, permitindo que a criação do envelope DEK participe da transação do rascunho. Instâncias sem lifecycle manager continuam permitidas apenas para testes isolados que fornecem DAO próprio.

## Backups

O gestor valida backups SQLite das versões 9 e 10. Ao restaurar um backup v9 numa aplicação v10, a reabertura Room aplica a migração 9→10. Versões anteriores não suportadas ou futuras continuam rejeitadas. A cópia de rollback existente permanece ativa para falhas durante instalação/reabertura.

O backup da base não contém a master key do Android Keystore. A recuperação noutro dispositivo não é garantida.

## Testes adicionados ou atualizados

- Codec: round-trip de valores tipados, precisão decimal e preservação de campos desconhecidos.
- CryptoEngine: contexto autenticado impede reutilização de ciphertext com outro ID/versão.
- Gestão de chaves: recuperação por ID/finalidade, preservação após rotação e provisionamento inicial condicionado à ausência de histórico.
- DAO: inserção apenas ACTIVE e sem substituição, recusa de inserção SUBMITTED, expiração, isolamento por módulo/formulário, compare-and-set com dois escritores simultâneos e descarte concorrente com atualização/criação transacional. Não há API DAO para SUBMITTED.\n- Repositório instrumentado na composição real da aplicação: save/load cifrado, atualização com a mesma DEK, isolamento de identidade, descarte, adulteração de metadados autenticados, expiração e rollback de envelope DEK quando a persistência do rascunho falha.
- Room: migração 9→10, colunas/índices e preservação de dados existentes.
- Backup: aceitação de v9 e restauro com migração para v10, mantendo os testes de rollback existentes.

## Pendências técnicas verificadas

- O projeto aplica o Room Gradle Plugin `androidx.room` na mesma versão `2.8.5` da biblioteca Room. O `schemaDirectory` está configurado para `app/schemas`; para a variante Android `debug`, a exportação esperada é `app/schemas/debug/app.lumiere.lifemanager.AppDatabase/10.json`. A tarefa `verifyRoomSchemaExport` depende de `kspDebugKotlin` e de `copyRoomSchemas`, e valida hash de identidade, tabela `form_drafts` e os dois índices definidos pela migração. Também regista os argumentos Room fornecidos à tarefa KSP e os ficheiros do directório intermédio `build/intermediates/room/schemas/kspDebugKotlin`, para diagnosticar ausência de exportação. `assembleDebug`, `testDebugUnitTest` e `lintDebug` dependem desta verificação. Nenhum hash é escrito manualmente.
- Não existe API de conclusão SUBMITTED: falta definir um recibo/capability emitido pelo módulo proprietário após persistência confirmada. A API anterior baseada em Boolean foi removida para não aceitar uma confirmação arbitrária.
- A chave mestra Android Keystore, se provisionada pela primeira vez, não é transacional com SQLite. Uma falha pode deixar a chave mestra inicial provisionada, mas sem envelope de dados persistido. O teste de falha de persistência verifica especificamente o rollback do envelope DEK e do rascunho na transação Room.
- O CI #67 (run `49071273051`, SHA `f9c853a1feb80fb7445aff0e182cb4c9ade1e4d6`) falhou porque o schema da variante não estava presente. O CI #68 (run `49071862327`, SHA `a5ea5c185579e75b33812607e7a217cedca14cb6`) encontrou apenas o `10.json` legado da raiz, ainda provisório; `copyRoomSchemas` terminou `NO-SOURCE`. Portanto, o caminho de variante não foi refutado: a exportação KSP não produziu o ficheiro intermédio. A revisão seguinte acrescenta diagnóstico dos argumentos KSP e do directório intermédio, mantendo a verificação do caminho `debug` documentado pelo Room. O CI #69 (run `49072815416`, SHA `6e8d3ff5944859756c685b40be4beb65b9541b37`) parou antes da execução KSP: o script Kotlin DSL não compilou porque `orEmpty()` não estava disponível no tipo reflectido `Iterable<*>?`. A correção seguinte materializa a coleção com `toList()` e trata explicitamente a ausência com `emptyList()`. O CI #70 (run `49073528647`, SHA `b5ed2f2ba39d465d2300dc36ea3d4a79c100be34`) compilou e executou KSP, mas `copyRoomSchemas` continuou `NO-SOURCE`. O diagnóstico reportou `Room KSP arguments=[]`. A inspeção revelou que a propriedade `getCommandLineArgumentProviders` pode ser um `ListProperty`, e não uma coleção `Iterable` diretamente; a leitura anterior não materializava esse valor. A correção agora tenta `getOrNull()` por reflexão quando o valor não é `Iterable`, e regista também o tipo do contentor. Isto melhora o diagnóstico sem adicionar provider manual nem alterar versões. O CI #71 (run `49074472967`, SHA `127e23b5efc8ab2f98bc7bc051b7c5afc4ff21b8`) confirmou que o contentor é `DefaultListProperty` e que os argumentos `room.internal.schemaInput` e `room.internal.schemaOutput` chegam à tarefa `KspAATask_Decorated`; contudo, a pasta intermédia continuou vazia e `copyRoomSchemas` ficou `NO-SOURCE`. Foi autorizado um diagnóstico adicional que regista a hierarquia da tarefa, a disponibilidade/atribuibilidade de `KspAATask`, as classes dos argument providers, métodos relacionados com processor/plugin e os diretórios de entrada da tarefa de cópia. A alteração é exclusivamente diagnóstica: não muda versões, não adiciona provider manual e não altera esquemas. O CI #72 (run `49075030597`, SHA `46d901641199301c3426a31b6b106188e42ed8aa`) confirmou KSP2 (`KspAATask`) e a presença de `RoomArgumentProvider` com `schemaInput` e `schemaOutput`, mas a saída continuou vazia; a etapa `Build, test and lint` falhou em `verifyRoomSchemaExport`, antes de instrumentados/APK. O diagnóstico anterior não inspecionava a configuração resolvida de processadores. A nova verificação regista se `kspDebug` existe, os JARs resolvidos, os JARs `room-compiler`, os descritores `META-INF/services` e classes provider dentro do artefacto. Se `room-compiler` não estiver na configuração resolvida, a tarefa falha com mensagem explícita. Isto distingue dependência ausente de falha de descoberta/execução do provider, sem mudar versões, adicionar provider manual ou editar schemas. O próximo CI deve fornecer essa evidência.

## Limites

Não foram introduzidos módulos produtores, UI de formulários, sincronização externa, WorkManager, dependências novas ou uma base de dados paralela. Não há submissão automática nem escrita em tabelas de módulos proprietários.
