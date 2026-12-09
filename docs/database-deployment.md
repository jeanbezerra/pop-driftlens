# Deploy do banco

O banco é `pop_db` e o schema exclusivo do serviço é `pop_driftlens_svc`. O arquivo final é [V1__deploy_pop_driftlens_svc.sql](../services/pop-driftlens-svc/src/main/resources/db/migration/V1__deploy_pop_driftlens_svc.sql), fonte única usada pelo Flyway. Ele contém a estrutura final das dez migrations anteriores, com colunas, constraints, índices, dados de referência e Quartz incorporados diretamente ao DDL inicial.

A [V2__local_identity_and_rbac.sql](../services/pop-driftlens-svc/src/main/resources/db/migration/V2__local_identity_and_rbac.sql) acrescenta seis tabelas de autenticação e RBAC. A V1 permanece inalterada. O Flyway aplica ambas em instalações novas e somente a V2 quando a V1 já está registrada. O total atual é de 39 tabelas da aplicação/Quartz, mais `flyway_schema_history`. A V2 usa DDL transacional aditivo, com `lock_timeout=10s` e `statement_timeout=60s`, sem alterar dados das tabelas anteriores. Em caso de falha, a transação reverte; prefira corrigir a causa e reaplicar. Evite rollback destrutivo de tabelas de identidade já preenchidas.

## Instalação nova

1. Provisione `pop_db` em PostgreSQL 18. A migration não cria nem renomeia bancos. A role de migração precisa de `CONNECT`, `CREATE` no banco e permissão para instalar `btree_gist`, ou a extensão deve ser provisionada previamente pelo administrador.
2. Configure `DATABASE_URL=jdbc:postgresql://HOST:5432/pop_db?currentSchema=pop_driftlens_svc`, com os parâmetros TLS exigidos pelo ambiente. Configure as credenciais de runtime e `MIGRATION_USER`/`MIGRATION_PASSWORD` quando forem diferentes.
3. Execute o serviço com o schema novo e vazio. Flyway cria `pop_driftlens_svc`, registra e aplica V1 e V2 em transações. `baseline-on-migrate` permanece desabilitado. Os jobs são cadastrados pela aplicação com as classes atuais.
4. Após o Flyway, aplique [runtime-grants.sql](../deploy/database/runtime-grants.sql) como proprietário do schema, adaptando o nome da role existente. Ela não deve ser proprietária dos objetos nem ter `SUPERUSER`/`BYPASSRLS`. O arquivo concede permissões apenas no schema do serviço, incluindo fechamento temporal via `UPDATE(valid_to)` e limpeza das filas.
5. Confirme readiness e execução dos jobs. O Quartz usa `pop_driftlens_svc.QRTZ_` e não executa scripts próprios de criação de tabelas.

O `.env.example`, o perfil `application-dev.properties`, o Compose e o ConfigMap Kubernetes usam esses nomes. Os perfis `hml` e `prd` exigem a URL externa; o histórico Flyway e o schema continuam definidos na configuração comum `application.properties`. O `.env` local também foi ajustado. No Compose, `POSTGRES_DB=pop_db` só é aplicado ao inicializar um volume vazio; um volume existente exige provisionamento explícito do banco, preservando os dados anteriores.

## Bancos com histórico anterior

A V1 consolidada é uma base de instalação nova. Ela não converte automaticamente bancos anteriores nem transfere dados de `public` para `pop_driftlens_svc`. Não remova o histórico do Flyway nem use `repair` para contornar checksums de uma instalação antiga. Para preservar dados existentes, mantenha a versão anterior disponível e prepare uma migração de dados/objetos e um cutover específico com backup e validação. Nenhum banco anterior foi apagado ou renomeado nesta alteração.

## Validação isolada do SQL

Para validar o mesmo arquivo sem inicializar o serviço, use um banco descartável e uma única transação:

```powershell
psql -X -v ON_ERROR_STOP=1 -1 -d pop_db -f services/pop-driftlens-svc/src/main/resources/db/migration/V1__deploy_pop_driftlens_svc.sql
```

Informe host/usuário pelas opções do cliente e forneça a senha por mecanismo seguro, como `.pgpass`. Esse comando não registra o histórico do Flyway: use outro banco/schema vazio para testar a inicialização normal do serviço. O fluxo recomendado de implantação continua sendo o Flyway, evitando uma instalação manual seguida de reaplicação da V1.

## Evidências

O [resultado da validação](database-deployment-validation.json) registra instalação SQL transacional, inicialização pelo Flyway, comparação dos catálogos e permissões da role de runtime em PostgreSQL 18.6 isolado. As colunas, constraints e índices foram comparados com o resultado das dez migrations anteriores. A única diferença estrutural é a retirada de uma unicidade comum redundante em `assessment_result`: `uq_assessment_run`, com `NULLS NOT DISTINCT`, já cobre a mesma chave e também impede duplicação quando `run_id` é nulo. Os dados de referência são equivalentes.

## Migrations de Kubernetes e credenciais

`V5__kubernetes_health.sql` adiciona conexão e snapshot Kubernetes. `V6__encrypted_provider_credentials.sql` adiciona as credenciais cifradas, totalizando 43 tabelas no schema da aplicação (incluindo Flyway e Quartz). Aplique `runtime-grants.sql` após as migrations. Em hml/prd, configure a chave de criptografia antes de iniciar o serviço; veja [backup e configuração da chave](provider-credentials.md). O backup PostgreSQL sozinho não recupera tokens sem essa chave.
