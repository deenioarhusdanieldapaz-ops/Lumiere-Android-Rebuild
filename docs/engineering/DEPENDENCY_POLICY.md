# Política de Gestão de Dependências

Estado: APROVADO COMO POLÍTICA DE ENGENHARIA
Fase: 3
Bloco: 4

## 1. Objetivo

Controlar tecnologias e bibliotecas para reduzir incompatibilidades,
vulnerabilidades e custos de manutenção.

## 2. Catálogo central

As versões devem ser centralizadas em:

gradle/libs.versions.toml

O catálogo documental correspondente é:

docs/engineering/DEPENDENCY_CATALOG.md

Ambos devem refletir o mesmo estado técnico.

## 3. Classificação

- APROVADA — autorizada para utilização.
- EM AVALIAÇÃO — ainda não autorizada para produção.
- NÃO APROVADA — rejeitada ou proibida, com justificação.

Cada entrada deve registar versão, finalidade, estado,
justificação e data da última revisão.

## 4. Introdução de dependências

Antes de adicionar uma biblioteca:

1. Definir o problema a resolver.
2. Verificar se já existe solução aprovada.
3. Avaliar manutenção e atividade do projeto.
4. Verificar compatibilidade com a stack.
5. Avaliar segurança e privacidade.
6. Avaliar impacto no tamanho do APK.
7. Verificar licenças e dependências transitivas.
8. Avaliar risco de abandono.
9. Registar a decisão no catálogo.
10. Obter aprovação quando necessária.

## 5. Atualização de versões

Cada atualização deve registar:

- Motivo.
- Versão anterior e nova.
- Compatibilidade.
- Riscos.
- Âmbito.
- Testes e resultados.
- Plano de reversão.
- Atualização documental.

As atualizações devem ser incrementais e verificáveis.

Não atualizar Kotlin, Gradle, AGP, Compose, Room e KSP
simultaneamente sem plano de compatibilidade e diagnóstico.

## 6. Segurança

Avaliar vulnerabilidades, licenças, origem dos artefactos,
integridade, dependências transitivas e permissões.

## 7. Reversão

Se uma atualização provocar regressões:

1. Identificar a alteração responsável.
2. Suspender atualizações relacionadas.
3. Reverter para a versão estável anterior, quando adequado.
4. Executar novamente as verificações.
5. Registar o incidente e a decisão.

## 8. Autoridade

Uma versão presente no catálogo Gradle não significa
que uma nova tecnologia esteja automaticamente aprovada.
As decisões do proprietário prevalecem.
