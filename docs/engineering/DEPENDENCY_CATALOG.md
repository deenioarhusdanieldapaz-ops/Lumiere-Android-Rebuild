# Catálogo Oficial de Dependências

**Projeto:** Lumière Life Manager
**Fase:** 3 — Fundação Android
**Bloco:** 4 — Manutenção, Evolução e Continuidade
**Estado:** REGISTO INICIAL
**Última revisão:** 2026-12-02

## 1. Objetivo

Registar as tecnologias, versões, finalidades e justificações
utilizadas na fundação Android.

A presença de uma tecnologia neste catálogo não significa que
todas as funcionalidades associadas estejam implementadas.

## 2. Tecnologias aprovadas

| Tecnologia | Versão | Classificação | Finalidade e justificação | Última revisão |
|---|---|---|---|---|
| JDK | 17 | Aprovada | Ambiente Java utilizado pela CI e pela construção Android. | 2026-12-02 |
| Android Gradle Plugin | 9.3.1 | Aprovada | Integração e construção do projeto Android. | 2026-12-02 |
| Gradle Wrapper | 9.5.0 | Aprovada | Construções reproduzíveis com versão controlada. | 2026-12-02 |
| Kotlin | 2.4.21 | Aprovada | Linguagem principal da aplicação Android. | 2026-12-02 |
| Compose Compiler Plugin | 2.4.21 | Aprovada | Integração do compilador Kotlin com Compose. | 2026-12-02 |
| Compose BOM | 2026.09.00 | Aprovada | Gestão coerente das versões das bibliotecas Compose. | 2026-12-02 |
| Navigation Compose | 2.10.2 | Aprovada | Navegação declarativa da interface Android. | 2026-12-02 |
| Room | 2.8.5 | Aprovada | Persistência local estruturada, conforme a arquitetura offline-first. | 2026-12-02 |
| KSP | 2.3.12 | Aprovada | Processamento de símbolos Kotlin, incluindo integração com Room. | 2026-12-02 |
| Activity Compose | 1.13.0 | Aprovada | Integração entre Activity Android e interface Compose. | 2026-12-02 |
| AndroidX Biometric | 1.4.0 | Aprovada | Autenticação biométrica forte associada a operações criptográficas via Keystore e CryptoObject. | 2026-12-03 |
| Lifecycle | 2.10.0 | Aprovada | Integração dos componentes Android com o ciclo de vida. | 2026-12-02 |
| JUnit | 4.13.2 | Aprovada | Execução de testes unitários JVM. | 2026-12-02 |

## 3. Bibliotecas geridas pelo Compose BOM

As seguintes bibliotecas não declaram uma versão individual no
catálogo Gradle porque são geridas pelo Compose BOM:

- Compose UI
- Compose UI Tooling
- Compose Material 3

A versão efetiva depende da versão do BOM aprovado.

## 4. Configuração Android

| Configuração | Valor |
|---|---|
| Application ID | app.lumiere.lifemanager |
| minSdk | 26 |
| compileSdk | 37 |
| targetSdk | 36 |

## 5. Regras de manutenção

- As versões devem corresponder ao catálogo Gradle do projeto.
- Cada tecnologia deve ter finalidade, justificação e data de revisão.
- Uma nova dependência exige avaliação de manutenção, compatibilidade,
  segurança, licenças, permissões, privacidade e impacto no APK.
- Atualizações devem ser isoladas sempre que possível.
- Alterações devem passar pela CI antes de serem consideradas validadas.
- Não atualizar simultaneamente componentes fundamentais sem um plano
  de compatibilidade e diagnóstico.
- A entrada no catálogo Gradle não constitui, por si só, aprovação
  para adoção de uma tecnologia.

## 6. Classificação

- **Aprovada:** tecnologia autorizada para utilização no projeto.
- **Em avaliação:** tecnologia sujeita a análise.
- **Não aprovada:** tecnologia cuja adoção não foi autorizada.

A classificação não substitui a validação técnica da implementação.

## 7. Histórico

| Data | Alteração |
|---|---|
| 2026-12-02 | Criação do catálogo inicial |
| 2026-12-02 | Inclusão de finalidade, justificação e revisão |
