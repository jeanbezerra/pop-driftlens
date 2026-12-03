# Implementação de plataforma de replicação e versionamento temporal de dados de observabilidade — Dynatrace

## 1. Contexto e objetivo

Atue como um arquiteto de software sênior, especialista em Java 25, Spring Boot 4, PostgreSQL, arquitetura de dados, sistemas distribuídos, observabilidade corporativa e Dynatrace SaaS.

Implemente uma solução responsável por coletar, replicar, normalizar, versionar e disponibilizar historicamente os dados estruturais e de configuração do Dynatrace.

O objetivo principal é construir uma fonte de informação independente do provedor de observabilidade, permitindo que engenheiros, arquitetos, especialistas, gestores e equipes de governança possam analisar:

- Evolução e regressão dos ambientes monitorados.
- Alterações estruturais e de configuração.
- Evolução da cobertura de observabilidade.
- Alterações de ownership e responsabilidade.
- Mudanças nas políticas de monitoramento e alertas.
- Estado conhecido de uma entidade em determinada data.
- Comparações entre períodos.
- Histórico de inclusão, alteração, remoção e reativação de recursos.
- Indicadores de maturidade de observabilidade.

A solução não deve simplesmente sobrescrever os dados existentes a cada sincronização. Deve preservar o histórico das alterações utilizando **Slowly Changing Dimension Type 2 (SCD Type 2)**.

## 2. Diretrizes tecnológicas

Utilize as seguintes tecnologias e padrões:

- Java 25.
- Spring Boot 4.x.
- Spring Web MVC.
- Spring Data JDBC.
- JdbcClient.
- PostgreSQL 18.
- Flyway para versionamento do banco de dados.
- Jackson para processamento de JSON.
- Bean Validation.
- Spring Security OAuth2 Resource Server.
- Resilience4j.
- Quartz Scheduler com persistência JDBC.
- Spring Boot Actuator.
- Micrometer e OpenTelemetry.
- JUnit e Testcontainers.
- Maven.
- OpenAPI.
- Docker e Kubernetes.

Não utilize Hibernate, JPA, Lombok ou MapStruct.

Utilize Native SQL para as operações de persistência, consultas temporais, atualizações em lote e consultas analíticas.

Todas as queries SQL de maior complexidade devem possuir comentários técnicos explicando sua finalidade, estratégia de execução e cuidados relacionados à performance.

Antes de adicionar dependências, valide a compatibilidade entre suas versões e a versão do Spring Boot utilizada pelo projeto.

## 3. Princípios arquiteturais

A implementação deverá respeitar:

- SOLID.
- Clean Code.
- Feature Packages.
- Separation of Concerns.
- Dependency Inversion.
- Idempotência.
- Baixo acoplamento.
- Alta coesão.
- Resiliência operacional.
- Segurança por padrão.
- Extensibilidade.
- Observabilidade nativa.
- Consistência transacional.
- Processamento assíncrono.
- Isolamento entre provedores e ambientes.

Não desenvolva uma arquitetura exclusivamente acoplada ao Dynatrace.

O Dynatrace deverá ser o primeiro provedor implementado, utilizando contratos e interfaces que permitam adicionar futuramente outros provedores, como Datadog, Zabbix, Grafana, Elastic e New Relic.

Evite abstrações desnecessárias, microsserviços prematuros e frameworks que aumentem o consumo de recursos sem justificativa técnica.

## 4. Domínios obrigatórios de coleta

Implemente os seguintes domínios com suporte a SCD Type 2:

| Domínio | Identificador interno | Versionamento |
|---|---|---|
| Inventário de hosts | HOST | SCD Type 2 |
| Inventário de serviços | SERVICE | SCD Type 2 |
| Configurações de monitoramento | MONITORING_CONFIGURATION | SCD Type 2 |
| Management Zones | MANAGEMENT_ZONE | SCD Type 2 |
| Tags | TAG | SCD Type 2 |
| Ownership | OWNERSHIP | SCD Type 2 |
| Configurações de SLOs | SLO_CONFIGURATION | SCD Type 2 |
| Configurações de ActiveGates | ACTIVE_GATE_CONFIGURATION | SCD Type 2 |
| Políticas de alertas | ALERTING_POLICY | SCD Type 2 |

Cada domínio deverá possuir um coletor especializado, responsável por interpretar corretamente o contrato da API de origem.

Não implemente um coletor genérico que trate todos os domínios como se possuíssem o mesmo comportamento, identidade, paginação ou semântica de exclusão.

## 5. Requisitos específicos por domínio

### 5.1. Inventário de hosts

Coletar e versionar, conforme disponibilidade na API:

- Identificador original.
- Nome do host.
- Sistema operacional.
- Arquitetura.
- Modo de monitoramento.
- Informações de OneAgent.
- Versão do agente.
- Informações de infraestrutura.
- Tecnologias identificadas.
- Host Groups.
- Management Zones.
- Tags.
- Ownership.
- Relacionamentos estruturais.
- Informações de cloud e virtualização.

Detectar alterações como:

- Inclusão e remoção de hosts.
- Alteração de Host Group.
- Alteração do modo de monitoramento.
- Atualização ou downgrade de OneAgent.
- Alterações de classificação.
- Mudança de responsabilidade.
- Perda de cobertura de monitoramento.

Não interpretar automaticamente a ausência de um host em uma janela de consulta como exclusão definitiva.

