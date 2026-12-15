# Fase 4 — Bloco 1 — Área 3 — Parte 3
## Validação individual de campos

Este documento descreve o contrato do motor de validação individual. A validação é pura: não grava dados, não executa operações de módulos e não concede permissões.

### Separação de responsabilidades

- `FormValidationEngine.validateIndividual` valida cada campo isoladamente e não executa `relationalRules`.
- `validate` e `validateSession` mantêm a validação geral do formulário, incluindo as regras relacionais aplicáveis.
- A autorização continua a pertencer ao módulo proprietário. O chamador fornece `FormFieldAccessState`; o motor não interpreta ausência de decisão como prova de autorização.
- Campos `DENIED` e `UNAVAILABLE` são retirados do mapa usado para validar e calcular visibilidade. Não são analisados nem geram erros `REQUIRED`.
- Campos ocultos e não aplicáveis não geram diagnósticos de validação individual.

### Estados e resultados

`FormFieldValidationState` distingue `NOT_VALIDATED`, `VALIDATING`, `VALID`, `INVALID`, `NOT_APPLICABLE`, `ACCESS_DENIED` e `UNAVAILABLE`. A chamada síncrona `validateIndividual` devolve os estados finais que consegue determinar; os estados de ciclo de vida pertencem ao coordenador/sessão.

Os diagnósticos contêm identificadores e códigos, nunca os valores submetidos. Falhas de acesso e indisponibilidade não são convertidas em `VALID`.

### Edição parcial e parsing

Durante a edição, texto incompleto pode permanecer como `FormValue.Text` no rascunho/sessão, mesmo quando o campo espera número, data, hora ou duração. O motor não substitui esse texto por zero, nulo ou aproximação. Na validação explícita, devolve códigos específicos, como `INVALID_FORMAT`, `INVALID_DATE`, `INVALID_TIME`, `INVALID_INTERVAL`, `INVALID_DURATION` ou `INVALID_FREQUENCY`. O valor original permanece intacto para correção pelo utilizador.

### Anexos: fronteira de confiança

Para campos `ATTACHMENT`, `IMAGE`, `DOCUMENT` e `PERSONAL_DOCUMENT`, uma referência isolada não prova que o ficheiro pertence ao utilizador nem que o conteúdo está íntegro.

O chamador pode fornecer:
- `FormAttachmentPolicy`: tipos MIME permitidos e limite máximo de bytes, definidos pelo módulo proprietário;
- `FormAttachmentEvidence`: identidade da referência, MIME, tamanho, SHA-256 e confirmações explícitas de propriedade e integridade, atestadas pelo fornecedor de armazenamento/anexos.

Sem política ou evidência, o campo fica `UNAVAILABLE` com `ATTACHMENT_VALIDATION_UNAVAILABLE`. Referência divergente, propriedade não confirmada, integridade não confirmada, MIME não permitido ou tamanho fora do limite produzem diagnósticos inválidos. O motor verifica a estrutura da evidência recebida; não lê bytes, não calcula o hash e não verifica sozinho a propriedade. Essa atestação tem de vir do módulo/provedor responsável.

### Configuração e limites

Políticas de anexos desconhecidas ou mal configuradas são rejeitadas. Não há inferência de MIME, moeda, unidade, fuso horário ou conversão implícita. Regras não reconhecidas e configurações inválidas devem ser rejeitadas pela validação da definição.

### Testes cobertos nesta parte

- separação entre validação individual e regras relacionais;
- resultados explícitos de acesso e exclusão dos valores inacessíveis;
- preservação de valores parciais durante falha de validação;
- códigos específicos para formatos numéricos e temporais;
- evidência de anexos ausente, válida ou incompatível com a política;
- requiredness, booleanos, zero, seleção e regras de definição inválidas.

### Limite de integração

A Parte 3 fornece os contratos para os módulos chamadores. A ligação real a provedores de anexos e a decisões de autorização específicas continua a ser responsabilidade dos módulos proprietários e deve ser testada quando esses provedores forem integrados. Este documento não declara que essas integrações externas já existem.
