# DriftLens

Serviço Java 25 / Spring Boot 4.1.3 para replicação temporal do inventário e das configurações de observabilidade. PostgreSQL 18, SQL nativo, SCD Type 2, JSON Patch, fila persistente e Quartz JDBC. Sem JPA, Hibernate, Lombok ou MapStruct.

O build exige **JDK 25**: [Maven Enforcer](https://maven.apache.org/enforcer/enforcer-rules/requireJavaVersion.html) aceita apenas versões `[25,26)` e a compilação usa `--release 25`. Configure `JAVA_HOME` para esse JDK. Fontes, recursos, relatórios, testes, logs e HTTP usam UTF-8; `.editorconfig` e as configurações do editor mantêm esse padrão. As imagens de build e runtime também usam Java 25.

## Executar

1. Entre em `services/pop-driftlens-svc`. Crie `.env` a partir de `.env.example` **somente se ainda não existir**. O playground fornecido já foi configurado no arquivo local, ignorado pelo Git.
2. Provisione o banco `pop_db`. Configure `DATABASE_URL` (padrão `jdbc:postgresql://localhost:5432/pop_db?currentSchema=pop_driftlens_svc`), `DATABASE_USER`, `DATABASE_PASSWORD`, `JWT_ISSUER` e `JWT_AUDIENCE`. O issuer deve publicar descoberta OIDC/JWKS acessível pelo serviço. Não existe autenticação desabilitada por padrão.
3. Configure `DYNATRACE_ALLOWED_HOSTS` com hosts SaaS exatos, separados por vírgula. O token é referenciado por `env:DYNATRACE_API_TOKEN`; também são aceitos arquivos montados, como `file:dynatrace-token` em `SECRET_DIRECTORY`.
4. Execute `./mvnw spring-boot:run` (Windows: `./mvnw.cmd spring-boot:run`). Flyway aplica o [arquivo único de deploy](services/pop-driftlens-svc/src/main/resources/db/migration/V1__deploy_pop_driftlens_svc.sql) no schema `pop_driftlens_svc`, incluindo Quartz. Em produção, separe `MIGRATION_USER`/`MIGRATION_PASSWORD` da role de runtime. Consulte o [procedimento de implantação do banco](docs/database-deployment.md).
5. Use um JWT com `tenant_id` UUID, `environments` lista de UUIDs autorizados, `roles` contendo `READER`, `OPERATOR` ou `ADMIN`, `iss` e `aud` válidos. Cadastre o ambiente com um UUID previamente incluído nessas claims.

Na raiz, `docker compose up --build` inicia PostgreSQL e serviço depois de definir `DATABASE_PASSWORD` e `JWT_ISSUER` no ambiente do shell. A configuração Docker é para desenvolvimento; TLS termina no Ingress em Kubernetes. Não copie o `.env` para imagens.

O Compose cria `pop_db` na primeira inicialização de um volume vazio. Para volumes existentes, provisione esse banco explicitamente; a alteração de `POSTGRES_DB` não modifica bancos já criados.

## Perfis

A configuração comum está em `application.properties`. Os [perfis Spring](https://docs.spring.io/spring-boot/reference/features/profiles.html) adicionam somente as diferenças de ambiente:

| Perfil | Configuração |
|---|---|
| `dev` | Padrão local; importa o `.env` opcional, permite conexão local com `pop_db` e usa `.raw` para arquivos |
| `hml` | Exige `DATABASE_URL` e `DATABASE_USER` externos; usa `/app/raw` por padrão |
| `prd` | Exige `DATABASE_URL` e `DATABASE_USER` externos; usa `/app/raw` por padrão |

Senha, issuer JWT, referências de segredos e parâmetros operacionais continuam externos. `hml` e `prd` não importam o `.env`. A importação local declara `[encoding=UTF-8]` para preservar acentos em valores. Use `RAW_DIRECTORY` para alterar o diretório raw. Escolha o perfil no ambiente do processo:

```powershell
$env:SPRING_PROFILES_ACTIVE='hml'
./mvnw.cmd spring-boot:run
```

Ou execute o JAR com `--spring.profiles.active=prd`. O Compose seleciona `dev`; o ConfigMap Kubernetes seleciona `prd` e deve ser ajustado para `hml` na homologação. Esses são perfis do Spring, não perfis Maven com `-P`.

## Primeiro fluxo

Envie `POST /api/v1/environments` como ADMIN:

```json
{"id":"11111111-1111-1111-1111-111111111111","tenantName":"Observabilidade","name":"playground","baseUrl":"https://wkf10640.live.dynatrace.com","secretRef":"env:DYNATRACE_API_TOKEN"}
```

Crie uma coleta e utilize o ID retornado para solicitar a sincronização:

```http
POST /api/v1/collections
Content-Type: application/json

{"environmentId":"11111111-1111-1111-1111-111111111111","domain":"HOST","config":{},"intervalSeconds":720,"enabled":true}
```

`POST /api/v1/collections/{id}/sync` retorna 202 e Location. Acompanhe `/api/v1/collections/executions/{id}`. Consulte `/api/v1/entities`, `/entities/{id}/versions`, `/state?at=...` e `/compare?fromVersion=1&toVersion=2`.

## Verificar

```powershell
cd services/pop-driftlens-svc
./mvnw.cmd clean verify
```

Por padrão, os testes de integração iniciam `postgres:18.6` via Testcontainers com banco `pop_db`, exigindo Docker. Para PostgreSQL **isolado e dedicado aos testes**, defina `JDBC_TEST_URL` como `jdbc:postgresql://localhost:5432/pop_db?currentSchema=pop_driftlens_svc`, `JDBC_TEST_USER` e `JDBC_TEST_PASSWORD`. Não use banco de produção. Testes não usam H2 e criam tenants independentes.

`RUN_PLAYGROUND_TESTS=true` habilita testes reais de leitura usando o `.env`. `PERFORMANCE_TEST=true` habilita 40 mil entidades de ~5 KB e registra medições em `docs/performance-results.json`. Esses ensaios são opt-in e não são descartados silenciosamente quando solicitados. O benchmark cria dados sintéticos; execute em banco dedicado.

## Documentação e estado

- [Arquitetura](docs/architecture.md), [modelo](docs/data-model.md), [SCD2](docs/scd-type-2.md).
- [Coleta](docs/collection-strategy.md), [capacidades Dynatrace](docs/dynatrace-api-capability-matrix.md).
- [API](docs/api-reference.md), [OpenAPI](services/pop-driftlens-svc/src/main/resources/openapi.json), [segurança](docs/security.md).
- [Operação e Kubernetes](docs/operational-runbook.md), [performance](docs/performance.md).
- [Relatório técnico e limitações](docs/implementation-report.md).

O playground permite inventário de hosts/serviços e listagem de objetos Settings. A leitura individual de schemas e ActiveGates retorna 403 com a credencial disponibilizada; esses coletores falham explicitamente. Adaptadores modernos Grail/Smartscape, Workflows e SLO Service, backfill de reconstrução temporal e integração S3/SQS/Secrets Manager não estão implementados. A execução local não depende de AWS.