### 5.2. Inventário de serviços

Coletar e versionar:

- Identificador original.
- Nome do serviço.
- Tipo de serviço.
- Tecnologias.
- Relacionamentos com hosts e processos.
- Relacionamentos entre serviços.
- Tags.
- Management Zones.
- Ownership.
- Informações estruturais de exposição, quando disponíveis.
- Atributos de configuração de monitoramento.

Detectar:

- Criação de serviços.
- Alteração de nome.
- Alterações tecnológicas.
- Mudanças de relacionamentos.
- Alterações de ownership.
- Perda de monitoramento.
- Mudança de classificação.

A ausência de uma entidade em determinado timeframe não deverá ser interpretada como exclusão definitiva.

Não inferir exposição pública de serviços exclusivamente pela existência de endpoints HTTP.

### 5.3. Configurações de monitoramento

Coletar configurações disponibilizadas pelas APIs oficiais do Dynatrace.

Contemplar, conforme suporte:

- Configurações globais.
- Configurações específicas de entidades.
- Configurações de OneAgent.
- Configurações de detecção.
- Configurações de monitoramento de tecnologias.
- Configurações de captura.
- Regras de monitoramento.
- Configurações de instrumentação.
- Configurações de anomalias.
- Configurações de extensões.

Preservar:

- Schema ID.
- Schema version.
- Object ID.
- Scope.
- Payload da configuração.
- Estado habilitado ou desabilitado, quando aplicável.
- Metadados relevantes.

Implementar tratamento específico para alterações de schema, evitando que mudanças no contrato da API sejam classificadas automaticamente como regressões.

### 5.4. Management Zones

Coletar e versionar:

- Identificador.
- Nome.
- Descrição.
- Regras de inclusão.
- Condições.
- Escopos.
- Relacionamentos e configurações disponíveis.

Identificar criação, alteração e remoção de regras.

Separar o versionamento da configuração da Management Zone do histórico de associação das entidades à zona.

Preparar a arquitetura para coexistência entre mecanismos clássicos e mecanismos modernos de segmentação e controle de acesso do Dynatrace, respeitando suas diferenças semânticas.

### 5.5. Tags

Diferenciar:

- Tags manuais.
- Tags automáticas.
- Configurações de regras de tagging.
- Tags efetivamente associadas às entidades.

Coletar e versionar:

- Chave.
- Valor.
- Contexto.
- Origem.
- Entidade associada.
- Regra responsável, quando disponível.

Permitir identificar:

- Inclusão de tags.
- Remoção de tags.
- Alterações de valores.
- Alterações de regras.
- Entidades que deixaram de possuir tags obrigatórias.
- Evolução da conformidade com políticas corporativas de tagging.

Não duplicar desnecessariamente o histórico de uma associação de tag dentro do histórico do host ou serviço.

Utilizar relacionamentos temporais quando apropriado.

### 5.6. Ownership

Coletar e versionar, conforme disponibilidade:

- Identificador da equipe.
- Nome da equipe.
- Identificadores corporativos.
- Informações de responsabilidade.
- Relacionamentos entre equipes e entidades.
- Atributos de ownership.
- Configurações de associação.

Permitir identificar:

- Entidades sem ownership.
- Alterações de responsabilidade.
- Remoção de equipes.
- Mudanças de associação.
- Evolução da cobertura de ownership.
- Entidades órfãs.

Manter separadas as identidades das equipes e as associações temporais de responsabilidade.

Não utilizar o nome da equipe como identificador primário.

### 5.7. Configurações de SLOs

Coletar e versionar:

- Identificador do SLO.
- Nome.
- Descrição.
- Objetivo.
- Thresholds.
- Janela de avaliação.
- Definição do indicador.
- Query ou expressão de cálculo.
- Filtros.
- Escopo.
- Status de habilitação.
- Configurações de avaliação.
- Ownership.

Detectar:

- Inclusão e remoção de SLOs.
- Alterações de objetivos.
- Mudanças de thresholds.
- Alterações na janela de avaliação.
- Alterações nas expressões de cálculo.
- Desativação de SLOs.

Separar as configurações de SLOs dos valores calculados.

Utilizar SCD Type 2 para configurações e modelagem de séries temporais para resultados, error budgets e indicadores de desempenho.

### 5.8. Configurações de ActiveGates

Coletar e versionar as informações disponibilizadas pelas APIs oficiais:

- Identificador.
- Nome.
- Tipo.
- Versão.
- Grupo.
- Network Zone.
- Capacidades.
- Módulos.
- Configurações disponíveis.
- Informações de ambiente.
- Relacionamentos estruturais.

Identificar:

- Inclusão e remoção.
- Atualizações e downgrades.
- Mudanças de grupo.
- Alterações de Network Zone.
- Alterações de capacidades.
- Mudanças de configuração.

Separar informações operacionais voláteis, como conectividade momentânea, timestamps de comunicação e indicadores de saúde, do histórico estrutural de configuração.

Não presumir que a API disponibiliza integralmente arquivos de configuração locais dos ActiveGates.

### 5.9. Políticas de alertas

Coletar e versionar, conforme suporte:

- Identificador.
- Nome.
- Descrição.
- Filtros.
- Severidades.
- Condições.
- Escopos.
- Critérios de avaliação.
- Configurações de notificação.
- Destinos e integrações.
- Estado habilitado ou desabilitado.

Detectar:

