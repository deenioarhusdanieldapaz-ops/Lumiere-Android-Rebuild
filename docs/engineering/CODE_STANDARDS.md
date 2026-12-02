# Padrões de Organização e Qualidade do Código

Estado: APROVADO COMO POLÍTICA DE ENGENHARIA
Fase: 3
Bloco: 4

## 1. Objetivo

Manter o código compreensível, testável, seguro e evolutivo.

## 2. Responsabilidades

| Componente | Responsabilidade |
|---|---|
| Composables | Interface e interação |
| ViewModels | Estado da interface |
| Use Cases | Coordenação de operações |
| Domain | Modelos, contratos e políticas |
| Repositories | Abstração dos dados |
| DAOs | Operações Room |
| Mappers | Conversão de modelos |
| Coordinators | Coordenação entre componentes |

Cada componente deve ter responsabilidade e limites claros.

## 3. Regras arquiteturais

1. UI não depende diretamente do Room.
2. ViewModels não importam DAOs nem entidades Room.
3. Módulos não dependem das implementações internas de outros módulos.
4. Intelligence Core não depende de implementações concretas dos módulos.
5. A composição da aplicação liga contratos às implementações.
6. Dependências respeitam a direção arquitetural aprovada na Fase 2.
7. Dependências circulares são proibidas.

## 4. Organização

- Organizar por domínio e responsabilidade.
- Evitar pacotes gigantes.
- Evitar fragmentação artificial.
- Não mover ficheiros em massa sem justificação.
- Não criar estruturas vazias apenas para aparentar implementação.

## 5. Práticas proibidas

- Componentes com múltiplas responsabilidades sem justificação.
- Singletons globais mutáveis sem controlo.
- Duplicação persistente de lógica.
- Abstrações sem utilidade concreta.
- Exceções silenciosamente ignoradas.
- Valores sentinela para mascarar estados inválidos.
- Funções críticas vazias ou fictícias.
- Código morto sem justificação.

## 6. Avaliação de alterações

Avaliar:

- Correção funcional.
- Respeito pelos contratos.
- Segurança e privacidade.
- Integridade dos dados.
- Testabilidade.
- Impacto nos outros módulos.
- Reversibilidade.
- Documentação afetada.

Compilar não é suficiente para validar uma alteração.

## 7. Critérios de aceitação

Uma alteração concluída deve:

1. Respeitar a arquitetura aprovada.
2. Não introduzir dependências proibidas.
3. Ter testes adequados ao risco.
4. Passar pelas verificações aplicáveis da CI.
5. Não deixar funções críticas incompletas.
6. Atualizar a documentação afetada.
7. Apresentar resultados verificáveis.

## 8. Evolução

Alterações a estas regras exigem justificação,
avaliação de impacto e registo da decisão.
Decisões aprovadas não podem ser substituídas silenciosamente.
