# Roadmap — saúde Kubernetes via Dynatrace

Pesquisa realizada em **08/12/2026**. Status: **MVP implementado, aguardando validação no tenant e aceite do piloto**. O detalhamento abaixo preserva o roadmap de pesquisa, incluindo expansões. Consulte o [escopo efetivamente entregue e seus limites](kubernetes-health.md). As consultas ainda não foram executadas contra Grail do cliente.

## 1. Resultado esperado

Permitir que operação, SRE e gestão respondam: **“O cluster esteve saudável no período selecionado? Se não, desde quando, quais recursos foram afetados e quais evidências explicam o diagnóstico?”**

Uma análise deve entregar estado, abrangência do impacto, sequência temporal, evidências e próximo passo de investigação. O produto deve mostrar a diferença entre falha do Kubernetes, falha de uma aplicação e indisponibilidade da coleta.

O fluxo implementado usa **coletores configuráveis com agendamento Quartz**, por ambiente autorizado, cluster e janela móvel. Execuções manuais usam a mesma fila. Cada execução salva um snapshot que pode ser reaberto sem consultar o Dynatrace. A tela Kubernetes apresenta os resultados persistidos.

## 2. Conclusões da pesquisa e limites

### Caminho recomendado: Grail e Smartscape

O Kubernetes atual do Dynatrace utiliza Grail para suas análises. A experiência moderna requer SaaS com Grail e recursos/licenciamento compatíveis; Enhanced Object Visibility depende de ActiveGate 1.327+. Por isso, disponibilidade no catálogo do DriftLens e disponibilidade real no ambiente são verificações diferentes. Um token clássico não comprova acesso ao Grail. [Kubernetes no Dynatrace](https://docs.dynatrace.com/docs/observe/infrastructure-observability/kubernetes-app).

Usar `smartscapeNodes` para topologia e DQL para métricas e eventos. Consultar a Platform Query API pelo backend. Ela possui execução assíncrona, recuperação de resultado, cancelamento e verificação de sintaxe; não é uma API de exportação ilimitada. [Grail service](https://developer.dynatrace.com/develop/platform-services/services/grail-service/).

A autenticação moderna pode usar Platform token ou OAuth conforme o cenário. A implementação usa credencial Platform cadastrada no portal e criptografada no banco, com chave fora do banco. O token é enviado apenas no cadastro/substituição e não volta nas consultas da API. Tokens de consulta ficam no backend. [Platform tokens](https://docs.dynatrace.com/docs/manage/identity-access-management/access-tokens-and-oauth-clients/platform-tokens).

### Fontes que se complementam

| Fonte | Uso na feature | Limitação a preservar |
| --- | --- | --- |
| Smartscape: cluster, namespace, workload, node e pod | Inventário, identidade e relações | Um objeto observado agora não reconstrói sozinho seu estado passado |
| Métricas Kubernetes | Readiness, disponibilidade, reinícios, OOM e capacidade ao longo do tempo | Unidade, agregação, dimensões e cobertura precisam ser confirmadas |
| Eventos Kubernetes | Motivo, mensagem, objeto envolvido e sequência das falhas | Eventos podem ser filtrados na origem, agrupados e atualizados |
| Problemas/alertas Dynatrace | Evidência adicional de impacto e diagnóstico do provedor | Ausência de problema não garante saúde; alertas podem estar desabilitados |

Os nomes de cluster não são identidade confiável. O modelo oficial apresenta `k8s.cluster.uid`, recursos `K8S_*` e relações como `belongs_to`, `runs_on` e `is_part_of`. Vamos preservar os IDs do provedor e os UIDs Kubernetes disponíveis. [Modelo Kubernetes do Smartscape](https://docs.dynatrace.com/docs/semantic-dictionary/model/smartscape/k8s).

Há diferenças entre contratos de eventos: a documentação mostra `event.provider = KUBERNETES_EVENT` e campos `dt.kubernetes.event.*`, enquanto o dicionário também documenta campos `k8s.event.*`. A primeira entrega deve identificar o contrato efetivo e normalizá-lo por adaptador. Não assumir que um único filtro, como `event.kind = K8S_EVENT`, funciona em todos os ambientes. [Eventos em consultas Grail](https://docs.dynatrace.com/docs/analyze-explore-automate/logs/lma-log-processing/lma-log-metrics), [dicionário de campos](https://docs.dynatrace.com/docs/semantic-dictionary/fields).

O monitoramento de eventos precisa estar habilitado e pode ter filtros na origem. Eventos inferidos pelo ActiveGate também existem. Não prometer histórico de eventos que o Dynatrace nunca ingeriu. [Monitoramento de eventos Kubernetes](https://docs.dynatrace.com/docs/observe/infrastructure-observability-classic/container-platform-monitoring-classic/kubernetes-monitoring/monitor-events-kubernetes).

## 3. Escopo de coleta

Uma opção **Kubernetes — saúde e eventos** no catálogo Dynatrace, com seletores progressivos e uma execução que reúne os componentes abaixo.

| Componente | Dados mínimos propostos | Prioridade |
| --- | --- | --- |
| Clusters | UID/ID, nome, versão/distribuição quando disponíveis, instante de observação | MVP |
| Namespaces | UID/ID, cluster, nome, estado e ownership disponível | MVP |
| Workloads | UID/ID, kind, namespace, desired/ready/available e condições aplicáveis | MVP |
| Nodes | UID/ID, condições Ready/MemoryPressure/DiskPressure/PIDPressure, capacidade | MVP, apoio ao diagnóstico |
| Pods e containers | UID, workload proprietário, node, readiness, motivo de espera/término, reinícios | MVP, apoio ao diagnóstico |
| Eventos | ID/UID, objeto, motivo, mensagem saneada, tipo, primeira/última ocorrência, contagem e origem quando presentes | MVP |
| Métricas | Séries de disponibilidade/readiness, reinícios, OOM e Pending conforme contrato | MVP por capacidade |
| Métricas de capacidade | CPU/memória, requests/limits e allocatable, habilitadas conforme necessidade | Evolução |
| Problemas Dynatrace | ID, período, estado e entidades afetadas, se acessíveis | Complemento, após o fluxo básico |
| HPA, PVC e mudanças de especificação | Saturação de escala, storage bloqueado e contexto de rollout | Evolução posterior |

Deployments, StatefulSets, DaemonSets, Jobs e CronJobs entram como tipos distintos de workload. ReplicaSets servem de elo com Deployments quando necessário; não devem duplicar o workload principal nos totais. Nós pertencem ao cluster; pods ligam workloads a nodes. A navegação hierárquica não deve transformar essas relações em uma árvore artificial.

Não coletar Secrets, conteúdo de ConfigMaps, variáveis de ambiente ou YAML completo como padrão. Extrair somente os campos de estado/configuração necessários, com allowlist e saneamento anterior à persistência, inclusive no armazenamento raw. Não coletar logs e traces no MVP.

## 4. Como avaliar saúde sem esconder incerteza

### Estado e cobertura são dimensões independentes

Exibir **Saudável**, **Atenção**, **Degradado**, **Crítico** ou **Inconclusivo**, com motivos verificáveis. Ao lado, mostrar cobertura **Completa**, **Parcial** ou **Indisponível**, período analisado e idade da última evidência.

Regras propostas para o DriftLens, a validar no piloto:

- **Saudável:** sinais obrigatórios do escopo estão disponíveis e recentes, sem condição de impacto ou alerta persistente observado. O rótulo deve dizer “saudável no escopo analisado”.
- **Atenção:** reinícios, pressão ou eventos relevantes sem indisponibilidade comprovada; mostrar recurso e persistência.
- **Degradado:** capacidade/readiness abaixo do esperado, rollout com falha ou node indisponível, indicando quantidade de recursos e duração do impacto.
- **Crítico:** indisponibilidade confirmada de um workload declarado crítico ou impacto amplo segundo política explícita. Um único pod com falha não torna automaticamente todo o cluster crítico.
- **Inconclusivo:** faltam sinais obrigatórios, identidade/associação confiável ou cobertura suficiente para concluir. Uma falha já comprovada continua visível como “degradado, evidências parciais”.

O estado do cluster resume o impacto dos filhos sem somar o mesmo incidente em pod, workload e namespace. A justificativa deve listar os recursos afetados e preservar o denominador: por exemplo, “2 de 18 workloads com réplicas indisponíveis”. Análise restrita a um namespace deve ser rotulada como tal, sem concluir sobre o cluster inteiro.

Tipo de evento e gravidade da análise são campos diferentes: `Warning` não significa automaticamente estado crítico, e eventos `Normal` podem registrar transições úteis à investigação. A classificação depende de impacto, persistência e contexto.

### Sinais e interpretação

| Sinal | O que verificar | Cuidado |
| --- | --- | --- |
| Disponibilidade de workload | Desired, ready, available, condições e duração | Scale-to-zero intencional não é falha |
| Nodes | Ready e condições de pressão, cruzadas com pods residentes | Uso médio do cluster pode esconder um node saturado |
| Reinícios/OOM | Contadores e motivo de término, no mesmo intervalo | BackOff isolado não confirma OOM nem quantidade de reinícios |
| Pending/agendamento | Tempo aguardando, FailedScheduling e mensagem | Pending transitório não é incidente por si só |
| Rollout | Progresso, geração observada e condições do controlador | Coincidência com mudança não comprova causa |
| Capacidade | Requests/allocatable, uso/limits e throttling com unidades explícitas | Reserva, consumo e limite respondem a perguntas diferentes |
| Jobs/CronJobs | Condições de conclusão/falha e execução esperada | Job concluído não precisa permanecer Running |

`Running` não equivale a Ready; `CrashLoopBackOff` não é uma fase de pod; `Succeeded` pode ser o resultado esperado. A avaliação deve considerar condições e tipo de controlador. [Ciclo de vida de pods](https://kubernetes.io/docs/concepts/workloads/pods/pod-lifecycle/).

Os alertas prontos do Dynatrace são referências para readiness, rollout, Pending, reinícios e OOM. Não copiar os thresholds como política universal nem representar nossa avaliação como o estado oficial do Dynatrace. Guardar separadamente a avaliação DriftLens e a evidência do provedor. [Referência de alertas Kubernetes](https://docs.dynatrace.com/docs/observe/infrastructure-observability/kubernetes-app/reference/kubernetes-alerting).

Os tempos de persistência, recuperação e frescor serão parâmetros versionados da política, definidos com fixtures e piloto. Amostras ausentes ficam desconhecidas; não preencher lacunas com zero ou interpolar estado saudável. Se só houver observações pontuais, a timeline mostrará pontos conhecidos, sem fabricar duração entre eles.

## 5. Visões e timelines propostas

Mensagem principal da página: **estado do escopo, início/duração do impacto e recursos afetados**, calculados a partir das evidências. Exemplo fictício de título: “2 workloads ficaram sem réplicas prontas entre 10h12 e 10h27”.

| Visão / pergunta | Visual | Interação e decisão apoiada | Entrega |
| --- | --- | --- | --- |
| Saúde no período: quando degradou e recuperou? | Faixas de estado por cluster/namespace/workload, eixo temporal comum | Selecionar intervalo e abrir evidências; desconhecido tem faixa própria | MVP |
| Incidentes: o que aconteceu em sequência? | Eventos pontuais e intervalos agrupados por motivo/recurso | Drill-down para pod, node e mensagem; preservar quantidade e origem | MVP |
| Disponibilidade: quantas réplicas faltaram? | Linhas de desired/ready/available, por workload | Destacar déficit, início e recuperação; pequenos múltiplos | MVP |
| Estabilidade: houve reinícios e OOM? | Barras por intervalo, painéis separados para cada unidade | Alinhar cursor com disponibilidade e eventos | MVP |
| Alcance: onde o problema se concentrou? | Tabela ordenada; depois mapa de calor recurso × tempo | Ordenar por impacto/duração, filtrar namespace e abrir timeline | Tabela MVP; heatmap posterior |
| Capacidade: faltou recurso ou reserva? | Pequenos múltiplos de CPU/memória e requests/allocatable | Escolher node/workload; referências e unidades explícitas | Evolução |
| Recuperação: melhorou após a mudança? | Comparação antes/depois e marcador de mudança comprovada | Comparar janelas equivalentes; classificar como correlação | Evolução |

Eventos agregados exigem cuidado: Kubernetes mantém séries com contagem e última ocorrência. Uma atualização do mesmo evento não representa necessariamente uma ocorrência nova. Preservar snapshots das contagens, deduplicar por identidade e não somar contagens cumulativas a cada coleta. Não distribuir ocorrências artificialmente entre a primeira e a última observação. [Contrato Event/EventSeries](https://kubernetes.io/docs/reference/kubernetes-api/events/event-v1/).

Eventos únicos, ocorrências e reinícios são medidas diferentes. A tabela e os tooltips devem declarar qual delas apresentam. Se só houver contagem agregada, a faixa exibirá o intervalo conhecido e a contagem, sem alegar o instante exato de cada ocorrência.

### Exemplos de investigação

1. **OOM recorrente:** alinhar memória, limites, OOM, reinícios e disponibilidade. A sequência OOM → reinício → recuperação dá contexto para investigar o workload; BackOff sozinho não identifica a causa. O tutorial do Dynatrace mostra esse caminho com eventos e utilização. [Troubleshooting de workloads](https://docs.dynatrace.com/docs/observe/infrastructure-observability/kubernetes-app/use-cases/troubleshoot-health-problems).
2. **Pressão em um node:** selecionar o node com pressão, listar pods que rodavam nele no período e verificar evictions e indisponibilidade dos workloads. Pressão e OOM de container são fenômenos distintos. Eviction envolve sinais e thresholds do kubelet; exceder requests, isoladamente, não comprova eviction. [Node-pressure eviction](https://kubernetes.io/docs/concepts/scheduling-eviction/node-pressure-eviction/).
3. **Rollout que não se recupera:** mostrar marcador de mudança disponível, réplicas desired/ready, falhas de readiness ou image pull e condição do Deployment. A evidência deve explicar se houve déficit e se ele persiste, sem atribuir automaticamente a causa ao deploy.
4. **Pods aguardando capacidade:** cruzar FailedScheduling e sua mensagem com requests/allocatable e disponibilidade. Distinguir falta de CPU/memória de taints, afinidade, quotas ou storage não disponível.
5. **Tudo desapareceu da consulta:** verificar permissões, frescor e conclusão das fontes. Resultado incompleto produz “inconclusivo”, sem excluir entidades ou declarar recuperação.

Outro exemplo oficial de investigação percorre cluster → node → eventos → workload. Esse encadeamento orienta os links de navegação da feature. [Análise da saúde do cluster](https://docs.dynatrace.com/docs/observe/infrastructure-observability/kubernetes-app/use-cases/cluster-health).

## 6. Experiência Angular, Fluent 2 e ECharts

Navegação proposta com os três níveis existentes: **Explorar → Kubernetes → Saúde dos clusters**. O provedor usa o logo Dynatrace já armazenado offline. Configuração permanece em **Operar → Sincronização → Coletas**.

Fluxo: ambiente → cluster → namespaces opcionais → período → fontes disponíveis → executar análise. O modal apresenta capacidades reais e motivos de indisponibilidade. A página abre resultados salvos por padrão; nova consulta exige ação explícita.

Layout: filtros compactos no topo; resumo textual de saúde e cobertura; timeline principal em largura útil; evidências em tabela; detalhe lateral ao selecionar recurso/evento. Abas progressivas para disponibilidade e estabilidade evitam carregar todos os gráficos simultaneamente. Sidebar preservada e conteúdo sem largura máxima artificial em Full HD.

Tabelas: **um dado por coluna**, filtros/paginação no servidor e seletor de colunas com preferências locais. Exibir horário, tipo, motivo, recurso, namespace, workload e contagem em colunas independentes. Mensagem completa no detalhe, com trecho legível na lista.

Usar Web Components Fluent oficiais disponíveis na versão instalada, HTML semântico para tabelas e componentes próprios alinhados ao Fluent quando necessário. Tokens semânticos para cor, tipografia, espaçamento e foco; ícones oficiais; sem introduzir React.

**Biblioteca de gráficos obrigatória:** Apache ECharts com TypeScript. A versão estável mais recente confirmada nesta pesquisa é **6.1.0**; verificar novamente na implementação e fixar versão/lockfile. [Release oficial](https://github.com/apache/echarts/releases/tag/6.1.0).

- Wrapper Angular pequeno, OnPush, carregado junto da feature; opções tipadas com `ComposeOption`, imports modulares e descarte da instância/ResizeObserver ao sair. [Integração modular e TypeScript](https://echarts.apache.org/handbook/en/basics/import/).
- Faixas temporais via série `custom` com renderização de intervalos; linhas, barras e scatter para métricas/eventos. O componente ECharts `timeline` não é requisito para um eixo cronológico. [Custom series](https://echarts.apache.org/handbook/en/how-to/custom-series/).
- Eixo temporal compartilhado, zoom/cursor sincronizados e seleção que filtra evidências locais. Zoom não dispara novas consultas ao Dynatrace silenciosamente.
- Storytelling: título com achado comprovado, referência de período/unidade, foco em poucos sinais, contexto neutro, anotações de início e recuperação. Sem velocímetro, gráfico 3D ou score arbitrário de 0–100.
- Cor semântica acompanhada de texto/forma; intervalos sem dados explícitos. Não misturar unidades em eixos concorrentes. Top N sempre acompanhado de total e indicação dos recursos omitidos.
- Importar `AriaComponent`, fornecer descrição textual e tabela equivalente; teclado e controles HTML para explorar sem hover. A acessibilidade do gráfico não substitui a da página. [Acessibilidade ECharts](https://echarts.apache.org/handbook/en/best-practices/aria/).
- Validar 1920×1080, 1366×768, zoom 200%, nomes longos, vazio, parcial, erro e alta densidade. Não declarar validação visual antes de inspecionar a tela implementada.

## 7. Integração com o projeto existente

Inspeção local: Java/Spring com JDBC e PostgreSQL, Angular 22.3/TypeScript 6, Fluent Web Components 3.2.5. Ainda não há ECharts nas dependências nem domínio Kubernetes em `DomainType`.

| Ponto existente | Mudança proposta |
| --- | --- |
| `DomainType` / catálogo de conectores | Um domínio de coleta `KUBERNETES`, com tipos internos de recurso e componentes de coleta definidos |
| `ProviderCollectionCatalog` / `CollectionField` | Parâmetros de cluster, namespaces, janela móvel e fontes no coletor; tipo integer para a janela e modo FULL_SYNC com agendamento Quartz |
| `DynatraceClient` | Preservar cliente clássico; adicionar cliente Platform restrito a operações aprovadas, Bearer e URL `.apps` validada. Hoje só há GET `/api/v2` com Api-Token |
| `CollectionWorker` / lifecycle | Reutilizar execução, cancelamento e autorização. Acrescentar caminho explícito para ingestão de topologia, eventos e métricas; não enviar todas essas fontes ao SCD |
| Core temporal e relações | SCD para configuração/topologia estável; estado operacional, eventos e métricas têm armazenamento próprio e referenciam a execução |
| Portal de coletas | Novo recurso Dynatrace, campos dinâmicos, cobertura por fonte e link para análise salva |
| OpenAPI | Rotas sob `/api/v1`, tags Kubernetes — análises, inventário, eventos e saúde; contratos tipados para o portal |

Organização proposta: feature `kubernetes` para casos de uso, consulta e avaliação; integração em `provider/dynatrace/kubernetes`. Mesmo serviço e PostgreSQL, sem novo microsserviço, broker, banco de séries temporais ou mecanismo genérico de dashboards.

A definição continua única por tenant/ambiente/domínio, com uma execução em andamento por definição. Cluster, namespaces, fontes e janela móvel ficam na configuração do coletor. Enfileiramento manual e Quartz calculam o período e preservam o escopo imutável de cada execução. A migration V7 remove o bloqueio de agendamento sem alterar V5 ou os snapshots históricos. Definições antigas ficam desabilitadas até configuração explícita.

```mermaid
flowchart LR
  A[Portal: configurar coletor] --> B[API v1: autorização e limites]
  B --> C[Quartz e execução manual pela fila padrão]
  C --> D[Dynatrace Platform: DQL]
  D --> E[Normalização e cobertura por fonte]
  E --> F[Topologia temporal]
  E --> G[Eventos e buckets de métricas]
  F --> H[Avaliação explicável e versionada]
  G --> H
  H --> I[Snapshot no PostgreSQL]
  I --> J[Portal: timelines e evidências]
```

Modelo mínimo a detalhar na fase 1:

- Vincular cada snapshot à execução existente: tenant, provedor, ambiente, solicitante, escopo imutável, período, política, versão do adaptador e cobertura por fonte.
- Identidade local inclui ambiente/cluster/kind/UID quando disponível. Guardar Smartscape ID separadamente. Ausência de UID exige estratégia documentada e confiança reduzida; nomes homônimos não podem ser mesclados.
- Manter eventos normalizados com identidade e revisões observadas, buckets de métricas com unidade/agregação/qualidade e avaliações com motivos e evidências. Deduplicação entre execuções preserva quais evidências compuseram cada snapshot.
- Separar `observedAt`, tempo do evento e intervalo da amostra. Persistir em UTC; apresentar no fuso escolhido, inicialmente America/Sao_Paulo. Relações históricas não podem ser substituídas pela topologia atual durante uma investigação passada.
- Não incluir métricas voláteis e contadores no hash de configuração. Não marcar exclusão a partir de janela filtrada, dados expirados ou fonte parcial. Um snapshot antigo não se torna “atual” por ser reaberto.
- Começar com índices por tenant/ambiente/cluster/tempo e paginação estável por tempo+ID; retenção configurável. Particionamento somente se o volume medido justificar.

Contratos implementados: `POST /api/v1/collections` cadastra o coletor; `POST /api/v1/collections/{id}/sync` enfileira FULL_SYNC; Quartz agenda as definições habilitadas. `GET /api/v1/kubernetes/analyses` e os sub-recursos `inventory`, `health`, `events` e `metrics` consultam os snapshots. O endpoint independente POST de análises foi removido.

## 8. Seletividade, custo e segurança

Defaults iniciais **propostos para o piloto**, não limites do Dynatrace: um cluster por execução, janela móvel padrão de 30 minutos com máximo de 24h, resolução adequada à janela e até 360 buckets por série. Limitar quantidade de séries/eventos, tempo total, concorrência e volume lido; ajustar com medições do ambiente.

Prévia antes de executar: escopo, período, fontes, quantidade máxima de consultas e limite de leitura. Não apresentar estimativa monetária sem rate card aplicável. A frequência do coletor e a janela móvel determinam a repetição das consultas. Desabilitar o agendamento permite execução somente manual, sem eliminar custos de ingestão/retenção já existentes. O licenciamento Kubernetes depende da contratação do ambiente. [Consumo Kubernetes Platform Monitoring](https://docs.dynatrace.com/docs/license/capabilities/container-monitoring/kubernetes-platform-monitoring).

Usar limites explícitos como `defaultScanLimitGbytes`, `maxResultRecords`, `maxResultBytes` e timeout, respeitando diferenças entre limites do request e opções DQL. Resultado truncado/notificação de limite vira cobertura parcial. Reduzir intervalo ou dividir em janelas limitadas; não presumir paginação `nextPageKey` na Query API. [Contrato da Query API](https://developer.dynatrace.com/develop/sdks/client-query/).

Filtros de cluster/namespace cedo na consulta e buckets conhecidos quando aplicável. `limit` no resultado não garante baixo volume escaneado. Guardrails do Grail complementam os limites locais. Qualquer divisão/retry continua consumindo o orçamento total da análise; não reiniciar o orçamento por tentativa. [Query guardrails](https://docs.dynatrace.com/docs/platform/grail/organize-data/query-guardrails).

A leitura assíncrona de uma consulta em andamento pode exigir chamadas `query:poll` limitadas àquela execução. Isso não cria coleta contínua: ao terminar, cancelar ou atingir o prazo, não há nova busca de telemetria. Evitar repetir `query:execute` após timeout sem saber se a consulta original continua ativa.

Permissões candidatas: `storage:smartscape:read`, `storage:metrics:read`, `storage:events:read` e `storage:buckets:read` nos buckets necessários; validar escopos efetivos da credencial no preflight. Não solicitar acesso a logs/traces por conveniência. Aplicar RBAC e isolamento por ambiente tanto na criação quanto em todas as leituras de resultados. [Permissões Grail](https://docs.dynatrace.com/docs/platform/grail/organize-data/assign-permissions-in-grail).

Consultas são templates internos parametrizados/escapados, sem DQL livre enviado pelo frontend. Destinos HTTPS em allowlist, sem redirects arbitrários; credenciais cifradas e mensagens saneadas. Cache/resultados nunca compartilhados entre tenants ou ambientes sem autorização. O suporte do cliente a Bearer não deve flexibilizar a política SSRF existente.

## Entrega realizada

As fatias técnicas das fases 1–4 estão implementadas com testes locais e PostgreSQL dedicado. A persistência escolhida para o MVP é um snapshot JSON imutável e limitado por execução, reutilizando a fila existente; topologia, eventos e métricas Kubernetes não ampliam o SCD clássico. A política inicial é `kubernetes-health-v1`, sem score arbitrário. O cadastro de credenciais foi alterado para criptografia no banco conforme a decisão do produto.

Permanecem abertos os critérios que exigem tenant real e aceite: contrato efetivo das fontes, permissões, custo, inspeção visual manual, carga representativa e incidentes conhecidos. Problemas Dynatrace, capacidade, HPA/PVC e comparação de períodos são expansão, não funcionalidades concluídas. A fase 0 não deve ser tratada como aprovada apenas pelos testes locais.

## 9. Roadmap incremental e critérios de saída

As fases são dependências de entrega, sem prometer datas antes de validar o ambiente.

| Fase | Entrega | Critério de saída |
| --- | --- | --- |
| **0 — Viabilidade e contratos** | Preflight read-only de um ambiente/cluster; topologia, métricas, eventos, autenticação, IAM, retenção e rate card; amostras saneadas | Matriz disponível/sem permissão/sem dados/não suportado; campos/unidades/IDs confirmados; consultas verificadas e leitura medida; nenhuma configuração Dynatrace alterada |
| **1 — Fatia vertical de inventário** | Cliente Platform/DQL com execução assíncrona limitada; domínio e capacidade Kubernetes; seleção cluster/namespace; inventário salvo, relações e tabela no portal | Cluster → namespace → workload → pod e pod → node navegáveis; isolamento e identidades testados; execução pelo coletor padrão e escopos imutáveis; sem falsas exclusões |
| **2 — Evidências temporais** | Métricas e eventos; normalização por contrato; dedupe, limites, cancelamento e cobertura | Snapshot reaberto sem chamadas externas; reprocessamento idempotente; limite/truncamento/429/403 e falhas parciais visíveis |
| **3 — Saúde explicável** | Política versionada por tipo de recurso; motivos, duração observável, propagação e estado inconclusivo | Casos saudável/degradado/recuperado/sem cobertura reproduzíveis; Jobs e scale-to-zero corretos; sem fabricação de continuidade temporal |
| **4 — MVP visual completo** | ECharts, timeline de saúde/eventos, disponibilidade e estabilidade, tabela configurável e detalhe lateral | Cada gráfico responde à pergunta definida; valores conferidos; teclado, leitor de tela, contraste, densidade e Full HD inspecionados |
| **5 — Piloto e liberação** | Testes de contrato, carga representativa, medição de tempo/leitura/storage, retenção e documentação operacional | Aceite de operação com incidentes conhecidos; orçamento respeitado; dependências e limites documentados; OpenAPI e runbook atualizados |
| **6 — Expansão orientada pelo uso** | Problemas Dynatrace, HPA/PVC, heatmap, capacidade e comparação de períodos | Priorizar por investigação recorrente; cada nova fonte demonstra ganho diagnóstico e custo aceitável |

**MVP aceito ao fim da fase 5:** escolher um cluster/período, executar uma análise limitada, explicar a saúde do escopo, percorrer os recursos afetados e reabrir suas timelines/evidências sem recoleta.

## 10. Validação e decisões pendentes

Testes unitários/contrato com fixtures locais no CI padrão, sem Dynatrace, Docker ou banco obrigatório. Integração SQL no perfil PostgreSQL dedicado já utilizado pelo projeto. Validar: eventos fora de ordem, contagens cumulativas, nome reutilizado com UID diferente, pod removido, fontes sem permissão, sinal ausente, janela parcial, cancelamento e fronteiras de tempo.

Testes de UI devem cobrir filtros dependentes, seleção de intervalo, colunas, resultados parciais e dados densos. Gráficos precisam de conferência numérica e inspeção visual real; snapshots de imagem não substituem validação das regras de saúde.

Pendências a resolver durante a fase 0: geração e capacidades do ambiente Dynatrace, modalidade de autenticação, contratos de eventos, disponibilidade histórica, workloads críticos, tempos de persistência/frescor, orçamento e retenção local. Sem ferramenta Dynatrace conectada nesta sessão, esta pesquisa se baseou nas fontes oficiais e no código local; não houve execução das consultas no tenant.

Fora do MVP: remediação automática, alteração de alertas, conexão direta ao API server Kubernetes, auditoria de quem fez mudanças, logs/traces, streaming, outros provedores e motor genérico de dashboards. São escopos próprios e não pré-requisitos para responder sobre saúde.