- Criação de políticas.
- Desativação de alertas.
- Remoção de condições.
- Mudanças de severidade.
- Alterações de escopo.
- Alterações de destinos.
- Alterações de critérios de notificação.

Tratar separadamente Alerting Profiles, Problem Notifications, configurações de detecção de anomalias e mecanismos modernos de Workflows, conforme os contratos disponíveis.

Nunca armazenar credenciais, tokens, webhooks sensíveis ou segredos retornados pelas APIs.

## 6. Validação das APIs do Dynatrace

Antes de implementar os conectores, realizar uma análise técnica da documentação oficial atualizada do Dynatrace.

Considerar:

- Environment API v2.
- Settings API.
- Settings Schemas.
- Grail.
- DQL.
- Smartscape.
- Account Management API, quando aplicável.
- APIs modernas de SLOs.
- APIs de automação e Workflows.
- APIs específicas de ActiveGates.

Para cada domínio, documentar:

- API utilizada.
- Endpoint.
- Método HTTP.
- Tipo de autenticação.
- Permissões e scopes necessários.
- Identificador estável da entidade.
- Estratégia de paginação.
- Filtros disponíveis.
- Rate limits conhecidos.
- Disponibilidade de timestamps de alteração.
- Disponibilidade de exclusões explícitas.
- Semântica de ausência de entidades.
- Possíveis limitações.
- Status de depreciação.
- Alternativas para ambientes modernos.

Não inventar endpoints, atributos, scopes ou funcionalidades.

Caso determinado atributo não esteja disponível por uma API oficial, documentar a limitação e não fabricar informações.

Priorizar APIs modernas e suportadas, mantendo compatibilidade com ambientes clássicos quando necessário.

Criar o documento `docs/dynatrace-api-capability-matrix.md`.

## 7. Arquitetura lógica de processamento

Implementar o seguinte pipeline:

```text
Scheduler
    |
    v
Collection Execution
    |
    v
Provider Connector
    |
    v
API Pagination
    |
    v
Raw Data Staging
    |
    v
Schema Validation
    |
    v
Data Normalization
    |
    v
Identity Resolution
    |
    v
SHA-256 Content Hash
    |
    v
Change Detection Engine
    |
    +--> NO_CHANGE
    |
    +--> CREATED
    |
    +--> UPDATED
    |
    +--> MISSING
    |
    +--> DELETED
    |
    +--> REACTIVATED
    |
    v
SCD Type 2 Persistence
    |
    v
JSON Patch Change Event
    |
    v
Assessment Engine
    |
    v
Historical Analytics API
```

Separar a responsabilidade de coleta, normalização, persistência temporal e classificação das alterações.

O motor SCD Type 2 deverá ser compartilhado pelos nove domínios, enquanto as regras de normalização, identidade e detecção semântica deverão ser específicas de cada domínio.

## 8. Implementação do SCD Type 2

Implementar um motor genérico de persistência temporal utilizando SCD Type 2.

Cada entidade deverá possuir uma identidade permanente, independente de suas versões.

O identificador lógico deverá considerar:

```text
tenant_id
+ provider_id
+ environment_id
+ domain_type
+ external_id
```

Quando o provedor não disponibilizar um identificador estável, implementar uma estratégia documentada de chave composta.

Cada versão deverá possuir:

- Identificador interno.
- Identificador da entidade.
- Número sequencial da versão.
- Payload normalizado em JSONB.
- Hash SHA-256.
- Início de vigência.
- Fim de vigência.
- Timestamp da coleta.
- Timestamp de alteração na origem, quando disponível.
- Identificador da execução.
- Versão do normalizador.
- Versão do schema.
- Indicador de exclusão lógica.
- Referência para a versão anterior.

Utilizar intervalos temporais semiabertos:

```text
[valid_from, valid_to)
```

O registro vigente deverá possuir:

```sql
valid_to IS NULL
```

O campo `valid_from` deverá representar o início da vigência atribuída pela plataforma, com base no momento da observação.

Não representar esse timestamp como o momento real da alteração na origem quando essa informação não estiver disponível.

### 8.1. Primeira coleta

Quando a entidade ainda não existir:

1. Criar sua identidade permanente.
2. Normalizar o conteúdo.
3. Calcular o hash.
4. Inserir a primeira versão.
5. Registrar o evento `CREATED`.

### 8.2. Coleta sem alteração

Quando a entidade existir e o hash for igual ao da versão vigente:

1. Não inserir nova versão.
2. Não gerar evento de alteração.
3. Atualizar informações operacionais de última observação, preferencialmente em uma estrutura independente do histórico.
4. Registrar a ocorrência nas métricas da execução.

### 8.3. Coleta com alteração

Quando o hash for diferente:

1. Bloquear ou controlar concorrentemente a identidade da entidade.
2. Validar a ordem temporal da observação.
3. Recuperar a versão vigente.
4. Calcular as diferenças semânticas.
5. Encerrar a vigência da versão anterior.
6. Inserir a nova versão.
7. Registrar o evento `UPDATED`.
8. Persistir o JSON Patch.
9. Disponibilizar o evento para avaliação.

O encerramento da versão anterior, a criação da nova versão e a persistência do evento deverão ocorrer na mesma transação.

### 8.4. Entidades ausentes e exclusão lógica

Não excluir automaticamente entidades que não foram retornadas por uma execução.

Implementar uma política de reconciliação baseada em:

- Completude da coleta.
- Cobertura do escopo consultado.
- Sucesso de todas as páginas.
- Ausência de falhas de autenticação.
- Ausência de respostas parciais.
- Semântica do endpoint.
- Quantidade configurável de coletas consecutivas.
- Período de tolerância.
- Confirmação explícita de exclusão, quando disponível.

Diferenciar os estados:

```text
ACTIVE
MISSING
OUT_OF_SCOPE
DELETED
UNKNOWN
```

O estado `MISSING` não deverá ser tratado automaticamente como `DELETED`.

Após confirmação de exclusão, encerrar a versão vigente e criar uma nova versão representando a exclusão lógica.

Registrar o evento `DELETED`.

Nunca realizar exclusão física do histórico como consequência de uma alteração na origem.

### 8.5. Reativação

Caso uma entidade anteriormente excluída volte a ser identificada:

1. Preservar a identidade original, desde que seja comprovadamente a mesma entidade.
2. Encerrar a versão de exclusão.
3. Criar uma nova versão ativa.
4. Registrar o evento `REACTIVATED`.

Não recriar desnecessariamente a identidade.

### 8.6. Processamento fora de ordem

Impedir que uma coleta antiga sobrescreva uma versão mais recente.

Implementar controle de ordenação temporal e tratamento explícito de:

- Eventos duplicados.
- Mensagens atrasadas.
- Reprocessamentos.
- Execuções concorrentes.
- Observações com timestamps equivalentes.
- Backfills históricos.

Backfills não deverão ser tratados como sincronizações correntes. Deverão possuir um fluxo próprio de reconstrução temporal.

## 9. Normalização e Content Hashing

Implementar normalização determinística dos payloads antes do cálculo SHA-256.

O mesmo conteúdo semântico deverá produzir o mesmo hash, independentemente de diferenças irrelevantes de representação.

Implementar:

- Ordenação determinística das propriedades JSON.
- Tratamento consistente de valores nulos.
- Padronização de números.
- Padronização de timestamps, quando semanticamente equivalentes.
- Remoção de atributos voláteis.
- Tratamento de propriedades opcionais.
- Ordenação de arrays exclusivamente quando sua ordem não possuir significado funcional.
- Remoção ou mascaramento de informações sensíveis.
- Normalização específica por domínio.

Não utilizar o payload bruto diretamente para determinar alterações.

Exemplos de atributos potencialmente voláteis:

```text
lastSeenTimestamp
lastCommunicationTimestamp
collectionTimestamp
requestId
paginationToken
```

Esses atributos são ilustrativos e deverão ser confirmados individualmente nos contratos oficiais.

Implementar uma política configurável de atributos incluídos e excluídos do cálculo de hash.

Versionar os normalizadores, permitindo identificar mudanças decorrentes da evolução do próprio mecanismo de normalização.

Uma alteração na versão do normalizador não deverá produzir falsos eventos de regressão.

Não criar uma restrição global de unicidade sobre o hash por entidade, pois uma entidade pode retornar legitimamente a um estado anterior.

## 10. Registro das diferenças — JSON Patch

Utilizar JSON Patch, conforme RFC 6902, para representar diferenças entre versões.

Exemplo:

```json
{
  "entityId": "SERVICE-EXAMPLE",
  "domainType": "SERVICE",
  "operation": "UPDATED",
  "previousVersion": 4,
  "currentVersion": 5,
  "detectedAt": "2026-12-03T08:00:00Z",
  "changes": [
    {
      "op": "replace",
      "path": "/monitoring/enabled",
      "value": false
    }
  ]
}
```

Além do JSON Patch, implementar uma representação analítica que permita consultar:

- Caminho do atributo.
- Valor anterior.
- Valor atual.
- Tipo de operação.
- Categoria da alteração.
- Criticidade, quando avaliada.

Preservar o payload completo de cada versão relevante.

Não utilizar uma arquitetura baseada exclusivamente em deltas, pois a recuperação histórica não deverá depender da reconstrução integral de uma cadeia de patches.

## 11. Modelagem do PostgreSQL

Criar migrations Flyway para as seguintes estruturas:

| Tabela | Responsabilidade |
|---|---|
| `tenant` | Isolamento lógico |
| `provider` | Provedores de observabilidade |
| `provider_environment` | Ambientes integrados |
| `collection_definition` | Configuração das coletas |
| `collection_execution` | Histórico das execuções |
| `collection_checkpoint` | Checkpoints |
| `collection_staging` | Dados intermediários |
| `entity` | Identidade permanente |
| `entity_version` | Histórico SCD Type 2 |
| `entity_observation` | Última observação e estado operacional |
| `entity_change` | Eventos de alteração |
| `entity_change_attribute` | Diferenças consultáveis |
| `entity_relationship` | Identidade dos relacionamentos |
| `entity_relationship_version` | Histórico dos relacionamentos |
| `normalization_policy` | Políticas de normalização |
| `assessment_rule` | Regras de avaliação |
| `assessment_rule_version` | Histórico das regras |
| `assessment_result` | Avaliações |
| `indicator_definition` | Definição dos indicadores |
| `indicator_snapshot` | Histórico dos indicadores |
| `outbox_event` | Publicação confiável de eventos |

Utilizar:

- JSONB.
- TIMESTAMPTZ.
- Chaves estrangeiras.
- Restrições de integridade.
- Índices compostos.
- Índices parciais.
- Índices GIN quando justificados.
- Índices GiST para consultas temporais.
- Extensão `btree_gist`, quando necessária.
- Particionamento quando tecnicamente justificado.

Garantir que exista somente uma versão vigente por entidade:

```sql
CREATE UNIQUE INDEX uq_entity_current_version
ON entity_version (entity_id)
WHERE valid_to IS NULL;
```

Garantir que não existam intervalos temporais sobrepostos:

```sql
CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE entity_version
ADD CONSTRAINT entity_version_no_overlap
EXCLUDE USING GIST (
    entity_id WITH =,
    tstzrange(valid_from, valid_to, '[)') WITH &&
);
```

Caso o particionamento escolhido seja incompatível com alguma restrição global necessária, não remover silenciosamente a garantia de integridade. Documentar e implementar uma alternativa consistente.

Utilizar controle transacional e locking adequado para garantir que duas execuções concorrentes não criem versões vigentes simultaneamente.

## 12. Relacionamentos temporais

Implementar versionamento temporal dos relacionamentos, independentemente das versões das entidades.

Exemplos:

```text
HOST -> HOST_GROUP
HOST -> MANAGEMENT_ZONE
HOST -> TAG
SERVICE -> HOST
SERVICE -> SERVICE
SERVICE -> OWNERSHIP
SERVICE -> MANAGEMENT_ZONE
SERVICE -> TAG
SLO -> SERVICE
ACTIVE_GATE -> NETWORK_ZONE
```

Cada relacionamento deverá possuir:

- Identidade da entidade de origem.
- Identidade da entidade de destino.
- Tipo de relacionamento.
- Início de vigência.
- Fim de vigência.
- Origem da informação.
- Timestamp de observação.
- Metadados relevantes.

Uma alteração de relacionamento não deverá obrigatoriamente provocar a criação de uma nova versão de todos os componentes envolvidos.

Permitir reconstruir a topologia conhecida em uma determinada data.

## 13. Estratégia de sincronização

Implementar sincronização independente por:

- Tenant.
- Provedor.
- Ambiente.
- Domínio.
- Escopo de coleta.

Suportar:

```text
FULL_SYNC
INCREMENTAL_SYNC
RECONCILIATION
REPROCESSING
BACKFILL
```

A sincronização incremental deverá ser utilizada somente quando a API de origem possuir mecanismos confiáveis de filtro temporal, cursor ou identificação de alterações.

Caso contrário, realizar polling integral com persistência incremental por hash.

Implementar:

- Paginação.
- Checkpoints.
- Retry com exponential backoff e jitter.
- Rate limiting.
- Circuit breaker.
- Timeouts.
- Controle de concorrência.
- Tratamento de HTTP 429.
- Respeito ao Retry-After.
- Renovação de credenciais.
- Reprocessamento.
- Cancelamento.
- Histórico de execução.
- Recuperação após falhas.
- Prevenção de execuções simultâneas incompatíveis.

Não permitir que uma sincronização parcial provoque falsas exclusões.

A frequência de sincronização deverá ser configurável por domínio e ambiente.

## 14. Processamento assíncrono

As solicitações de sincronização não deverão bloquear as requisições HTTP dos usuários.

Implementar:

1. Recebimento da solicitação.
2. Validação.
3. Registro da execução.
4. Enfileiramento persistente.
5. Processamento assíncrono.
6. Atualização do progresso.
7. Registro dos resultados.
8. Disponibilização de consulta de status.

Utilizar HTTP 202 Accepted para solicitações de sincronização aceitas.

Implementar estados:

```text
PENDING
QUEUED
RUNNING
COMPLETED
PARTIALLY_COMPLETED
FAILED
CANCELLED
```

Inicialmente, utilizar uma arquitetura persistente baseada em PostgreSQL, Quartz e workers controlados.

Preparar uma abstração de mensageria para integração futura com Amazon SQS e DLQ, sem tornar a infraestrutura AWS obrigatória para execução local.

Utilizar Transactional Outbox quando necessário para garantir consistência entre persistência e publicação de eventos.

## 15. Motor de avaliação de evolução e regressão

Implementar um Assessment Engine independente do Change Detection Engine.

Uma alteração estrutural não representa necessariamente uma evolução ou regressão.

O motor deverá suportar regras configuráveis e versionadas.

Classificações:

```text
IMPROVEMENT
REGRESSION
NEUTRAL
UNKNOWN
```

Criticidades:

```text
INFORMATIONAL
LOW
MEDIUM
HIGH
CRITICAL
```

Exemplos iniciais:

| Alteração | Classificação sugerida |
|---|---|
| Serviço passou a possuir ownership | IMPROVEMENT |
| Serviço perdeu ownership obrigatório | REGRESSION |
| Monitoramento obrigatório desabilitado | REGRESSION |
| Tag obrigatória adicionada | IMPROVEMENT |
| Tag obrigatória removida | REGRESSION |
| OneAgent sofreu downgrade | REGRESSION |
| Nome de uma entidade alterado | NEUTRAL |
| SLO obrigatório desabilitado | REGRESSION |
| Política obrigatória de alertas removida | REGRESSION |
| Entidade fora do escopo da coleta | UNKNOWN |

Essas classificações deverão ser tratadas como regras iniciais configuráveis, não como verdades universais.

Permitir configurar regras considerando:

