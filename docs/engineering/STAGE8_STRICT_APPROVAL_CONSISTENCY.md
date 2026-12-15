# Etapa 8 — Submissão STRICT/APPROVAL e consistência

## Decisão vinculativa do proprietário

A Etapa 8 deve aplicar duas modalidades distintas:

- **STRICT:** a execução automática só é permitida quando uma política previamente autorizada a permite e as permissões atuais são novamente verificadas no momento da execução.
- **STRICT sem autorização automática:** a ação exige aprovação explícita. A ausência de autorização automática nunca significa autorização implícita.
- **APPROVAL:** exige sempre aprovação explícita do proprietário, mesmo que a ação pudesse cumprir critérios de execução automática.
- **Negação, conflito, evidência inválida/expirada, mudança de versão ou inconsistência:** bloqueia a execução. A aprovação humana não substitui permissões técnicas obrigatórias nem resolve conflitos de integridade.

## Estado da auditoria inicial

Revisão da branch `fase4-bloco1-cartao-universal`, commit-base `5b86da67e4d9815abe181e0f686afb0a6bd1976e`.

A base existente inclui:

- máquina de estados de ações e transições por compare-and-set;
- pedidos de aprovação com expiração, rejeição, revogação e invalidação;
- revalidação de versão, revisão de dados e finalidade;
- reserva transacional da aprovação;
- idempotência por chave única;
- registos duráveis de tentativas e execuções;
- recuperação com leases, reconciliação, compensação e intervenção manual;
- eventos de auditoria e testes instrumentados para aprovação, execução e recuperação.

## Lacunas estruturais identificadas

1. `RevalidationRequest.permissionGranted` é um Booleano fornecido pelo chamador. Não é prova de autorização e não deve constituir uma fronteira de confiança.
2. `RevalidationRequest.hasConflict` também é fornecido pelo chamador; a verificação de conflitos deve pertencer à política/ao módulo proprietário, não ser uma declaração do pedido.
3. `ExecutionRequest` e os registos persistidos exigem sempre `approvalId`. Isso não representa corretamente uma execução STRICT autorizada por política sem aprovação humana.
4. Não foi encontrado um fornecedor de autorização de produção nem um consumidor de execução em módulos proprietários. O motor genérico deve, por isso, falhar fechado por omissão; não pode inventar permissões nem ligar-se a módulos inexistentes.
5. A versão Room atual é 10. Qualquer alteração aos registos persistidos de execução exige migração explícita, preservação dos dados existentes, schema exportado e testes de migração.

## Blocos de implementação e aceitação

### Bloco 1 — Contratos STRICT/APPROVAL
- Definir modalidade de submissão, resultados tipados e evidência de autorização.
- Separar aprovação humana de autorização automática por política.
- Não aceitar Booleanos de autorização/conflito vindos do pedido como prova.
- Fornecedor de autorização injetável e deny-by-default.

### Bloco 2 — Submissão e aprovação
- APPROVAL cria sempre pedido pendente.
- STRICT avalia política: autorização automática válida permite prosseguir; caso contrário, encaminha para aprovação explícita quando a política indicar que é aprovável.
- Negação técnica ou conflito bloqueia sem permitir contorno por aprovação.
- Alterações de versão/revisão invalidam a decisão anterior.

### Bloco 3 — Revalidação e autorização
- Revalidar identidade/escopo, finalidade, versão, revisão, permissões e validade imediatamente antes da reserva.
- A evidência tem identificador, política/versão e validade verificáveis.
- Falha de fornecedor, ausência de evidência ou estado desconhecido bloqueia a execução.

### Bloco 4 — Execução e idempotência
- Distinguir execução aprovada de execução autorizada automaticamente em todos os registos.
- Reservar autorização/aprovação, tentativa e transição de estado de forma transacional.
- Preservar chaves únicas e impedir reutilização de identificadores/chaves para ações diferentes.
- Não marcar EXECUTED antes da persistência confirmada do efeito.

### Bloco 5 — Recuperação, auditoria e consistência
- Recuperação deve preservar a origem da autorização (aprovação ou política).
- Estados desconhecidos, efeitos ambíguos e compensações não confirmadas exigem intervenção manual.
- Auditar decisões, reservas, bloqueios, transições, conclusão e recuperação sem registar segredos ou payloads sensíveis.
- Não repetir efeitos não idempotentes sem inspeção/reconciliação.

### Persistência e compatibilidade Room

A implementação conserva o esquema Room v10: não acrescenta nem remove colunas. A origem da autorização é representada por estados persistidos distintos no registo de autorização já existente:
- `POLICY_AUTHORIZED` e `POLICY_CONSUMED` identificam autorização STRICT baseada em evidência;
- `APPROVED` e `CONSUMED` continuam a identificar aprovação humana.

