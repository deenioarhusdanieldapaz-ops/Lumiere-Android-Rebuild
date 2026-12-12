# Fase 4 · Bloco 1 · Área 1 — Cartão Universal Adaptativo

Estado: navegação tipada e integração visual atualizadas; dados fictícios removidos; validação CI e revisão visual do utilizador pendentes; revisão do Arquiteto Técnico pendente  
Contrato: versão 1

## Incluído nesta entrega

- Contrato tipado único com as nove variantes: SUMMARY, TASK, HABIT, PROJECT, INSIGHT, ALERT, APPROVAL, EVENT e ENTITY.
- Identificador estável, módulo de origem, título/subtítulo, conteúdo tipado, estado, prioridade, ações declarativas, metadados, classificação de privacidade, rótulo de acessibilidade e versão do contrato.
- Validador que rejeita identificadores, versões, variantes, ações, metadados, progresso e campos textuais inválidos.
- Limites explícitos para títulos, subtítulos, rótulos, conteúdo, ações e metadados; campos opcionais fornecidos não podem ser vazios ou conter apenas espaços.
- Campo opcional `detailsText` para narrativa completa adicional, limitado a 16 384 pontos de código Unicode. Os campos tipados existentes continuam a servir de resumo estruturado, com os respetivos limites.
- Os cartões apresentam uma pré-visualização limitada a 240 pontos de código, com reticências quando necessário. A página de detalhe apresenta o resumo estruturado e, quando fornecido, `detailsText` integral, com deslocamento vertical; não há truncagem silenciosa do texto completo.
- Se `detailsText` exceder o limite, o contrato é rejeitado com `INVALID_DETAILS_TEXT`; o conteúdo não é cortado, transferido nem guardado automaticamente noutro local. O produtor tem de corrigir ou dividir o conteúdo de forma explícita.
- Os limites textuais são contados em pontos de código Unicode, não em unidades UTF-16, para evitar contar emojis suplementares como dois caracteres. A validação aplica a mesma regra aos campos obrigatórios e opcionais.
- A entrada do hub é uma State<PublicCardFeed> observável. PublicCardFeed tem construtor privado e só pode ser criado por from(sourceCards), que filtra L0, copia as coleções aninhadas e as expõe como coleções não modificáveis antes de entregar os cartões à UI. O produtor deve publicar um novo feed sempre que conteúdo ou privacidade mudarem; mutações in-place não são suportadas. A UI revalida L0 e os contratos em cada recomposição.
- Revisão estática de contraste da paleta: Ivory e Gold mantêm contraste elevado; Bronze `#9F7A50` apresenta aproximadamente 4,87:1 sobre Noir e 4,71:1 sobre CardSurface `#141414`, acima do mínimo WCAG AA de 4,5:1 para texto normal nessas combinações. Botões principais usam fundo Gold/texto Noir; botões de texto usam Gold explicitamente, evitando depender de cores de tema não especificadas.
- Classificação L0–L3 e mapeamento compatível sem redução de proteção: PUBLIC→L0, PRIVATE→L2, L3→L3. L1 é a categoria interna nova.
- Política de apresentação fechada por defeito: o contrato agora classifica por omissão como L1, nunca como público. Sem integração de autorização confiável, L1, L2 e L3 permanecem ocultos. O produtor deve classificar explicitamente dados públicos como L0.
- UI Compose reutilizável em coluna única: até quatro cartões na vista inicial, «Ver todos os cartões» para a lista completa e detalhe individual. Cartões públicos com identificadores duplicados na mesma lista são excluídos para evitar seleção ambígua.
- Ações representadas apenas por identificadores e intenções tipadas. A UI não executa operações nem contorna mecanismos de aprovação. `available` significa apenas disponibilidade de apresentação/integração, não permissão; `requiresApproval` é uma indicação para encaminhamento, não prova de aprovação.
- Ações indisponíveis (por falta de callback ou por available=false) são controlos Material desativados, anunciados como indisponíveis por tecnologias de apoio. Ações que exigem aprovação identificam essa condição no rótulo e continuam a emitir apenas uma intenção tipada.
- Testes unitários definidos para as nove variantes, privacidade, mapeamento legado, versão, variante, progresso e limites dos campos.

