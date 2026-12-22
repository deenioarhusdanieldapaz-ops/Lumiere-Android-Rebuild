# Fase 4 — Bloco 1 — Área 3
## Payload mínimo e exclusão de campos ocultos (D-04)

`FormSubmissionPayloadBuilder` reutiliza o motor de validação e a máquina de estados existentes. Só produz payload quando a sessão termina em `READY_TO_SUBMIT`, sem diagnósticos.

- Recalcula visibilidade com os valores atualmente acessíveis.
- Não permite que valores inacessíveis influenciem a visibilidade de outros campos.
- Exclui campos ocultos do payload final, mesmo que os seus valores permaneçam no rascunho.
- Exige decisão explícita `GRANTED` para campos L2/L3 visíveis.
- Preserva valores tipados e não transforma nem normaliza os dados.
- Devolve uma cópia imutável do mapa; não persiste nem executa operações.

A UI e o rascunho continuam a poder preservar valores ocultos conforme a política do módulo. O módulo proprietário deve usar o payload filtrado e repetir as suas próprias validações de domínio e autorização antes de persistir.

Os testes cobrem campo L3 oculto sem autorização, campo L3 visível sem autorização e campo L3 visível com autorização explícita.