Assim, os registos e referências v10 são preservados sem uma migração estrutural artificial. A recuperação consulta essa referência e encaminha para intervenção manual se a origem estiver ausente ou desconhecida. A verificação CI continua a exigir o schema Room v10 sem alterações.

## Bloco 6 — Migração, testes e CI
- Confirmar compatibilidade do esquema Room v10 e preservação de todos os registos existentes.
- Testar os estados de autorização persistidos e a recuperação da origem de autorização, incluindo origem ausente/desconhecida antes de qualquer chamada ao handler.
- Testar STRICT auto autorizado, STRICT encaminhado para aprovação, APPROVAL obrigatório, negação, conflito, expiração, mudança de dados, concorrência de reservas humanas e STRICT, idempotência, falhas e recuperação.
- Executar build, testes unitários, lint e testes instrumentados pela CI.
- Não usar Gradle local como autoridade de aceitação.

## Fronteiras e limitações

- O motor genérico pode fornecer contratos e mecanismos; a autorização real deve ser fornecida pelo módulo proprietário através de integração confiável. Até essa integração existir, a política predefinida não autoriza execução automática.
- Não criar ecrãs, dados fictícios, módulos proprietários ou consumidores de demonstração.
- Não alterar a branch `main`, não fazer merge, não publicar APK e não avançar automaticamente para a Etapa 9.
- A Etapa 7 permanece parcialmente concluída enquanto a CI da sua documentação não terminar; isso não impede o trabalho isolado da Etapa 8.
- A conclusão da Etapa 8 depende de CI verde no commit final e da revisão do proprietário.

## Registo de implementação — revisão final de engenharia

Implementado na branch autorizada:

- Contratos tipados STRICT/APPROVAL, evidência de autorização e provider injetável com negação por omissão.
- Submissão STRICT e APPROVAL com as regras do proprietário; os Booleanos legados do pedido não são tratados como prova.
- Revalidação da evidência e das versões/revisões no caminho de reserva transacional.
- Consumo separado de autorização de política e aprovação humana, com origem preservada nos registos existentes Room v10.
- Proteções de execução, idempotência, transições e recuperação com validação da origem.
- Recuperação agora verifica a origem de autorização antes de chamar qualquer handler. Origem ausente ou desconhecida termina em intervenção manual, sem retry nem inspeção que possa repetir efeitos.
- Testes instrumentados para origem ausente/desconhecida e concorrência na reserva STRICT, além dos testes de concorrência da aprovação humana.

Validação anterior conhecida: CI #118 passou no commit 631298ceb38aa25d559611f21f35d40c3ac7e1ad. Os commits posteriores que acrescentaram a proteção da recuperação e os novos testes ainda precisam de CI verde no commit final.

## Bloqueio de integração real

A implementação genérica está pronta para receber providers confiáveis, mas o repositório ainda não contém um provider de autorização de produção nem consumidores reais de execução pertencentes aos módulos. Por isso:

- O provider DenyByDefaultAuthorizationProvider continua a bloquear execução quando não é injetado um provider real.
- Providers de teste existem apenas nos testes instrumentados e não são integração de produção.
- Não é tecnicamente correto declarar a execução de ações de produção concluída sem contratos reais dos módulos, identidade/escopo confiáveis e verificação das permissões técnicas no momento da execução.

## Estado deste documento

A implementação genérica e os testes adicionais estão registados. A Etapa 8 só poderá ser declarada concluída depois de CI verde no commit final, integração de um provider/consumidor real quando os módulos proprietários existirem e revisão/aceitação explícita do proprietário. Não se inventam módulos, permissões ou consumidores para satisfazer artificialmente o critério.

## Validação final — CI #130

Após a correção de conclusão e idempotência para STRICT com aprovação humana, a CI #130 terminou com **success** no commit `06610a670adf0ee1ecf11568084038f5f206cc62` (15/12/2026). O job único `build` concluiu com sucesso todas as etapas: verificação da documentação, build/testes/lint, schema Room, configuração KVM, testes instrumentados Android, upload do APK debug e relatórios.

A correção distingue a origem da autorização na conclusão e na verificação idempotente: STRICT com evidência de autorização automática espera `POLICY_CONSUMED`; STRICT que prosseguiu por aprovação humana espera `CONSUMED`. O teste instrumentado `strictHumanApprovalExecutesEffectAndPersistsHumanOrigin` passou nesta execução.

**Estado:** os mecanismos genéricos da Etapa 8 e a respetiva bateria de CI estão validados no commit acima. Isto não declara integração de produção concluída: continua a faltar provider confiável e consumidor real dos módulos proprietários, que só poderão ser integrados quando esses módulos existirem. A política predefinida permanece deny-by-default. A Etapa 8 fica tecnicamente validada no seu âmbito genérico, com essa dependência explicitamente pendente.
