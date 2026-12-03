# 0003 — Deploy inicial consolidado em schema exclusivo

Status: aceito. Data: 2026-12-03.

## Decisão

Usar o banco `pop_db` e o schema `pop_driftlens_svc`. Consolidar as dez migrations existentes em `V1__deploy_pop_driftlens_svc.sql`, mantendo uma única fonte SQL para o deploy inicial via Flyway. Colunas e constraints posteriores entram nas definições finais; os seeds são inseridos uma vez. Atualizações de dados e nomes antigos de jobs não são necessárias em uma instalação vazia.

SQL dos repositories, grants, histórico Flyway e prefixo Quartz referenciam explicitamente o schema. Banco e credenciais são provisionados externamente. A extensão `btree_gist` é criada no schema do serviço quando ainda não existe; uma extensão já instalada em outro schema não é movida. Compose, Kubernetes e configurações locais apontam para o novo banco.

## Consequências

A base consolidada atende instalações novas. Não é uma atualização automática de bancos que executaram as migrations antigas; estes exigem um plano específico de preservação e migração de dados. Não habilitar baseline automático nem corrigir checksums para simular essa conversão.

A constraint redundante `assessment_result_change_id_rule_version_id_run_id_key` deixa de existir; `uq_assessment_run UNIQUE NULLS NOT DISTINCT(change_id,rule_version_id,run_id)` preserva a garantia final sem duplicar índice.

## Validação

Instalação em PostgreSQL 18.6 vazio, comparação de colunas/constraints/índices/seeds com a cadeia anterior, instalação com `btree_gist` já presente em `public`, permissões de runtime, persistência Quartz e suíte completa. Procedimento e evidências em [database-deployment.md](../database-deployment.md).