- Domínio.
- Tipo de entidade.
- Atributo alterado.
- Valor anterior.
- Valor atual.
- Ambiente.
- Criticidade da aplicação.
- Ownership.
- Tags.
- Regras corporativas.
- Exceções.

Não executar código arbitrário fornecido pelos usuários para avaliar regras.

Cada avaliação deverá registrar a versão da regra utilizada.

Permitir reavaliar alterações históricas com novas versões das regras, preservando os resultados anteriores para auditoria.

## 16. Indicadores analíticos

Implementar indicadores temporais que permitam analisar:

- Total de hosts conhecidos.
- Total de serviços conhecidos.
- Hosts adicionados e removidos.
- Serviços adicionados e removidos.
- Distribuição de versões de OneAgent.
- Hosts por modo de monitoramento.
- Cobertura de ownership.
- Cobertura de tags obrigatórias.
- Entidades sem responsável.
- Quantidade de SLOs configurados.
- Quantidade de SLOs habilitados.
- Quantidade de políticas de alertas.
- Quantidade de políticas desabilitadas.
- Distribuição de versões de ActiveGates.
- Evoluções identificadas.
- Regressões identificadas.
- Alterações neutras.
- Alterações não classificadas.
- Qualidade e completude das coletas.

Cada indicador deverá possuir:

- Identificador.
- Nome.
- Definição.
- Fórmula.
- Unidade de medida.
- Numerador e denominador, quando aplicável.
- Direção desejada.
- Baseline.
- Threshold.
- Escopo.
- Timestamp de referência.
- Indicador de qualidade dos dados.

Permitir agrupamento por ambiente, aplicação, tecnologia, ownership, tags e domínio.

Não considerar entidades desconhecidas ou ausentes como valores iguais a zero.

Indicadores de cobertura deverão possuir denominadores verificáveis. Caso a origem contenha somente entidades já monitoradas, não utilizar esse universo para afirmar cobertura integral da infraestrutura corporativa.

## 17. APIs REST obrigatórias

Implementar APIs versionadas, paginadas e documentadas.

### Inventário

```http
GET /api/v1/entities
GET /api/v1/entities/{entityId}
GET /api/v1/entities/{entityId}/relationships
GET /api/v1/domains
GET /api/v1/domains/{domain}/entities
```

### Histórico temporal

```http
GET /api/v1/entities/{entityId}/versions
GET /api/v1/entities/{entityId}/versions/{version}
GET /api/v1/entities/{entityId}/state?at={timestamp}
GET /api/v1/entities/{entityId}/timeline
GET /api/v1/entities/{entityId}/changes
```

### Comparações

```http
GET /api/v1/entities/{entityId}/compare?fromVersion=1&toVersion=5

GET /api/v1/entities/{entityId}/compare?fromDate={timestamp}&toDate={timestamp}

GET /api/v1/domains/{domain}/compare?from={timestamp}&to={timestamp}
```

### Evolução e regressão

```http
GET /api/v1/changes
GET /api/v1/changes/{changeId}
GET /api/v1/assessments
GET /api/v1/regressions
GET /api/v1/improvements
GET /api/v1/indicators
GET /api/v1/indicators/{indicatorId}/history
GET /api/v1/scorecards
```

### Regras de avaliação

```http
GET /api/v1/assessment-rules
POST /api/v1/assessment-rules
PUT /api/v1/assessment-rules/{ruleId}
GET /api/v1/assessment-rules/{ruleId}/versions
POST /api/v1/assessments/reprocess
```

### Sincronização

```http
GET /api/v1/collections
POST /api/v1/collections
PUT /api/v1/collections/{collectionId}
POST /api/v1/collections/{collectionId}/sync
GET /api/v1/collections/executions
GET /api/v1/collections/executions/{executionId}
POST /api/v1/collections/executions/{executionId}/retry
POST /api/v1/collections/executions/{executionId}/cancel
```

Implementar filtros por:

- Tenant autorizado.
- Ambiente.
- Provedor.
- Domínio.
- Período.
- Tipo de alteração.
- Criticidade.
- Ownership.
- Tags.
- Identificador externo.

Utilizar paginação com ordenação determinística.

Para consultas de grandes volumes, priorizar paginação por cursor ou keyset pagination.

Utilizar RFC 9457 para respostas de erro HTTP.

## 18. Organização dos packages

Organizar o código utilizando Feature Packages.

```text
com.company.observability
├── shared
│   ├── configuration
│   ├── security
│   ├── exception
│   ├── pagination
│   ├── temporal
│   └── observability
├── provider
│   ├── application
│   ├── domain
│   ├── infrastructure
│   └── dynatrace
│       ├── client
│       ├── authentication
│       ├── host
│       ├── service
│       ├── monitoring
│       ├── managementzone
│       ├── tag
│       ├── ownership
│       ├── slo
│       ├── activegate
│       └── alerting
├── collection
├── normalization
├── changedetection
├── temporalversioning
├── inventory
├── relationship
├── assessment
├── analytics
├── indicator
└── outbox
```

Dentro das features, utilizar subdivisões de domínio, aplicação, infraestrutura e API somente quando necessário.

Evitar packages genéricos que concentrem todas as classes do sistema.

## 19. Performance e volumetria

Considerar como cenário inicial de referência:

- 40.000 entidades lógicas.
- Sincronização a cada 12 minutos.
- 120 ciclos diários.
- Retenção de 365 dias.
- Taxa estimada de alteração de 2% por ciclo.
- Payload médio de 5 KB.

