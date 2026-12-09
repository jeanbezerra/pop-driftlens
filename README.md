# DriftLens

Serviço Java 25 / Spring Boot 4.1.3 para replicação temporal do inventário e das configurações de observabilidade. PostgreSQL 18, SQL nativo, SCD Type 2, JSON Patch, fila persistente e Quartz JDBC. Sem JPA, Hibernate, Lombok ou MapStruct.

O build exige **JDK 25**: [Maven Enforcer](https://maven.apache.org/enforcer/enforcer-rules/requireJavaVersion.html) aceita apenas versões `[25,26)` e a compilação usa `--release 25`. Configure `JAVA_HOME` para esse JDK. Fontes, recursos, relatórios, testes, logs e HTTP usam UTF-8; `.editorconfig` e as configurações do editor mantêm esse padrão. As imagens de build e runtime também usam Java 25.

## Executar

1. Entre em `services/pop-driftlens-svc`. Crie `.env` a partir de `.env.example` **somente se ainda não existir**. O playground fornecido já foi configurado no arquivo local, ignorado pelo Git.
2. Provisione o banco `pop_db`. Configure `DATABASE_URL` (padrão `jdbc:postgresql://localhost:5432/pop_db?currentSchema=pop_driftlens_svc`), `DATABASE_USER` e `DATABASE_PASSWORD`. Em `dev`, usuário e senha padrão são `driftlens`. A autenticação própria é o padrão (`AUTH_MODE=local`): usuários e RBAC ficam no PostgreSQL e a aplicação emite seus JWTs, sem `JWT_ISSUER` externo. `JWT_AUDIENCE` tem padrão `driftlens`.
3. Configure `DYNATRACE_ALLOWED_HOSTS` com hosts SaaS exatos, separados por vírgula. Cadastre os tokens no portal em **Administração → Segurança → Credenciais de provedores** e selecione a credencial no ambiente. Os valores ficam criptografados no PostgreSQL; veja [chave e operação das credenciais](docs/provider-credentials.md). Referências antigas são migradas quando resolvíveis.
4. Execute `./mvnw spring-boot:run` (Windows: `./mvnw.cmd spring-boot:run`). Flyway aplica as migrations de estrutura, autenticação e catálogo de provedores no schema `pop_driftlens_svc`, incluindo Quartz. Em produção, separe `MIGRATION_USER`/`MIGRATION_PASSWORD` da role de runtime. Consulte o [procedimento de implantação do banco](docs/database-deployment.md).
5. Siga a [configuração do primeiro administrador](docs/local-authentication.md): o código inicial fica em `.security/setup-token`, e `POST /api/v1/auth/setup` cria o tenant e o administrador. Depois use `POST /api/v1/auth/login` e envie o token em `Authorization: Bearer ...`. O administrador gerencia usuários, papéis e ambientes pela API.

Para executar como JAR, na pasta `services/pop-driftlens-svc`:

```powershell
.\mvnw.cmd -DskipTests package
java -jar target/app.jar
```

Para usar exatamente `java -jar app.jar`, copie `target/app.jar` para uma pasta de execução e coloque o `.env` nessa pasta. Execute o comando a partir dela. O perfil `dev` é o padrão; Java 25 e PostgreSQL com credenciais válidas continuam necessários.

No Windows, execute `restart.cmd` na pasta `services/pop-driftlens-svc` para liberar a porta, executar `clean verify` com testes e relatório JaCoCo HTML, empacotar e iniciar `target/app.jar` no próprio terminal. O relatório fica em `target/site/jacoco/index.html`. O script funciona a partir de qualquer diretório e aceita argumentos Maven, por exemplo `restart.cmd -o` para usar o cache local. Se o build ou a geração do relatório falhar, o serviço não inicia.

A porta é definida por `SERVER_PORT` no terminal, depois por `SERVER_PORT` no `.env`, com padrão `8080`. Exemplo em CMD: `set SERVER_PORT=18080` e depois `restart.cmd`. A porta é liberada antes do build para evitar o bloqueio do JAR em uso no Windows. O build padrão executa os testes unitários e gera cobertura sem Docker, banco ou binários embarcados. A integração é opcional: `restart.cmd -Pintegration-tests`, com PostgreSQL dedicado configurado por `JDBC_TEST_*`. Use `Ctrl+C` para encerrar o serviço iniciado pelo script.

O contexto HTTP é `/pop-driftlens-svc`. Abra **http://localhost:8080/pop-driftlens-svc/** para carregar o Swagger UI. O contrato está em `/pop-driftlens-svc/api/v1/openapi`, a API em `/pop-driftlens-svc/api/v1` e o health check em `/pop-driftlens-svc/actuator/health`. A documentação é pública; as operações protegidas exigem o JWT no botão **Authorize**. Os caminhos `/api/v1/...` dos exemplos abaixo são relativos ao contexto do serviço.

Na raiz, `docker compose up --build` inicia PostgreSQL e serviço depois de definir `DATABASE_PASSWORD` no ambiente do shell. O Compose persiste arquivos raw e as chaves de autenticação em volumes separados. A configuração Docker é para desenvolvimento; TLS termina no Ingress em Kubernetes. Não copie o `.env` ou `.security` para imagens.

O Compose cria `pop_db` na primeira inicialização de um volume vazio. Para volumes existentes, provisione esse banco explicitamente; a alteração de `POSTGRES_DB` não modifica bancos já criados.

A operação usa logs locais e checks de saúde. Métricas, tracing e exportadores de telemetria foram removidos; Java e PostgreSQL são suficientes para executar o serviço.

## Portal web

O portal Angular com Fluent UI está em [`apps/driftlens-web`](apps/driftlens-web/README.md). Com o serviço Java em execução na porta 8080, execute `npm ci` e `npm start` nessa pasta e abra **http://127.0.0.1:4200**. O portal utiliza a API v1 por um proxy local e oferece autenticação, inventário temporal, comparações, coletas, execuções, avaliações, regras, normalização, indicadores, administração de acesso e [saúde Kubernetes por coletores agendados](docs/kubernetes-health.md). Os testes do frontend usam somente Node.js, sem banco ou Docker.

## Perfis

A configuração comum está em `application.properties`. Os [perfis Spring](https://docs.spring.io/spring-boot/reference/features/profiles.html) adicionam somente as diferenças de ambiente:

| Perfil | Configuração |
|---|---|
| `dev` | Padrão local; importa o `.env` opcional, permite conexão local com `pop_db` e usa `.raw` para arquivos |
| `hml` | Exige `DATABASE_URL` e `DATABASE_USER` externos; usa `/app/raw` por padrão |
| `prd` | Exige `DATABASE_URL` e `DATABASE_USER` externos; usa `/app/raw` por padrão |

Credenciais do banco, chave mestra de criptografia e parâmetros operacionais podem ser fornecidos externamente. `hml` e `prd` não importam o `.env`. A importação local declara `[encoding=UTF-8]` para preservar acentos em valores. `AUTH_DIRECTORY` guarda a chave de assinatura, o código inicial e, em dev, a chave mestra das credenciais; deve ser persistente e compartilhado entre réplicas. Para autenticação externa, selecione `AUTH_MODE=external` e configure `JWT_ISSUER` com descoberta OIDC/JWKS. Use `RAW_DIRECTORY` para alterar o diretório raw. Escolha o perfil no ambiente do processo:

```powershell
$env:SPRING_PROFILES_ACTIVE='hml'
./mvnw.cmd spring-boot:run
```

Em `hml`/`prd`, configure também `CREDENTIAL_ENCRYPTION_KEY` ou `CREDENTIAL_ENCRYPTION_KEY_FILE`; preserve a chave e seu backup separado do banco.

Ou execute o JAR com `--spring.profiles.active=prd`. O Compose seleciona `dev`; o ConfigMap Kubernetes seleciona `prd` e deve ser ajustado para `hml` na homologação. Esses são perfis do Spring, não perfis Maven com `-P`.

## Primeiro fluxo

Cadastre a credencial clássica em `/api/v1/credentials` ou na tela de credenciais e use seu ID em `POST /api/v1/environments` como ADMIN:

```json
{"id":"11111111-1111-1111-1111-111111111111","tenantName":"Observabilidade","name":"playground","baseUrl":"https://wkf10640.live.dynatrace.com","credentialId":"22222222-2222-2222-2222-222222222222"}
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

O build padrão executa os testes unitários com Surefire e gera o relatório JaCoCo HTML. Ele exige apenas JDK 25 e Maven Wrapper, sem Docker, banco de testes ou download de binários de PostgreSQL.

Os testes de integração ficam preservados e são executados pelo Failsafe somente com o perfil explícito:

```powershell
./mvnw.cmd -B -Pintegration-tests clean verify
```

Nesse perfil, o ambiente deve fornecer PostgreSQL 18 **isolado e dedicado aos testes**. Configure `JDBC_TEST_URL` com o parâmetro `currentSchema=pop_driftlens_svc`, `JDBC_TEST_USER` e `JDBC_TEST_PASSWORD`. Configure também `JDBC_AUTH_TEST_URL` para um segundo banco vazio, dedicado ao setup da identidade. O nome dos bancos é livre. Não use o banco da aplicação ou de produção. A ausência das variáveis gera uma mensagem de configuração explícita; não há inicialização automática de Docker ou PostgreSQL.

H2 não é necessário para os testes unitários. A integração valida as mesmas migrations e consultas PostgreSQL de produção, incluindo `jsonb`, `btree_gist`, exclusão temporal, advisory locks e filas com `SKIP LOCKED`.

Dentro do perfil `integration-tests`, `RUN_PLAYGROUND_TESTS=true` habilita testes reais de leitura usando o `.env`. `PERFORMANCE_TEST=true` habilita 40 mil entidades de ~5 KB e registra medições em `docs/performance-results.json`. Esses ensaios exigem tanto o perfil de integração quanto a variável opt-in correspondente. O benchmark cria dados sintéticos; execute em banco dedicado.

## Documentação e estado

- [Arquitetura](docs/architecture.md), [modelo](docs/data-model.md), [SCD2](docs/scd-type-2.md).
- [Coleta](docs/collection-strategy.md), [capacidades Dynatrace](docs/dynatrace-api-capability-matrix.md).
- [API](docs/api-reference.md), [OpenAPI](services/pop-driftlens-svc/src/main/resources/openapi.json), [segurança](docs/security.md).
- [Operação e Kubernetes](docs/operational-runbook.md), [performance](docs/performance.md).
- [Relatório técnico e limitações](docs/implementation-report.md).

O playground permite inventário de hosts/serviços e listagem de objetos Settings. A leitura individual de schemas e ActiveGates retorna 403 com a credencial disponibilizada; esses coletores falham explicitamente. Adaptadores modernos Grail/Smartscape, Workflows e SLO Service, backfill de reconstrução temporal e integração S3/SQS/Secrets Manager não estão implementados. A execução local não depende de AWS.


## Comandos úteis

netstat -ano | findstr :8080

tasklist /FI "PID eq 12345"

taskkill /F /PID 12345

for /f "tokens=5" %a in ('netstat -ano ^| findstr ":8080 " ^| findstr "LISTENING"') do taskkill /F /PID %a
