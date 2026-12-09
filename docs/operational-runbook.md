# Operação

## Inicialização e falhas

Use JDK 25 e UTF-8. Maven rejeita outro major do JDK e o build compila com release 25. A configuração está em `application.properties` e `application-{dev,hml,prd}.properties`. Defina `SPRING_PROFILES_ACTIVE=hml` na homologação e `SPRING_PROFILES_ACTIVE=prd` em produção; somente `dev`, o padrão local, importa `.env`. Nos perfis implantados, forneça URL, usuário e senha do banco externamente. A autenticação própria é o padrão; configure `AUTH_DIRECTORY` persistente e compartilhado, conforme o [fluxo de identidade](local-authentication.md). `JWT_ISSUER` é obrigatório somente com `AUTH_MODE=external`. A JVM deve usar UTF-8; Maven Wrapper, testes e imagens Java 25 seguem esse padrão.

Flyway valida checksums e aplica as migrations antes dos jobs, no schema `pop_driftlens_svc` do banco `pop_db`. O histórico do Flyway e as tabelas Quartz ficam nesse schema; o prefixo do Quartz é `pop_driftlens_svc.QRTZ_`. Quartz não inicializa nem remove tabelas automaticamente. Consulte o [deploy do banco](database-deployment.md) antes de apontar para um banco existente. O contexto HTTP é `/pop-driftlens-svc`; o Ingress encaminha esse prefixo sem removê-lo. Saúde: `/pop-driftlens-svc/actuator/health/liveness` depende do estado do processo; readiness inclui PostgreSQL. O Swagger UI abre na raiz desse contexto. Indisponibilidade do Dynatrace encerra a execução e abre o circuit breaker, sem comprometer a liveness.

Para execução FAILED/PARTIALLY_COMPLETED, examine `error_code`, `pages`, `processed` e `complete`. PROVIDER_AUTHORIZATION exige permissões de leitura para o endpoint; repetir com a mesma credencial não resolve. WORKER_LEASE_EXPIRED exige investigar pod/timeout/DB. STALE_OBSERVATION significa que a execução não pode substituir conhecimento mais novo.

Use POST retry: download incompleto reinicia coleta; staging completo permite replay no instante original. Use POST cancel para cancelamento cooperativo. Não altere status diretamente enquanto um worker mantém lease. Replay não é backfill. Não reexecute coleta histórica como coleta atual para contornar a ordenação.

Backlog de outbox com attempts=10 exige investigar regra/DB, corrigir causa e reprocessar com novo run. Resultados anteriores permanecem auditáveis. Consulte o estado e o progresso das execuções pela API e os logs locais de conclusão/falha. Corpos e credenciais do provedor não são logados.

A operação mantém apenas logs locais e os endpoints de saúde. Health e readiness verificam a conexão com PostgreSQL; liveness verifica o estado da aplicação. Não é necessário executar coletor de telemetria.

Raw tem retenção padrão de sete dias e exige disco compartilhado entre workers em cluster. `STAGING_RETENTION_DAYS` controla a retenção do staging, também sete dias por padrão, com expiração em lotes. Fonte expirada impede replay; uma nova coleta atual continua disponível. A implementação não apaga o histórico de entidades automaticamente. Alertas de storage/WAL/backup fazem parte da operação do PostgreSQL.

## Kubernetes

1. Execute testes e construa a imagem a partir de `services/pop-driftlens-svc/Dockerfile`; publique no registry autorizado.
2. Provisione PostgreSQL 18 e o banco `pop_db`, com btree_gist permitido. Crie roles de migração/runtime e aplique grants apropriados de `deploy/database/runtime-grants.sql` depois do Flyway.
3. Crie Secret `driftlens-runtime` externamente, com DATABASE_USER, DATABASE_PASSWORD, MIGRATION_USER/PASSWORD se usados, JWT_AUDIENCE, DYNATRACE_ALLOWED_HOSTS e DYNATRACE_API_TOKEN. Para IdP externo, inclua `AUTH_MODE=external` e `JWT_ISSUER`. Não versionar valores.
4. Ajuste imagem/host/certificado TLS em `deploy/kubernetes/platform.yml`. O ConfigMap `driftlens-database` seleciona `prd` e fornece a URL de `pop_db` com `currentSchema=pop_driftlens_svc`; use `hml` na homologação, substitua o host de exemplo e configure TLS para o servidor real. Valores no Secret têm precedência sobre o ConfigMap. O PVC exige StorageClass RWX; não assumir suporte do provisionador. Migração em job separado é preferível quando runtime não tem privilégios DDL.
5. Adapte/valide `egress-policy.yml` para o banco/IdP reais e aplique os manifests com kubectl. Verifique rollout, readiness e cluster Quartz. O repositório não executou implantação em cluster real.

## Recuperação

Defina RPO/RTO, backups físicos + WAL ou mecanismos do provedor, criptografia e retenção. Faça restore em ambiente isolado e verifique versões vigentes, sobreposições, vínculos de evento/outbox e permissões. A estratégia é forward-fix de migration ou restore testado; não há downgrade destrutivo automático. Backup/PITR/failover de produção não foram ensaiados nesta entrega.
