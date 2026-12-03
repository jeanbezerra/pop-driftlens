# API REST v1

Contrato completo em [openapi.json](../services/pop-driftlens-svc/src/main/resources/openapi.json), servido em `GET /api/v1/openapi` para usuários autenticados. Base `/api/v1`. Datas ISO-8601 com offset/UTC. Erros de aplicação e autenticação/autorização usam Problem Details (RFC 9457), sem SQL, bodies de origem ou credenciais. Autenticação/autorização usam status 401/403 do Spring Security.

| Recurso | Operações |
|---|---|
| Catálogo | GET providers, GET environments, POST environments (ADMIN) |
| Inventário | GET entities, entities/{id}, domains, domains/{domain}/entities |
| Topologia | GET entities/{id}/relationships?at=... |
| Histórico | GET entities/{id}/versions?afterVersion=0, versions/{version}, state?at=..., timeline, changes |
| Comparação | GET entities/{id}/compare com par fromVersion/toVersion **ou** fromDate/toDate; GET domains/{domain}/compare?from=...&to=... |
| Alterações | GET changes, changes/{id} |
| Avaliações | GET assessments, regressions, improvements; POST assessments/reprocess?after=...&limit=100 (ADMIN) |
| Regras | GET/POST assessment-rules; PUT assessment-rules/{id}; GET assessment-rules/{id}/versions |
| Indicadores | GET indicators, indicators/{id}/history?from=...&to=..., scorecards?at=... |
| Coletas | GET/POST collections; GET/PUT collections/{id}; POST collections/{id}/sync |
| Execuções | GET collections/executions, collections/executions/{id}; POST retry/cancel sob esse caminho |
| Normalização | GET/POST normalization-policies/{domain} (escrita ADMIN) |
| Exclusão confirmada | POST entities/{id}/deletion-confirmations (ADMIN, reason obrigatório) |

Listagens extensas retornam `{items,nextCursor}` com `cursor` UUID e `limit` 1..500. Ordenação UUID é determinística; não representa cronologia. Timeline pode ser ordenada por detected_at pelo consumidor dentro do período consultado. Versões usam número crescente e `afterVersion`. Indicadores retornam janela limitada (até 500) por from/to. Scorecards selecionam a última amostra conhecida por ambiente/domínio/indicador em ou antes de `at`.

Inventário/alterações aceitam environment, provider, domain, externalId, ownership, tag e criticality. Alterações aceitam ainda from inclusivo, to exclusivo e operation. Inventário histórico usa at; `current_observation_state` e `current_last_seen_at` são metadados operacionais atuais, separados do snapshot histórico. State retorna somente versão estrutural conhecida, sem fingir histórico de observações.

Collections/execuções são limitadas ao tenant e aos ambientes das claims. Assessment list permite classification, paginação e autorização por ambiente. Não há filtro universal aplicado silenciosamente em todos os recursos. POST sync aceita body opcional `{mode:"FULL_SYNC"}`; RECONCILIATION também é suportado. Retry de execução completa enfileira REPROCESSING; incremental/backfill são rejeitados.

202 inclui execução e Location. Cancelamento é cooperativo. Mudança de definição exige coleta ociosa e identidade ambiente/domínio imutável. Configuração diferente marca observações anteriores OUT_OF_SCOPE para impedir falsas ausências; novas observações retomam ACTIVE. Exclusão confirmada exige no mínimo três ausências e 30 minutos por padrão; esses limites são configuráveis e não constituem prova de exclusão no provedor.
