# ADR-001 — Arquitetura Fundamental do Lumière

**Data:** 2026-12-02
**Estado:** APROVADO
**Origem:** Decisão do proprietário na Fase 2

## 1. Problema

Definir uma arquitetura sustentável para o Lumière Life Manager,
capaz de suportar os seus 13 módulos, funcionamento offline,
manutenção progressiva e evolução futura.

## 2. Contexto

O projeto está a ser reconstruído de raiz como aplicação Android.
A arquitetura precisa de limitar dependências entre módulos,
proteger os dados e permitir evolução sem acoplamento excessivo.

## 3. Alternativas consideradas

- Aplicação monolítica sem separação de responsabilidades.
- Arquitetura modular com contratos e separação por camadas.
- Arquitetura distribuída com serviços externos obrigatórios.

## 4. Decisão

Foi aprovada uma arquitetura de monólito modular Android, com:

- Separação por camadas e domínios.
- Intelligence Core transversal.
- Contratos tipados de consulta, comando e eventos.
- Intelligence Core sem escrita direta nas tabelas dos módulos.
- Persistência local Room como base da fundação.
- Estratégia offline-first.
- Sincronização futura opcional.
- Políticas STRICT e APPROVAL.
- IA opcional e progressiva.

## 5. Justificação

Esta arquitetura equilibra separação de responsabilidades,
controlo de dados, funcionamento offline e capacidade de evolução,
sem exigir serviços externos ou custos obrigatórios.

## 6. Consequências

- Os módulos devem respeitar os contratos e limites aprovados.
- O Intelligence Core não deve depender de implementações concretas.
- Alterações importantes exigem avaliação de impacto.
- A composição da aplicação liga contratos às implementações.
- A arquitetura não autoriza escrita autónoma em operações protegidas.

## 7. Implementação e validação

A arquitetura foi aprovada na Fase 2.
A Fase 3 estabelece a fundação Android para a sua implementação.

Este ADR regista a decisão; não afirma que todos os módulos
ou componentes arquiteturais já estejam implementados.

## 8. Histórico

| Data | Alteração |
|---|---|
| 2026-12-02 | Registo documental da decisão aprovada na Fase 2 |