Esse cenário representa aproximadamente:

- 4,8 milhões de observações diárias.
- 96 mil novas versões por dia, considerando a taxa estimada.
- 35 milhões de versões em um ano.
- 175 GB de payload histórico não compactado, aproximadamente.

Esses números são referências de dimensionamento, não garantias de consumo real. Não incluem índices, WAL, metadados, backups, TOAST, compressão ou históricos de relacionamentos.

Implementar estratégias para evitar:

- N+1 queries.
- Consultas individuais para cada entidade coletada.
- Inserções desnecessárias.
- Carregamento integral de grandes payloads em memória.
- Transações excessivamente longas.
- Contenção de locks.
- Full table scans desnecessários.
- Crescimento descontrolado de índices.
- Explosão de cardinalidade.

Priorizar:

- Processamento em lotes.
- JDBC batch.
- Staging tables.
- PostgreSQL COPY, quando justificado.
- Comparação de hashes em lote.
- Operações set-based.
- Consultas projetadas.
- Índices seletivos.
- Streaming de conteúdo.
- Concorrência limitada.
- Backpressure.
- Pools de conexão dimensionados.
- Análise com EXPLAIN ANALYZE em ambientes de teste.

Avaliar a necessidade de particionamento temporal e separação entre versões vigentes e históricas.

Criar testes de performance utilizando dados sintéticos representativos.

Não afirmar que a arquitetura suporta a volumetria proposta sem apresentar resultados de testes.

## 20. Armazenamento raw e reprocessamento

Criar uma abstração de armazenamento dos dados originais coletados.

Suportar uma implementação local para desenvolvimento e preparar integração com Amazon S3.

Organizar os objetos utilizando:

```text
provider/environment/domain/year/month/day/execution-id/
```

Persistir metadados como:

- Identificador da execução.
- Timestamp da coleta.
- Endpoint ou operação.
- Número da página.
- Schema.
- Checksum.
- Status de processamento.

Os dados raw deverão permitir reprocessamento controlado.

Implementar políticas configuráveis de retenção.

O armazenamento raw não deverá conter tokens, credenciais, segredos ou informações sensíveis desnecessárias.

Não utilizar o PostgreSQL como armazenamento permanente indiscriminado de todos os payloads brutos de todas as coletas.

## 21. Segurança

Implementar:

- OAuth2 Resource Server.
- RBAC.
- Isolamento por tenant.
- Validação de JWT.
- Controle de acesso por ambiente.
- TLS.
- Auditoria de operações administrativas.
- Princípio do menor privilégio.
- Proteção contra SQL Injection.
- Proteção contra SSRF.
- Mascaramento de dados sensíveis.
- Proteção contra payloads excessivamente grandes.
- Limites de requisições.
- Gestão segura de credenciais.

Utilizar referências externas para segredos, permitindo integração com Kubernetes Secrets e AWS Secrets Manager.

Nunca armazenar tokens do Dynatrace em código-fonte, logs, payloads históricos ou respostas de API.

Validar os destinos configurados para conectores, evitando chamadas arbitrárias a serviços internos.

Utilizar queries parametrizadas, inclusive em Native SQL.

Avaliar Row-Level Security no PostgreSQL como mecanismo complementar de isolamento, considerando os impactos sobre pools de conexão e propagação de contexto.

## 22. Observabilidade da própria plataforma

Instrumentar a aplicação com OpenTelemetry, Micrometer e Actuator.

Disponibilizar métricas relacionadas a:

- Duração das sincronizações.
- Duração das requisições ao provedor.
- Quantidade de chamadas realizadas.
- Quantidade de páginas processadas.
- Entidades coletadas.
- Entidades criadas.
- Entidades alteradas.
- Entidades sem alterações.
- Entidades ausentes.
- Entidades excluídas.
- Entidades reativadas.
- Versões persistidas.
- Regressões identificadas.
- Evoluções identificadas.
- Erros de normalização.
- Erros de persistência.
- Rate limiting.
- Retries.
- Backlog.
- Collection freshness.
- Replication lag, quando mensurável.
- Utilização do pool de conexões.

Implementar logs estruturados com correlation ID e collection execution ID.

Não utilizar identificadores individuais de entidades como labels de métricas, evitando alta cardinalidade.

Instrumentar traces distribuídos ao longo de todo o pipeline.

Criar endpoints de liveness, readiness e health checks adequados ao Kubernetes.

Uma indisponibilidade temporária do Dynatrace não deverá provocar reinicializações desnecessárias dos containers.

## 23. Testes obrigatórios

Implementar testes unitários, testes de integração, testes de contrato e testes de concorrência.

Utilizar PostgreSQL real via Testcontainers.

Não utilizar H2 como substituto para validação de recursos específicos do PostgreSQL.

Validar obrigatoriamente:

- Primeira coleta.
- Coleta sem alterações.
- Alteração de um atributo.
- Alteração de múltiplos atributos.
- Reordenação irrelevante de propriedades JSON.
- Alterações semanticamente irrelevantes.
- Retorno a um estado anteriormente conhecido.
- Fechamento da versão anterior.
- Criação da nova versão.
- Consulta histórica por data.
- Limites de intervalos temporais.
- Exclusão lógica.
- Reativação.
- Ausência temporária.
- Falha durante paginação.
- Coleta parcialmente concluída.
- Reprocessamento.
- Idempotência.
- Execuções concorrentes.
- Eventos fora de ordem.
- Rollback transacional.
- Evolução de schemas.
- Alteração da versão do normalizador.
- Isolamento entre tenants.
- Avaliação de evolução e regressão.
- Alterações de relacionamentos.
- Falhas de autenticação.
- HTTP 429.
- Indisponibilidade do provedor.
- Proteção de credenciais.