## Limites desta Área 1

- Não foram criados módulos funcionais, consumidores, serviços ou integrações pertencentes a fases/áreas futuras. Isso é intencional e respeita a sequência de implementação do Lumière; a sua ausência não constitui defeito nem pendência desta Área 1.
- A UI permanece um componente reutilizável isolado. A ligação à MainActivity, à navegação global ou a módulos proprietários só deve ser considerada quando estiver prevista e autorizada na respetiva fase/área. Não é trabalho antecipado desta entrega. O único feed aceite pela UI é PublicCardFeed, cuja fábrica privada-construtora filtra L0 antes da composição.
- A classificação de privacidade L0–L3 está definida no contrato dos cartões. A apresentação permanece limitada a L0 nesta implementação, pois não foi introduzida nesta Área 1 uma integração confiável de autorização para conteúdo superior.
- O callback de ação é apenas uma fronteira de emissão de intenção tipada. Não foi criado executor, dispatcher, repositório ou gateway paralelo, nem qualquer consumidor futuro.
- Não foi alterado Room, esquema, entidades, migrações, Manifest, identidade da aplicação ou dependências.

## Validação

- A revisão estática identificou ausência de limites de tamanho em vários campos e aceitação de valores opcionais compostos apenas por espaços; estes pontos foram corrigidos no contrato.
- Foram acrescentados testes unitários para rejeição de título, subtítulo opcional vazio, rótulo de ação excessivo, metadados excessivos e descrição tipada excessiva.
- Foram acrescentados testes para aceitação de `detailsText` no limite, rejeição acima do limite sem truncagem e contagem de pontos de código Unicode.
- Foram acrescentados testes específicos para os limites opcionais de subtítulo e texto completo usando emojis suplementares.
- Os testes não foram executados nesta entrega; não houve execução Gradle local nem workflow manual. Portanto, compilação e execução dos testes continuam por confirmar.
- A revisão estática confirmou contraste aproximado de 16,04:1 para Ivory, 8,07:1 para Gold e 4,87:1 para Bronze sobre Noir; Bronze sobre CardSurface tem aproximadamente 4,71:1. Estes valores cumprem WCAG AA para texto normal nas combinações calculadas.
- A revisão estática verificou rótulo semântico e papel de botão nos cartões, descrição acessível com título/variante/estado/prioridade, títulos marcados como cabeçalhos e estados/prioridades apresentados em português. Controlos de ação indisponíveis são desativados semanticamente. Valores dinâmicos são isolados direcionalmente na apresentação.
- Os cartões e a vista de detalhe usam superfície Noir ligeiramente elevada e contorno subtil para distinguir os limites. O contraste aproximado do Bronze sobre CardSurface (#141414) é 4,71:1; deve ser confirmado por testes visuais e de acessibilidade no dispositivo.
- A acessibilidade por TalkBack, ampliação de texto, navegação por teclado/switch e apresentação em dispositivo ainda não foram verificadas.

## Segurança

- A UI aplica L0 como limite fixo nesta entrega; não aceita um nível de autorização fornecido pelo chamador. Conteúdo L1–L3 permanece oculto.
- A UI emite apenas uma intenção tipada; não executa ações. Não há conteúdo privado incluído em notificações, previews, logs ou argumentos de navegação por este componente.
- Os limites de tamanho reduzem risco de abuso por conteúdo excessivo, mas não substituem a classificação correta de privacidade pelo produtor dos dados.
- O validador rejeita controlos bidi, controlos ISO (exceto LF para texto multilinha) e um conjunto explícito de formatos invisíveis (soft hyphen, combining grapheme joiner, Mongolian vowel separator, zero-width space, word joiner e BOM). Mantém U+200D (zero-width joiner) para preservar sequências legítimas de emojis. A UI envolve valores dinâmicos em isolates direcionais próprios para evitar mistura enganadora de scripts.
- A entrada observável obriga o produtor a publicar um novo PublicCardFeed sempre que conteúdo/privacidade mudem; mutações in-place sem novo estado não são suportadas. PublicCardFeed filtra os níveis não L0 e cria snapshots das coleções antes da UI receber os cartões.
- Nenhum mecanismo de autorização, aprovação, auditoria ou execução existente foi alterado.

## Estado de aceitação

Implementação inicial submetida para revisão técnica. A validação de compilação/testes, a verificação de acessibilidade e a revisão do Arquiteto Técnico permanecem por concluir. Isto não representa aprovação final da Área 1 nem conclusão da Fase 4.


## Resultados da segunda auditoria e fronteiras de confiança

- A política de privacidade não depende da ordem ordinal do enum: os níveis L0–L3 têm classificação explícita. O nível por omissão é L1, para que omissões de classificação não tornem dados internos públicos.
- P1 — Corrigido na fronteira de apresentação: a UI recebe State<PublicCardFeed>, não uma lista bruta. O construtor de PublicCardFeed é privado e from(sourceCards) filtra L0 e copia coleções aninhadas antes de formar o feed. A UI repete a verificação L0. A classificação de origem continua a ser responsabilidade do módulo proprietário; a fábrica não autentica produtores nem corrige classificações falsas.
- O validador é estrutural: verifica formato, limites, consistência e caracteres. Não demonstra a veracidade dos dados, a identidade/autoridade do produtor, nem a correção da classificação de privacidade. Essas verificações pertencem ao módulo proprietário e à futura integração confiável.
- P6 — Delimitação aplicada sem antecipar domínios: `dueLabel`, `dateTimeLabel`, `locationLabel`, `progressLabel`, `priorityLabel` e `stageLabel` são rótulos de apresentação, não dados canónicos nem fontes de cálculo. Valores com semântica uniforme já têm tipos (`progressPercent`, `CardState`, `CardPriority`). Datas, horários, locais e etapas permanecem rótulos fornecidos pelo módulo proprietário até existir um contrato de domínio aprovado para esses conceitos; esta Área 1 não inventa calendários, fusos horários ou modelos de módulos futuros.
- O callback `onActionRequested` é uma fronteira de emissão, não uma fronteira de autorização. O consumidor deve encaminhar a intenção para o ViewModel e mecanismos oficiais do módulo proprietário, revalidando permissões e aprovação antes de qualquer operação. Não é possível provar esse comportamento enquanto não existir um consumidor autorizado nesta Área 1; nenhum callback de demonstração foi adicionado.
- `available` controla apenas se a ação pode ser apresentada como disponível na UI, considerando disponibilidade de integração. Não representa autorização. `requiresApproval` acompanha a intenção e informa que o fluxo oficial de aprovação é obrigatório; não confirma aprovação nem autoriza execução. A UI não executa a operação.
- A validação de caracteres invisíveis é uma lista defensiva explícita, não uma implementação completa de todas as propriedades Unicode de segurança. U+200D é preservado intencionalmente para sequências de emojis. A normalização/validação semântica de texto continua a pertencer à camada proprietária quando necessária.
- P1 — A lista bruta já não é entregue ao componente visual: o feed tipado e as suas coleções são snapshots não modificáveis contendo apenas L0. Risco residual: a fábrica confia na classificação declarada pelo módulo produtor; a autenticação e a classificação correta da origem pertencem à fronteira proprietária.


## Matriz de fecho da auditoria P1–P10

- P1 — Fechado no limite da UI: `PublicCardFeed` tem construtor privado, filtra L0 e copia coleções antes de entregar o estado ao hub. A classificação de origem continua a ser uma responsabilidade de confiança do módulo proprietário.
- P2 — Fechado: a privacidade por omissão é L1; apenas dados explicitamente classificados como L0 podem entrar no feed público.
- P3 — Fechado: a hierarquia L0–L3 usa uma função de classificação explícita, sem depender de `ordinal`.
- P4 — Fechado por contrato/documentação: o validador declara expressamente que valida estrutura, não autenticidade, verdade dos dados, classificação de origem ou autorização.
- P5 — Reforçado, não matematicamente exaustivo: rejeita controlos bidi, controlos ISO (com LF permitido) e uma lista explícita de formatos invisíveis; preserva U+200D para emojis. A lista não substitui análise Unicode completa.
- P6 — Delimitado: percentagem, estado e prioridade são tipados; campos de data/hora/local/etapa permanecem rótulos de apresentação, sem serem tratados como dados canónicos. Um modelo mais rico exige contrato de domínio aprovado.
- P7 — Limite de integração documentado: o callback apenas emite intenção e o consumidor futuro deve encaminhá-la ao ViewModel/módulo proprietário. Não existe consumidor nesta Área 1 para testar esse encaminhamento.
- P8 — Limite de aprovação documentado: `requiresApproval` sinaliza requisito, nunca aprovação. A aprovação efetiva deve ser validada pelo mecanismo oficial no fluxo proprietário; não foi criado um gateway paralelo.
- P9 — Semântica documentada: `available` controla apresentação/disponibilidade de integração, não autorização. A decisão de segurança deve ser revalidada no módulo proprietário.
- P10 — Dependência futura, não implementação desta Área 1: a integração com os mecanismos oficiais de aprovação/execução só pode ocorrer quando o consumidor e o respetivo fluxo estiverem no âmbito e aprovados. Não foi criada integração fictícia nem mecanismo paralelo.

Os pontos P7, P8, P9 e P10 não podem ser considerados testes de integração aprovados nesta entrega: estão delimitados contratualmente e aguardam o consumidor oficial no momento próprio. P5 também permanece uma defesa explícita e limitada, não uma garantia Unicode universal.


## Final static review and handoff to the Technical Architect

Review date: 2026-12-11  
Scope: Fase 4 · Bloco 1 · Área 1 only. This review does not approve or close the whole phase.

### 1. Repository and revision
- Repository: `deenioarhusdanieldapaz-ops/Lumiere-Android-Rebuild`.
- Origin/base commit: `ebd9ea1bd66fa319453037f93598f35d44cece97`.
- Work branch reviewed: `fase4-bloco1-cartao-universal`.
- Reviewed branch head before this report update: `abef018acffc456c1db3dbdf223a7e7c5df9cab5`.
- The branch comparison against `main` reported 24 commits ahead and 0 behind, with five added files and no deleted files. The report-only update will create the next branch commit.
- `main` remains at the origin/base commit. No pull request, merge, release, or publication was performed.

### 2. Final review outcome
The final static inspection found the implementation consistent with the approved scope and the recorded architectural constraints. No further source-code change was made during this final review.

Confirmed in the reviewed source:
- One shared card contract and one reusable Compose hub represent all nine required variants.
- The public UI boundary accepts `State<PublicCardFeed>`, not a raw card list. The feed factory filters to L0 and snapshots the list, metadata, and secondary-action collections before delivery; the UI independently rechecks L0 and validates contracts.
- Privacy defaults to L1. The legacy notification mapping is explicit and non-downgrading: PUBLIC→L0, PRIVATE→L2, L3→L3.
- The UI displays at most four cards on the initial page, provides the all-cards view, and opens a single-column detail view.
- Actions are typed intent descriptors. The UI does not execute operations; unavailable actions are disabled. `available` is not authorization and `requiresApproval` is not proof of approval.
- The source contains no direct Room/DAO access from the card UI and no new dependency, schema, migration, or parallel authorization/approval mechanism.
- The source contains explicit field-size and structural validation, Unicode code-point length counting, and a limited defensive set of bidi/control/invisible-character checks.

### 3. Files in this delivery
1. `app/src/main/java/app/lumiere/lifemanager/cards/domain/UniversalCardContract.kt`
2. `app/src/main/java/app/lumiere/lifemanager/cards/domain/NotificationPrivacyCompatibility.kt`
3. `app/src/main/java/app/lumiere/lifemanager/cards/ui/UniversalCardHub.kt`
4. `app/src/test/java/app/lumiere/lifemanager/cards/UniversalCardContractTest.kt`
5. `docs/engineering/UNIVERSAL_CARD_AREA1_IMPLEMENTATION.md`

All five are additions relative to the base commit; no existing source file was replaced or deleted.

### 4. Validation evidence and limitations
- Static source and documentation review completed.
- Static checks previously recorded for the privacy-filtered feed, L0 UI boundary, L1 default, explicit privacy ranking, contract trust-boundary documentation, test definitions, and P1–P10 audit matrix.
- Unit tests are present but have NOT been executed.
- No Gradle build or test task was run locally.
- No GitHub Actions workflow was started. The commit-workflow lookup for the reviewed head returned no associated push runs.
- Therefore compilation, test execution, runtime behavior, and Android integration remain unverified.
- Contrast values in this report are static calculations, not device measurements. TalkBack, large-font/text scaling, switch/keyboard navigation, and real-device layout/accessibility checks remain unperformed.

### 5. Security and architectural review
- The public feed and UI currently expose L0 only. This is a conservative presentation boundary, not a producer-authentication mechanism.
- A producer that incorrectly labels confidential data as L0 could still misclassify its own data. The feed cannot authenticate the source or infer the true sensitivity of content.
- The contract validator checks structure and selected unsafe characters; it does not establish producer identity, data truth, correct privacy classification, authorization, or approval.
- The invisible-format character checks are intentionally limited and must not be represented as complete Unicode security validation.
- The action callback is only an intent-emission boundary. A future receiving ViewModel/module must revalidate the request and route it through the official mechanisms belonging to that module.
- No private L1–L3 content is displayed by this hub. No private content is intentionally sent by this component to notifications, logs, previews, or navigation arguments.
- The card UI does not directly access persistence and does not write into another module's data.

### 6. Deferred work — to be implemented only in the owning phases
The following are explicitly deferred, not silently accepted as completed and not defects to be solved by expanding this Area 1:

- **P4 / source trust and classification:** authenticate or otherwise establish trust in producers and validate their privacy classification at the owning module boundary. The current validator and feed do not provide this.
- **P5 / comprehensive Unicode security:** perform a broader Unicode security review and add appropriate normalization/display protections and tests when the shared text-security policy is defined. Current checks are defensive but non-exhaustive.
- **P6 / canonical domain data:** introduce typed canonical date/time, time-zone, location, stage, and other domain models only in the phases that define and own those domains. Current labels are presentation strings, not canonical data.
- **P7 / action routing:** connect emitted typed intents to the owning module's ViewModel and official integration path when that consumer is implemented in its designated phase.
- **P8 / approval enforcement:** enforce approval through the official Approval Gateway/approval mechanism in the phase that implements the real action flow. The card contract does not approve anything.
- **P9 / authorization:** revalidate actual permissions at the owning module/action boundary when the official authorization integration exists. UI availability is not permission.
- **P10 / official execution integration:** connect to the official action execution/dispatch mechanisms only in the phase that owns those mechanisms and the consumer flow. Do not add a parallel executor, dispatcher, repository, gateway, or approval service here.
- **Accessibility and runtime verification:** execute the approved build/test process and verify TalkBack, text scaling, keyboard/switch navigation, contrast, and layout on supported devices at the validation stage authorized for that work.
- **Integration/navigation:** connect the hub to application navigation and real module feeds only when those consumers and routes are in scope in their own phases. No future module or consumer was fabricated in this Area 1.

The Technical Architect should confirm the phase ownership and acceptance criteria for each deferred item when reviewing the relevant phase plans. No future phase number is invented here.

### 7. Final status and decision requested
- Area 1 implementation: present on the work branch; static review completed.
- Build/tests/runtime/accessibility: not verified.
- Deferred P4–P10 work: documented above for the owning phases.
- Technical Architect review: required before this Area 1 can be accepted.
- Main integration and publication: not performed; no publication is authorized by this report.
- Protected publication scripts remain unchanged. The official update script on `main` was read-only checked and retained SHA `cc5d335c65398f459f8f7c3dd94cd9ee05a149ef`.
- No manual Git index selection or local Git staging operation was performed.

**Decision requested from the Technical Architect:** review the implementation and this handoff report; decide whether the Area 1 foundation is architecturally acceptable as-is, subject to the explicitly deferred validations and integrations in their owning phases. This is not a request to approve the whole Fase 4 or the Lumière application.


## Atualização da integração visual e navegação — 2026-12-11

Esta secção atualiza e prevalece sobre as descrições anteriores que indicavam que o hub permanecia desligado da MainActivity ou que a navegação seria apenas considerada numa fase posterior.

- O utilizador avaliou a apresentação dos nove cartões de demonstração e autorizou a remoção integral dos respetivos dados fictícios.
- O ficheiro `cards/ui/CardDemoData.kt` foi eliminado. A `MainActivity` deixou de importar ou instanciar dados de demonstração e cria um feed público vazio, pronto para receber dados reais quando os módulos proprietários forem implementados.
- Com o feed vazio, o hub apresenta um único cartão reservado com a indicação factual «Aguardando conteúdo real dos módulos». Não é criado qualquer registo fictício nem valor de exemplo.
- O corpo de cada cartão encaminha agora para um destino tipado próprio: SUMMARY→Indicadores, TASK→Tarefas, HABIT→Hábitos, PROJECT→Projetos, INSIGHT→Recomendações, ALERT→Centro de alertas, APPROVAL→Aprovações, EVENT→Agenda e ENTITY→Elementos.
- A seta de cada cartão é um controlo independente e abre exclusivamente os detalhes do cartão. O corpo e a seta têm descrições de acessibilidade distintas.
- Os destinos estão preparados na navegação interna do hub, mas os módulos correspondentes ainda não existem. Cada destino informa explicitamente que a área não está integrada; não apresenta dados fictícios nem executa operações. A navegação não cria módulos, ViewModels, serviços ou mecanismos de execução paralelos.
- Os controlos de teste biométrico e backup existentes na MainActivity foram preservados.
- Foi acrescentado `CardDestinationTest.kt`, que verifica o mapeamento individual das nove variantes para nove destinos distintos. O teste foi definido, mas ainda não foi executado.
- Alterações registadas na branch `fase4-bloco1-cartao-universal`: `56e31ac` (destinos tipados e seta independente), `d3c8720` (feed vazio na MainActivity), `b7b9250` (remoção do ficheiro de dados fictícios), `4e0d041` (exposição interna do mapeamento para teste) e `aa3f192` (teste de destinos).
- O CI para esta atualização ainda não foi executado. Não afirmar compilação ou testes aprovados até existir evidência de uma execução correspondente ao commit atual.
- A aprovação visual do utilizador após instalar esta atualização continua pendente. Só depois dessa confirmação se deve fechar o relatório final e entregar a revisão ao Arquiteto Técnico.

A atualização não altera Room, entidades, migrações, dependências, identidade da aplicação, mecanismos de segurança, scripts protegidos ou controlos biométricos/backup. A branch main não foi alterada; não foi aberto PR, não houve merge nem publicação. Não foi executado Gradle localmente nem manipulada a seleção do índice Git.


## Remoção da integração visual temporária — 2026-12-12

Esta atualização prevalece sobre as secções anteriores que descreviam a integração temporária do hub na MainActivity como ativa.

- A integração do `UniversalCardHub` na `MainActivity` foi utilizada exclusivamente para avaliação visual e funcional da Área 1. Não representa a localização definitiva do sistema de cartões.
- Após a avaliação, a chamada ao `UniversalCardHub`, a criação do feed vazio e os imports associados aos cartões foram removidos da `MainActivity`.
- A `MainActivity` foi restaurada ao conteúdo anterior à integração visual temporária, preservando os controlos e fluxos existentes de teste biométrico e backup.
- A fundação reutilizável permanece no projeto: contratos, nove variantes, validações, componente `UniversalCardHub`, testes e navegação tipada. O ficheiro de dados fictícios `CardDemoData.kt` continua eliminado.
- A integração futura do hub e dos feeds reais deverá ocorrer apenas nos contextos apropriados, quando os módulos proprietários e a navegação definitiva existirem e estiverem autorizados.
- A remoção foi efetuada na branch `fase4-bloco1-cartao-universal`, sem alterar `main`, sem PR/merge, sem publicação, sem manipulação do índice Git e sem execução local de Gradle.
- A remoção ainda requer validação CI correspondente ao novo commit. A aprovação arquitetural final da Área 1 permanece sob responsabilidade do Arquiteto Técnico.
