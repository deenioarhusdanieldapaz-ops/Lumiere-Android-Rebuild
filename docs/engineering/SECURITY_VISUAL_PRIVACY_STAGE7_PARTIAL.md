# Área 2 — Etapa 7: Segurança visual e privacidade (conclusão parcial)

## Estado

**IMPLEMENTAÇÃO BASE VALIDADA PELA CI; INTEGRAÇÃO DOS ECRÃS PENDENTE.**

A execução Android CI #98 terminou com conclusão `success` no commit
`0e22a8ecfa32814b9073bc7765278852c2de073c`, na branch
`fase4-bloco1-cartao-universal`.

Esta etapa fica registada como **parcialmente concluída**. A CI verde confirma
a compilação, os testes e as verificações executadas para a infraestrutura
descrita abaixo. Não significa que todos os conteúdos L2/L3 da aplicação já
estejam protegidos por ecrãs reais.

## Decisão de âmbito

Neste momento ainda não existem ecrãs reais da Lumière para receber a
classificação L0/L1/L2/L3. Por decisão do proprietário, **não será feita agora
a atribuição de níveis a ecrãs ou módulos, nem serão criados ecrãs fictícios
para esse efeito**.

A classificação concreta será feita somente depois de todos os ecrãs da
Lumière estarem construídos e disponíveis para levantamento. Esse trabalho
fica dependente da conclusão das fases 4, 5 e 6 e da construção dos ecrãs.
Depois disso, cada ecrã e cada conteúdo serão analisados com o proprietário.

## O que foi implantado nesta conclusão parcial

### 1. Modelo de privacidade

- Foram introduzidos os níveis canónicos L0, L1, L2 e L3 em
  `NotificationPrivacyLevel`.
- Os valores legados `PUBLIC` e `PRIVATE` foram mantidos para compatibilidade
  com registos Room já existentes; são normalizados respetivamente para L0 e L2.
- Foi criada uma correspondência explícita entre os níveis de privacidade das
  notificações e `CardPrivacyLevel`.

### 2. Política de conteúdo das notificações

- Foi centralizada a apresentação de notificações em
  `NotificationPrivacyPolicy`.
- L0 pode apresentar conteúdo público.
- L1 oculta o conteúdo no ecrã bloqueado por omissão; a preferência existente
  pode revelar L1 quando autorizada.
- L2 apresenta conteúdo genérico e nunca revela o conteúdo privado no ecrã
  bloqueado.
- L3 apresenta conteúdo genérico com visibilidade secreta.
- A preferência `showPrivateContentOnLockScreen` não reduz a proteção de L2
  nem de L3.
- O `NotificationAlarmReceiver` usa esta política mantendo o fluxo existente
  de validação da origem, permissões, canais, prioridades e estados de entrega.

### 3. Política de acesso a conteúdo classificado

Foi criada `SensitiveContentAccessPolicy` para fornecer regras comuns:

- L2 e L3 exigem autenticação para cada abertura.
- A autorização é verificada para a operação de abertura em curso; não é
  definida aqui uma sessão reutilizável.
- A classificação mais restritiva prevalece quando existem vários níveis.
- A política falha fechada: sem autorização válida, o conteúdo não deve ser
  apresentado.

### 4. Proteção da janela

Foi criada `SensitiveWindowProtection`, que aplica
`WindowManager.LayoutParams.FLAG_SECURE` para L2/L3. O objetivo é bloquear
capturas de ecrã e impedir a exposição da janela nas miniaturas de tarefas
recentes enquanto a proteção está ativa.

### 5. Base reutilizável de autenticação

Foi criada `ProtectedContentActivity` como infraestrutura reutilizável para
futuros ecrãs que venham a apresentar conteúdo L2/L3. O fluxo exige biometria
forte, associa a autorização à abertura em curso e mantém o acesso bloqueado
quando a biometria ou a prova criptográfica não estão disponíveis ou falham.

**Limite importante:** esta classe base ainda não está ligada a ecrãs reais da
Lumière. A sua existência não prova que algum ecrã atual esteja protegido.

## O que foi validado pela CI #98

- Run: [Android CI #98](https://github.com/deenioarhusdanieldapaz-ops/Lumiere-Android-Rebuild/actions/runs/49362236717).
- Commit testado: `0e22a8ecfa32814b9073bc7765278852c2de073c`.
- Job `build`: `completed / success`.
- Verificação da documentação: sucesso.
- `assembleDebug`, `testDebugUnitTest` e `lintDebug`: concluídos com
  `BUILD SUCCESSFUL`.
- `verifyRoomSchemaExport`: executado com sucesso.
- `connectedDebugAndroidTest`: concluído com `BUILD SUCCESSFUL`.
- APK debug e relatórios da CI foram carregados como artefactos.

A CI executou testes no ambiente Android Emulator. Este resultado não equivale
a uma validação em dispositivos físicos. O registo desta etapa não atribui um
número de testes instrumentados, porque o resumo consultado da execução não
forneceu uma contagem fiável.

## O que continua por implementar

Os itens seguintes **não fazem parte da conclusão parcial atual**:

1. Inventariar todos os ecrãs, rotas, módulos e componentes visuais existentes
   depois de a interface completa estar construída.
2. Identificar os dados efetivamente apresentados e persistidos por cada ecrã.
3. Propor a classificação L0/L1/L2/L3 por conteúdo, não apenas pelo nome do
   módulo; submeter casos ambíguos à decisão do proprietário.
4. Aplicar a regra de prevalência do nível mais restritivo quando um ecrã
   apresenta conteúdos com classificações diferentes.
5. Integrar cada ecrã L2/L3 com autenticação forte em cada abertura e garantir
   que o conteúdo não é libertado antes da autorização.
6. Integrar a proteção de janela e o comportamento ao sair, minimizar, trocar
   de aplicação e regressar.
7. Rever notificações, pré-visualizações, tarefas recentes e outros caminhos
   de exposição de cada ecrã classificado.
8. Criar testes de integração por ecrã e por ciclo de vida, incluindo falha,
   cancelamento e indisponibilidade de autenticação.
9. Executar validação em dispositivos físicos, além da CI em emulador.

## Critério para retomar a integração dos ecrãs

A integração L2/L3 só deve começar quando:

- todos os ecrãs previstos da Lumière estiverem construídos;
- existir um inventário verificável dos ecrãs e dos respetivos conteúdos;
- as classificações propostas tiverem sido revistas e aprovadas pelo
  proprietário;
- o plano de integração e os testes por ecrã estiverem definidos.

Até lá, a infraestrutura é uma base técnica disponível, não uma declaração de
proteção completa da interface.

## Limites de alteração e estado da fase

- Não foram criados ecrãs fictícios.
- Não foi atribuída classificação a ecrãs inexistentes.
- Não foi iniciada a Etapa 8.
- Não houve merge para `main`, publicação de APK ou avanço automático de fase.
- A conclusão parcial não elimina a obrigação de integrar e validar os ecrãs
  reais mais tarde.

**Decisão:** manter a Etapa 7 como **parcialmente concluída e validada pela CI
para a infraestrutura implementada**, com a integração e classificação dos
ecrãs registadas como trabalho futuro obrigatório.
