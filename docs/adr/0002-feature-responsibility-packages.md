# 0002 — Separação por responsabilidade dentro das features

Status: aceito. Data: 2026-12-03.

## Problema

A implementação inicial agrupava arquivos por feature, mas ainda misturava DTOs, modelos, SQL e coordenação transacional nas mesmas classes. Havia records/exceções dentro de controllers e serviços, jobs dentro da configuração do Quartz e wrappers HTTP anônimos.

## Decisão

Manter a feature como primeiro nível e adotar `controller`, `dto`, `model`, `service`, `repository`, `mapper`, `configuration`, `job` e `exception` conforme a necessidade. São convenções explícitas deste projeto; não se presume que o Spring exija uma única árvore de diretórios.

- Controllers validam/convertem HTTP e chamam serviços; não acessam repositories.
- Serviços delimitam transações e coordenam regras, persistência e integrações. Não importam JDBC nem contêm SQL.
- Repositories são adapters concretos com `@Repository`; SQL, batch JDBC, conversão de TIMESTAMPTZ e row mapping ficam nessa camada.
- Modelos de escrita substituem arrays JDBC nos serviços: versões, identidades, encerramentos, atributos de alteração, relacionamentos, outbox e snapshots de indicadores são valores tipados. Arrays de parâmetros são montados exclusivamente nos repositories.
- DTOs, modelos, exceções, jobs e fixtures de teste são tipos top-level em arquivos próprios. Não há `Service`/`ServiceImpl` artificial.
- Consultas de coleções e avaliações deixam de pertencer ao serviço de inventário. Cada feature possui seu query service e read repository.
- Contexto de autenticação, dados do escopo, auditoria e persistência da auditoria são responsabilidades distintas.
- Quartz usa `AutowiringQuartzJobFactory` para resolver dependências dos jobs por construtor; o job não fica aninhado na configuração.

## Compatibilidade

Endpoints e contratos JSON foram preservados. Fronteiras transacionais de promoção SCD2, eventos e outbox permanecem nos serviços; replay passa a coordenar verificação/cópia/atribuição do instante em uma transação explícita.

Na validação desta refatoração, a migration V10 converteu somente nomes antigos conhecidos nas linhas de `qrtz_job_details`, preservando identidades e triggers persistidos. Posteriormente, o [ADR 0003](0003-consolidated-database-deployment.md) substituiu a cadeia de migrations por uma V1 para instalações novas; os jobs já são cadastrados com suas classes atuais.

## Validação

[ArchUnit 1.5.0](https://www.archunit.org/userguide/html/000_Index.html) adiciona regras executáveis para essas fronteiras e foi validado com Java 25 neste projeto. Os testes existentes de domínio/contratos/HTTP/concorrência/rollback e integração PostgreSQL foram preservados e reposicionados. A documentação da estrutura está em [architecture.md](../architecture.md).
