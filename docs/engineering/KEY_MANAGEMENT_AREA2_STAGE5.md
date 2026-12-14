# Área 2 — Etapa 5: Cifragem, envelopes e gestão de chaves

## Âmbito

Revisão e reforço do mecanismo de chaves existente para rascunhos cifrados. Esta etapa reutiliza `KeyManagement`, `KeyEnvelope`, `CryptoEngine`, `KeyRotationManager` e a tabela `security_keys`; não introduz uma segunda infraestrutura criptográfica.

## Alterações desta revisão

- `KeyRotationManager.startRotation` verifica a existência de uma rotação inacabada antes de provisionar a chave mestra de destino. A verificação transacional em `SecurityKeyDao.startRotationWhenIdle` permanece como autoridade final contra concorrência.
- O cancelamento durante o processamento da rotação tenta marcar o registo como `PAUSED` usando `NonCancellable`, preservando o progresso confirmado e permitindo retoma posterior.
- O teste instrumentado cobre a recusa de uma segunda rotação sem provisionar a chave mestra da versão rejeitada.
- Os testes de `CryptoEngine` verificam que alterações na identidade do rascunho, módulo, formulário, esquema, classificação, modo e datas invalidam a autenticação; também verificam o limite do contexto autenticado.

## Integração de produção verificada

`LumiereApplication` cria um único `DatabaseLifecycleManager`, instancia `KeyRotationManager` com esse gestor e entrega a mesma instância ao `FormDraftRepository`. O repositório usa a finalidade `form_drafts`, recupera a DEK pelo ID e finalidade, e fornece contexto autenticado com identidade, versões, classificação, modo e datas.

## Limites e falhas seguras

- As chaves mestras são versionadas no Android Keystore; não são exportadas no backup SQLite.
- As DEKs são independentes, protegidas por envelopes AES-GCM e persistidas em `security_keys`.
- A rotação reprotege a mesma DEK; não cria uma DEK substituta.
- A chave mestra inicial só é provisionada quando não há envelopes nem histórico de rotação. A ausência de uma chave com histórico existente bloqueia a operação.
- A perda da chave Android Keystore não pode ser resolvida a partir do backup SQLite; recuperação noutro dispositivo não é garantida.
- Não existe eliminação automática de chaves mestras antigas.
- A criação da chave mestra Android Keystore não participa na transação SQLite. Uma falha posterior pode deixar uma chave mestra sem envelope; a política de provisionamento inicial continua a falhar fechada quando existe histórico.
- O contexto autenticado vazio continua permitido pela API genérica do `CryptoEngine` para compatibilidade. O caminho de produção de rascunhos fornece contexto não vazio.

## Validação

Os testes foram atualizados nesta revisão, mas a execução de CI para o novo commit ainda é necessária. Não se declara a Etapa 5 concluída até o CI executar os testes unitários e instrumentados no SHA exato desta revisão e os resultados serem inspecionados.
