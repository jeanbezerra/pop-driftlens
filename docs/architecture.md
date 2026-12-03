# Arquitetura

Monólito modular com packages por feature sob `com.porto.ciops.coa.pop.driftlens`. Cada feature separa as responsabilidades em subpacotes. Controllers recebem o protocolo, serviços coordenam regras/transações e repositories concentram todo o JDBC/SQL. Contratos `ProviderConnector`, `SecretResolver`, `ExecutionQueue` e `RawStore` isolam integrações externas.

```text
collection/
  controller/       CollectionController
  dto/              CollectionDefinitionRequest, SyncRequest
  model/            CollectionSubmission, CollectionExecutionContext, ReplaySource
  service/          CollectionService, CollectionExecutionService, CollectionWorker,
                    CollectionReplayService, CollectionReconciliationService,
                    CollectionScheduler, CollectionQueryService
  repository/       CollectionDefinitionRepository, CollectionExecutionRepository,
                    CollectionStagingRepository, CollectionCheckpointRepository,
                    CollectionReadRepository, ReconciliationRepository, JdbcExecutionQueue
  configuration/    QuartzConfiguration, AutowiringQuartzJobFactory
  job/              CollectionMaintenanceJob, CollectionExecutionJob
  exception/        CollectionCancelledException
  queue/            ExecutionQueue
  storage/          RawStore, LocalRawStore
```

As outras features seguem a mesma convenção, criando somente os subpacotes necessários. `assessment` distingue cadastro/versionamento de regras, avaliação, reprocessamento, consumo da outbox e leitura. `indicator` distingue cálculo de snapshots e consultas. `provider.dynatrace` separa client, collector, mapper e model; autenticação e validação do destino têm pacotes específicos. `shared` contém apenas tipos/capacidades usados por várias features, como paginação, serialização, escopo de segurança e vigência temporal.

Cada tipo declarado fica em seu próprio arquivo. DTOs HTTP ficam em `dto`; identidades, snapshots e projeções de persistência ficam em `model`. Não existem classes, records ou exceções aninhados, nem implementações anônimas em produção. O contexto autenticado é resolvido por `CurrentAccessScope`; `AccessScope` representa apenas os dados e a verificação do ambiente autorizado.

```mermaid
flowchart LR
  Controller[controller / DTO HTTP] --> Service[service / regras e transações]
  Service --> Model[model / valores e projeções]
  Service --> Repository[repository / SQL e mapeamento JDBC]
  Service --> Adapter[client / queue / storage]
  Repository --> PostgreSQL[(PostgreSQL)]
```

`ArchitectureTest` verifica tipos de produção top-level, controllers sem dependência de repositories/JDBC, serviços sem JDBC, modelos/DTOs sem dependência das camadas de aplicação/persistência, repositories com `@Repository` e ausência de injeção por campo/método. A criação dos jobs com injeção por construtor é testada com o factory real do Spring.

```mermaid
flowchart TD
  API[API REST / JWT] --> Queue[(collection_execution)]
  Scheduler[Quartz JDBC cluster] --> Queue
  Queue --> Worker[Workers limitados]
  Worker --> Connector[Coletor especializado]
  Connector --> Dynatrace[Dynatrace HTTPS]
  Connector --> Raw[Raw saneado + checksum]
  Raw --> Stage[(Staging por execução)]
  Stage --> Normalize[Normalização / identidade / SHA-256]
  Normalize --> Temporal[SCD2 + relacionamentos]
  Temporal --> Change[JSON Patch + atributos]
  Change --> Outbox[(Transactional Outbox)]
  Outbox --> Assessment[Regras versionadas]
  Temporal --> Indicators[Snapshots de indicadores]
  API --> History[Consultas temporais / comparação]
  History --> Temporal
```

Chamadas remotas não ocupam transações do banco. Cada página saneada vai ao raw e staging antes da promoção. Promoção usa lotes de 200 observações; versões, eventos, atributos, relacionamentos e marcação do staging compartilham transação. Falha posterior a lotes promovidos resulta em PARTIALLY_COMPLETED, sem reconciliação.

Dois jobs de worker e um job de manutenção são clusterizados pelo Quartz. `SKIP LOCKED` é usado exclusivamente nas filas. Identidades são bloqueadas em ordem consistente. Uma coleta por ambiente/domínio evita execuções incompatíveis. Não há broker externo obrigatório.

Consulte [ADR 0001](adr/0001-platform-foundations.md). A análise de prontidão e as lacunas estão no relatório; o diagrama não implica validação de capacidade anual ou implantação já realizada.
