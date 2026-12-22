# Fase 4 — Bloco 1 — Área 3
## Bloqueio de notificações L3 (D-10)

- Novos agendamentos L3 são rejeitados antes de criar canais ou alarmes.
- A reconciliação não volta a armar agendamentos L3 antigos; marca-os como `BLOCKED`.
- O receiver verifica novamente a classificação no momento da entrega e bloqueia qualquer L3 legado ainda agendado.
- A política é independente de um fornecedor de autorização: autorização visual não torna L3 elegível para notificações.
- O contrato `NotificationL3AuthorizationProviders` permanece como defesa adicional para os caminhos L3 existentes, mas não contorna a proibição de entrega.
- L0, L1 e L2 continuam sujeitos às respetivas políticas de privacidade, preferências e permissões.
- Nenhum conteúdo L3 é colocado numa notificação genérica, numa versão pública, no lockscreen ou num resumo.

A validação de ponta a ponta deve incluir inserção direta legada na Room, reconciliação após reinício e disparo de alarmes antigos. A política pura é coberta por testes unitários; os caminhos Room/receiver dependem dos testes instrumentados.
