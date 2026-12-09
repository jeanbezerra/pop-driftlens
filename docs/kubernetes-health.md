# Saúde Kubernetes — implementação

Kubernetes segue o fluxo padrão de **Coletas**: o coletor guarda ambiente, cluster, namespaces, janela móvel e fontes. O Quartz enfileira as definições habilitadas e seus workers processam a fila persistente. **Explorar → Kubernetes → Saúde dos clusters** apresenta os resultados salvos, a cobertura e as evidências. Abrir ou filtrar resultados não consulta o Dynatrace.

## Correção com a credencial existente — 08/12/2026

O caminho clássico reutiliza o token de API já vinculado ao ambiente. Não exige cadastrar token Platform ou preparar outra conexão. Ao selecionar o ambiente no coletor, os clusters são carregados pela API v2 de entidades; o envio fica desabilitado até existir uma seleção válida. A execução consulta entidades, métricas e eventos pela fila padrão e salva o snapshot com sua cobertura.

A credencial existente respondeu às consultas reais do ambiente: quatro clusters, inventário, métricas Kubernetes e eventos. Pontos nulos e a classificação efetivamente fornecida pelo provedor são preservados. Os pacotes do serviço e do portal compilaram, sem criação de testes novos e com os testes do backend ignorados. O serviço local foi atualizado e retornou `UP`.

**Cadastro, execução pelo Quartz e abertura do resultado ainda aguardam validação pela tela:** a sessão autenticada expirou durante a correção. As validações históricas abaixo não comprovam essa etapa ao vivo.

## Preparar e executar

1. Em **Coletas**, selecione o recurso **Kubernetes** e o ambiente já cadastrado. A credencial de API vinculada ao ambiente é reutilizada; não é necessário cadastrar outro token ou preparar uma conexão Platform.
2. Os clusters são carregados pela Environment API ao selecionar o ambiente. Escolha o cluster; se houver apenas um, a seleção é automática. Ambientes autorizados continuam visíveis. Falhas de acesso aparecem no formulário e impedem o envio sem cluster.
3. Uma conexão Platform explicitamente cadastrada continua usando o caminho Grail e seu catálogo preparado. Ela é opcional para ambientes com token clássico.
4. Configure a frequência e habilite o agendamento. **Opções da coleta** contém namespaces, fontes e janela móvel (300–86400 segundos; padrão 1800), com os valores existentes preservados. Sem seleção de namespaces, são incluídos todos os acessíveis. O coletor não tem campos de URL/token, botão de configuração de conexão ou etapa de descoberta.
5. Acompanhe em **Execuções** e abra o resultado em **Kubernetes**. Abrir resultados, filtrar evidências e navegar nos gráficos usa somente o snapshot local. A lista de clusters pode consultar o provedor ao selecionar o ambiente; salvar o coletor e enfileirar uma execução fazem validação local. O worker verifica novamente o cluster antes de coletar as evidências.

O catálogo publica os parâmetros e o modo `FULL_SYNC`. Cadastro e execução manual usam `/api/v1/collections`; o antigo `POST /api/v1/kubernetes/analyses` foi removido. Os endpoints GET de análises e evidências continuam disponíveis.

```json
{"environmentId":"11111111-1111-1111-1111-111111111111","domain":"KUBERNETES","config":{"clusterUid":"cluster-descoberto","namespaces":["prod"],"lookbackSeconds":1800,"events":true,"stability":true},"intervalSeconds":300,"enabled":true}
```

A frequência controla quando enfileirar. A janela controla quanto passado consultar. Cada solicitação calcula `to` no enfileiramento e `from = to - lookbackSeconds`, preservando o escopo imutável da execução. Assim, atrasos na fila não mudam o período solicitado. Repetir uma execução faz nova coleta com a configuração atual; Kubernetes não utiliza reprocessamento de staging SCD2. Janelas sobrepostas geram snapshots independentes, sem somar eventos entre eles.

A migration `V7` remove somente a restrição que impedia agendamento. Definições antigas continuam desabilitadas, com os mesmos IDs e histórico: abra **Detalhes** em Coletas, configure o cluster e a janela e salve para habilitar. A identidade por ambiente/recurso segue o padrão existente.

