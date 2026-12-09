# Estado da implementação

A organização por feature e responsabilidade está em [architecture.md](architecture.md). O deploy usa uma única migration no banco `pop_db`, schema `pop_driftlens_svc`, conforme [database-deployment.md](database-deployment.md).

Data: 2026-12-03. Esta entrega implementa o fluxo principal e os nove coletores clássicos, com limitações explícitas. **Não representa conclusão integral de todos os critérios do roadmap nem prontidão para produção.** Não foram criados endpoints fictícios para contornar capacidades indisponíveis.

## Funcionalidades

| Área | Resultado |
|---|---|
| Fundação | Java 25, Boot 4.1.3, MVC, JDBC, Flyway, PostgreSQL 18, JWT/RBAC/tenant/ambiente |
| Temporal | Identidade permanente, SCD2 transacional, locks por lote, unicidade de vigente, exclusão GiST de sobreposição, idempotência e rejeição de observações atrasadas |
| Normalização | Jackson 3, SHA-256, propriedades/números canônicos, políticas versionadas, timestamps e conjuntos explícitos, saneamento guiado por schema |
| Alterações | JSON Patch, atributos consultáveis, snapshots completos, eventos técnicos UNKNOWN, relacionamentos com histórico/eventos independentes |
| Coleta | Nove coletores especializados, paginação por contrato, staging/raw/checkpoints, retries/Retry-After/circuit breaker/rate limiting, cancelamento, fila persistente e Quartz JDBC cluster |
| Reconciliação | MISSING somente após completude; OUT_OF_SCOPE para alteração de definição; confirmação administrativa auditada com tolerância; tombstone e reativação |
| Replay | Reprocessamento do staging anterior à normalização, timestamp original, conferência de escopo/contagem, proteção/expiração da fonte e erro explícito quando expirada |
| Avaliação | Regras declarativas versionadas, outbox transacional com retry limitado, reavaliação em runs independentes, preservação de auditoria |
| Consulta | Inventário, histórico por versão/data, topologia temporal, comparações, timeline, regras, indicadores e scorecards; 50 operações OpenAPI categorizadas |
| Operação | Logs locais, health/readiness/liveness, raw e staging com retenção, Dockerfile/Compose/Kubernetes/NetworkPolicy/grants |

Os limites de batch, arrays e memória evitam carregar todo o inventário de uma execução em memória. A promoção ocorre por 200 observações, com JDBC batch e consultas set-based. Associações a tags e zonas não obrigam nova versão do payload do host/serviço.

## APIs realmente utilizadas

Environment API v2 entities; Settings objects e schema individual; schemas builtin de Management Zones, tags automáticas, equipes/configuração de ownership, SLO clássico, perfis de alerta/notificações; ActiveGates v2. Autenticação do conector implementado: Api-Token por referência externa. Fontes/semânticas em [matriz](dynatrace-api-capability-matrix.md).

O playground fornecido foi configurado exclusivamente no `.env` local ignorado pelo Git. A origem de Environment API correspondente foi validada por chamadas de leitura. A última coleta integrada persistiu **15 hosts e 109 serviços**. Objects Settings responderam 200, mas schemas individuais e ActiveGates responderam **403**; os coletores Settings bloqueiam persistência sem saneamento por schema. Ver [probe](playground-validation.json) e [execuções reais](playground-integration-results.json). Nenhum recurso foi escrito no Dynatrace.

## Verificação executada

- `mvn clean verify` no build padrão e `mvn -Pintegration-tests verify` em PostgreSQL 18.6 isolado: testes unitários, HTTP com servidor mock real, contratos dos nove coletores, integração, JWT/RBAC via Spring Security Test, isolamento, rollback e concorrência.
- Última rodada completa em 2026-12-07 após a simplificação operacional e a categorização/versionamento do contrato: **34 testes aprovados no build padrão**, sem serviços externos; **31 testes de integração aprovados e dois opt-in desabilitados** (playground e benchmark) no perfil opcional com PostgreSQL dedicado, sem falhas. Inclui regras ArchUnit, perfis, UTF-8, integração PostgreSQL, identidade/RBAC, checks de saúde, bloqueio dos endpoints de métricas e correspondência entre rotas versionadas e operações categorizadas do OpenAPI. [Resultados](test-results.json). As evidências de leitura real do playground acima registram a execução anterior habilitada explicitamente.
- Migration consolidada aplicada em banco vazio por SQL transacional e por Flyway; estrutura comparada ao resultado das dez migrations anteriores. Quartz e histórico Flyway residem em `pop_driftlens_svc`.
- Grants testados com `SET ROLE driftlens_runtime`: leitura e fechamento de vigência permitidos; DELETE de histórico e UPDATE de payload histórico negados; limpeza de staging permitida. [Evidência](database-deployment-validation.json).
- OpenAPI 3.1 validado contra o schema oficial; 44 caminhos / 50 operações únicas em 13 categorias; contrato da API 1.0.0 sob `/api/v1`. YAML de Compose e manifests parseado.
- Varredura pelo token fornecido: nenhuma ocorrência fora do `.env` local. `.env` e diretórios de teste/raw estão ignorados; imagem exclui `.env` no build context.

