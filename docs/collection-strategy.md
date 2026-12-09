# Estratégia de coleta

`FULL_SYNC` e `RECONCILIATION` percorrem a lista integral de cada contrato. A persistência é incremental por hash. Não existe filtro universal de alterações usado como se fosse incremental. `REPROCESSING` copia staging completo de execução anterior, preserva o instante da observação, confere o escopo e aplica o motor idempotente. Observações mais antigas que o conhecimento atual são rejeitadas.

`INCREMENTAL_SYNC` e `BACKFILL` retornam 400: ainda precisam de adaptadores com cursor confiável e de um fluxo de reconstrução temporal próprio. Checkpoints registram operação, página, arquivo raw, checksum, instante e status; retry de download incompleto reinicia a paginação, pois cursores externos podem expirar. Cancelamento é cooperativo entre páginas e lotes; uma requisição em voo termina no timeout.

Estados: QUEUED, RUNNING, COMPLETED, PARTIALLY_COMPLETED, FAILED, CANCELLED. PENDING é aceito pelo modelo para futuras integrações. A API retorna 202 ao enfileirar e persiste a solicitação antes do processamento. Uma lease sem heartbeat por cinco minutos é encerrada com WORKER_LEASE_EXPIRED e pode ser repetida pelo operador.

O cliente usa timeout de conexão de 10s, resposta de 30s, até quatro tentativas em 429/5xx/I/O, backoff com jitter, circuit breaker e rate limiter por ambiente. Retry-After numérico/data HTTP é respeitado; valores acima de 30s encerram a execução com PROVIDER_RETRY_AFTER para retry posterior, sem antecipar a chamada. 401/403 não são repetidos. Renovação de token externo ocorre a cada chamada; OAuth client credentials do provedor não está implementado.

Configuração HOST/SERVICE aceita `from` (padrão now-2h), `ownershipEnabled` (padrão false), `requiredTags`, `deletionMinimumMissing` e `deletionToleranceSeconds`. Ownership enriquecido requer Settings schemas/objects de `builtin:ownership.config` e `builtin:ownership.teams`; resolve identificadores principais/suplementares e preserva destinos desconhecidos como OWNERSHIP_UNKNOWN. Sem essa capacidade, o indicador retorna UNAVAILABLE, não zero.

MONITORING_CONFIGURATION exige `schemas` explícitos. Settings é paginado por schema, sem misturar perfis, notificações, SLOs e equipes. Tags efetivas são coletadas separadamente de regras; a origem de uma tag permanece UNKNOWN quando a API não a informa. Hosts/serviços também mantêm associações temporais a tags e zonas. ActiveGates não usa paginação inventada e exclui saúde/conectividade do hash estrutural.

Raw local tem retenção configurável, checksum e saneamento anterior à escrita. Reprocessamento usa staging saneado anterior à normalização enquanto disponível, não altera arquivos originais. Staging tem retenção padrão de sete dias, limpeza de até 2000 registros por tick, proteção de fontes de replay e verificação de contagem antes de copiar. Replay de staging expirado falha; não é tratado como uma coleta vazia. Histórico SCD2 e execuções não são apagados por essa rotina.

## Coletor Kubernetes

Kubernetes usa o cadastro de coletas, o agendador Quartz e a fila persistente padrão. O catálogo informa `FULL_SYNC`, `clusterUid`, `namespaces`, `lookbackSeconds`, `events` e `stability`. A janela móvel (5 minutos–24 horas) é convertida em um período absoluto ao enfileirar, tanto no agendamento quanto no botão Executar. Resultados são snapshots imutáveis consultados pela tela de saúde; não são promovidos como inventário SCD2. Retry faz uma nova coleta, sem replay de staging. Conexão e descoberta explícita ficam no cadastro do ambiente. O coletor seleciona uma configuração pronta e reutiliza a referência da credencial salva. A migration V7 mantém definições antigas desabilitadas até configuração explícita.