O caminho clássico usa o token de API já vinculado ao ambiente e requer acesso às APIs v2 de entidades, métricas e eventos. O caminho Platform opcional requer dados ingeridos no Grail e permissões efetivas para Smartscape, métricas e eventos/buckets selecionados. Recursos ausentes, falta de permissão, limites e falhas de fonte ficam explícitos na cobertura. Ver [Kubernetes no Dynatrace](https://docs.dynatrace.com/docs/observe/infrastructure-observability/kubernetes-app) e [permissões Grail](https://docs.dynatrace.com/docs/platform/grail/organize-data/assign-permissions-in-grail).

## Visões e interpretação

| Visão | Pergunta respondida |
| --- | --- |
| Saúde por workload | Quando o sinal disponível indicou atenção, degradação ou ausência de evidência? |
| Disponibilidade | Quantos pods estavam prontos e não prontos nos intervalos observados? |
| Estabilidade | Houve reinícios ou OOM nos dados selecionados? |
| Eventos | Quais motivos/objetos apareceram na sequência temporal? |
| Inventário e evidências | Qual o recurso, namespace, workload, node, fase e motivo associado? |

Os gráficos usam Apache ECharts 6.1.0 com TypeScript, carregamento adiado, tokens Fluent, redimensionamento e tabela textual alternativa. A análise avalia até 1.000 workloads, inclusive concentrados em poucos namespaces. A timeline mostra 15 faixas por página, prioriza sinais de degradação e permite percorrer todas as páginas; a busca por nome/tipo facilita selecionar um workload entre centenas. Zoom local não faz nova consulta ao provedor.

A política `kubernetes-health-v1` distingue estado do período e observação atual. Déficit contínuo de readiness por 5 minutos produz degradação; antes disso, atenção. Lacunas quebram a continuidade. Nodes sem Ready ou sob pressão e eventos adversos preservam o diagnóstico. Jobs/CronJobs não exigem disponibilidade contínua como um Deployment. Dados ausentes não viram zero nem estado saudável. Fontes obrigatórias incompletas impedem afirmar saúde integral. Detalhes de pods truncados tornam a cobertura do snapshot parcial e ficam explícitos; a avaliação temporal permanece baseada nas métricas agregadas por workload e condições dos nodes, sem exigir uma linha por pod. Não há nota percentual ou pesos arbitrários.

Eventos agrupados não são expandidos em ocorrências inventadas: a tela preserva primeiro/último instante e informa se a contagem pertence ao período. Se a origem não fornecer esses instantes, o dado é identificado como observação Dynatrace. O inventário é uma observação do momento da coleta, não uma reconstrução histórica dos objetos.

## Limites e persistência

- Um cluster, até 20 namespaces e janela entre 5 minutos e 24 horas por execução; até aproximadamente 360 buckets por série.
- Caminho clássico: até 40 chamadas de fonte e prazo local de 3 minutos por execução, com paginação limitada. Caminho Platform: até 8 execuções DQL, prazo local de 3 minutos e 2 consultas simultâneas por instância do serviço. Não há retry automático de `query:execute`.
- `DYNATRACE_KUBERNETES_SCAN_LIMIT_GBYTES=0.1` por consulta por padrão; limite de saída de 6 MB e 5.001 registros. Leitura escaneada é mostrada quando o provedor a informa. Não há estimativa monetária sem contrato/rate card.
- A política temporal calcula até 1.000 workloads; acima disso declara `WORKLOAD_LIMIT` e cobertura parcial, sem alegar saúde integral. Esse teto de segurança é diferente da paginação de 15 faixas, que percorre todos os workloads avaliados.
- Topologia principal e pods são consultados separadamente: até 5.000 objetos de cluster/namespace/workload/node e mais 5.000 pods. Muitos pods não ocupam o limite reservado aos workloads. Até 2.000 eventos e 2.000 séries por fonte de métricas. Truncamento e notificações relevantes produzem cobertura parcial. Reduza o escopo para investigar mais.
- Descoberta: até 100 clusters e 500 namespaces. No caminho clássico a lista é consultada ao selecionar o ambiente; no caminho Platform o catálogo é atualizado na preparação explícita.
- O payload normalizado tem guarda de 11 MB antes da gravação, além do limite de 12 MB no PostgreSQL; excesso retorna `SNAPSHOT_SIZE_LIMIT`, pedindo um escopo/período menor.
- Snapshots imutáveis e limitados ficam em `kubernetes_snapshot` (`V5`), associados à fila durável padrão. Eventos/métricas não entram no SCD Type 2 do inventário clássico.
- `KUBERNETES_SNAPSHOT_RETENTION_DAYS=0` mantém snapshots. De 1 a 3.650 habilita expurgo em lotes pela manutenção existente. A execução permanece, indicando snapshot expirado.

## Validação e limites de entrega

Há testes locais de normalização, saúde, limites/cancelamento HTTP, UI/configuração de coletores e snapshots e gráficos. A integração usa PostgreSQL 18 dedicado para migrations, isolamento de tenant/ambiente, snapshots e paginação. O build comum não exige PostgreSQL ou Docker. Os gráficos também foram renderizados por ECharts real em SVG, além dos testes TypeScript.

**A validação ao vivo no Grail permanece pendente:** não foi utilizada uma credencial Platform real neste ajuste. As consultas seguem documentação oficial e fixtures locais; campos, unidades, permissões, custo e casos de incidentes precisam ser confirmados no tenant antes do piloto. A inspeção visual manual em navegador e a carga representativa também fazem parte do aceite do piloto.

Fora desta entrega: problemas/alertas Dynatrace como fonte adicional, CPU/memória/capacidade, HPA/PVC, comparação entre períodos, auditoria de quem alterou configurações, outros provedores e remediação. Veja o [roadmap](roadmap-kubernetes-health.md) para a evolução.

## Validação do fluxo de coletores — 08/12/2026

- Backend: `mvnw.cmd -o -B verify` aprovado em cópia isolada dos mesmos fontes, com 81 testes unitários (incluindo arquitetura), JAR executável e relatório JaCoCo. O empacotamento foi feito na cópia isolada para evitar sobrescrever o JAR em uso. Após os checks, o backend local foi reiniciado com esse pacote e o health retornou UP; o contrato publicado confirma prepared e credentialId. O pacote anterior foi preservado em .tools para reversão local.
- Integração: 20 testes aprovados em banco temporário PostgreSQL **18.6**, removido após a execução. Cobertura inclui migration V7, agendamento, exclusão de execução duplicada em andamento, pausa, execução manual, preservação do escopo histórico após editar o coletor, isolamento e paginação das coletas mais recentes. O cliente Dynatrace é substituído nesses testes.
- Frontend: `npm test` com 70 testes aprovados; `npm run build` aprovado. Testes cobrem seleção de configuração pronta, restauração da referência da credencial, preparação no catálogo, ausência de mutações no coletor, permissões, respostas antigas, criação e edição de coletas e execução pela API padrão.
- Contrato OpenAPI regenerado e conferido: configuração relativa publicada; POST independente de análises removido. `git diff --check` aprovado.

**Fluent 2 compliance — CONFORME COM EXCEÇÕES.** Foram reutilizados os wrappers oficiais de botão e input; selects, número, checkboxes, fieldsets e labels usam HTML semântico. O formulário dependente é um componente Angular próprio, com signals/OnPush, sem React, CSS ou ícones novos. Layout, tokens e tema existentes foram preservados. O auditor estático teve zero erros e um aviso preexistente de cores em `src/styles.css`. Semântica, valores e disabled foram testados; inspeção visual, teclado, contraste e zoom do formulário autenticado permanecem pendentes porque o portal local estava na tela de login.

**PostgreSQL 18 readiness — PRONTO COM RISCOS para implantação.** Mudança DDL restrita à remoção de `kubernetes_on_demand` em `collection_definition`; a fila preserva seus locks e regras de concorrência. V7 usa lock timeout de 10s e statement timeout de 60s. Não modifica linhas, snapshots, roles, retenção ou configuração de WAL/replicação/backup. Aplicação e constraints foram validadas em PostgreSQL 18.6 local dedicado; carga e concorrência de produção e rollout permanecem fora desta validação. Para reversão operacional, desabilite os coletores Kubernetes; uma reversão de schema exige verificar todas as definições desabilitadas antes de recriar a constraint. Migrations anteriores não devem ser editadas.

A conexão preparada reutiliza a tabela `kubernetes_connection`, sem nova migration. O catálogo de ambientes informa `kubernetes_ready`; capacidades locais informam `prepared`, `credentialId` e `credentialName`, sem expor o segredo. Credenciais desabilitadas ou expiradas deixam a preparação pendente, mantendo a configuração de ambiente visível no coletor. Salvar a mesma referência e URL preserva o catálogo; alterar a conexão exige nova preparação.

A coordenação permanece em `CollectionService`/`CollectionScheduler`, com validação local específica em `KubernetesCollectionService` e persistência nos repositories. A tela de saúde e a API de leitura usam snapshots imutáveis. O backend local já foi atualizado. Prepare ou selecione a configuração do ambiente e salve as definições antigas em Coletas antes de habilitar o agendamento. A revisão visual completa ainda depende de uma sessão autenticada no portal.
