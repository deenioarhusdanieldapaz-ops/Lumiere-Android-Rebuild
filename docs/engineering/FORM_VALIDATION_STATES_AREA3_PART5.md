# Fase 4 — Bloco 1 — Área 3 — Parte 5
## Estados e apresentação de erros

### Objetivo
Apresentar o estado real da validação e da operação em linguagem segura, sem expor códigos internos, valores submetidos ou informação protegida.

### Regras de apresentação
- Códigos de validação são convertidos por uma lista explícita de mensagens em português.
- Códigos desconhecidos recebem uma mensagem genérica; nunca são apresentados diretamente.
- Valores introduzidos nunca são interpolados em mensagens.
- Erros associados a campos ocultos não aparecem no resumo.
- Campos L2/L3 não expõem rótulos, códigos ou identificadores no resumo; recebem apenas uma indicação genérica de campo protegido.
- O resumo é anunciado como região dinâmica acessível e apresenta ações de navegação apenas para campos visíveis e não protegidos, através do callback opcional do anfitrião.
- Mensagens inline continuam junto dos controlos que as suportam.

### Estados da sessão
- VALIDATING: apresenta progresso e não afirma que os dados já são válidos.
- VALIDATION_FAILED: mantém os valores e apresenta resumo e mensagens corrigíveis.
- ACCESS_DENIED: apresenta uma mensagem genérica e não renderiza campos nem controlos/estado de rascunho.
- CONFLICT: informa que a versão mudou e exige atualização antes de nova tentativa.
- SUBMISSION_FAILED: informa que a gravação não foi confirmada, preserva os valores e permite regressar à edição.
- SUBMITTING e SUBMITTED mantêm a distinção entre operação em curso e confirmação de persistência pelo módulo.

### Integridade e revalidação
A máquina de estados existente mantém os valores após falha de validação e falha de submissão. Uma edição limpa diagnósticos antigos e invalida as secções previamente validadas; a validação deve ser executada novamente antes de submeter.

### Limites
O renderer apresenta estados; não concede permissões, não autoriza operações e não confirma persistência. O callback de navegação é opcional e deve ser ligado pelo anfitrião à gestão de foco/scroll da interface. A confirmação de gravação continua exclusivamente sob responsabilidade do módulo proprietário.

### Testes
Os testes cobrem mensagens conhecidas e desconhecidas, ausência de interpolação de valores, ocultação de campos não visíveis, mascaramento de campos L3 e preservação do destino de navegação apenas para campos não protegidos.

### Correção de segurança da apresentação
Quando a sessão está em ACCESS_DENIED, o painel de rascunho é omitido, incluindo ações de guardar, recuperar ou descartar. A decisão é testada por uma função pura usada pelo renderer.
