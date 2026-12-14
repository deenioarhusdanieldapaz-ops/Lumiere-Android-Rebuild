# Área 2 — Etapa 6: Room, migração, backup e restauro

## Estado

**VALIDADO TECNICAMENTE pela CI no commit `5c1bf42adf685b5c29bd8e95c500ef3a36b947fc`.**

Este registo documenta o âmbito implementado, a evidência de testes e os limites conhecidos. A aprovação formal da etapa e qualquer avanço de fase continuam sob decisão do proprietário.

## Âmbito revisto

- Base Room na versão 10.
- Migração aditiva `MIGRATION_9_10`, que cria `form_drafts` e os dois índices de consulta/expiração, sem substituir tabelas existentes.
- Gestão do ciclo de vida da instância Room através de `DatabaseLifecycleManager` e coordenação de operações normais/manutenção exclusiva.
- Backup SQLite com checkpoint WAL, cópia temporária, validação e finalização por rename.
- Restauro por staging, preservação da base anterior para rollback, reabertura controlada da base e migração Room quando necessário.
- Validação de integridade SQLite por todas as linhas de `PRAGMA integrity_check`; resultado vazio ou qualquer linha diferente de `ok` é rejeitado.
- Verificação do esquema Room versionado contra a implementação gerada por KSP.

## Comportamento de backup e restauro

### Backup

O backup é criado sob manutenção exclusiva. O gestor faz checkpoint WAL, fecha a instância ativa, copia o ficheiro SQLite para um ficheiro temporário, valida integridade e `user_version`, e só depois finaliza o ficheiro. O gestor reabre a base no bloco de finalização.

A operação também suporta um identificador estável, para recuperar o backup já criado para o mesmo identificador em vez de gerar outro ficheiro. O resultado inclui tamanho e SHA-256 calculado sobre o ficheiro.

### Validação

São aceites bases com `user_version` 9 e 10. Ficheiros ausentes, vazios, não SQLite, com integridade inválida, sem resultado de integridade ou com versões não suportadas são rejeitados.

O SHA-256 devolvido é um resumo calculado para identificação/verificação posterior. **Não é uma assinatura nem uma autenticação confiável do backup**, pois não existe manifesto autenticado ou segredo externo que permita validar a origem contra adulteração.

### Restauro

O ficheiro de origem é validado antes de entrar na manutenção exclusiva e copiado para staging. A base ativa é fechada, os sidecars WAL/SHM são removidos, e a base original é renomeada para uma cópia de rollback antes da instalação do staging.

Se a instalação ou reabertura falhar, o código tenta remover a substituição e repor a base original. Se o restauro for concluído mas a limpeza da cópia de rollback falhar, essa cópia é preservada e o erro é comunicado; não é apagada silenciosamente.

Ao restaurar uma base v9, a reabertura através do Room aplica a migração 9→10. A validação instrumentada confirma a preservação de dados legados e a criação da tabela nova.

## Evidência de testes

A CI Android #96 executou o commit `5c1bf42adf685b5c29bd8e95c500ef3a36b947fc` e terminou com conclusão `success`.

- Compilação, testes unitários e lint: aprovados.
- `verifyRoomSchemaExport`: aprovado; a tarefa depende de `kspDebugKotlin`, encontra `AppDatabase_Impl` gerada e confirma que contém o identity hash do esquema versionado; também valida versão, tabela e índices de `form_drafts`.
- Testes instrumentados: **86/86 concluídos, 0 ignorados e 0 falhados**.
- Upload dos snapshots Room, APK debug e relatórios: concluído.

Cobertura instrumentada relevante:

- Migração 9→10: verifica versão 10, preservação de dados preexistentes, colunas e índices de `form_drafts), e integridade SQLite.
- Backup: ficheiro válido, tamanho, SHA-256, rejeição de ficheiros inválidos/vazios e versão incompatível.
- Restauro: recuperação de dados existentes no backup; rollback após falha simulada na instalação; rollback após falha de reabertura; preservação da cópia de rollback quando a limpeza falha.
- Backup v9: validação e restauro com migração efetiva para v10.
- Rascunhos cifrados: ciphertext e envelope DEK são preservados juntos no backup e recuperados após restauro, na mesma instalação.
- Ciclo de vida: inicialização repetida mantém o mesmo coordenador e a mesma instância ativa da base.
- A validação de integridade percorre todas as linhas de `PRAGMA integrity_check`, não apenas a primeira.

## Limites e riscos conhecidos

1. **Android Keystore:** as chaves mestras não fazem parte do ficheiro SQLite. O backup contém dados cifrados e envelopes DEK, mas não exporta a chave mestra Android Keystore.
2. **Mesmo dispositivo:** a recuperação dos dados cifrados depende de a chave mestra original continuar disponível no Android Keystore.
3. **Outro dispositivo:** não há garantia de recuperação noutro dispositivo. Não foi criado um mecanismo novo de recuperação ou transferência de chaves.
4. **Integridade versus autenticidade:** `PRAGMA integrity_check` deteta problemas estruturais SQLite; o SHA-256 identifica o conteúdo calculado. Nenhum dos dois, isoladamente, prova a origem confiável do backup ou impede adulteração deliberada.
5. **Manifesto autenticado:** não existe manifesto externo autenticado, assinatura ou MAC confiável associado ao backup.
6. **Versões:** apenas bases v9 e v10 são aceites. Versões anteriores e futuras são rejeitadas por política explícita.
7. **Testes reais:** a CI valida o comportamento no emulador; não substitui ensaios de perda física do dispositivo, reinstalação, migração de Keystore ou recuperação entre dispositivos reais.

## Decisão de fase

A CI #96 fornece evidência positiva para a compilação, esquema Room, migração, backup/restauro, rollback e testes instrumentados desta revisão. A etapa fica **tecnicamente validada no código e ambiente de CI testados**, mantendo os limites acima explícitos.

Não foi feita alteração à branch `main`, merge, publicação de APK ou avanço automático para a Etapa 7.
