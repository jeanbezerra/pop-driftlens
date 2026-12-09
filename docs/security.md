# Segurança

OAuth2 Resource Server valida assinatura, expiração, issuer e audience através do Spring Security. `tenant_id` e `environments` delimitam consultas; nenhum header ou parâmetro escolhe livremente outro tenant. RBAC: READER lê; OPERATOR gerencia coletas; ADMIN cadastra ambientes, regras, políticas de normalização e confirma exclusões. Alterações de coleta e confirmações possuem auditoria.

O padrão `AUTH_MODE=local` oferece [login e RBAC próprios](local-authentication.md), com usuários, hashes de senha, papéis, permissões e ambientes no PostgreSQL. A aplicação emite seus JWTs e reconsulta o acesso no banco a cada requisição. Setup inicial exige um código em arquivo privado; não existe senha administrativa fixa. A chave de assinatura precisa de armazenamento persistente e compartilhado entre réplicas. `AUTH_MODE=external` preserva a integração com IdP externo e exige `JWT_ISSUER`; os endpoints locais ficam desabilitados nesse modo.

JWTs devem vir de um issuer confiável com claims controladas por administradores, não pelo próprio usuário final. URLs de conexão exigem HTTPS, origem SaaS sem path/query/userinfo, host exato em allowlist e resolução fora de redes privadas/locais. Redirects são desabilitados. NetworkPolicy de egress complementa a validação contra DNS rebinding; personalize e valide egress para PostgreSQL e OIDC no cluster alvo.

Tokens Dynatrace são lidos de propriedades externas/ambiente ou arquivos montados a cada chamada. O `.env` local é importado opcionalmente e ignorado pelo Git/Docker. O token do playground não aparece em documentação, fixtures, histórico ou respostas. Não logar bodies/headers do cliente; erros retornam somente códigos controlados.

Limites: body HTTP de 1 MiB, resposta de provedor de 10 MiB, JSON limitado em profundidade e 100 requisições/s por processo. O rate limiter HTTP é global por pod; limites por identidade e limites distribuídos devem ser definidos no gateway. Métricas não usam entity IDs como labels.

PostgreSQL de produção deve usar TLS, runtime sem superuser/ownership/BYPASSRLS e credenciais de migração separadas. RLS não está habilitado; o isolamento atual depende de filtros explícitos e FKs. Testes verificam acesso negado entre tenants/ambientes. Avaliar RLS com role real, contexto por transação e pool antes de adotá-lo.

Os manifests usam usuário não root, filesystem read-only, capabilities removidas e Ingress TLS. O certificado, banco gerenciado, backup e secret manager são recursos operacionais externos; não estão criados ou publicados automaticamente. Usuários e concessões podem ser administrados na solução; um IdP externo é opcional.
