# Formulários — Parte 4: Validação relacional

Estado: implementação em evolução na branch `fase4-bloco1-cartao-universal`.
Este documento descreve o contrato genérico do motor; não substitui regras de domínio, autorização ou persistência dos módulos.

## Comparações suportadas

As regras binárias existentes comparam números semanticamente compatíveis, datas civis com datas civis, horas com horas, instantes com instantes, durações com durações, texto com texto e seleções por IDs estáveis. Moedas exigem o mesmo código de moeda; quantidades exigem a mesma unidade; percentagens só com percentagens. Não são feitas conversões implícitas.

Valores `DATE_TIME` com offset explícito são comparados pelo instante absoluto. `DATE_TIME_INTERVAL` exige início estritamente anterior ao fim; intervalos de duração zero ou invertidos são inválidos. Datas civis não são promovidas a instantes.

## Dependências e aplicabilidade

`REQUIRED_IF_SET`, `REQUIRED_IF_EQUALS` e `REQUIRED_IF_NOT_EQUALS` expressam obrigatoriedade condicional. Ciclos entre dependências de visibilidade e dependências relacionais condicionais são rejeitados. A API diagnóstica devolve `VALID`, `INVALID`, `PENDING` ou `NOT_APPLICABLE`; operandos ocultos não produzem erro aplicável e operandos ausentes/inválidos não são tratados como sucesso.

## Agregação numérica

`SUM_EQUALS_TARGET` soma dois ou mais campos de origem e compara o total com o campo-alvo. Todos os operandos devem estar disponíveis, válidos e usar semântica numérica compatível com o alvo. A soma usa `BigDecimal`; não há arredondamento nem conversão implícita. Se algum operando estiver ausente ou inválido, a avaliação diagnóstica fica pendente. O módulo proprietário continua responsável por definir se os valores representam parcelas, percentagens ou outra grandeza de domínio.

## Seleções e referências

Seleções são comparadas pelos IDs estáveis, nunca pelos rótulos apresentados/traduzidos. `CONTAINS` permite verificar se uma seleção contém um ID estável. Os limites de seleção única/exclusiva e as opções desconhecidas/duplicadas são verificados na validação individual. Referências mantêm identidade tipada; o motor não compara texto de apresentação.

## Limites

O motor não calcula elegibilidade, aprovação financeira, conversão cambial, regras fiscais, nem políticas específicas dos módulos. Não submete nem persiste dados. A validação não altera os valores recebidos.
