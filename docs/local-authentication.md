# Autenticação própria e RBAC

`AUTH_MODE=local` é o padrão. A aplicação autentica usuário e senha no PostgreSQL e emite um JWT HS256 com validade padrão de 15 minutos. O issuer interno é `urn:driftlens`; não há descoberta OIDC nem dependência de `JWT_ISSUER` nesse modo. O Spring Security valida assinatura, issuer, audience e expiração. As senhas usam BCrypt com custo 12, através do [PasswordEncoder do Spring Security](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html).

## Primeira execução

Na pasta `services/pop-driftlens-svc`, configure a conexão PostgreSQL no `.env` ou use os padrões locais `localhost:5432/pop_db`, usuário/senha `driftlens`. O banco e o usuário precisam existir. Compile e inicie:

```powershell
.\mvnw.cmd -DskipTests package
java -jar target/app.jar
```

A inicialização cria `.security/jwt-signing.key` e `.security/setup-token` com acesso restrito ao proprietário. Em outro terminal, na mesma pasta, crie o primeiro administrador:

```powershell
$credential = Get-Credential -UserName admin -Message 'Defina a senha do administrador (mínimo 12 caracteres)'
$setup = @{
    setupToken = (Get-Content .security/setup-token -Raw).Trim()
    tenantName = 'Local'
    username = $credential.UserName
    password = $credential.GetNetworkCredential().Password
} | ConvertTo-Json
$session = Invoke-RestMethod -Method Post -Uri http://localhost:8080/pop-driftlens-svc/api/v1/auth/setup -ContentType application/json -Body $setup
$tenantId = $session.tenantId
$headers = @{ Authorization = "Bearer $($session.accessToken)" }
Invoke-RestMethod -Uri http://localhost:8080/pop-driftlens-svc/api/v1/auth/me -Headers $headers
```

Guarde o `tenantId` para os próximos logins. O endpoint de setup exige o código local e funciona somente enquanto não existe nenhum usuário. Uma trava transacional serializa tentativas simultâneas. Não há senha administrativa fixa nem cadastro público após o setup. Usuários têm um tenant; nomes são únicos dentro dele e normalizados para minúsculas. Use 3 a 100 caracteres de `a-z`, dígitos, `.`, `_`, `@` ou `-`, começando com letra ou dígito. Senhas exigem pelo menos 12 caracteres e no máximo 72 bytes UTF-8.

## Login e uso

```powershell
$login = @{
    tenantId = $tenantId
    username = $credential.UserName
    password = $credential.GetNetworkCredential().Password
} | ConvertTo-Json
$session = Invoke-RestMethod -Method Post -Uri http://localhost:8080/pop-driftlens-svc/api/v1/auth/login -ContentType application/json -Body $login
$headers = @{ Authorization = "Bearer $($session.accessToken)" }
```

As respostas de login/setup contêm `accessToken`, `tokenType`, `expiresIn` em segundos e `tenantId`, com `Cache-Control: no-store`. Após expiração, faça novo login. Não há refresh token nesta implementação. `POST /auth/logout` revoga todos os tokens do usuário, e `PUT /auth/password` troca a senha e revoga os tokens anteriores. Os caminhos a seguir usam a base `/pop-driftlens-svc/api/v1`. Você também pode usar o Swagger UI em `http://localhost:8080/pop-driftlens-svc/` e informar o token em **Authorize**.

## Papéis e escopos

| Papel | Permissões |
|---|---|
| `READER` | Leitura da API nos ambientes autorizados |
| `OPERATOR` | Leitura e operação de coletas nos ambientes autorizados |
| `ADMIN` | Administração do tenant, usuários, ambientes, regras, normalização e confirmações de exclusão |

`auth_user`, `auth_role`, `auth_permission`, `auth_role_permission`, `auth_user_role` e `auth_user_environment` ficam no schema `pop_driftlens_svc`. Papéis e sua matriz de permissões são provisionados pela migration; a API administra associações de usuários. Não é um editor de papéis personalizados. `GET /auth/roles` retorna a matriz vigente. FKs compostas impedem associações de usuários a ambientes de outro tenant.

Cada requisição autenticada consulta usuário, papéis, permissões e ambientes no banco. As claims de acesso enviadas pelo cliente não substituem essas consultas. Administradores locais acessam os ambientes do próprio tenant e podem cadastrar novos. Outros usuários precisam de concessões explícitas. Desativação, alteração de papéis/ambientes, troca de senha e logout incrementam `token_version` e invalidam os tokens anteriores. A alteração do último administrador ativo é rejeitada. Operações administrativas são auditadas sem registrar senhas ou tokens.