O build padrão executa apenas testes unitários, sem serviços externos. A integração foi preservada no perfil `integration-tests`, com PostgreSQL 18 dedicado configurado por JDBC_TEST_* e JDBC_AUTH_TEST_URL. O projeto não depende de Testcontainers, Docker, H2 ou binários de banco embarcado para executar testes ou empacotar. Docker build, rollout Kubernetes e validação de JWT contra um IdP real não foram executados.

## Performance

40.000 entidades, ~5 KB, batch 200, PostgreSQL 18.6 / Windows 11 / Java 25.0.4:

| Ciclo | Tempo local |
|---|---:|
| Primeira coleta | 41,030 s |
| Sem alterações | 39,150 s |
| 2% alteradas | 40,236 s |

Versões finais: **40.800**, conforme esperado. [Dados](performance-results.json), [plano de consulta](performance-query-plan.json) e [limites do ensaio](performance.md). Mede persistência local, sem rede/staging/raw/outbox. Não valida 365 dias, produção distribuída ou a capacidade anual do roadmap. Essa medição é anterior à simplificação operacional de 2026-12-07; não foi repetida após a remoção da instrumentação.

## Decisões

[ADR 0001](adr/0001-platform-foundations.md) registra SCD2, PostgreSQL/JSONB, hash, JSON Patch, relacionamentos, reconciliação, fila/outbox, isolamento, raw e adiamento do particionamento. A operação foi simplificada em 2026-12-07 para logs locais e health checks, com remoção de métricas e tracing. Resilience4j mantém os limites e retries das chamadas ao provedor.

O [ADR 0002](adr/0002-feature-responsibility-packages.md) define a separação de responsabilidades e o [ADR 0003](adr/0003-consolidated-database-deployment.md) registra o deploy consolidado.

## Lacunas, riscos e próximos critérios

1. BACKFILL com reconstrução temporal e INCREMENTAL_SYNC por cursor confiável não estão implementados; solicitações são rejeitadas, sem simular FULL_SYNC. Replay não corrige retroativamente uma projeção com conhecimento posterior.
2. Adaptadores modernos Grail/DQL/Smartscape, Workflows, SLO Service Public API e Account Management não estão implementados. Os nove domínios atuais usam contratos clássicos oficialmente documentados. Ownership clássico tem depreciação documentada pelo provedor; tratar migração como trabalho próprio.
3. S3, SQS/DLQ e AWS Secrets Manager possuem pontos de extensão (`RawStore`, `ExecutionQueue`, `SecretResolver`), mas não adaptadores AWS. Não foi adicionada infraestrutura AWS fictícia ou obrigatória.
4. Ownership enriquecido é opcional e exige permissões de Settings; usa tags e prefixos configurados, sem alegar cobertura de todos os metadados de infraestrutura. Origem manual/automática de tags efetivas e vínculo a regra nem sempre estão disponíveis.
5. Regras corporativas avançadas, exceções/contexto de criticidade, todas as agregações analíticas do roadmap ainda precisam de expansão. Indicadores expõem qualidade/indisponibilidade e não usam universo monitorado para afirmar cobertura corporativa total.
6. A autorização atual é na aplicação; RLS, gateway com quotas por identidade, teste de JWT/IdP real, hardening do banco/cluster alvo e egress contra DNS rebinding devem ser validados no ambiente de implantação.
7. Restore lógico local foi testado; PITR/WAL, réplica, failover, carga anual, benchmark da outbox e rollout Kubernetes ainda não foram ensaiados. Os grants são um script explícito do owner; novas migrations exigem reaplicação adequada dos privilégios.

## Execução e implantação

Passos locais e exemplo do primeiro fluxo no [README](../README.md). Requer PostgreSQL 18, credenciais do banco e allowlist exata do ambiente. A autenticação própria é o padrão, com usuários/RBAC no banco e JWT emitido pela aplicação; consulte o [fluxo local](local-authentication.md). O IdP externo continua disponível com `AUTH_MODE=external` e `JWT_ISSUER`. Instruções de imagem, Secrets externos, RWX, TLS/Ingress, migração e rollout no [runbook](operational-runbook.md).

PostgreSQL 18 readiness: baseline 18.6 self-managed isolada; schema/migrations/concorrência/restore e grants locais verificados. Runtime de produção não deve ser owner/superuser. O desenho mantém integridade, mas a prontidão corporativa depende dos gates acima. **Resultado: NÃO PRONTO para produção; núcleo funcional validado localmente.**
