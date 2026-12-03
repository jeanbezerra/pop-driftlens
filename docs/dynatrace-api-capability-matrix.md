# Matriz de capacidades Dynatrace

Consulta à documentação oficial: 2026-12-03. Implementação somente de leitura. URL base SaaS HTTPS validada por allowlist administrativa. Autenticação implementada: `Authorization: Api-Token`, segredo resolvido externamente em cada chamada.

| Domínio | GET / API | Scope | Identidade | Paginação / filtros | Ausência e limites |
|---|---|---|---|---|---|
| HOST | `/api/v2/entities` | entities.read | entityId | nextPageKey; type(HOST), timeframe, fields | Janela de entidades observadas; ausência nunca prova exclusão |
| SERVICE | `/api/v2/entities` | entities.read | entityId | nextPageKey; type(SERVICE), timeframe, fields | Mesma limitação temporal; HTTP não prova exposição pública |
| MONITORING_CONFIGURATION | `/api/v2/settings/objects`, `/api/v2/settings/schemas/{schemaId}` | settings.read | objectId, preservando schema/scope | schemas explicitamente configurados; nextPageKey | Retorna objetos acessíveis; alteração de permissão não é exclusão |
| MANAGEMENT_ZONE | Settings, builtin:management-zones | settings.read | objectId | nextPageKey | Configuração clássica; associação de entidades vem de entities e é independente |
| TAG | Settings, builtin:tags.auto-tagging; tags em entities | settings.read + entities.read | objectId para regras; SHA-256 de contexto/chave/valor para tags efetivas | regras paginadas e associações por entidade | Origem manual/automática de tag efetiva nem sempre exposta: UNKNOWN |
| OWNERSHIP | Settings, builtin:ownership.teams | settings.read | objectId da equipe (não nome) | nextPageKey | Equipe e associação não equivalem; não inferir equipe apenas por nome |
| SLO_CONFIGURATION | Settings, builtin:monitoring.slo | settings.read | objectId | nextPageKey | Apenas definições clássicas; resultados calculados não entram no hash |
| ACTIVE_GATE_CONFIGURATION | `/api/v2/activeGates` | activeGates.read | id | lista activeGates, sem cursor documentado | Conectados ou vistos nas últimas 2h; não confirma remoção; arquivos locais não expostos |
| ALERTING_POLICY | Settings, builtin:alerting.profile e builtin:problem.notifications | settings.read | objectId + schema preservado | cada schema paginado separadamente | Perfis e notificações distintos; segredos e destinos sensíveis saneados |

Settings preserva `schemaId`, `schemaVersion`, `objectId`, `scope`, `value`; `modified` é timestamp de origem, separado da observação. Entities `lastSeenTms` é operacional, não alteração de configuração. Não há feed universal de exclusões. Não presumir quota fixa universal: 429/Retry-After e limites de concorrência locais. Páginas seguintes de entities/settings enviam **somente nextPageKey**. Não aceitar payload sem a lista esperada como lista vazia.

## Alternativas modernas e lacunas

Validação real com o playground fornecido: entities e listagem de objetos Settings responderam 200; ActiveGates e GET individual de cada schema consultado responderam 403. Os coletores Settings exigem schema para remover propriedades secret; por isso não promovem dados nessas condições. Ver [probe por endpoint](playground-validation.json) e [pipeline real](playground-integration-results.json). Hosts/serviços foram persistidos em PostgreSQL real; nenhum dado foi escrito no Dynatrace.

Grail/DQL/Smartscape, Account Management, SLO Service Public API e Automation Workflows possuem contratos, permissões e autenticação diferentes. Não são simulados por endpoints clássicos. Adaptadores modernos ainda exigem implementação e validação; não há equivalência automática entre Management Zones e segmentação moderna. Esquemas são consultados antes da coleta; indisponibilidade resulta em falha de capacidade, nunca em exclusão. Regras de monitoramento devem ter schemas explicitamente configurados conforme o catálogo do ambiente.

## Fontes oficiais

- [Entities list](https://docs.dynatrace.com/docs/dynatrace-api/environment-api/entity-v2/get-entities-list)
- [Settings objects](https://docs.dynatrace.com/docs/dynatrace-api/environment-api/settings/objects/get-objects)
- [Settings schema](https://docs.dynatrace.com/docs/dynatrace-api/environment-api/settings/schemas/get-schema)
- [Available schemas](https://docs.dynatrace.com/docs/dynatrace-api/environment-api/settings/schemas)
- [Management zones](https://docs.dynatrace.com/docs/dynatrace-api/environment-api/settings/schemas/builtin-management-zones)
- [Tag rules](https://docs.dynatrace.com/docs/dynatrace-api/environment-api/settings/schemas/builtin-tags-auto-tagging)
- [Ownership teams](https://docs.dynatrace.com/docs/dynatrace-api/environment-api/settings/schemas/builtin-ownership-teams)
- [SLO definitions](https://docs.dynatrace.com/docs/dynatrace-api/environment-api/settings/schemas/builtin-monitoring-slo)
- [ActiveGates](https://docs.dynatrace.com/docs/dynatrace-api/environment-api/activegates/activegate-info/get-all)
- [Classic alerts and workflows](https://docs.dynatrace.com/docs/platform/upgrade/keep-problems-and-alerting-working/upgrade-guide-alert-notification)