| Endpoint | Acesso e comportamento |
|---|---|
| `POST /auth/setup` | Público, exige código inicial; cria primeiro tenant e ADMIN |
| `POST /auth/login` | Público; recebe `tenantId`, `username`, `password` |
| `GET /auth/me` | Autenticado; retorna identidade e acesso atual |
| `POST /auth/logout` | Autenticado; revoga todos os tokens do usuário |
| `PUT /auth/password` | Autenticado; recebe `currentPassword`, `newPassword` |
| `GET /auth/users` | `SECURITY_MANAGE`; lista até 200 usuários do tenant |
| `POST /auth/users` | `SECURITY_MANAGE`; recebe `username`, `password`, `roles`, `environments` |
| `PUT /auth/users/{id}` | `SECURITY_MANAGE`; recebe `enabled`, `roles`, `environments` |
| `GET /auth/roles` | `SECURITY_MANAGE`; lista a matriz de permissões |

Exemplo de criação de leitor pelo administrador:

```json
{"username":"leitor","password":"substitua-por-uma-senha-forte","roles":["READER"],"environments":["11111111-1111-1111-1111-111111111111"]}
```

O ambiente informado precisa existir no tenant. Cinco senhas incorretas bloqueiam novos logins da conta por 15 minutos. Login/setup também compartilham um limite de 30 tentativas por minuto por processo, além do limitador HTTP existente. Falhas de login retornam a mesma mensagem para usuário inexistente, senha incorreta, conta bloqueada ou desativada. Limites distribuídos e por origem continuam sendo responsabilidade do gateway.

## Persistência e implantação

`AUTH_DIRECTORY` tem padrão `.security` em dev e `/app/security` em hml/prd. O diretório precisa ser gravável pelo usuário da aplicação e persistente. Mantenha a mesma chave de assinatura e o mesmo código de setup entre réplicas, usando um volume compartilhado com suporte a locks de arquivo. Os manifests Docker/Kubernetes montam o diretório e usam o subdiretório `identity`, criado pelo usuário de runtime. Não versione, publique ou incorpore esse conteúdo em imagens. Preserve-o junto ao backup protegido do banco; trocar a chave invalida os JWTs existentes.

O Compose mantém `security-data:/app/security`; o código inicial está em `/app/security/identity/setup-token`. O Kubernetes usa um PVC RWX para `/app/security` e o mesmo UID nas réplicas. Configure StorageClass e proteção do volume conforme o ambiente. Fora de localhost, use HTTPS. `AUTH_ISSUER` altera o identificador interno; `JWT_AUDIENCE` altera a audience; `AUTH_TOKEN_TTL_SECONDS` aceita 30 a 3600 segundos.

Para continuar usando um IdP externo, configure `AUTH_MODE=external`, `JWT_ISSUER` e `JWT_AUDIENCE`. Nesse modo os endpoints de identidade local ficam ausentes, e o Resource Server valida os tokens do IdP. O issuer externo deve publicar descoberta OIDC/JWKS; seus tokens devem fornecer `tenant_id`, `environments` e `roles`, conforme o contrato anterior.

## Migração e validação

A V2 acrescenta seis tabelas, sem alterar a V1 ou seus checksums e sem criar usuários automaticamente. O Flyway aplica V1+V2 em instalações novas e somente V2 em bancos já na V1. Reaplique `deploy/database/runtime-grants.sql` após a migration quando houver role de runtime separada. As definições de papéis/permissões são somente leitura para essa role; associações podem ser mantidas pela aplicação.

Os testes cobrem instalação do banco, setup protegido, senhas com hash, login, RBAC, escopos entre tenants, revogação, bloqueio de conta, assinatura, issuer, audience e expiração. Para testes externos isolados, `JDBC_AUTH_TEST_URL` pode apontar para um banco vazio dedicado ao teste de setup, usando `JDBC_TEST_USER`/`JDBC_TEST_PASSWORD`. Esses testes são opcionais, executados apenas com `-Pintegration-tests`. `JDBC_AUTH_TEST_URL` é obrigatório nesse perfil e deve apontar para um banco de testes vazio, separado de `JDBC_TEST_URL`. O build padrão executa os testes unitários sem banco, Docker ou PostgreSQL embarcado.
