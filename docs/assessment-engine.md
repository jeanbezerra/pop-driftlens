# Motor de avaliação

Regras declarativas e versionadas contêm `path`, `operator`, `classification`, `criticality` e filtros opcionais `domain` e `environmentId`. Operadores: EQUALS (before opcional, after obrigatório), ADDED, REMOVED, VERSION_DOWNGRADE. Não há interpretação de scripts, SpEL ou SQL fornecido pelo usuário.

```json
{"name":"SLO desabilitado","definition":{"domain":"SLO_CONFIGURATION","path":"/value/enabled","operator":"EQUALS","before":true,"after":false,"classification":"REGRESSION","criticality":"HIGH"}}
```

O cadastro do ambiente instala regras iniciais editáveis para aquisição/perda de ownership e inclusão/remoção do conjunto de tags. Elas não equivalem a uma política de todas as tags corporativas obrigatórias. Políticas específicas precisam de regras próprias; maturidade não pode ser presumida apenas por uma alteração estrutural.

Outbox é inserida na transação dos eventos. O consumidor bloqueia um evento por transação, avalia a última versão de cada regra e grava a versão aplicada. Idempotência inclui change/rule-version/run, inclusive regra padrão NULL. Falhas incrementam attempts e adiam a entrega; após dez tentativas o evento permanece no backlog para intervenção. Reprocessar cria outro run e mantém resultados anteriores.

Reprocessamento é paginado por `after` e `limit` (máximo 1000). A API retorna runId; resultados são consultados em `/assessments`, `/regressions` e `/improvements`. Estes endpoints incluem o histórico das avaliações; consumidores devem distinguir runs para evitar contar reavaliações como novas alterações. Regras avançadas por criticidade da aplicação, exceções corporativas e correlação entre múltiplas fontes permanecem como extensão.