Garantir que, após qualquer falha transacional, não existam intervalos sobrepostos, versões vigentes duplicadas ou eventos inconsistentes.

Utilizar mocks HTTP e fixtures representativas dos contratos oficiais do Dynatrace.

## 24. Documentação obrigatória

Criar ou atualizar:

```text
README.md
docs/architecture.md
docs/data-model.md
docs/scd-type-2.md
docs/collection-strategy.md
docs/dynatrace-api-capability-matrix.md
docs/normalization-strategy.md
docs/change-detection.md
docs/assessment-engine.md
docs/security.md
docs/performance.md
docs/operational-runbook.md
docs/api-reference.md
docs/adr/
```

Documentar diagramas arquiteturais utilizando Mermaid.

Criar ADRs para as decisões arquiteturais relevantes, incluindo:

- Escolha de SCD Type 2.
- Uso de PostgreSQL e JSONB.
- Content Hashing.
- JSON Patch.
- Relacionamentos temporais.
- Estratégia de reconciliação.
- Estratégia de processamento assíncrono.
- Segurança multi-tenant.
- Armazenamento raw.
- Estratégia de particionamento.

## 25. Critérios de aceite

A implementação somente será considerada concluída quando:

1. Os nove domínios obrigatórios estiverem implementados conforme as capacidades reais das APIs oficiais.
2. Coletas sem alterações não criarem novas versões.
3. Alterações relevantes produzirem novas versões.
4. Estados anteriores permanecerem disponíveis.
5. Consultas históricas retornarem a versão correta.
6. Alterações forem representadas por JSON Patch.
7. Relacionamentos possuírem histórico independente.
8. Coletas parciais não provocarem falsas exclusões.
9. Reprocessamentos não produzirem versões duplicadas.
10. Execuções concorrentes preservarem a consistência temporal.
11. As operações assíncronas possuírem acompanhamento de status.
12. A plataforma possuir controle de acesso e isolamento.
13. Os indicadores permitirem comparações temporais.
14. O Assessment Engine distinguir alterações, evoluções e regressões.
15. A aplicação estiver instrumentada.
16. As migrations estiverem validadas.
17. Os testes obrigatórios estiverem executados.
18. A documentação estiver atualizada.
19. As limitações das APIs estiverem explicitamente documentadas.
20. Os resultados de performance estiverem registrados.

## 26. Estratégia de implementação

Antes de modificar o código:

1. Analise integralmente o repositório existente.
2. Identifique as tecnologias e versões utilizadas.
3. Preserve os padrões arquiteturais compatíveis.
4. Identifique implementações reutilizáveis.
5. Valide as APIs oficiais do Dynatrace.
6. Produza uma matriz de capacidades.
7. Defina o modelo de dados.
8. Registre as decisões arquiteturais.
9. Estruture um plano de implementação incremental.

Execute a implementação em fases:

**Fase 1 — Fundação**

- Estrutura arquitetural.
- Configuração do PostgreSQL.
- Flyway.
- Cadastro de provedores e ambientes.
- Contratos dos conectores.
- Segurança.

**Fase 2 — Core temporal**

- Normalização.
- Content Hashing.
- SCD Type 2.
- JSON Patch.
- Relacionamentos temporais.
- Reconciliação.
- Idempotência.

**Fase 3 — Primeiro fluxo completo**

- Coletor de hosts.
- Sincronização assíncrona.
- Persistência temporal.
- APIs de inventário.
- APIs históricas.
- Testes de integração.

**Fase 4 — Expansão dos domínios**

- Serviços.
- Configurações de monitoramento.
- Management Zones.
- Tags.
- Ownership.
- SLOs.
- ActiveGates.
- Políticas de alertas.

**Fase 5 — Inteligência analítica**

- Assessment Engine.
- Indicadores.
- Evoluções.
- Regressões.
- Comparações temporais.
- Scorecards.

**Fase 6 — Engenharia de produção**

- Performance.
- Segurança.
- Observabilidade.
- Testes de carga.
- Kubernetes.
- Documentação operacional.

Não se limite a produzir exemplos, pseudocódigo, interfaces vazias ou recomendações.

Implemente código funcional, migrations, testes, configurações e documentação no repositório.

Não introduza implementações fictícias para ocultar limitações das APIs.

Ao concluir cada fase, execute os testes aplicáveis, corrija os problemas encontrados e registre os resultados.

Ao finalizar, apresente um relatório técnico contendo:

- Funcionalidades implementadas.
- Arquivos criados e modificados.
- Decisões arquiteturais.
- APIs efetivamente utilizadas.
- Limitações encontradas.
- Resultados dos testes.
- Resultados de performance.
- Riscos técnicos.
- Débitos técnicos.
- Instruções de execução local.
- Instruções de implantação em Kubernetes.

O resultado deverá ser uma plataforma corporativa de inteligência de observabilidade, extensível, segura, performática e capaz de preservar e analisar a evolução histórica dos ambientes monitorados.