# Fase 4 · Bloco 1 · Área 1 — Cartão Universal Adaptativo

Estado: IMPLEMENTAÇÃO INICIAL NA BRANCH DE TRABALHO  
Contrato: versão 1

## Incluído nesta entrega

- Contrato tipado único com as nove variantes: SUMMARY, TASK, HABIT, PROJECT, INSIGHT, ALERT, APPROVAL, EVENT e ENTITY.
- Identificador estável, módulo de origem, título/subtítulo, conteúdo tipado, estado, prioridade, ações declarativas, metadados, classificação de privacidade, rótulo de acessibilidade e versão do contrato.
- Validador que rejeita identificadores, versões, variantes, ações, metadados e progresso inválidos.
- Classificação L0–L3 e mapeamento compatível sem redução de proteção: PUBLIC→L0, PRIVATE→L2, L3→L3. L1 é a categoria interna nova.
- Política de apresentação fechada por defeito em L0. Sem integração de autorização confiável, L1, L2 e L3 permanecem ocultos.
- UI Compose reutilizável em coluna única: até quatro cartões na vista inicial, «Ver todos os cartões» para a lista completa e detalhe individual.
- Ações representadas apenas por identificadores e intenções tipadas. A UI não executa operações nem contorna os mecanismos de aprovação.
- Quando não é fornecido um callback de integração, as ações aparecem como indisponíveis.

## Limites e integrações pendentes

- O componente ainda não está ligado à MainActivity nem à navegação global. A MainActivity contém atualmente ecrãs de teste de biometria e backup; não foi substituída.
- Não foi localizado um serviço universal de autorização/sessão. Portanto, não existe exposição de conteúdo acima de L0 nesta entrega.
- Os módulos proprietários ainda não registam/consomem as intenções dos cartões nesta implementação. O callback é o ponto de integração; não foi criado dispatcher, executor, repositório ou gateway paralelo.
- Não foi alterado Room, esquema, entidades, migrações, Manifest, identidade da aplicação ou dependências.
- O estilo Noir/Gold/Ivory/Bronze está aplicado ao componente, mas requer integração e validação visual no dispositivo.

## Validação

Foram acrescentados testes unitários para versão, variante, níveis de acesso, mapeamento de privacidade, nove variantes e limites de progresso. Os testes não foram executados nesta entrega; não houve execução Gradle local nem workflow manual. A validação de compilação, testes e acessibilidade em dispositivo permanece pendente.

## Segurança

- A UI aplica L0 como limite fixo nesta entrega; não aceita um nível de autorização fornecido pelo chamador. Conteúdo L1–L3 permanece oculto até integração explícita com um serviço confiável.
- A UI emite apenas uma intenção tipada; a responsabilidade de validar autorização, aprovação e execução permanece com o módulo proprietário e os mecanismos oficiais existentes.
- Não há conteúdo privado incluído em notificações, previews, logs ou argumentos de navegação por este componente.

## Estado de aceitação

Implementação inicial submetida para revisão técnica. Não representa integração concluída, validação final, aprovação do Arquiteto Técnico ou conclusão da Fase 4.
