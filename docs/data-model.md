# Modelo de dados

A migration consolidada [V1__deploy_pop_driftlens_svc.sql](../services/pop-driftlens-svc/src/main/resources/db/migration/V1__deploy_pop_driftlens_svc.sql) cria 22 tabelas de negócio/auditoria e 11 tabelas Quartz no schema `pop_driftlens_svc`, dentro do banco `pop_db`. O Flyway mantém sua tabela de histórico nesse mesmo schema, totalizando 34 tabelas após a inicialização. O [procedimento de implantação](database-deployment.md) descreve os pré-requisitos e a diferença entre instalação nova e bancos com histórico anterior.

Identidades usam UUIDs e unicidade `(tenant_id, provider_id, environment_id, domain, external_id)`. JSONB armazena snapshots, patches, políticas, regras e configurações. TIMESTAMPTZ representa instantes.

```mermaid
erDiagram
  tenant ||--o{ provider_environment : isolates
  provider ||--o{ provider_environment : integrates
  provider_environment ||--o{ collection_definition : configures
  collection_definition ||--o{ collection_execution : runs
  collection_execution ||--o{ collection_staging : stages
  collection_execution ||--o{ collection_checkpoint : checkpoints
  provider_environment ||--o{ entity : contains
  entity ||--o{ entity_version : versions
  entity ||--|| entity_observation : observes
  entity ||--o{ entity_change : changes
  entity_change ||--o{ entity_change_attribute : details
  entity ||--o{ entity_relationship : relates
  entity_relationship ||--o{ entity_relationship_version : versions
  entity_change ||--o{ assessment_result : evaluates
  assessment_rule ||--o{ assessment_rule_version : versions
  assessment_rule_version ||--o{ assessment_result : applies
  indicator_definition ||--o{ indicator_snapshot : measures
```

`entity_version` e `entity_relationship_version` têm índice parcial de vigência e exclusão GiST de sobreposição. A ausência de unicidade global por hash permite retornar a estados anteriores. O histórico não é apagado pela reconciliação. `entity_observation` separa contadores operacionais do SCD2.

Relacionamentos referenciam origem permanente e identidade externa de destino, preservando referências a tipos ainda não coletados. `target_domain` pode ser HOST_GROUP, NETWORK_ZONE ou outro tipo de origem, além dos nove domínios de coleta. Configuração de Management Zone via Settings e identificador clássico de membership são referências diferentes; não são unificadas pelo nome.

Índices de inventário começam por tenant/ambiente/domínio. Páginas históricas usam entidade/valid_from; os joins temporais utilizam `[valid_from, valid_to)`. Não há GIN indiscriminado nem particionamento que remova a exclusão global de sobreposição. Novos índices devem ser sustentados por EXPLAIN e carga real.
