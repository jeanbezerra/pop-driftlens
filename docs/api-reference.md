# API REST v1

Contrato completo em [openapi.json](../services/pop-driftlens-svc/src/main/resources/openapi.json), servido publicamente em `GET /pop-driftlens-svc/api/v1/openapi`. Base da API `/pop-driftlens-svc/api/v1`. O Swagger UI abre em `/pop-driftlens-svc/`, usando recursos locais empacotados no JAR. Use **Authorize** com o JWT para executar operações protegidas. Datas ISO-8601 com offset/UTC. Erros de aplicação e autenticação/autorização usam Problem Details (RFC 9457), sem SQL, bodies de origem ou credenciais. Autenticação/autorização usam status 401/403 do Spring Security.

O contrato público está na versão **1.0.0**, com a versão principal no caminho `/api/v1`. Alterações compatíveis atualizam a versão menor ou de correção em `info.version`; mudanças incompatíveis exigem uma nova versão principal no caminho, como `/api/v2`. Isso vale também para autenticação e para o próprio contrato (`/api/v1/openapi`). A versão `3.1.0` do campo `openapi` identifica o formato da especificação. Swagger e health checks são recursos operacionais fora do versionamento da API de negócio.

O Swagger agrupa as operações pelas categorias abaixo. Toda operação possui uma tag declarada, e os grupos começam recolhidos para facilitar a navegação.

No OpenAPI, `servers.url` contém somente o contexto `/pop-driftlens-svc`, e cada entrada de `paths` inclui `/api/v1`, como `/api/v1/auth/me`. Assim a versão aparece na lista de operações do Swagger, e o botão **Try it out** chama `/pop-driftlens-svc/api/v1/auth/me` sem duplicar o prefixo.

| Categoria OpenAPI | Operações |
|---|---|
| Autenticação | POST auth/setup e auth/login; GET auth/me; POST auth/logout; PUT auth/password |
| Usuários e papéis | GET/POST auth/users; PUT auth/users/{id}; GET auth/roles (SECURITY_MANAGE) |
| Provedores e ambientes | GET providers, GET environments, POST environments (ADMIN) |
| Inventário | GET entities, entities/{id}, domains, domains/{domain}/entities |
| Relacionamentos | GET entities/{id}/relationships?at=... |
| Histórico e alterações | GET entities/{id}/versions, versions/{version}, state, timeline, changes, compare; GET domains/{domain}/compare; GET changes e changes/{id}; POST entities/{id}/deletion-confirmations (ADMIN, reason obrigatório) |
| Avaliações | GET assessments, regressions, improvements; POST assessments/reprocess?after=...&limit=100 (ADMIN) |
| Regras de avaliação | GET/POST assessment-rules; PUT assessment-rules/{id}; GET assessment-rules/{id}/versions |
| Indicadores | GET indicators, indicators/{id}/history?from=...&to=..., scorecards?at=... |
| Coletas | GET/POST collections; GET/PUT collections/{id}; POST collections/{id}/sync |
| Execuções de coleta | GET collections/executions, collections/executions/{id}; POST retry/cancel sob esse caminho |
| Normalização | GET/POST normalization-policies/{domain} (escrita ADMIN) |
| Documentação | GET openapi (público) |

O contrato é gerado por `python scripts/generate_openapi.py`. Ao adicionar operações, informe a categoria no gerador e regenere o JSON. O teste de documentação compara as rotas Spring registradas com as operações do contrato, valida o prefixo `/api/v1/` e exige categoria e identificador únicos por operação.

Listagens extensas retornam `{items,nextCursor}` com `cursor` UUID e `limit` 1..500. Ordenação UUID é determinística; não representa cronologia. Timeline pode ser ordenada por detected_at pelo consumidor dentro do período consultado. Versões usam número crescente e `afterVersion`. Indicadores retornam janela limitada (até 500) por from/to. Scorecards selecionam a última amostra conhecida por ambiente/domínio/indicador em ou antes de `at`.

No modo local, o [fluxo de autenticação](local-authentication.md) usa tenant, usuário e senha; a API retorna um JWT próprio. As rotas `auth/*` só existem nesse modo. Usuários são uma listagem limitada a 200 entradas, sem cursor. Logout revoga todos os tokens do usuário.

Inventário/alterações aceitam environment, provider, domain, externalId, ownership, tag e criticality. Alterações aceitam ainda from inclusivo, to exclusivo e operation. Inventário histórico usa at; `current_observation_state` e `current_last_seen_at` são metadados operacionais atuais, separados do snapshot histórico. State retorna somente versão estrutural conhecida, sem fingir histórico de observações.

Collections/execuções são limitadas ao tenant e aos ambientes das claims. Assessment list permite classification, paginação e autorização por ambiente. Não há filtro universal aplicado silenciosamente em todos os recursos. POST sync aceita body opcional `{mode:"FULL_SYNC"}`; RECONCILIATION também é suportado. Retry de execução completa enfileira REPROCESSING; incremental/backfill são rejeitados.

202 inclui execução e Location. Cancelamento é cooperativo. Mudança de definição exige coleta ociosa e identidade ambiente/domínio imutável. Configuração diferente marca observações anteriores OUT_OF_SCOPE para impedir falsas ausências; novas observações retomam ACTIVE. Exclusão confirmada exige no mínimo três ausências e 30 minutos por padrão; esses limites são configuráveis e não constituem prova de exclusão no provedor.

## Catálogo operacional de coletas

`GET /api/v1/collections` aceita `environment` (UUID), `provider`, `domain`, `enabled`, `search` (até 120 caracteres) e `lastStatus`, além de `cursor` e `limit` (1–500). `lastStatus=NEVER_RUN` seleciona definições sem execução. Os filtros são combinados e sempre respeitam tenant e ambientes autorizados. A pesquisa textual é literal, sem interpretar `%` e `_` como curingas. A paginação continua com `items` e `nextCursor`.

As linhas incluem `provider_id`, `environment_name`, `environment_enabled`, `next_run_at`, `in_flight` e campos da última execução: `last_execution_id`, `last_status`, `last_mode`, `last_requested_at`, `last_started_at`, `last_finished_at`, `last_pages`, `last_processed`, `last_complete` e `last_error_code`. Datas e resultados ausentes permanecem nulos.

`GET /api/v1/providers` inclui `collectionCapabilities`: domínio, `configurationFields`, modos de sincronização e limites de intervalo. Cada campo informa chave, label, tipo, obrigatoriedade, valor padrão e descrição. Os tipos atuais são `text`, `boolean` e `string-list`. A oferta corresponde a conectores instalados, sem sondagem automática das APIs externas. As gravações validam essa disponibilidade e parâmetros obrigatórios antes de criar ou atualizar a coleta.

## Credenciais e Kubernetes

O contrato versionado inclui as categorias **Credenciais de provedores** e **Kubernetes — conexão/análises/saúde/evidências**. Credenciais são cadastradas por `POST /api/v1/credentials`, listadas apenas como metadados e substituídas por `PUT /api/v1/credentials/{id}` (`ENVIRONMENT_MANAGE`). Ambientes e conexão Platform usam `credentialId`. Veja [credenciais](provider-credentials.md) e [saúde Kubernetes](kubernetes-health.md).
