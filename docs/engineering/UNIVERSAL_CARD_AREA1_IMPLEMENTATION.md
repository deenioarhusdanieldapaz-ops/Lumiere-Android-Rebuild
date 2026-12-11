# Fase 4 · Bloco 1 · Área 1 — Cartão Universal Adaptativo

Estado: IMPLEMENTAÇÃO INICIAL NA BRANCH DE TRABALHO  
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
- A entrada do hub é uma State<List<UniversalCard>> observável. O produtor deve publicar uma nova lista e novas coleções aninhadas através do estado sempre que conteúdo ou privacidade mudarem; mutações in-place sem atualização observável não são suportadas. O componente cria snapshots das listas de ações e metadados e revalida cada snapshot em cada recomposição, sem cache de decisões de privacidade.
- Revisão estática de contraste da paleta: Ivory e Gold mantêm contraste elevado; Bronze `#9F7A50` apresenta aproximadamente 4,87:1 sobre Noir e 4,71:1 sobre CardSurface `#141414`, acima do mínimo WCAG AA de 4,5:1 para texto normal nessas combinações. Botões principais usam fundo Gold/texto Noir; botões de texto usam Gold explicitamente, evitando depender de cores de tema não especificadas.
- Classificação L0–L3 e mapeamento compatível sem redução de proteção: PUBLIC→L0, PRIVATE→L2, L3→L3. L1 é a categoria interna nova.
- Política de apresentação fechada por defeito: o contrato agora classifica por omissão como L1, nunca como público. Sem integração de autorização confiável, L1, L2 e L3 permanecem ocultos. O produtor deve classificar explicitamente dados públicos como L0.
- UI Compose reutilizável em coluna única: até quatro cartões na vista inicial, «Ver todos os cartões» para a lista completa e detalhe individual. Cartões públicos com identificadores duplicados na mesma lista são excluídos para evitar seleção ambígua.
- Ações representadas apenas por identificadores e intenções tipadas. A UI não executa operações nem contorna mecanismos de aprovação. `available` significa apenas disponibilidade de apresentação/integração, não permissão; `requiresApproval` é uma indicação para encaminhamento, não prova de aprovação.
- Ações indisponíveis (por falta de callback ou por available=false) são controlos Material desativados, anunciados como indisponíveis por tecnologias de apoio. Ações que exigem aprovação identificam essa condição no rótulo e continuam a emitir apenas uma intenção tipada.
- Testes unitários definidos para as nove variantes, privacidade, mapeamento legado, versão, variante, progresso e limites dos campos.

## Limites desta Área 1

- Não foram criados módulos funcionais, consumidores, serviços ou integrações pertencentes a fases/áreas futuras. Isso é intencional e respeita a sequência de implementação do Lumière; a sua ausência não constitui defeito nem pendência desta Área 1.
- A UI permanece um componente reutilizável isolado. A ligação à MainActivity, à navegação global ou a módulos proprietários só deve ser considerada quando estiver prevista e autorizada na respetiva fase/área. Não é trabalho antecipado desta entrega.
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
- A entrada observável obriga o produtor a publicar alterações de conteúdo/privacidade através de novo valor de estado; mutações in-place sem emissão observável não são uma via suportada. Snapshots locais protegem coleções aninhadas durante cada composição.
- Nenhum mecanismo de autorização, aprovação, auditoria ou execução existente foi alterado.

## Estado de aceitação

Implementação inicial submetida para revisão técnica. A validação de compilação/testes, a verificação de acessibilidade e a revisão do Arquiteto Técnico permanecem por concluir. Isto não representa aprovação final da Área 1 nem conclusão da Fase 4.


## Resultados da segunda auditoria e fronteiras de confiança

- A política de privacidade não depende da ordem ordinal do enum: os níveis L0–L3 têm classificação explícita. O nível por omissão é L1, para que omissões de classificação não tornem dados internos públicos.
- O hub filtra L0 antes de criar snapshots de coleções aninhadas, como defesa adicional de minimização. Isto não substitui a fronteira de confidencialidade: qualquer produtor/integrador deve filtrar e classificar antes de entregar dados à camada de apresentação. Nesta Área 1 isolada ainda não existe consumidor confiável para impor essa fronteira a montante; por isso L1–L3 continuam ocultos.
- O validador é estrutural: verifica formato, limites, consistência e caracteres. Não demonstra a veracidade dos dados, a identidade/autoridade do produtor, nem a correção da classificação de privacidade. Essas verificações pertencem ao módulo proprietário e à futura integração confiável.
- Os campos textuais como `dueLabel`, `dateTimeLabel`, `progressLabel`, `priorityLabel` e `stageLabel` são rótulos de apresentação, não dados canónicos nem fonte de cálculo. Os módulos proprietários continuam responsáveis pelos valores e regras oficiais; esta Área 1 não introduz modelos de domínio de módulos futuros.
- O callback `onActionRequested` é uma fronteira de emissão, não uma fronteira de autorização. O consumidor deve encaminhar a intenção para o ViewModel e mecanismos oficiais do módulo proprietário, revalidando permissões e aprovação antes de qualquer operação. Não é possível provar esse comportamento enquanto não existir um consumidor autorizado nesta Área 1; nenhum callback de demonstração foi adicionado.
- `available` controla apenas se a ação pode ser apresentada como disponível na UI, considerando disponibilidade de integração. Não representa autorização. `requiresApproval` acompanha a intenção e informa que o fluxo oficial de aprovação é obrigatório; não confirma aprovação nem autoriza execução. A UI não executa a operação.
- A validação de caracteres invisíveis é uma lista defensiva explícita, não uma implementação completa de todas as propriedades Unicode de segurança. U+200D é preservado intencionalmente para sequências de emojis. A normalização/validação semântica de texto continua a pertencer à camada proprietária quando necessária.
- O componente recebe um `State<List<UniversalCard>>`; os dados privados continuam tecnicamente presentes na lista fornecida pelo produtor, mesmo sendo filtrados antes dos snapshots e da renderização. Por isso, a filtragem a montante permanece uma condição obrigatória de integração e um risco residual até existir um produtor confiável.
