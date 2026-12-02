# Catálogo Oficial de Dependências

**Projeto:** Lumière Life Manager
**Fase:** 3 — Fundação Android
**Bloco:** 4 — Manutenção, Evolução e Continuidade
**Estado:** REGISTO INICIAL
**Data:** 2026-12-02

## 1. Objetivo

Registar as tecnologias e versões utilizadas na fundação Android,
facilitando a manutenção, a compatibilidade e a avaliação de futuras
atualizações.

Este catálogo documenta decisões tecnológicas. A presença de uma
dependência não significa que todas as funcionalidades associadas
já estejam implementadas.

## 2. Tecnologias e versões

| Tecnologia | Versão | Classificação |
|---|---:|---|
| JDK | 17 | Aprovada |
| Android Gradle Plugin | 9.3.1 | Aprovada |
| Gradle Wrapper | 9.5.0 | Aprovada |
| Kotlin | 2.4.21 | Aprovada |
| Compose Compiler Plugin | 2.4.21 | Aprovada |
| Compose BOM | 2026.09.00 | Aprovada |
| Navigation Compose | 2.10.2 | Aprovada |
| Room | 2.8.5 | Aprovada |
| KSP | 2.3.12 | Aprovada |
| Activity Compose | 1.13.0 | Aprovada |
| Lifecycle | 2.10.0 | Aprovada |
| JUnit | 4.13.2 | Aprovada |

## 3. Bibliotecas geridas pelo Compose BOM

As seguintes bibliotecas não declaram uma versão individual no catálogo
Gradle porque são geridas pelo Compose BOM:

- Compose UI
- Compose UI Tooling
- Compose Material 3

A versão efetiva destas bibliotecas depende da versão do BOM aprovado.

## 4. Configuração Android

| Configuração | Valor |
|---|---|
| Application ID | app.lumiere.lifemanager |
| minSdk | 26 |
| compileSdk | 37 |
| targetSdk | 36 |

## 5. Regras de manutenção

- As versões devem corresponder ao catálogo Gradle do projeto.
- Uma atualização exige justificação e avaliação de compatibilidade.
- Atualizações devem ser isoladas sempre que possível.
- Alterações devem passar pela CI antes de serem consideradas validadas.
- Não atualizar simultaneamente componentes fundamentais sem um plano
  de compatibilidade e diagnóstico.
- Dependências novas exigem avaliação de manutenção, segurança,
  licenças, permissões, privacidade e impacto no APK.

## 6. Classificação

- **Aprovada:** tecnologia autorizada para utilização no projeto.
- **Em avaliação:** tecnologia ainda sujeita a análise.
- **Não aprovada:** tecnologia cuja adoção não foi autorizada.

A classificação não substitui a validação técnica da implementação.

## 7. Histórico

| Data | Alteração |
|---|---|
| 2026-12-02 | Criação e alinhamento do catálogo com o Gradle |
